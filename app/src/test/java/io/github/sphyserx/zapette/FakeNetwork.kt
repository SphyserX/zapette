package io.github.sphyserx.zapette

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

class Reply(val code: Int = 200, val body: ByteArray = ByteArray(0), val location: String? = null) {
    constructor(text: String) : this(body = text.toByteArray())
}

/** Stands in for the network behind [Network.connect]: the test says what each address answers. */
object FakeNetwork {
    val requests = CopyOnWriteArrayList<FakeConnection>()

    fun addresses(): List<String> = requests.map { it.url.toString() }

    /** [handler] may throw an IOException, as an unreachable server would. */
    fun answer(handler: (URL) -> Reply) {
        Network.connect = { url -> FakeConnection(url, handler).also { requests.add(it) } }
    }

    /** Only [expected] may be asked for, and nobody answers there. */
    fun unreachable(vararg expected: String) {
        Network.connect = { url ->
            if (url.toString() !in expected) NetworkGuard.stray(url.toString())
            FakeConnection(url) { throw IOException("unreachable") }.also { requests.add(it) }
        }
    }
}

class FakeConnection(url: URL, private val handler: (URL) -> Reply) : HttpURLConnection(url) {
    private val reply by lazy { handler(url) }

    override fun getResponseCode(): Int = reply.code
    override fun getInputStream(): InputStream = ByteArrayInputStream(reply.body)
    override fun getHeaderField(name: String): String? = when {
        name.equals("Location", ignoreCase = true) -> reply.location
        name.equals("Content-Length", ignoreCase = true) -> reply.body.size.toString()
        else -> null
    }
    override fun connect() {}
    override fun disconnect() {}
    override fun usingProxy() = false
}
