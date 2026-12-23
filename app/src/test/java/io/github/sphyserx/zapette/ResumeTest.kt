package io.github.sphyserx.zapette

import android.app.Application
import android.content.Intent
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The shortcut to the last channel, at the top of the home screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class ResumeTest {
    private val context: Application get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() = FakeNetwork.answer { Reply(404) }

    private fun home() = Robolectric.buildActivity(MainActivity::class.java).setup().get()

    private fun View.labels() = all<TextView>().map { it.text.toString() }

    /** Opens a channel and lets its page ask for full screen, as when the video starts. */
    private fun watch(extra: String, value: String) {
        val intent = Intent().putExtra(extra, value)
        val controller = Robolectric.buildActivity(PlayerActivity::class.java, intent).setup()
        val web = controller.get().window.decorView.all<WebView>().first()
        shadowOf(web).webChromeClient!!.onShowCustomView(View(context), WebChromeClient.CustomViewCallback {})
        controller.pause().stop().destroy()
    }

    @Test
    fun nothingToResumeOnAFirstStart() {
        val rows = home().window.decorView.all<ChannelRow>()
        assertEquals("tf1", rows.first().channel.id)
        assertEquals(25, rows.size)
    }

    @Test
    fun aWatchedChannelIsOfferedFirstAndOpens() {
        watch(PlayerActivity.EXTRA_CHANNEL_ID, "arte")
        val activity = home()
        val row = activity.window.decorView.all<ChannelRow>().first()
        assertEquals("arte", row.channel.id)
        assertTrue(row.labels().contains("Reprendre Arte"))
        assertTrue(row.contentDescription.startsWith("Reprendre Arte"))
        assertNull("nothing starts by itself", shadowOf(activity).nextStartedActivity)

        row.performClick()
        assertEquals("arte", shadowOf(activity).nextStartedActivity.getStringExtra(PlayerActivity.EXTRA_CHANNEL_ID))
    }

    @Test
    fun comingBackFromAnotherChannelChangesTheShortcut() {
        watch(PlayerActivity.EXTRA_CHANNEL_ID, "arte")
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        controller.pause()
        watch(PlayerActivity.EXTRA_CHANNEL_ID, "m6")
        controller.resume()
        val rows = controller.get().window.decorView.all<ChannelRow>()
        assertEquals("m6", rows.first().channel.id)
        assertEquals(26, rows.size)
    }

    @Test
    fun aChannelOpenedWithoutEverPlayingIsNotOffered() {
        val intent = Intent().putExtra(PlayerActivity.EXTRA_CHANNEL_ID, "arte")
        Robolectric.buildActivity(PlayerActivity::class.java, intent).setup().pause().stop().destroy()
        assertEquals("tf1", home().window.decorView.all<ChannelRow>().first().channel.id)
    }

    @Test
    fun aVideoOnASignInPageIsNotAWatchedChannel() {
        watch(PlayerActivity.EXTRA_ACCOUNT, "m6.fr")
        assertEquals("tf1", home().window.decorView.all<ChannelRow>().first().channel.id)
    }

    @Test
    fun aChannelThatLeftTheListIsNotOffered() {
        LastChannel.set(context, "disparue")
        assertEquals("tf1", home().window.decorView.all<ChannelRow>().first().channel.id)
    }

    @Test
    fun theShortcutShowsWhatIsOnNow() {
        LastChannel.set(context, "arte")
        val activity = home()
        activity.showProgrammes(1_000L, GuideData.deserialize("Arte.fr\t0\t100000\tUn concert\t"))
        assertTrue(activity.window.decorView.all<ChannelRow>().first().labels().contains("Un concert"))
    }
}
