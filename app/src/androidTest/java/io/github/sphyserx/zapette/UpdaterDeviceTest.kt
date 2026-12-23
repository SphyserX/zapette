package io.github.sphyserx.zapette

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Reads and downloads real files from GitHub with Android's own HTTP stack. Needs a network. */
@RunWith(AndroidJUnit4::class)
class UpdaterDeviceTest {

    @Test
    fun readsAFileFromGithub() {
        // Not the releases API: it limits anonymous calls per address, and CI machines share theirs.
        val body = Updater.httpGet("https://raw.githubusercontent.com/${AppConfig.GITHUB_REPO}/main/app/src/main/assets/channels.json")
        assertEquals("tf1", ChannelParser.parse(body).visible.first().id)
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
