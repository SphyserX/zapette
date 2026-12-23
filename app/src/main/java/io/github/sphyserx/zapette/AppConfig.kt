package io.github.sphyserx.zapette

import java.net.HttpURLConnection
import java.net.URL

/** Public GitHub repository that holds channels.json and the signed APKs in its Releases. */
object AppConfig {
    const val GITHUB_REPO = "SphyserX/zapette"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$GITHUB_REPO/releases/latest"

    /** The channel list of the main branch: installed versions follow it between two releases. */
    const val CHANNELS_URL = "https://raw.githubusercontent.com/$GITHUB_REPO/main/app/src/main/assets/channels.json"
    const val CHANNELS_REFRESH_MS = 6L * 60 * 60 * 1000
    const val CHANNELS_RETRY_MS = 15L * 60 * 1000
    const val CHANNELS_MAX_BYTES = 256 * 1024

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

/** Where every request of the app's own code starts. The channel pages load in the WebView, not here. */
object Network {
    @Volatile var connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
}
