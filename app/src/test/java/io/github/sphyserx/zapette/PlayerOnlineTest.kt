package io.github.sphyserx.zapette

import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

/** Opens every enabled web channel with the network reported as available. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerOnlineTest {

    @Test
    fun everyChannelOpensWhenOnline() {
        val context = RuntimeEnvironment.getApplication()
        val cm = context.getSystemService(ConnectivityManager::class.java)!!
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)

        for (channel in ChannelStore.embedded(context).visible.filter { it.mode == ChannelMode.WEBVIEW }) {
            val intent = Intent().putExtra(PlayerActivity.EXTRA_CHANNEL_ID, channel.id)
            val controller = Robolectric.buildActivity(PlayerActivity::class.java, intent).setup()
            assertFalse("${channel.id} finished early", controller.get().isFinishing)
            controller.pause().stop().destroy()
        }
    }
}
