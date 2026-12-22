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
}
