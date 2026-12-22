package io.github.sphyserx.zapette

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * The channel list: the latest valid copy downloaded from the repository, or else the one embedded in the APK
 * (assets/channels.json). A copy belongs to the app build that saved it, so an app update starts from its own list.
 */
object ChannelStore {
    private const val TAG = "Zapette"
    private const val PREFS = "channels"
    private const val KEY_TRIED = "tried"
    private const val KEY_FAILED = "failed"
    private const val KEY_BUILD = "build"
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var apk: ChannelList? = null
    private var list: ChannelList? = null

    /** The list shipped in the APK. */
    @Synchronized
    fun embedded(context: Context): ChannelList {
        apk?.let { return it }
        val text = context.assets.open("channels.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return ChannelParser.parse(text).also { apk = it }
    }

    /** The list to show. Reads the device only, so it answers at once. */
    @Synchronized
    fun current(context: Context): ChannelList = list ?: (saved(context) ?: embedded(context)).also { list = it }

    /** Looks for a newer list in the background, then calls [onDone] on the main thread. */
    fun refresh(context: Context, onDone: () -> Unit) {
        val app = context.applicationContext
        io.execute {
            runCatching { update(app) }.onFailure { Log.w(TAG, "channel list: $it") }
            main.post(onDone)
        }
    }

    /** One download when it is due. Blocks on the network: never on the main thread. */
    internal fun update(context: Context, now: Long = System.currentTimeMillis()) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val build = build(context)
        if (prefs.getLong(KEY_BUILD, -1) == build) {
            val wait = if (prefs.getBoolean(KEY_FAILED, false)) AppConfig.CHANNELS_RETRY_MS else AppConfig.CHANNELS_REFRESH_MS
            // A time of last try in the future means the clock was set back: ask again.
            if (now - prefs.getLong(KEY_TRIED, 0) in 0 until wait) return
        }
        if (!context.isOnline()) return
        // runCatching also holds back a StackOverflowError, which deeply nested JSON can raise.
        val result = runCatching {
            publish(context, Updater.httpGet(AppConfig.CHANNELS_URL, accept = null, maxBytes = AppConfig.CHANNELS_MAX_BYTES))
        }.onFailure { Log.i(TAG, "channel list not refreshed: $it") }
        prefs.edit().putLong(KEY_BUILD, build).putLong(KEY_TRIED, now).putBoolean(KEY_FAILED, result.isFailure).apply()
    }

    /** Makes [text] the current list, or throws and leaves everything as it was. */
    private fun publish(context: Context, text: String) {
        val downloaded = ChannelParser.parse(text)
        val shipped = embedded(context)
        // A list older than the APK's own, as before a release reaches the main branch, gives way to it.
        val next = if (downloaded.version < shipped.version) shipped else downloaded
        if (next == current(context)) return
        val file = file(context)
        if (next === shipped) {
            file.delete()
            synchronized(this) { list = next }
            return
        }
        val part = File(context.filesDir, "channels.part")
        part.writeText(text)
        synchronized(this) {
            if (!part.renameTo(file)) throw IOException("cannot save")
            list = next
        }
        context.filesDir.listFiles()?.forEach { if (it.name.startsWith("channels-") && it.name != file.name) it.delete() }
    }

    private fun saved(context: Context): ChannelList? = runCatching {
        val file = file(context)
        if (!file.exists() || file.length() > AppConfig.CHANNELS_MAX_BYTES) return null
        ChannelParser.parse(file.readText()).takeIf { it.version >= embedded(context).version }
    }.getOrNull()

    private fun file(context: Context) = File(context.filesDir, "channels-${build(context)}.json")

    private fun build(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).code
}
