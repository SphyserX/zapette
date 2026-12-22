package io.github.sphyserx.zapette

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Downloads the channel list of the main branch with Android's own HTTP stack. Needs a network. */
@RunWith(AndroidJUnit4::class)
class ChannelStoreDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.getSharedPreferences("channels", Context.MODE_PRIVATE)

    @Before
    @After
    fun forget() {
        prefs.edit().clear().commit()
        context.filesDir.listFiles()?.filter { it.name.startsWith("channels") }?.forEach(File::delete)
    }

    @Test
    fun downloadsTheListAndShowsWhicheverIsNewer() {
        ChannelStore.update(context)
        assertFalse("download refused, see logcat tag Zapette", prefs.getBoolean("failed", true))
        val remote = ChannelParser.parse(Updater.httpGet(AppConfig.CHANNELS_URL, accept = null))
        val apk = ChannelStore.embedded(context)
        assertEquals(if (remote.version < apk.version) apk else remote, ChannelStore.current(context))
    }
}
