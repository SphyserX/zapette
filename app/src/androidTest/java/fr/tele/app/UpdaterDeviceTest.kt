package fr.tele.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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

    @Test
    fun refusesADownloadThatDoesNotMatchItsChecksum() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // The published 0.1.4 APK and the SHA-256 that GitHub lists for it.
        val good = Release(
            Version(0, 1, 4), "https://github.com/${AppConfig.GITHUB_REPO}/releases/download/v0.1.4/zapette-0.1.4.apk",
            686031, AppConfig.RELEASES_PAGE, "646f690e064f83151ce7bc4d76b418d4e8ec9ea8ddb7b068888c846e2172987d",
        )
        assertEquals(686031, Updater.download(context, good) {}.length())
        val failure = runCatching { Updater.download(context, good.copy(sha256 = "0".repeat(64))) {} }.exceptionOrNull()
        assertEquals("checksum mismatch", failure?.message)
    }
}
