package fr.tele.app

/**
 * One sign-in shared by every channel hosted on [domain]: the WebView keeps a single cookie store,
 * so signing in once covers the whole group. The app never sees the password.
 */
data class Account(
    val domain: String,
    val name: String,
    /** Official sign-in page, or null when the site only opens it from a channel page. */
    val loginUrl: String?,
    val hint: Int,
)

object Accounts {
    val all = listOf(
        Account("tf1.fr", "TF1+", "https://www.tf1.fr/compte/connexion", R.string.account_hint_direct),
        Account("france.tv", "france.tv", "https://www.france.tv/connexion/", R.string.account_hint_stay),
        Account("m6.fr", "M6+", null, R.string.account_hint_from_channel),
        Account("rmcplus.fr", "RMC+", null, R.string.account_hint_from_channel),
    )

    /** The channels of [list] that open with [account]. */
    fun channels(list: ChannelList, account: Account): List<Channel> =
        list.visible.filter { it.mode == ChannelMode.WEBVIEW && it.drmDomain == account.domain }
}
