package io.github.sphyserx.zapette

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A channel that needs no account goes full screen by itself, with nobody touching it. */
@RunWith(AndroidJUnit4::class)
class AutoFullscreenDeviceTest {

    @Test
    fun channelGoesFullScreenByItself() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_CHANNEL_ID, "t18")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as PlayerActivity
        val end = SystemClock.uptimeMillis() + 30_000
        while (!activity.isFullscreen && SystemClock.uptimeMillis() < end) {
            instrumentation.runOnMainSync { acceptCookies(activity.window.decorView) }
            SystemClock.sleep(500)
        }
        val reached = activity.isFullscreen
        instrumentation.runOnMainSync { activity.finish() }
        assertTrue("still not full screen after 30 s", reached)
    }

    /** On a fresh install the site first shows its cookie notice, which only the viewer answers in real use. */
    private fun acceptCookies(view: View) {
        if (view is WebView) {
            view.evaluateJavascript(
                "[...document.querySelectorAll('button')].filter(b => /^j.accepte$/i.test(b.textContent.trim())).forEach(b => b.click())",
                null,
            )
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) acceptCookies(view.getChildAt(i))
        }
    }
}
