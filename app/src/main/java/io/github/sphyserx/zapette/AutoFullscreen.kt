package io.github.sphyserx.zapette

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.WebView

/** What a channel's page is showing, as reported by assets/player.js, which describes each state. */
enum class PageState(
    /** True when only a signed-in viewer gets here. */
    val signedIn: Boolean = false,
    /** True when the page has something to show or ask, so it must not stay hidden. */
    val needsViewer: Boolean = false,
) {
    PLAYER(signedIn = true),
    START(signedIn = true),
    PROFILE(signedIn = true, needsViewer = true),
    AD_BLOCKER(signedIn = true, needsViewer = true),
    REFUSED(signedIn = true),
    LOGIN(needsViewer = true),
    COOKIES(needsViewer = true),
    FULL,
    WAITING;

    companion object {
        /** Reads the JSON string that evaluateJavascript returns, such as "\"PLAYER\"". */
        fun from(answer: String?): PageState = entries.firstOrNull { "\"${it.name}\"" == answer } ?: WAITING
    }
}

/**
 * Watches a page and puts its own player in full screen as soon as the video is there.
 *
 * A page may only enter full screen after a touch: when the script has found the player and covered the
 * page with a transparent layer, one tap is sent to that layer. The player, its controls and its ads stay
 * as they are.
 */
class AutoFullscreen(
    private val web: WebView,
    /** On a sign-in page: only report, never touch the page. */
    private val watchOnly: Boolean,
    private val listener: Listener,
) {
    interface Listener {
        /** The page is waiting for the viewer, or is taking too long. */
        fun onNeedsViewer()

        /** The page shows that the account is signed in, or keeps asking to sign in. */
        fun onSignedIn(signedIn: Boolean)

        /** A cookie notice: the site was probably never used on this device. */
        fun onCookieNotice()

        /** The site will not play here. */
        fun onRefused()
    }

    private val script = web.context.assets.open("player.js").bufferedReader().use { it.readText() }.trim()
    private val look = Runnable { look() }
    private var active = false
    private var done = false
    private var looks = 0
    private var logins = 0
    private var taps = 0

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
    fun finish() {
        done = true
        stop()
    }

    private fun look() {
        if (!active) return
        web.evaluateJavascript("$script($watchOnly)") { answer ->
            if (!active) return@evaluateJavascript
            handle(PageState.from(answer))
            if (active) web.postDelayed(look, PERIOD_MS)
        }
    }

    private fun handle(state: PageState) {
        reportAccount(state)
        looks++
        if (state.needsViewer || looks == MAX_HIDDEN_LOOKS) listener.onNeedsViewer()
        if (watchOnly) return
        when (state) {
            PageState.REFUSED -> {
                finish()
                listener.onRefused()
            }
            PageState.PLAYER -> {
                tap()
                if (++taps == MAX_TAPS) {
                    finish()
                    listener.onNeedsViewer()
                }
            }
            else -> Unit
        }
    }

    private fun reportAccount(state: PageState) {
        // Sites often draw their sign-in button for a moment before they recognise the viewer.
        logins = if (state == PageState.LOGIN) logins + 1 else 0
        when {
            state.signedIn -> listener.onSignedIn(true)
            logins == STEADY_LOGINS -> listener.onSignedIn(false)
            state == PageState.COOKIES -> listener.onCookieNotice()
        }
    }

    private fun tap() {
        val down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, down, down)
        send(MotionEvent.ACTION_UP, down, down + 40)
    }

    private fun send(action: Int, down: Long, time: Long) {
        val event = MotionEvent.obtain(down, time, action, web.width / 2f, web.height / 2f, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        web.dispatchTouchEvent(event)
        event.recycle()
    }

    private companion object {
        const val PERIOD_MS = 900L
        const val MAX_HIDDEN_LOOKS = 16 // about 15 seconds
        const val STEADY_LOGINS = 4
        const val MAX_TAPS = 4
    }
}
