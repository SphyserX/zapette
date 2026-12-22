package fr.tele.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File

/** The screens follow a list downloaded while they are shown. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
class HomeListTest {
    private val context: Application get() = RuntimeEnvironment.getApplication()
    private val apkText = File("src/main/assets/channels.json").readText()
    private val renamed = apkText.replace("\"name\": \"TF1\"", "\"name\": \"TF1 bis\"")

    @Before
    fun setUp() {
        resetStatics(ChannelStore::class.java, "apk", "list")
        val cm = context.getSystemService(ConnectivityManager::class.java)!!
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    private fun serve(list: String) = FakeNetwork.answer {
        if (it.toString() == AppConfig.CHANNELS_URL) Reply(list) else Reply(404)
    }

    private fun arrive() {
        drain(ChannelStore::class.java)
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun layout(root: View) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 1233, 2673)
    }

    private fun home() = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()

    private fun View.names() = all<ChannelRow>().map { it.channel.name }

    @Test
    fun theNewListTakesItsPlaceUnderTheBannerWithoutMovingThePage() {
        serve(renamed)
        val activity = home()
        val root = activity.window.decorView
        assertEquals("TF1", root.names().first())
        activity.showUpdate(Release(Version(9, 0, 0), "https://github.com/x/y/a.apk", 1, "https://github.com/x/y"))
        layout(root)
        val scroll = root.all<ScrollView>().single()
        scroll.scrollTo(0, 700)
        assertEquals(700, scroll.scrollY)

        arrive()
        layout(root)

        assertEquals("TF1 bis", root.names().first())
        assertEquals(23, root.names().size)
        assertEquals(700, scroll.scrollY)
        val banner = root.all<UpdateBanner>().single()
        assertEquals(View.VISIBLE, banner.visibility)
        assertTrue(banner.all<TextView>().first().text.contains("9.0.0"))
    }

    @Test
    fun theSameListLeavesTheRowsAsTheyAre() {
        serve(apkText)
        val root = home().window.decorView
        val row = root.all<ChannelRow>().first()
        arrive()
        assertSame(row, root.all<ChannelRow>().first())
    }

    @Test
    fun theAccountsScreenShowsTheCurrentList() {
        serve(renamed)
        ChannelStore.update(context)
        val root = Robolectric.buildActivity(AccountsActivity::class.java).setup().get().window.decorView
        assertTrue(root.all<TextView>().any { it.text.startsWith("TF1 bis, ") })
    }
}
