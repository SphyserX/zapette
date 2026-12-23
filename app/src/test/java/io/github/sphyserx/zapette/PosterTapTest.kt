package io.github.sphyserx.zapette

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** The touch sent to a full-screen player that waits on its poster. An ad may appear there at any moment. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PosterTapTest {
    private class Player(activity: Activity) : View(activity) {
        val touches = ArrayList<Int>()
        override fun dispatchTouchEvent(event: MotionEvent): Boolean = touches.add(event.action)
    }

    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val web = WebView(activity)
    private val player = Player(activity)
    private val nobody = object : AutoFullscreen.Listener {
        override fun onNeedsViewer() = Unit
        override fun onSignedIn(signedIn: Boolean) = Unit
        override fun onCookieNotice() = Unit
        override fun onRefused() = Unit
    }
    private val auto = AutoFullscreen(web, watchOnly = false, listener = nobody)

    @Before
    fun fullScreen() {
        activity.setContentView(web)
        auto.start()
        auto.watchFullScreen(player)
    }

    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun answer(state: String) {
        shadowOf(web).lastEvaluatedJavascriptCallback.onReceiveValue("\"$state\"")
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Two looks a second apart, then the closer look that comes right before a touch. */
    private fun posters(closer: String) {
        repeat(2) { pass(900); answer("POSTER") }
        pass(200)
        answer(closer)
    }

    @Test
    fun aPosterThatStaysGetsOneTouch() {
        posters(closer = "POSTER")
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP), player.touches)
    }

    @Test
    fun aPlayerThatJustStartedIsLeftAlone() {
        posters(closer = "FULL")
        assertEquals(emptyList<Int>(), player.touches)
    }

    @Test
    fun onceTheViewerTouchedTheScreenTheAppDoesNot() {
        pass(900)
        answer("POSTER")
        auto.viewerTouched()
        pass(900)
        answer("POSTER")
        pass(200)
        answer("POSTER")
        assertEquals(emptyList<Int>(), player.touches)
    }

    @Test
    fun whatWasSeenBeforeAPauseDoesNotCount() {
        pass(900)
        answer("POSTER")
        auto.stop()
        auto.start()
        pass(900)
        answer("POSTER")
        pass(200)
        answer("POSTER")
        assertEquals(emptyList<Int>(), player.touches)
    }
}
