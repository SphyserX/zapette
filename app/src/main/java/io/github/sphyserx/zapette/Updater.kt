package io.github.sphyserx.zapette

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Checks GitHub Releases for a newer APK, downloads it and hands it to the system installer.
 * Android itself refuses an APK signed with another key, so only our own releases can install.
 */
object Updater {
    private const val TAG = "Zapette"
    private const val PREFS = "updater"
    private const val KEY_LAST_CHECK = "last_check"
    private const val KEY_CACHED = "cached_release"
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    sealed class State {
        data class Downloading(val percent: Int) : State()
        object Installing : State()
        data class Failed(val release: Release) : State()
    }

    fun installedVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"

    /**
     * Calls [onNewer] on the main thread when a newer release exists. Never blocks start-up;
     * between checks the last answer is reused so the banner does not flicker.
     */
    fun check(context: Context, force: Boolean = false, onNewer: (Release) -> Unit) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val installed = installedVersion(app)
        val now = System.currentTimeMillis()
        val cachedJson = prefs.getString(KEY_CACHED, null)
        if (!force && now - prefs.getLong(KEY_LAST_CHECK, 0) < AppConfig.UPDATE_CHECK_INTERVAL_MS) {
            ReleaseParser.newer(cachedJson?.let { ReleaseParser.parse(it) }, installed)?.let(onNewer)
            return
        }
        io.execute {
            val body = runCatching { httpGet(AppConfig.LATEST_RELEASE_API) }
                .onFailure { Log.i(TAG, "release check failed: ${it.message}") }
                .getOrNull() ?: return@execute
            prefs.edit().putLong(KEY_LAST_CHECK, now).putString(KEY_CACHED, body).apply()
            val newer = ReleaseParser.newer(ReleaseParser.parse(body), installed) ?: return@execute
            main.post { onNewer(newer) }
        }
    }

    /** True when the user still has to allow this app to install updates (Android 8+ setting). */
    fun needsInstallPermission(context: Context): Boolean =
        !context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(context: Context): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            android.net.Uri.parse("package:${context.packageName}"))

    /** Downloads [release] and opens the system "update this app?" dialog. */
    fun downloadAndInstall(context: Context, release: Release, onState: (State) -> Unit) {
        val app = context.applicationContext
        io.execute {
            try {
                val apk = download(app, release) { p -> main.post { onState(State.Downloading(p)) } }
                checkArchive(app, apk)
                main.post { onState(State.Installing) }
                install(app, apk)
            } catch (e: Exception) {
                Log.w(TAG, "update failed: ${e.message}")
                main.post { onState(State.Failed(release)) }
            }
        }
    }

    /** A text file from GitHub, refused beyond [maxBytes]. */
    internal fun httpGet(url: String, accept: String? = "application/vnd.github+json", maxBytes: Int = 1024 * 1024): String {
        val c = open(url, accept)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            c.inputStream.use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > maxBytes) throw IOException("file too large")
                }
            }
            return out.toString("UTF-8")
        } finally {
            c.disconnect()
        }
    }

    /** Follows redirects by hand so every hop is checked to be HTTPS on GitHub. */
    private fun open(start: String, accept: String? = null): HttpURLConnection {
        var url = start
        repeat(5) {
            if (!ReleaseParser.isGithubDownload(url)) throw IOException("refused host")
            val c = Network.connect(URL(url))
            c.instanceFollowRedirects = false
            c.connectTimeout = 8000
            c.readTimeout = 15000
            // Headers go in before responseCode, which opens the connection.
            c.setRequestProperty("User-Agent", "Zapette-Android")
            if (accept != null) c.setRequestProperty("Accept", accept)
            val code = c.responseCode
            if (code in 300..399) {
                url = c.getHeaderField("Location") ?: throw IOException("redirect without location")
                c.disconnect()
            } else {
                return c
            }
        }
        throw IOException("too many redirects")
    }

    internal fun download(context: Context, release: Release, progress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "zapette-${release.version}.apk")
        val sha = MessageDigest.getInstance("SHA-256")
        val c = open(release.apkUrl)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            c.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        sha.update(buf, 0, n)
                        done += n
                        if (done > 200L * 1024 * 1024) throw IOException("file too large")
                        val p = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                        if (p != last) { last = p; progress(p) }
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val actual = sha.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256 != null && release.sha256 != actual) {
            file.delete()
            throw IOException("checksum mismatch")
        }
        return file
    }

    /** Refuses a file that is not a newer build of this very app. */
    private fun checkArchive(context: Context, apk: File) {
        val info = context.packageManager.getPackageArchiveInfo(apk.path, 0)
            ?: throw IOException("not an APK")
        if (info.packageName != context.packageName) throw IOException("other package")
        val current = context.packageManager.getPackageInfo(context.packageName, 0)
        if (info.code <= current.code) throw IOException("not newer")
    }

    private fun install(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val intent = Intent(context, InstallResultReceiver::class.java)
            val pending = PendingIntent.getBroadcast(context, id, intent, flags)
            session.commit(pending.intentSender)
        }
    }
}

/** The versionCode, on every supported version. */
internal val PackageInfo.code: Long
    @Suppress("DEPRECATION")
    get() = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()

/** Receives the installer's answer; shows the system confirmation when Android asks for it. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val _ = runCatching { context.startActivity(confirm) }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit // the new version restarts on next launch
            else -> {
                Log.w("Zapette", "install status $status: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                if (status != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    Toast.makeText(context, R.string.update_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
