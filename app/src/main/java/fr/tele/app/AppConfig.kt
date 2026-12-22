package fr.tele.app

/** Public GitHub repository that holds channels.json and the signed APKs in its Releases. */
object AppConfig {
    const val GITHUB_REPO = "SphyserX/zapette"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$GITHUB_REPO/releases/latest"

    /** Hosts an update APK may be downloaded from (GitHub redirects assets to its CDN). */
    val DOWNLOAD_HOSTS = listOf("github.com", "githubusercontent.com")

    /** At most one release check per this interval, to stay far below GitHub's anonymous rate limit. */
    const val UPDATE_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000

    /** Programme guide in XMLTV format, published once a day by the volunteer project XML TV Fr. */
    const val GUIDE_URL = "https://xmltvfr.fr/xmltv/xmltv_tnt.xml.gz"
    const val GUIDE_REFRESH_MS = 12L * 60 * 60 * 1000
    const val GUIDE_RETRY_MS = 15L * 60 * 1000
    /** Days kept on the device, so the guide still works when a refresh fails. */
    const val GUIDE_KEEP_MS = 4L * 24 * 60 * 60 * 1000
}
