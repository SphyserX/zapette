package io.github.sphyserx.zapette

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.TextClock
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.TimeZone

/**
 * Renders the app's own screens at phone and tablet sizes into app/build/screenshots/.
 * The channel pages themselves cannot render here: they need a real device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenshotTest {

    private val zone = TimeZone.getDefault()

    /** The same captures whatever the machine's time zone, and no server answers. */
    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"))
        FakeNetwork.unreachable(AppConfig.GUIDE_URL, AppConfig.LATEST_RELEASE_API, AppConfig.CHANNELS_URL)
    }

    @After
    fun tearDown() = TimeZone.setDefault(zone)

    /** Stops the header clock at the time of the made-up programmes, and lays the screen out again. */
    private fun still(root: View) {
        for (clock in root.all<TextClock>()) {
            clock.format12Hour = "'21:10'"
            clock.format24Hour = "'21:10'"
        }
        root.all<View>().forEach { it.forceLayout() }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.height, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, root.width, root.height)
    }

    private fun save(view: View, name: String) {
        still(view)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun home(name: String) {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        save(activity.window.decorView, name)
    }

    private fun player(name: String) {
        val intent = Intent().putExtra(PlayerActivity.EXTRA_CHANNEL_ID, "france2")
        val activity = Robolectric.buildActivity(PlayerActivity::class.java, intent).setup().get()
        save(activity.window.decorView, name)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun homePhonePortrait() = home("home-phone-portrait")

    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun homePhoneLandscape() = home("home-phone-landscape")

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun homeTabletLandscape() = home("home-tablet-landscape")

    @Test @Config(qualifiers = "w800dp-h1280dp-port-mdpi")
    fun homeTabletPortrait() = home("home-tablet-portrait")

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun homePhoneWithUpdate() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.showUpdate(Release(Version(0, 2, 0), "https://github.com/x/y/releases/download/v0.2.0/a.apk", 1, "https://github.com/x/y"))
        save(activity.window.decorView, "home-phone-update")
    }

    /** Home with made-up programmes and no pictures: also used for the README. */
    private fun guide(name: String) {
        val cm = org.robolectric.RuntimeEnvironment.getApplication().getSystemService(android.net.ConnectivityManager::class.java)!!
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        org.robolectric.Shadows.shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        org.robolectric.Shadows.shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        val now = 1_797_970_200_000L
        val titles = listOf("Journal", "Grand film", "Magazine", "Jeux", "Documentaire", "Cuisine", "Concert", "Débat", "Série", "Divertissement")
        val lines = ChannelStore.embedded(org.robolectric.RuntimeEnvironment.getApplication()).visible.mapIndexed { i, c ->
            val start = now - (10 + 13 * (i % 6)) * 60_000L
            "${c.guide}\t$start\t${start + 100 * 60_000L}\t${titles[i % titles.size]}\t"
        }
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        activity.showProgrammes(now, GuideData.deserialize(lines.joinToString("\n")))
        save(activity.window.decorView, name)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun guidePhone() = guide("guide-phone")

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun guideTablet() = guide("guide-tablet")

    /** The same home once a channel was watched. */
    private fun resume(name: String, channel: String = "arte") {
        LastChannel.set(org.robolectric.RuntimeEnvironment.getApplication(), channel)
        guide(name)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun resumePhone() = resume("resume-phone")

    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi", fontScale = 1.5f)
    fun resumeLargeText() = resume("resume-large-text", "rmcdecouverte")

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun resumeTablet() = resume("resume-tablet")

    private fun accounts(name: String) {
        val activity = Robolectric.buildActivity(AccountsActivity::class.java).setup().get()
        save(activity.window.decorView, name)
    }

    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi")
    fun accountsSmallPhone() = accounts("accounts-small-phone")

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun accountsTablet() = accounts("accounts-tablet")

    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi", fontScale = 1.5f)
    fun accountsLargeText() = accounts("accounts-large-text")

    @Test @Config(qualifiers = "w360dp-h740dp-port-xxhdpi", fontScale = 1.5f)
    fun homeLargeText() = home("home-large-text")

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun playerPhone() = player("player-phone")

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun playerTablet() = player("player-tablet")
}
