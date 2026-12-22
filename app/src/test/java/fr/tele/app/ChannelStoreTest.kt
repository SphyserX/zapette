package fr.tele.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChannelStoreTest {
    private val context: Application get() = RuntimeEnvironment.getApplication()
    private val apkText = File("src/main/assets/channels.json").readText()
    private val apk = ChannelParser.parse(apkText)
    private val start = 1_800_000_000_000L
    private val hour = 3_600_000L
    private val minute = 60_000L

    /** The APK's list with its first channel renamed. */
    private fun renamed(name: String = "TF1 bis", version: Int = apk.version + 1) = apkText
        .replace("\"version\": ${apk.version}", "\"version\": $version")
        .replace("\"name\": \"TF1\"", "\"name\": \"$name\"")

    private fun saved() = context.filesDir.listFiles().orEmpty().filter { it.name.startsWith("channels") }

    private fun first() = ChannelStore.current(context).visible.first().name

    private fun serve(text: String) = FakeNetwork.answer { Reply(text) }

    /** A new process: nothing left in memory, only what is on the device. */
    private fun restart() = resetStatics(ChannelStore::class.java, "apk", "list")

    private fun versionCode(code: Int) {
        @Suppress("DEPRECATION")
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).versionCode = code
    }

    @Before
    fun setUp() {
        restart()
        FakeNetwork.requests.clear()
        versionCode(7)
        online(true)
    }

    private fun online(online: Boolean) {
        val cm = context.getSystemService(ConnectivityManager::class.java)!!
        val caps = ShadowNetworkCapabilities.newInstance()
        if (online) shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
    }

    @Test
    fun startsFromTheApkListWithoutAsking() {
        serve(renamed())
        assertEquals(apk, ChannelStore.current(context))
        assertEquals(emptyList<String>(), FakeNetwork.addresses())
    }

    @Test
    fun keepsAValidNewListAcrossRestarts() {
        serve(renamed())
        ChannelStore.update(context, start)
        assertEquals(listOf(AppConfig.CHANNELS_URL), FakeNetwork.addresses())
        assertEquals("TF1 bis", first())
        assertEquals(listOf("channels-7.json"), saved().map { it.name })
        restart()
        assertEquals("TF1 bis", first())
        assertEquals("TF1", ChannelStore.embedded(context).visible.first().name)
    }

    @Test
    fun sendsNothingPersonal() {
        serve(renamed())
        ChannelStore.update(context, start)
        val headers = FakeNetwork.requests.single().requestProperties
        assertEquals(mapOf("User-Agent" to listOf("Tele-Android")), headers)
    }

    @Test
    fun followsRedirectsOnGithubOnly() {
        FakeNetwork.answer { url ->
            if (url.host == "raw.githubusercontent.com") Reply(302, location = "https://example.org/channels.json")
            else Reply(renamed())
        }
        ChannelStore.update(context, start)
        assertEquals(listOf(AppConfig.CHANNELS_URL), FakeNetwork.addresses())
        assertEquals("TF1", first())
    }

    @Test
    fun anAttemptWithoutConnectionDoesNotCount() {
        serve(renamed())
        online(false)
        ChannelStore.update(context, start)
        assertEquals(emptyList<String>(), FakeNetwork.addresses())
        online(true)
        ChannelStore.update(context, start + minute)
        assertEquals("TF1 bis", first())
    }

    private fun refusedThenRetried(reply: () -> Reply) {
        FakeNetwork.answer { reply() }
        ChannelStore.update(context, start)
        assertEquals("TF1", first())
        assertTrue(saved().isEmpty())
        serve(renamed())
        ChannelStore.update(context, start + 14 * minute)
        assertEquals(1, FakeNetwork.requests.size)
        ChannelStore.update(context, start + 16 * minute)
        assertEquals("TF1 bis", first())
    }

    @Test
    fun retriesSoonAfterAnUnreachableServer() = refusedThenRetried { throw IOException("unreachable") }

    @Test
    fun refusesHttp404() = refusedThenRetried { Reply(404, "404: Not Found".toByteArray()) }

    @Test
    fun refusesHttp500() = refusedThenRetried { Reply(500, renamed().toByteArray()) }

    @Test
    fun refusesTruncatedJson() = refusedThenRetried { Reply(renamed().dropLast(400)) }

    @Test
    fun refusesTheWholeFileForOneBadChannel() =
        refusedThenRetried { Reply(renamed().replaceFirst("\"https://www.france.tv", "\"http://www.france.tv")) }

    @Test
    fun refusesAFileTooLarge() =
        refusedThenRetried { Reply(renamed() + " ".repeat(AppConfig.CHANNELS_MAX_BYTES)) }

    @Test
    fun refusesDeeplyNestedJson() = refusedThenRetried { Reply("[".repeat(100_000)) }

    @Test
    fun aRefusedFileReplacesNothing() {
        serve(renamed())
        ChannelStore.update(context, start)
        serve("{")
        ChannelStore.update(context, start + 7 * hour)
        assertEquals("TF1 bis", first())
        restart()
        assertEquals("TF1 bis", first())
    }

    @Test
    fun asksAgainOnlyAfterSomeHours() {
        serve(renamed())
        ChannelStore.update(context, start)
        ChannelStore.update(context, start + 5 * hour)
        assertEquals(1, FakeNetwork.requests.size)
        ChannelStore.update(context, start + 7 * hour)
        assertEquals(2, FakeNetwork.requests.size)
    }

    @Test
    fun aClockSetBackDoesNotStopTheChecks() {
        serve(renamed())
        ChannelStore.update(context, start)
        ChannelStore.update(context, start - 24 * hour)
        assertEquals(2, FakeNetwork.requests.size)
    }

    @Test
    fun anIdenticalListWritesNothing() {
        serve(apkText)
        ChannelStore.update(context, start)
        assertEquals(1, FakeNetwork.requests.size)
        assertTrue(saved().isEmpty())
    }

    @Test
    fun aDamagedSavedCopyIsIgnored() {
        for (text in listOf("", "{", renamed().dropLast(400), "[".repeat(100_000))) {
            File(context.filesDir, "channels-7.json").writeText(text)
            restart()
            assertEquals(apk, ChannelStore.current(context))
        }
    }

    @Test
    fun anAppUpdateDropsTheOldCopyAndAsksAtOnce() {
        serve(renamed())
        ChannelStore.update(context, start)
        versionCode(8)
        restart()
        assertEquals(apk, ChannelStore.current(context))
        serve(renamed("TF1 ter"))
        ChannelStore.update(context, start + minute)
        assertEquals("TF1 ter", first())
        assertEquals(listOf("channels-8.json"), saved().map { it.name })
    }

    @Test
    fun aListOlderThanTheApksIsNotUsed() {
        serve(renamed("TF1 vieux", apk.version - 1))
        ChannelStore.update(context, start)
        assertEquals(apk, ChannelStore.current(context))
        File(context.filesDir, "channels-7.json").writeText(renamed("TF1 vieux", apk.version - 1))
        restart()
        assertNull(ChannelStore.current(context).visible.firstOrNull { it.name == "TF1 vieux" })
        assertFalse(FakeNetwork.requests.isEmpty())
    }
}
