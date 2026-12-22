package io.github.sphyserx.zapette

import android.app.Application
import org.robolectric.TestLifecycleApplication
import java.io.IOException
import java.lang.reflect.Method
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Keeps track of the requests a test did not provide an answer for. The app's objects catch a failed
 * request and carry on, so the test is failed once it is over.
 */
object NetworkGuard {
    private val strays = CopyOnWriteArrayList<String>()

    fun stray(address: String) {
        strays.add(address)
    }

    fun take(): List<String> = strays.toList().also { strays.clear() }

    /** No request leaves through [Network.connect] until a test sets its own answers. */
    fun closeNetwork() {
        Network.connect = { url ->
            stray(url.toString())
            throw IOException("no network in tests")
        }
    }
}

/**
 * The application of every Robolectric test (see robolectric.properties): it starts each one like a new
 * process without a network, and fails the test that tried to reach it.
 */
class NoNetworkApp : Application(), TestLifecycleApplication {
    private var selector: ProxySelector? = null

    /** Catches a connection opened without [Network.connect], and sends it nowhere. */
    private val trap = object : ProxySelector() {
        override fun select(uri: URI): List<Proxy> {
            NetworkGuard.stray("direct: $uri")
            return listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 9)))
        }

        override fun connectFailed(uri: URI, address: SocketAddress, e: IOException) {}
    }

    override fun beforeTest(method: Method) {
        NetworkGuard.take()
        NetworkGuard.closeNetwork()
        FakeNetwork.requests.clear()
        selector = ProxySelector.getDefault()
        ProxySelector.setDefault(trap)
        resetStatics(ChannelStore::class.java, "apk", "list")
        resetStatics(Guide::class.java, "lastTry", "lastIds")
        Guide::class.java.getDeclaredField("data").apply { isAccessible = true }.set(null, GuideData.EMPTY)
    }

    override fun prepareTest(test: Any) {}

    override fun afterTest(method: Method) {
        try {
            // What the test started in the background runs to its end while the network is still watched.
            drain(ChannelStore::class.java)
            drain(Guide::class.java)
            drain(Updater::class.java)
            drain(Previews::class.java, threads = 3)
        } finally {
            ProxySelector.setDefault(selector)
        }
        val strays = NetworkGuard.take()
        if (strays.isNotEmpty()) throw AssertionError("${method.name} reached for the network: $strays")
    }
}
