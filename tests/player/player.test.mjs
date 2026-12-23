/*
 * Runs app/src/main/assets/player.js in Chromium, on sample pages, the way the app calls it: the trimmed
 * file evaluated in the page as "<script>(watchOnly)". Pages are answered locally under the real host
 * names, and every other request is refused and fails the test.
 */
import { test, before, after, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { setTimeout as sleep } from 'node:timers/promises';
import { chromium } from 'playwright';

const source = readFileSync(new URL('../../app/src/main/assets/player.js', import.meta.url), 'utf8');
const script = source.trim();

const PHONE = { width: 360, height: 800 }; // 20:9
const PHONE_SIDEWAYS = { width: 800, height: 360 };
const DAILYMOTION = 'https://geo.dailymotion.com/player/x1234.html';

let browser;
let context;
let unexpected = [];

before(async () => {
  // Nothing resolves: a request that slips past the routes still cannot leave the machine.
  browser = await chromium.launch({ args: ['--host-resolver-rules=MAP * ~NOTFOUND'] });
});

after(() => browser?.close());

afterEach(async () => {
  await context?.close();
  context = null;
  const requests = unexpected;
  unexpected = [];
  assert.deepEqual(requests, [], 'requests nobody planned');
});

// ---- Sample pages

/** Opens `body` as the page at `url`; `frames` maps the addresses of its frames to their bodies. */
async function open(body, { url = 'https://chaine.test/direct', viewport = PHONE, frames = {} } = {}) {
  context = await browser.newContext({ viewport, hasTouch: true, isMobile: true, serviceWorkers: 'block' });
  const pages = { [url]: body, ...frames };
  await context.route('**/*', route => {
    const address = route.request().url();
    if (Object.hasOwn(pages, address)) {
      return route.fulfill({ contentType: 'text/html; charset=utf-8', body: html(pages[address]) });
    }
    if (new URL(address).pathname === '/favicon.ico') return route.fulfill({ status: 204 });
    unexpected.push(address);
    return route.abort();
  });
  const page = await context.newPage();
  await page.goto(url);
  return page;
}

const html = body => `<!doctype html><html lang="fr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<style>
  body { margin: 0; font-family: system-ui, sans-serif; }
  .player { position: relative; width: 100%; aspect-ratio: 16 / 9; background: black; }
  .player video { display: block; width: 100%; height: 100%; }
  .controls { position: absolute; left: 0; right: 0; bottom: 0; height: 40px; }
  main { padding-bottom: 200px; }
</style></head><body>${body}</body></html>`;

const PLAYER_PAGE = `<header>Direct</header>
<main><div class="player" id="player"><video muted playsinline></video>
<div class="controls"><button>Pause</button></div></div></main>`;

/** Feeds every video of the page, shadow roots included, with a moving picture drawn on a canvas. */
async function play(page, { paused = false } = {}) {
  await page.evaluate(async paused => {
    const canvas = document.createElement('canvas');
    canvas.width = 320;
    canvas.height = 180;
    const paint = canvas.getContext('2d');
    let frame = 0;
    setInterval(() => {
      paint.fillStyle = `hsl(${frame++ % 360} 80% 40%)`;
      paint.fillRect(0, 0, 320, 180);
    }, 40);
    const videos = [];
    const collect = root => root.querySelectorAll('*').forEach(e => {
      if (e.tagName === 'VIDEO') videos.push(e);
      if (e.shadowRoot) collect(e.shadowRoot);
    });
    collect(document);
    for (const video of videos) {
      video.muted = true;
      video.srcObject = canvas.captureStream(25);
      await video.play();
      while (!(video.readyState > 2 && video.currentTime > 0)) await new Promise(r => setTimeout(r, 20));
      if (paused) video.pause();
    }
  }, paused);
}

async function openPlaying(body = PLAYER_PAGE, options) {
  const page = await open(body, options);
  await play(page);
  return page;
}

/** One look at the page, as AutoFullscreen does it. */
const look = (page, watchOnly = false) => page.evaluate(`${script}(${watchOnly})`);

/** The app's tap, in the middle of the screen. */
async function tapCentre(page) {
  const { width, height } = page.viewportSize();
  await page.touchscreen.tap(width / 2, height / 2);
}

async function fullScreen(page) {
  await page.waitForFunction(() => document.fullscreenElement, null, { timeout: 3000 });
}

/** The layer is the only thing the script appends to the root element. */
const layers = page => page.evaluate(() => document.documentElement.querySelectorAll(':scope > div').length);

/** Records every touch and click that lands on the body or below. */
async function recordTaps(page) {
  await page.evaluate(() => {
    window.taps = [];
    for (const type of ['pointerdown', 'touchstart', 'touchend', 'mousedown', 'click']) {
      document.body.addEventListener(type, () => window.taps.push(type), true);
    }
  });
}

const covered = new Set();

/** A test that is a case of the given state. */
function stateTest(state, name, run) {
  covered.add(state);
  test(`${state}: ${name}`, run);
}

/** The state is reported with and without watchOnly, and watchOnly leaves the page as it was. */
async function assertReports(page, state) {
  const before = await page.content();
  assert.equal(await look(page, true), state, 'watchOnly');
  assert.equal(await page.content(), before, 'watchOnly changed the page');
  assert.equal(await page.evaluate(() => window.zapetteStarts), undefined);
  assert.equal(await look(page), state);
}

test('every state listed in player.js has a case', () => {
  const listed = [...source.matchAll(/^ \* {3}([A-Z_]+) {2,}/gm)].map(match => match[1]);
  assert.ok(listed.length >= 9, 'the list of states was not found');
  assert.deepEqual([...covered].sort(), listed.sort());
});

// ---- PLAYER

stateTest('PLAYER', 'a playing video; one tap puts its player in full screen with sound', async () => {
  const page = await openPlaying();
  await recordTaps(page);
  assert.equal(await look(page), 'PLAYER');
  assert.equal(await layers(page), 1);
  assert.equal(await page.evaluate(() => document.fullscreenElement), null);

  await tapCentre(page);
  await fullScreen(page);

  assert.equal(await page.evaluate(() => document.fullscreenElement.id), 'player');
  assert.equal(await page.evaluate(() => document.querySelector('video').muted), false);
  assert.equal(await page.evaluate(() => document.querySelector('video').paused), false);
  assert.equal(await layers(page), 0);
  assert.deepEqual(await page.evaluate(() => window.taps), [], 'the tap reached the page');
});

stateTest('PLAYER', 'the recorded taps do reach a page that has no layer', async () => {
  const page = await openPlaying();
  await recordTaps(page);
  await tapCentre(page);
  await page.waitForFunction(() => window.taps.includes('click'));
});

stateTest('PLAYER', 'watchOnly reports without adding the layer', async () => {
  const page = await openPlaying();
  assert.equal(await look(page, true), 'PLAYER');
  assert.equal(await layers(page), 0);
});

stateTest('PLAYER', 'the layer goes away when no tap comes', async () => {
  const page = await openPlaying();
  assert.equal(await look(page), 'PLAYER');
  await sleep(900);
  assert.equal(await layers(page), 0);
});

stateTest('PLAYER', 'an embedded Dailymotion player, unmuted through the page API', async () => {
  const page = await open(`<script>
      window.calls = [];
      let muted = true;
      window.dailymotion = { getPlayer: () => Promise.resolve({
        getState: () => Promise.resolve({ playerIsMuted: muted }),
        setScaleMode: mode => window.calls.push(['scale', mode]),
        setMute: value => { muted = value; window.calls.push(['mute', value]); },
        setVolume: value => window.calls.push(['volume', value]),
      }) };
    </script>
    <main><div class="player"><iframe id="frame" src="${DAILYMOTION}" allow="fullscreen"
      style="width:100%;height:100%;border:0"></iframe></div></main>`,
  { frames: { [DAILYMOTION]: '<p>lecteur</p>' } });
  await assertReports(page, 'PLAYER');

  await tapCentre(page);
  await fullScreen(page);
  // The frame itself, not its wrapper.
  assert.equal(await page.evaluate(() => document.fullscreenElement.id), 'frame');
  await sleep(1300);
  assert.deepEqual(await page.evaluate(() => window.calls),
    [['scale', 'fit'], ['mute', false], ['volume', 1], ['scale', 'fit']]);
});

// ---- Dailymotion

const LIVE_PAGE = 'https://www.dailymotion.com/video/x1live';
const CONSENT = 'https://consent.dailymotion.com/index.html';

/** A page whose Dailymotion API answers with `window.state`, and notes what it is asked to load. */
const dailymotionPage = (state, more = '') => `<script>
    window.loaded = [];
    window.state = Object.assign({ videoId: 'x1live', videoTime: 0, playerIsPlaying: false, adIsPlaying: false,
      playerIsMuted: false, playerIsStartScreen: false, playerIsPlaybackAllowed: true }, ${JSON.stringify(state)});
    window.unmuted = 0;
    window.dailymotion = { getPlayer: () => Promise.resolve({
      getState: () => Promise.resolve(window.state),
      setScaleMode() {}, setMute(value) { if (!value) { window.unmuted++; window.state.playerIsMuted = false; } }, setVolume() {},
      loadContent: content => window.loaded.push(content),
    }) };
  </script>
  <main><div class="player"><iframe id="frame" src="${DAILYMOTION}" allow="fullscreen"
    style="width:100%;height:100%;border:0"></iframe></div></main>${more}`;
const FRAMES = { [DAILYMOTION]: '<p>lecteur</p>', [CONSENT]: '<button>Accepter</button>' };

stateTest('WAITING', 'a Dailymotion video page waits until its video or its ad plays', async () => {
  const page = await open(dailymotionPage({}), { url: LIVE_PAGE, frames: FRAMES });
  assert.equal(await look(page), 'WAITING');
  await sleep(50);
  assert.equal(await look(page), 'WAITING');
  await page.evaluate(() => { window.state.adIsPlaying = true; });
  await look(page);
  await sleep(50);
  assert.equal(await look(page), 'PLAYER');
});

stateTest('COOKIES', 'the consent notice of a Dailymotion video page is a frame', async () => {
  const page = await open(dailymotionPage({},
    `<iframe src="${CONSENT}" style="position:fixed;inset:0;width:100%;height:100%"></iframe>`),
  { url: LIVE_PAGE, frames: FRAMES });
  await assertReports(page, 'COOKIES');
});

const REFUSED_START = { playerIsStartScreen: true, playerIsPlaybackAllowed: false };

stateTest('POSTER', 'in full screen, a player that was refused its start waits for a touch, then gets its sound', async () => {
  const page = await open(dailymotionPage(REFUSED_START), { frames: FRAMES });
  await fullScreenFor(page, 100);
  await look(page);
  await sleep(50);
  assert.equal(await look(page), 'POSTER');
  await sleep(13_000);
  assert.deepEqual(await page.evaluate(() => window.loaded), [], 'loading again would undo the touch');
  // The touch starts it, without sound.
  await page.evaluate(() => Object.assign(window.state,
    { playerIsStartScreen: false, playerIsPlaybackAllowed: true, adIsPlaying: true, playerIsMuted: true }));
  await look(page);
  await sleep(50);
  assert.equal(await look(page), 'FULL');
  assert.equal(await page.evaluate(() => window.unmuted), 1);
});

stateTest('FULL', 'a player that is only slow to start is left alone', async () => {
  const page = await open(dailymotionPage({}), { frames: FRAMES });
  await fullScreenFor(page, 100);
  await look(page);
  await sleep(50);
  assert.equal(await look(page), 'FULL');
});

stateTest('PLAYER', 'a Dailymotion video page whose start was refused, once no consent notice came', async () => {
  const page = await open(dailymotionPage(REFUSED_START), { url: LIVE_PAGE, frames: FRAMES });
  const seen = [];
  for (let i = 0; i < 6; i++) { seen.push(await look(page)); await sleep(50); }
  assert.deepEqual(seen, [...Array(5).fill('WAITING'), 'PLAYER']);
});

async function fullScreenFor(page, ms) {
  assert.equal(await look(page), 'PLAYER');
  await tapCentre(page);
  await fullScreen(page);
  await sleep(ms);
  return page.evaluate(() => window.loaded);
}

test('a Dailymotion player that never starts loads its video again, once', async () => {
  const page = await open(dailymotionPage({}), { frames: FRAMES });
  assert.deepEqual(await fullScreenFor(page, 10_000), []);
  await sleep(18_000);
  assert.deepEqual(await page.evaluate(() => window.loaded), [{ video: 'x1live' }]);
});

test('a Dailymotion player that started is left alone, even paused later', async () => {
  const page = await open(dailymotionPage({ adIsPlaying: true }), { frames: FRAMES });
  await fullScreenFor(page, 2_000);
  await page.evaluate(() => { window.state.adIsPlaying = false; });
  await sleep(14_000);
  assert.deepEqual(await page.evaluate(() => window.loaded), []);
});

stateTest('WAITING', 'a large frame from an unknown address is not a player', async () => {
  const other = 'https://autre.test/embed';
  const page = await open(`<iframe src="${other}" style="width:100%;height:300px"></iframe>`,
    { frames: { [other]: '<p>autre</p>' } });
  await assertReports(page, 'WAITING');
});

const SHADOW_PAGE = `<main><tele-player id="host" style="display:block"></tele-player></main>
<script>
  document.getElementById('host').attachShadow({ mode: 'open' }).innerHTML = \`<style>
      .player { position: relative; aspect-ratio: 16 / 9; }
      video { display: block; width: 100%; height: 100%; }
      .controls { position: absolute; bottom: 0; height: 40px; }
    </style>
    <div class="player" id="player"><video muted playsinline></video><div class="controls">Pause</div></div>
    <p>Le direct</p>\`;
</script>`;

stateTest('PLAYER', 'a player inside a shadow root', async () => {
  const page = await openPlaying(SHADOW_PAGE);
  await assertReports(page, 'PLAYER');
  await tapCentre(page);
  await fullScreen(page);
  const host = () => document.getElementById('host').shadowRoot;
  assert.equal(await page.evaluate(`(${host})().fullscreenElement.id`), 'player');
  assert.equal(await page.evaluate(`(${host})().querySelector('video').muted`), false);
});

stateTest('COOKIES', 'a notice inside the same shadow root as the video hides the player', async () => {
  const page = await openPlaying(SHADOW_PAGE);
  await page.evaluate(() => {
    const banner = document.createElement('div');
    banner.style.cssText = 'position:fixed;inset:0;z-index:5;background:white';
    banner.innerHTML = '<button>Tout accepter</button>';
    document.getElementById('host').shadowRoot.append(banner);
  });
  await assertReports(page, 'COOKIES');
  assert.equal(await layers(page), 0);
});

// ---- Full screen fit

/** A player that keeps its 16:9 shape in full screen, taller than a 20:9 screen held sideways. */
const WIDE_PAGE = `<style>
  .player:fullscreen .ratio { width: 100vw; }
  .ratio { aspect-ratio: 16 / 9; }
</style>
<main><div class="player" id="player" style="aspect-ratio:auto"><div class="ratio" id="ratio" style="color: red">
<video muted playsinline></video></div></div></main>`;

test('fitScreen: a picture taller than the screen is brought back, and restored on exit', async () => {
  const page = await openPlaying(WIDE_PAGE, { viewport: PHONE_SIDEWAYS });
  const styles = () => page.evaluate(() => [...document.querySelectorAll('.ratio, video')]
    .map(e => e.getAttribute('style')));
  const height = () => page.evaluate(() => document.querySelector('video').getBoundingClientRect().height);

  assert.equal(await look(page), 'PLAYER');
  await tapCentre(page);
  await fullScreen(page);
  assert.ok(await height() > PHONE_SIDEWAYS.height + 2, 'the sample does not overflow');

  await page.waitForFunction(() => document.querySelector('video').style.objectFit === 'contain');
  assert.ok(await height() <= PHONE_SIDEWAYS.height + 2);
  assert.match((await styles())[0], /height: 100vh !important/);

  await page.evaluate(() => document.exitFullscreen());
  await page.waitForFunction(() => !document.querySelector('video').getAttribute('style'));
  assert.deepEqual(await styles(), ['color: red', null]);
});

// ---- START

const START_PAGE = `<main><div class="player"><video muted playsinline></video></div>
<button id="start" style="position:relative">Lire la vidéo</button></main>
<script>
  window.clicks = 0;
  document.getElementById('start').addEventListener('click', () => window.clicks++);
</script>`;

stateTest('START', 'the start button is pressed, three times at most', async () => {
  const page = await open(START_PAGE);
  assert.equal(await look(page, true), 'START');
  assert.equal(await page.evaluate(() => window.clicks), 0);
  for (let i = 0; i < 5; i++) assert.equal(await look(page), 'START');
  assert.equal(await page.evaluate(() => window.clicks), 3);
});

stateTest('START', 'once pressed, a paused video is a player', async () => {
  const page = await open(START_PAGE);
  await play(page, { paused: true });
  await page.evaluate(() => document.getElementById('start')
    .addEventListener('click', event => event.target.remove()));
  assert.equal(await look(page), 'START');
  assert.equal(await look(page), 'PLAYER');
});

stateTest('WAITING', 'a paused video before any start button', async () => {
  const page = await open(PLAYER_PAGE);
  await play(page, { paused: true });
  await assertReports(page, 'WAITING');
});

// ---- What the page asks for

const PROFILES = 'https://www.tf1.fr/profils/choisir';

stateTest('PROFILE', 'TF1+ asks who is watching', async () => {
  const page = await open('<h1>Qui regarde ?</h1>', { url: PROFILES });
  await assertReports(page, 'PROFILE');
});

stateTest('WAITING', 'the same address on another site is not the TF1+ profiles page', async () => {
  const page = await open('<h1>Qui regarde ?</h1>', { url: 'https://chaine.test/profils/choisir' });
  await assertReports(page, 'WAITING');
});

stateTest('AD_BLOCKER', 'the page reports an ad blocker', async () => {
  const page = await open('<p>Désactivez votre bloqueur de publicité.</p><button>Se connecter</button>');
  await assertReports(page, 'AD_BLOCKER');
});

stateTest('REFUSED', 'the page refuses this browser', async () => {
  const page = await open('<p>Votre navigateur internet n’est pas compatible.</p>');
  await assertReports(page, 'REFUSED');
});

stateTest('LOGIN', 'a sign-in button is visible', async () => {
  const page = await open('<header><button>Se connecter</button></header>');
  await assertReports(page, 'LOGIN');
});

stateTest('LOGIN', 'a hidden sign-in button does not count', async () => {
  const page = await open('<button style="display:none">Se connecter</button>');
  await assertReports(page, 'WAITING');
});

stateTest('COOKIES', 'the notice of NOVO19', async () => {
  const page = await open('<button>Accepter et fermer</button>');
  await assertReports(page, 'COOKIES');
});

stateTest('COOKIES', 'a cookie notice comes before the sign-in button', async () => {
  const page = await open('<button>Se connecter</button><div role="dialog"><button>Tout accepter</button></div>');
  await assertReports(page, 'COOKIES');
});

stateTest('COOKIES', 'a cookie notice over a playing video', async () => {
  const page = await openPlaying(`${PLAYER_PAGE}
    <div style="position:fixed;inset:0;background:white"><button>Accepter →</button></div>`);
  await assertReports(page, 'COOKIES');
  assert.equal(await layers(page), 0);
});

// ---- FULL and WAITING

stateTest('FULL', 'already in full screen', async () => {
  const page = await openPlaying();
  assert.equal(await look(page), 'PLAYER');
  await tapCentre(page);
  await fullScreen(page);
  assert.equal(await look(page, true), 'FULL');
  assert.equal(await look(page), 'FULL');
  assert.equal(await layers(page), 0);
});

stateTest('WAITING', 'an empty page', async () => {
  const page = await open('');
  await assertReports(page, 'WAITING');
});

stateTest('WAITING', 'a small video', async () => {
  const page = await openPlaying('<video muted playsinline style="width:160px;height:90px"></video>');
  await assertReports(page, 'WAITING');
  assert.equal(await layers(page), 0);
});

stateTest('WAITING', 'a video covered by a banner', async () => {
  const page = await openPlaying(`${PLAYER_PAGE}
    <div style="position:fixed;inset:0;background:white">Abonnez-vous à la lettre</div>`);
  await assertReports(page, 'WAITING');
  assert.equal(await layers(page), 0);
});
