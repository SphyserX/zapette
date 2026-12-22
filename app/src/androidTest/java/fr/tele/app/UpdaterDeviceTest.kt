package fr.tele.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Reads a real release from GitHub with Android's own HTTP stack. Needs a network. */
@RunWith(AndroidJUnit4::class)
class UpdaterDeviceTest {

    @Test
    fun readsAReleaseFromGithub() {
        val body = Updater.httpGet("https://api.github.com/repos/${AppConfig.GITHUB_REPO}/releases/tags/v0.1.0")
        assertEquals("v0.1.0", org.json.JSONObject(body).getString("tag_name"))
    }
}
