/*
 * Runs in a channel's page. Finds the page's own player, tells the app what the page is showing, and
 * prepares full screen. Called about once a second by AutoFullscreen, and for a moment in full screen too.
 *
 * Returns the name of a PageState:
 *   PLAYER      the player is there and nothing covers it: the app may send its tap
 *   START       the page waits on its own start button (M6+), shown to signed-in viewers only
 *   PROFILE     TF1+ asks who is watching, right after signing in
 *   AD_BLOCKER  TF1+ will not play because the network filters ads
 *   REFUSED     M6+ will not play in this version of the browser
 *   LOGIN       a sign-in button is visible
 *   COOKIES     a cookie notice is visible
 *   POSTER      in full screen, a Dailymotion player waits on its poster: the app may send its tap
 *   FULL        already in full screen
 *   WAITING     nothing yet
 *
 * With watchOnly, it only reports and never touches the page.
 */
(function (watchOnly) {
  const MAX_STARTS = 3;
  const EMBEDDED_PLAYERS = /^https:\/\/(([a-z0-9-]+\.)*dailymotion\.com|([a-z0-9-]+-)?player\.[a-z0-9.-]+)\//;
  const COOKIES = /^(tout accepter|accepter|accepter et fermer|j['’]accepte)( →)?$/i;
  const LOGIN = /^(se connecter|s['’]inscrire|créer un compte)$/i;
  const START = /^lire la vidéo$/i;
  const DAILYMOTION_CONSENT = /^https:\/\/consent\.dailymotion\.com\//;
  const LATE_START_MS = 12000;
  const POSTER_LOOKS = 5;

  // ---- Reading the page

  /** Every element, inside shadow roots too. */
  function allElements(root = document, found = []) {
    for (const element of root.querySelectorAll('*')) {
      found.push(element);
      if (element.shadowRoot) allElements(element.shadowRoot, found);
    }
    return found;
  }

  function parentOf(element) {
    return element.parentElement || element.getRootNode().host || null;
  }

  function isInside(element, container) {
    for (let e = element; e; e = parentOf(e)) if (e === container) return true;
    return false;
  }

  function isVisible(element) {
    return element.getClientRects().length > 0;
  }

  function area(element) {
    const { width, height } = element.getBoundingClientRect();
    return width * height;
  }

  function isLarge(element) {
    const { width, height } = element.getBoundingClientRect();
    return height > 100 && (width >= innerWidth * 0.6 || height >= innerHeight * 0.6);
  }

  function isPlaying(video) {
    return !video.paused && video.readyState > 2 && video.currentTime > 0;
  }

  // ---- What the page is asking for

  function pageMessage() {
    if (/(^|\.)tf1\.fr$/.test(location.hostname) && location.pathname.startsWith('/profils')) return 'PROFILE';
    const text = document.body ? document.body.innerText : '';
    if (/navigateur internet n['’]est pas compatible/i.test(text)) return 'REFUSED';
    if (/bloqueur de publicit/i.test(text)) return 'AD_BLOCKER';
    return null;
  }

  /** A cookie notice comes first: it covers the sign-in button. */
  function visibleRequest(elements) {
    const labels = elements
      .filter(e => /^(BUTTON|A|SPAN|DIV)$/.test(e.tagName) && e.childElementCount < 3 && isVisible(e))
      .map(e => e.textContent.trim());
    if (labels.some(label => COOKIES.test(label))) return 'COOKIES';
    if (labels.some(label => LOGIN.test(label))) return 'LOGIN';
    return 'WAITING';
  }

  function startButton(elements) {
    return elements.find(e =>
      (e.tagName === 'BUTTON' || e.getAttribute('role') === 'button') &&
      START.test((e.innerText || e.getAttribute('aria-label') || '').trim()) && isVisible(e));
  }

  // ---- The player

  /**
   * The largest video that plays, or a known embedded player, whose inside cannot be read. Once the start
   * button was pressed a paused video counts too: an ad can play in a frame of its own meanwhile.
   */
  function findMedia(elements) {
    const large = elements.filter(isLarge).sort((a, b) => area(b) - area(a));
    return large.find(e => e.tagName === 'VIDEO' ? isPlaying(e) : e.tagName === 'IFRAME' && EMBEDDED_PLAYERS.test(e.src)) ||
      (window.zapetteStarts && large.find(e => e.tagName === 'VIDEO'));
  }

  /**
   * The outermost element that still has the size of its video, so that the controls come along.
   * An embedded player fills the screen by itself; its wrapper would crop it.
   */
  function playerAround(media) {
    if (media.tagName !== 'VIDEO') return media;
    const size = media.getBoundingClientRect();
    let player = media;
    let element = parentOf(media);
    for (let level = 0; element && element !== document.body && level < 12; level++, element = parentOf(element)) {
      const { width, height } = element.getBoundingClientRect();
      const sameSize = Math.abs(width - size.width) <= size.width * 0.05 &&
        Math.abs(height - size.height) <= size.height * 0.1;
      if (sameSize) player = element;
    }
    return player;
  }

  /** The element in front at that point, inside shadow roots too: the document alone answers with their host. */
  function frontElement(x, y) {
    let front = document.elementFromPoint(x, y);
    while (front && front.shadowRoot) {
      const inner = front.shadowRoot.elementFromPoint(x, y);
      if (!inner || inner === front) break;
      front = inner;
    }
    return front;
  }

  function isCovered(media, player) {
    const { left, top, width, height } = media.getBoundingClientRect();
    const front = frontElement(left + width / 2, top + height / 2);
    return !front || !(isInside(front, player) || isInside(player, front));
  }

  // ---- Dailymotion, through the API it offers to the page around its player

  /** The state of the page's Dailymotion player, or null. */
  function dailymotionState() {
    if (!window.dailymotion || !window.dailymotion.getPlayer) return Promise.resolve(null);
    return window.dailymotion.getPlayer()
      .then(player => player.getState().then(state => ({ player, state })))
      .catch(() => null);
  }

  function hasStarted(state) {
    return state.playerIsPlaying || state.adIsPlaying || state.videoTime > 0;
  }

  /** The device refused to start the video by itself: the player shows its poster and a button, until a touch. */
  function showsPoster(state) {
    return state.playerIsStartScreen && !state.playerIsPlaybackAllowed;
  }

  /**
   * On Dailymotion's own site the consent notice is a frame that comes after the player, and full screen would hide
   * it: a player there only counts once it plays, or once its poster stayed for a while without a notice. The answer
   * comes from the previous look at the page.
   */
  function dailymotionPlays(elements) {
    dailymotionState().then(found => {
      window.zapettePlays = !!found && hasStarted(found.state);
      window.zapettePosters = found && showsPoster(found.state) ? (window.zapettePosters || 0) + 1 : 0;
    });
    return window.zapettePlays || (window.zapettePosters >= POSTER_LOOKS && !hasConsentFrame(elements));
  }

  /** In full screen: is the player waiting on its poster? Once touched it starts muted, so its sound comes back. */
  function fullScreenState() {
    dailymotionState().then(found => {
      window.zapettePoster = !!found && showsPoster(found.state);
      if (window.zapettePoster) window.zapetteWaited = window.zapetteHadPoster = true;
      if (!window.zapetteWaited || !found || !hasStarted(found.state)) return;
      window.zapetteWaited = false;
      unmuteDailymotion(6);
    });
    return window.zapettePoster ? 'POSTER' : 'FULL';
  }

  function hasConsentFrame(elements) {
    return elements.some(e => e.tagName === 'IFRAME' && DAILYMOTION_CONSENT.test(e.src) && isLarge(e));
  }

  /**
   * Dailymotion now and then opens a live channel on its "offline" screen while the channel is on air. An opening
   * that works shows its ad or the live within five seconds; one that has shown neither loads its video again, once.
   * One that waited on its poster is left alone: it needs a touch, and loading again would undo it.
   */
  function restartWhenStuck() {
    let started = false;
    const watch = setInterval(() => dailymotionState().then(found => {
      if (found && hasStarted(found.state)) started = true;
    }), 1000);
    setTimeout(() => {
      clearInterval(watch);
      dailymotionState().then(found => {
        if (started || window.zapetteHadPoster || !found || hasStarted(found.state) || !found.state.videoId) return;
        found.player.loadContent({ video: found.state.videoId });
      }).catch(() => {});
    }, LATE_START_MS);
  }

  // ---- Full screen

  /**
   * Covers the page with a transparent layer that catches the app's tap, so nothing underneath receives
   * it. A page may only ask for full screen while handling a touch.
   */
  function awaitTap(media, player) {
    const layer = document.createElement('div');
    layer.style.cssText = 'position:fixed;left:0;top:0;width:100vw;height:100vh;z-index:2147483647;background:transparent';
    layer.addEventListener('click', event => {
      event.preventDefault();
      event.stopImmediatePropagation();
      layer.remove();
      enterFullScreen(media, player);
    }, true);
    document.documentElement.appendChild(layer);
    setTimeout(() => layer.remove(), 700);
  }

  function enterFullScreen(media, player) {
    // Some sites start muted because no one touched the page; the viewer chose this channel.
    if (media.tagName === 'VIDEO') {
      media.muted = false;
      setTimeout(() => fitScreen(media, player), 700);
    } else {
      unmuteDailymotion(6);
      restartWhenStuck();
    }
    player.requestFullscreen().catch(() => {});
  }

  /**
   * Dailymotion's own page API gives the sound and the whole picture. It stops as soon as the sound is
   * on, so a later choice by the viewer is kept.
   */
  function unmuteDailymotion(tries) {
    if (!tries) return;
    dailymotionState().then(found => {
      if (!found) return;
      found.player.setScaleMode('fit');
      if (!found.state.playerIsMuted) return;
      found.player.setMute(false);
      found.player.setVolume(1);
      setTimeout(() => unmuteDailymotion(tries - 1), 1000);
    }).catch(() => {});
  }

  /**
   * Some players keep their 16:9 shape in full screen and overflow a longer phone screen, which cuts the
   * picture. Brings what sticks out back to the screen's height, until full screen ends.
   */
  function fitScreen(media, player) {
    const sticksOut = e => e.getBoundingClientRect().height > innerHeight + 2;
    if (!document.fullscreenElement || !sticksOut(media)) return;

    const styles = {
      'height': '100vh', 'max-height': '100vh', 'min-height': '0',
      'padding-top': '0', 'padding-bottom': '0', 'aspect-ratio': 'auto',
    };
    const before = [];
    for (let e = media; e && e !== player; e = parentOf(e)) {
      if (!sticksOut(e)) continue;
      before.push([e, e.getAttribute('style')]);
      for (const [name, value] of Object.entries(styles)) e.style.setProperty(name, value, 'important');
    }
    media.style.setProperty('object-fit', 'contain', 'important');

    document.addEventListener('fullscreenchange', function restore() {
      if (document.fullscreenElement) return;
      document.removeEventListener('fullscreenchange', restore);
      for (const [e, style] of before) {
        if (style === null) e.removeAttribute('style'); else e.setAttribute('style', style);
      }
    });
  }

  // ---- One look at the page

  if (document.fullscreenElement) return watchOnly ? 'FULL' : fullScreenState();
  const message = pageMessage();
  if (message) return message;

  const elements = allElements();
  const start = startButton(elements);
  if (start) {
    // Choosing the channel was already choosing to watch it.
    window.zapetteStarts = window.zapetteStarts || 0;
    if (!watchOnly && window.zapetteStarts < MAX_STARTS) {
      window.zapetteStarts++;
      start.click();
    }
    return 'START';
  }

  if (location.hostname === 'www.dailymotion.com' && !dailymotionPlays(elements)) {
    return hasConsentFrame(elements) ? 'COOKIES' : 'WAITING';
  }

  const media = findMedia(elements);
  if (!media) return visibleRequest(elements);
  const player = playerAround(media);
  if (isCovered(media, player)) return visibleRequest(elements);
  if (!watchOnly) awaitTap(media, player);
  return 'PLAYER';
})
