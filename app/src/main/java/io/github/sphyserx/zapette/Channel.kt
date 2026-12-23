package io.github.sphyserx.zapette

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URI

enum class ChannelMode { WEBVIEW, EXTERNAL }

data class Channel(
    val id: String,
    val number: Int,
    val name: String,
    val url: String,
    val mode: ChannelMode,
    val packageName: String?,
    val color: Int,
    val enabled: Boolean,
    /** Channel id in the XMLTV programme guide, or null when it has none. */
    val guide: String? = null,
) {
    /** Host of the live page, e.g. "www.tf1.fr". */
    val host: String get() = URI(url).host.lowercase()

    /** Domain allowed to play protected media (Widevine) for this channel, e.g. "tf1.fr". */
    val drmDomain: String get() = registrableDomain(host)
}

data class ChannelList(val version: Int, val channels: List<Channel>) {
    /** Enabled channels in TNT order. */
    val visible: List<Channel> get() = channels.filter { it.enabled }.sortedBy { it.number }
}

class InvalidChannelsException(message: String) : Exception(message)

/**
 * Last two labels of a host: "www.tf1.fr" gives "tf1.fr", "www.france.tv" gives "france.tv".
 * Enough for the channel sites used here; not a public-suffix implementation.
 */
fun registrableDomain(host: String): String {
    val labels = host.lowercase().trimEnd('.').split('.')
    return if (labels.size <= 2) labels.joinToString(".") else labels.takeLast(2).joinToString(".")
}

/** True when [host] is [domain] itself or one of its subdomains. */
fun hostMatches(host: String, domain: String): Boolean {
    val h = host.lowercase().trimEnd('.')
    val d = domain.lowercase().trimEnd('.')
    return h == d || h.endsWith(".$d")
}

object ChannelParser {
    private val ID = Regex("^[a-z0-9][a-z0-9_-]{0,31}$")
    private val PACKAGE = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
    private val COLOR = Regex("^#[0-9a-fA-F]{6}$")
    private val GUIDE = Regex("^[A-Za-z0-9.+-]{1,40}$")
    private const val DEFAULT_COLOR = 0xFF2A2D34.toInt()

    /**
     * Parses and validates a channels.json document.
     * Any invalid channel rejects the whole document, so the caller keeps its previous valid copy.
     *
     * Installed versions keep reading the file of the main branch, so a change of format must stay readable by them:
     * new fields are ignored, at the root and in a channel, but a new "mode" value or another type or range for a
     * known field rejects the whole file. "version" never goes down: a list older than the APK's is not used.
     * The file stays under [AppConfig.CHANNELS_MAX_BYTES].
     */
    fun parse(text: String): ChannelList {
        val root = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw InvalidChannelsException("JSON illisible : ${e.message}")
        }
        val version = root.optInt("version", -1)
        if (version < 1) throw InvalidChannelsException("\"version\" manquant ou invalide")
        val array: JSONArray = root.optJSONArray("channels")
            ?: throw InvalidChannelsException("\"channels\" manquant")
        if (array.length() == 0) throw InvalidChannelsException("aucune chaîne")

        val channels = (0 until array.length()).map { i ->
            val o = array.optJSONObject(i) ?: throw InvalidChannelsException("chaîne $i : pas un objet")
            parseChannel(o, i)
        }
        val ids = channels.map { it.id }
        if (ids.toSet().size != ids.size) throw InvalidChannelsException("id en double")
        val numbers = channels.filter { it.enabled }.map { it.number }
        if (numbers.toSet().size != numbers.size) throw InvalidChannelsException("numéro en double")
        if (channels.none { it.enabled }) throw InvalidChannelsException("aucune chaîne active")
        return ChannelList(version, channels)
    }

    private fun parseChannel(o: JSONObject, i: Int): Channel {
        fun fail(msg: String): Nothing = throw InvalidChannelsException("chaîne $i : $msg")

        val id = o.optString("id", "")
        if (!ID.matches(id)) fail("id invalide")
        if (!o.has("number") || o.opt("number") !is Int) fail("numéro invalide")
        val number = o.getInt("number")
        if (number !in 0..999) fail("numéro hors limites")
        val name = o.optString("name", "").trim()
        if (name.isEmpty() || name.length > 40) fail("nom invalide")
        val url = o.optString("url", "")
        if (!isHttpsUrl(url)) fail("url doit être en https")
        val mode = when (o.optString("mode", "")) {
            "webview" -> ChannelMode.WEBVIEW
            "external" -> ChannelMode.EXTERNAL
            else -> fail("mode doit être \"webview\" ou \"external\"")
        }
        val pkg = if (o.isNull("package")) null else o.optString("package", "").ifEmpty { null }
        if (pkg != null && !PACKAGE.matches(pkg)) fail("package invalide")
        val colorText = o.optString("color", "")
        val color = when {
            colorText.isEmpty() -> DEFAULT_COLOR
            COLOR.matches(colorText) -> (0xFF000000 or colorText.substring(1).toLong(16)).toInt()
            else -> fail("couleur invalide")
        }
        val enabled = if (o.has("enabled")) {
            o.opt("enabled") as? Boolean ?: fail("enabled doit être true ou false")
        } else {
            true
        }
        val guide = o.optString("guide", "").ifEmpty { null }
        if (guide != null && !GUIDE.matches(guide)) fail("guide invalide")
        return Channel(id, number, name, url, mode, pkg, color, enabled, guide)
    }

    fun isHttpsUrl(url: String): Boolean = try {
        val u = URI(url)
        u.scheme == "https" && !u.host.isNullOrEmpty() && u.userInfo == null
    } catch (e: Exception) {
        false
    }
}
