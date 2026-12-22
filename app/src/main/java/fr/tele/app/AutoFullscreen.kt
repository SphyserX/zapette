package fr.tele.app

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.WebView

/**
 * Puts the page's own player in full screen as soon as its video plays.
 *
 * A page may only enter full screen after a touch. The script finds the player and covers the page
 * with a transparent layer; one tap sent to that layer, which nothing under it receives, lets the
 * page make the request. The player, its controls and its ads stay untouched.
 */
class AutoFullscreen(
    private val web: WebView,
    /** The page is waiting for the viewer (cookies, sign-in, message) or is taking too long. */
    private val onNeedsViewer: () -> Unit,
) {

    private var active = false
    private var done = false
    private var taps = 0
    private var looks = 0
    private val look = Runnable { look() }

    fun start() {
        if (done || active) return
        active = true
        web.postDelayed(look, PERIOD_MS)
    }

    fun stop() {
        active = false
        web.removeCallbacks(look)
    }

    /** Full screen was reached, by this class or by the viewer: never force it again. */
    fun finished() {
        done = true
        stop()
    }

    private fun look() {
        if (!active) return
        web.evaluateJavascript(FIND_PLAYER_JS) { answer ->
            if (!active) return@evaluateJavascript
            if (answer == "\"ask\"" || ++looks == MAX_HIDDEN_LOOKS) onNeedsViewer()
            if (answer == "\"tap\"") {
                tap()
                if (++taps >= MAX_TAPS) {
                    onNeedsViewer()
                    return@evaluateJavascript finished()
                }
            }
            web.postDelayed(look, PERIOD_MS)
        }
    }

    private fun tap() {
        val start = SystemClock.uptimeMillis()
        val x = web.width / 2f
        val y = web.height / 2f
        for ((action, time) in listOf(MotionEvent.ACTION_DOWN to start, MotionEvent.ACTION_UP to start + 40)) {
            val event = MotionEvent.obtain(start, time, action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            web.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private companion object {
        const val PERIOD_MS = 900L
        const val MAX_TAPS = 4
        const val MAX_HIDDEN_LOOKS = 16 // about 15 seconds

        /**
         * Answers "tap" once a large video is playing, or a large known embedded player is visible,
         * and nothing (cookie notice, menu) covers its centre. Answers "ask" when the page shows a
         * cookie notice, a sign-in button or an ad-blocker message, and "wait" otherwise.
         */
        val FIND_PLAYER_JS = """
            (function () {
              if (document.fullscreenElement) return 'full';
              if (/bloqueur de publicit/i.test(document.body ? document.body.innerText : '')) return 'ask';
              var nodes = [];
              (function walk(root) {
                root.querySelectorAll('*').forEach(function (e) {
                  if (e.tagName === 'VIDEO' || e.tagName === 'IFRAME') nodes.push(e);
                  if (e.shadowRoot) walk(e.shadowRoot);
                });
              })(document);
              function up(e) { return e.parentElement || (e.getRootNode && e.getRootNode().host) || null; }
              function within(e, box) { for (; e; e = up(e)) if (e === box) return true; return false; }
              function waiting() {
                var ask = /^(tout accepter|accepter|j['’]accepte|se connecter|s['’]inscrire|créer un compte)( →)?$/i, found = false;
                (function walk(root) {
                  root.querySelectorAll('*').forEach(function (e) {
                    if (found) return;
                    if (e.shadowRoot) walk(e.shadowRoot);
                    if (/^(BUTTON|A|SPAN|DIV)$/.test(e.tagName) && e.childElementCount < 3 &&
                      ask.test((e.textContent || '').trim()) && e.getClientRects().length) found = true;
                  });
                })(document);
                return found ? 'ask' : 'wait';
              }
              function area(e) { var r = e.getBoundingClientRect(); return r.width * r.height; }
              function large(e) {
                var r = e.getBoundingClientRect();
                return r.height > 100 && (r.width >= innerWidth * 0.6 || r.height >= innerHeight * 0.6);
              }
              function playing(e) {
                return e.tagName === 'VIDEO' ? !e.paused && e.readyState > 2 && e.currentTime > 0
                  : /^https:\/\/(([a-z0-9-]+\.)*dailymotion\.com|([a-z0-9-]+-)?player\.[a-z0-9.-]+)\//.test(e.src);
              }
              var media = nodes.filter(function (e) { return large(e) && playing(e); })
                .sort(function (a, b) { return area(b) - area(a); })[0];
              if (!media) return waiting();

              // Embedded player: its own page API gives the sound and the whole picture. Stops as soon as the
              // sound is on, so a later choice by the viewer is kept.
              function embeddedSound(tries) {
                if (!tries || !window.dailymotion || !window.dailymotion.getPlayer) return;
                window.dailymotion.getPlayer().then(function (player) {
                  return player.getState().then(function (state) {
                    player.setScaleMode('fit');
                    if (!state.playerIsMuted) return;
                    player.setMute(false);
                    player.setVolume(1);
                    setTimeout(function () { embeddedSound(tries - 1); }, 1000);
                  });
                }).catch(function () {});
              }

              // The player is the outermost element that still has the size of its video.
              // An embedded player fills the screen by itself; its wrapper would crop it.
              var r = media.getBoundingClientRect(), box = media, e = up(media);
              for (var i = 0; media.tagName === 'VIDEO' && e && e !== document.body && i < 12; i++, e = up(e)) {
                var p = e.getBoundingClientRect();
                if (Math.abs(p.width - r.width) <= r.width * 0.05 && Math.abs(p.height - r.height) <= r.height * 0.1) box = e;
              }
              var hit = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
              if (!hit || !(within(hit, box) || within(box, hit))) return waiting();

              var layer = document.createElement('div');
              layer.style.cssText = 'position:fixed;left:0;top:0;width:100vw;height:100vh;z-index:2147483647;background:transparent';
              layer.addEventListener('click', function (ev) {
                ev.preventDefault();
                ev.stopImmediatePropagation();
                layer.remove();
                // Some sites start muted because no one touched the page; the viewer chose this channel.
                if (media.tagName === 'VIDEO') media.muted = false; else embeddedSound(6);
                var ask = box.requestFullscreen || box.webkitRequestFullscreen;
                var answer = ask && ask.call(box);
                if (answer && answer.catch) answer.catch(function () {});
              }, true);
              document.documentElement.appendChild(layer);
              setTimeout(function () { layer.remove(); }, 700);
              return 'tap';
            })()
        """.trimIndent()
    }
}
