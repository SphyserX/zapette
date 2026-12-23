package io.github.sphyserx.zapette

import android.content.Intent
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opens every enabled web channel on a real Android system, with its real WebView. */
@RunWith(AndroidJUnit4::class)
class PlayerDeviceTest {

    @Test
    fun everyWebChannelOpens() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val channels = ChannelStore.embedded(context).visible.filter { it.mode == ChannelMode.WEBVIEW }
        assertTrue("no web channel to open", channels.isNotEmpty())

        for (channel in channels) {
            val intent = Intent(context, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_CHANNEL_ID, channel.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val activity = instrumentation.startActivitySync(intent)
            Thread.sleep(1500) // lets the page start loading and its callbacks run
            instrumentation.runOnMainSync {
                assertFalse("${channel.id} closed itself", activity.isFinishing)
                val web = findWebView(activity.window.decorView)
                assertTrue("${channel.id} loaded nothing", web?.url != null)
                activity.finish()
            }
            instrumentation.waitForIdleSync()
        }
    }

    @Test
    fun aCrashedPageStartsOverWithoutClosingTheApp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent(instrumentation.targetContext, PlayerActivity::class.java)
            .putExtra(PlayerActivity.EXTRA_CHANNEL_ID, "arte")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val first = instrumentation.startActivitySync(intent)
        val monitor = instrumentation.addMonitor(PlayerActivity::class.java.name, null, false)
        Thread.sleep(3000)
        instrumentation.runOnMainSync { findWebView(first.window.decorView)!!.loadUrl("chrome://crash") }
        val second = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
        assertTrue("the channel did not start over", second != null && second !== first)
        instrumentation.runOnMainSync { second.finish() }
    }

    private fun findWebView(view: android.view.View): WebView? {
        if (view is WebView) return view
        val group = view as? android.view.ViewGroup ?: return null
        return (0 until group.childCount).firstNotNullOfOrNull { findWebView(group.getChildAt(it)) }
    }
}
