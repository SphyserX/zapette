package io.github.sphyserx.zapette

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Programme pictures: downloaded once, kept small on the device, removed after a few days. */
object Previews {
    private const val WIDTH = 480
    private const val MAX_BYTES = 6 * 1024 * 1024
    private const val KEEP_MS = 3L * 24 * 60 * 60 * 1000
    private val io = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private val memory = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** Shows [url] in [view], or clears it when [url] is null or cannot be loaded. */
    fun into(view: ImageView, url: String?) {
        if (view.tag == url) return // shown, or on its way
        view.tag = url
        val ready = url?.let { memory.get(it) }
        view.setImageBitmap(ready)
        if (url == null || ready != null) return
        val dir = File(view.context.cacheDir, "previews")
        io.execute {
            val bitmap = runCatching { load(dir, url) }
                .onFailure { Log.i("Zapette", "preview not loaded: $it") }
                .getOrNull()
            if (bitmap != null) memory.put(url, bitmap)
            main.post {
                if (view.tag != url) return@post
                // Without its picture the view forgets the address, so the next call asks for it again.
                if (bitmap != null) view.setImageBitmap(bitmap) else view.tag = null
            }
        }
    }

    private fun load(dir: File, url: String): Bitmap? {
        val file = File(dir, name(url))
        if (file.exists()) BitmapFactory.decodeFile(file.path)?.let { return it }
        val bytes = download(url)
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var sample = 1
        while (size.outWidth / (sample * 2) >= WIDTH) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        dir.mkdirs()
        val old = System.currentTimeMillis() - KEEP_MS
        dir.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
        val part = File.createTempFile("part", null, dir)
        part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        part.renameTo(file)
        return bitmap
    }

    private fun download(url: String): ByteArray {
        val c = Network.connect(URL(url))
        c.connectTimeout = 8000
        c.readTimeout = 12000
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            c.inputStream.use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_BYTES) throw IOException("picture too large")
                }
            }
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    private fun name(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
}
