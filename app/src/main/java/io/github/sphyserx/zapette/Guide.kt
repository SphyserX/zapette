package io.github.sphyserx.zapette

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/** One broadcast. Times are epoch milliseconds. */
data class Programme(val start: Long, val end: Long, val title: String, val image: String?) {
    fun progress(now: Long): Float = ((now - start).toFloat() / (end - start)).coerceIn(0f, 1f)
}

/** Programmes by XMLTV channel id, in time order. */
class GuideData(private val byChannel: Map<String, List<Programme>>) {
    val isEmpty: Boolean get() = byChannel.isEmpty()

    fun at(guideId: String?, time: Long): Programme? =
        byChannel[guideId]?.firstOrNull { time >= it.start && time < it.end }

    fun lastEnd(): Long = byChannel.values.maxOfOrNull { list -> list.last().end } ?: 0

    /** One programme per line; titles never hold a tab or a line break. */
    fun serialize(): String = buildString {
        for ((id, list) in byChannel) for (p in list) {
            append(id).append('\t').append(p.start).append('\t').append(p.end).append('\t')
                .append(p.title).append('\t').append(p.image.orEmpty()).append('\n')
        }
    }

    companion object {
        val EMPTY = GuideData(emptyMap())

        fun deserialize(text: String): GuideData = GuideData(
            text.lineSequence().mapNotNull { line ->
                val f = line.split('\t')
                val start = f.getOrNull(1)?.toLongOrNull()
                val end = f.getOrNull(2)?.toLongOrNull()
                if (f.size != 5 || start == null || end == null || end <= start) null
                else f[0] to Programme(start, end, f[3], f[4].ifEmpty { null })
            }.groupBy({ it.first }, { it.second }).mapValues { (_, list) -> list.sortedBy { it.start } }
        )
    }
}

object GuideParser {
    private val SPACES = Regex("\\s+")

    /** Reads an XMLTV document, keeping only [ids] and broadcasts between [from] and [to]. */
    fun parse(input: InputStream, ids: Set<String>, from: Long, to: Long): GuideData {
        val out = HashMap<String, MutableList<Programme>>()
        val xml = Xml.newPullParser()
        xml.setInput(input, null)
        var id: String? = null
        var start = 0L
        var end = 0L
        var title: String? = null
        var image: String? = null
        while (true) {
            when (xml.next()) {
                XmlPullParser.START_TAG -> when (xml.name) {
                    "programme" -> {
                        start = time(xml.getAttributeValue(null, "start"))
                        end = time(xml.getAttributeValue(null, "stop"))
                        id = xml.getAttributeValue(null, "channel")?.takeIf { it in ids && start < to && end > from && end > start }
                        title = null
                        image = null
                    }
                    "title" -> if (id != null && title == null) title = xml.nextText().replace(SPACES, " ").trim()
                    "icon" -> if (id != null && image == null) image = secure(xml.getAttributeValue(null, "src"))
                }
                XmlPullParser.END_TAG -> if (xml.name == "programme") {
                    val channel = id
                    val name = title
                    if (channel != null && !name.isNullOrEmpty()) {
                        out.getOrPut(channel) { ArrayList() }.add(Programme(start, end, name, image))
                    }
                    id = null
                }
                XmlPullParser.END_DOCUMENT -> return GuideData(out.mapValues { (_, list) -> list.sortedBy { it.start } })
            }
        }
    }

    /** "20261222211000 +0100" as epoch milliseconds, or 0 when malformed. */
    fun time(text: String?): Long = try {
        val t = text!!.trim()
        val at = LocalDateTime.of(
            t.substring(0, 4).toInt(), t.substring(4, 6).toInt(), t.substring(6, 8).toInt(),
            t.substring(8, 10).toInt(), t.substring(10, 12).toInt(), t.substring(12, 14).toInt(),
        )
        at.toInstant(ZoneOffset.of(t.substring(14).trim().ifEmpty { "+0000" })).toEpochMilli()
    } catch (e: Exception) {
        0
    }

    /** The app loads nothing over plain HTTP; the image servers answer the same path over HTTPS. */
    private fun secure(url: String?): String? =
        url?.replaceFirst("http://", "https://")?.takeIf { ChannelParser.isHttpsUrl(it) && !it.contains('\t') }
}

/** The programme guide: read from the device first, refreshed from the network when it gets old. */
object Guide {
    private const val TAG = "Zapette"
    private const val PREFS = "guide"
    private const val KEY_IDS = "ids"
    private const val MAX_BYTES = 40L * 1024 * 1024
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var data = GuideData.EMPTY
    private var lastTry = 0L
    private var lastIds: Set<String>? = null

    val current: GuideData get() = data

    /** Calls [onReady] on the main thread each time newer data is available. Never blocks the screen. */
    fun load(context: Context, onReady: () -> Unit) {
        val app = context.applicationContext
        io.execute {
            val file = File(app.filesDir, "guide.tsv")
            if (data.isEmpty && file.exists()) {
                data = runCatching { GuideData.deserialize(file.readText()) }.getOrDefault(GuideData.EMPTY)
                if (!data.isEmpty) main.post(onReady)
            }
            val now = System.currentTimeMillis()
            val ids = runCatching { ChannelStore.current(app).visible.mapNotNull { it.guide }.toSet() }.getOrNull()
                ?: return@execute
            // A new channel list may ask for guide ids that the saved guide was not read for.
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val covered = prefs.getStringSet(KEY_IDS, null)?.containsAll(ids) == true
            val fresh = covered && !data.isEmpty && now - file.lastModified() < AppConfig.GUIDE_REFRESH_MS && data.lastEnd() > now
            if (fresh || (ids == lastIds && now - lastTry < AppConfig.GUIDE_RETRY_MS)) return@execute
            if (!app.isOnline()) return@execute // not an attempt: the next one need not wait
            lastTry = now
            lastIds = ids
            try {
                val newer = download(ids, now)
                if (newer.isEmpty) throw IOException("empty guide")
                val part = File(app.filesDir, "guide.part")
                part.writeText(newer.serialize())
                if (!part.renameTo(file)) throw IOException("cannot save")
                prefs.edit().putStringSet(KEY_IDS, ids).apply()
                data = newer
                main.post(onReady)
            } catch (e: Exception) {
                Log.i(TAG, "guide not refreshed: ${e.message}")
            }
        }
    }

    private fun download(ids: Set<String>, now: Long): GuideData {
        val c = Network.connect(URL(AppConfig.GUIDE_URL))
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "Zapette-Android")
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val limited = LimitedStream(GZIPInputStream(c.inputStream), MAX_BYTES)
            return limited.use { GuideParser.parse(it, ids, now - 3_600_000L, now + AppConfig.GUIDE_KEEP_MS) }
        } finally {
            c.disconnect()
        }
    }

    /** Stops a damaged or hostile file from filling the memory. */
    private class LimitedStream(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int = input.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = input.read(b, off, len).also { if (it > 0) count(it) }
        override fun close() = input.close()
        private fun count(n: Int) {
            left -= n
            if (left < 0) throw IOException("guide too large")
        }
    }
}
