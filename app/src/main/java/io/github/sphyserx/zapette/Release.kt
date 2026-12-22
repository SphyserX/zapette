package io.github.sphyserx.zapette

import org.json.JSONObject

/** A version like "1.2.3" or "v1.2.3"; extra labels ("-beta") are ignored. */
data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int =
        compareValuesBy(this, other, Version::major, Version::minor, Version::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val PATTERN = Regex("^v?(\\d{1,4})\\.(\\d{1,4})(?:\\.(\\d{1,4}))?(?:[-+].*)?$")

        fun parse(text: String): Version? {
            val m = PATTERN.matchEntire(text.trim()) ?: return null
            return Version(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].ifEmpty { "0" }.toInt())
        }
    }
}

/** The newest published release, as read from the GitHub API. */
data class Release(
    val version: Version,
    val apkUrl: String,
    val apkSize: Long,
    val pageUrl: String,
    /** SHA-256 that GitHub computed for the APK, in lower-case hex. */
    val sha256: String? = null,
)

object ReleaseParser {
    private val SHA256 = Regex("^sha256:([0-9a-f]{64})$")

    /**
     * Reads GitHub's "latest release" JSON. Returns null when the release is a draft or
     * prerelease, has no valid version tag, or carries no APK served over HTTPS from GitHub.
     */
    fun parse(text: String): Release? {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val version = Version.parse(o.optString("tag_name", "")) ?: return null
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val url = a.optString("browser_download_url", "")
            if (!a.optString("name", "").endsWith(".apk") || !isGithubDownload(url)) continue
            val page = o.optString("html_url", "").takeIf { ChannelParser.isHttpsUrl(it) } ?: AppConfig.RELEASES_PAGE
            val sha256 = SHA256.matchEntire(a.optString("digest", "").lowercase())?.groupValues?.get(1)
            return Release(version, url, a.optLong("size", -1), page, sha256)
        }
        return null
    }

    fun isGithubDownload(url: String): Boolean {
        if (!ChannelParser.isHttpsUrl(url)) return false
        val host = java.net.URI(url).host ?: return false
        return AppConfig.DOWNLOAD_HOSTS.any { hostMatches(host, it) }
    }

    /** The release to offer, or null when [installed] is already as new. */
    fun newer(release: Release?, installed: String): Release? {
        val current = Version.parse(installed) ?: return null
        return release?.takeIf { it.version > current }
    }
}
