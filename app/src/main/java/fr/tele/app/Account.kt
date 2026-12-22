package fr.tele.app

import android.content.Context
import android.webkit.CookieManager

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
    /** Channels of the site that also play signed out: they say nothing about the account. */
    val openChannels: Set<String> = emptySet(),
    /** Name of the cookie the site sets on sign-in, when known. Only its presence is looked at. */
    val sessionCookie: String? = null,
)

object Accounts {
    val all = listOf(
        Account("tf1.fr", "TF1+", "https://www.tf1.fr/compte/connexion", R.string.account_hint_direct),
        Account("france.tv", "france.tv", "https://www.france.tv/connexion/", R.string.account_hint_stay, setOf("france4"), "better-auth.session_token"),
        Account("m6.fr", "M6+", null, R.string.account_hint_from_channel),
        Account("rmcplus.fr", "RMC+", null, R.string.account_hint_from_channel),
    )

    /** The channels of [list] that open with [account]. */
    fun channels(list: ChannelList, account: Account): List<Channel> =
        list.visible.filter { it.mode == ChannelMode.WEBVIEW && it.drmDomain == account.domain }
}

/**
 * What the pages last showed for each account: a playing channel means signed in, a sign-in button
 * or a cookie notice means signed out. Nothing is read from the account itself.
 */
object AccountStatus {
    private const val PREFS = "accounts"

    /** True signed in, false signed out, null when no page has told yet. */
    fun get(context: Context, account: Account): Boolean? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = if (prefs.contains(account.domain)) prefs.getBoolean(account.domain, false) else null
        if (account.sessionCookie != null) return hasSessionCookie(account) && seen != false
        if (seen != null) return seen
        // A site that never left a cookie was never opened, let alone signed in to.
        return if (cookies(account) == null) false else null
    }

    fun hasSessionCookie(account: Account): Boolean =
        account.sessionCookie != null && cookies(account)?.contains("${account.sessionCookie}=") == true

    private fun cookies(account: Account): String? =
        CookieManager.getInstance().getCookie("https://www.${account.domain}/")

    fun set(context: Context, account: Account, signedIn: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(account.domain, signedIn).apply()
}
