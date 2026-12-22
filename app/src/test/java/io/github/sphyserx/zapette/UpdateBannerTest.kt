package io.github.sphyserx.zapette

import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateBannerTest {

    /** Android's own window covers the home screen; coming back to it means the update was not installed. */
    @Test
    fun theButtonComesBackWhenTheInstallationIsCancelled() {
        FakeNetwork.answer { Reply(404) }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val release = Release(Version(9, 0, 0), "https://github.com/x/y/a.apk", 1, "https://github.com/x/y")
        val banner = activity.window.decorView.all<UpdateBanner>().single()
        val texts = { banner.all<TextView>().map { it.text.toString() } }
        activity.showUpdate(release)
        activity.showUpdateState(release, Updater.State.Installing)
        assertEquals(listOf("Installation…"), texts())
        controller.pause()
        controller.resume()
        assertEquals(listOf("Nouvelle version 9.0.0 disponible", "Mettre à jour"), texts())
    }
}
