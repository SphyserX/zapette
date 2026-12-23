package io.github.sphyserx.zapette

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
    /** Channels that sometimes play signed out: a video there does not prove a sign-in. */
    val openChannels: Set<String> = emptySet(),
    /** Part of the name of the cookie the site sets on sign-in, when known. Only its presence is looked at. */
    val sessionCookie: String? = null,
)

object Accounts {
    val all = listOf(
        Account("tf1.fr", "TF1+", "https://www.tf1.fr/compte/connexion", R.string.account_hint_direct),
        Account("france.tv", "france.tv", "https://www.france.tv/connexion/", R.string.account_hint_stay, setOf("france4"), "better-auth.session_token"),
        Account("m6.fr", "M6+", null, R.string.account_hint_from_channel, sessionCookie = "glt_"),
        Account("rmcplus.fr", "RMC+", null, R.string.account_hint_from_channel),
    )

    /** The channels of [list] that open with [account]. */
    fun channels(list: ChannelList, account: Account): List<Channel> =
        list.visible.filter { it.mode == ChannelMode.WEBVIEW && it.drmDomain == account.domain }
}

/**
 * Whether each account is signed in. When the site's sign-in cookie is known, its presence answers.
 * Otherwise it is what the pages last showed: a playing channel means signed in, a sign-in button that
 * stays or a first cookie notice means signed out. No cookie value is ever used.
 */
object AccountStatus {
    private const val PREFS = "accounts"
    private const val EXPIRED = ".expired"

    /** True signed in, false signed out, null when no page has told yet. */
    fun get(context: Context, account: Account): Boolean? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (account.sessionCookie != null) {
            return hasSessionCookie(account) && !prefs.getBoolean(account.domain + EXPIRED, false)
        }
        if (prefs.contains(account.domain)) return prefs.getBoolean(account.domain, false)
        // A site that never left a cookie was never opened, let alone signed in to.
        return if (cookies(account) == null) false else null
    }

    /** Records what a page showed. A sign-in button beside a sign-in cookie means the session has expired. */
    fun set(context: Context, account: Account, signedIn: Boolean) {
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (account.sessionCookie == null) {
            edit.putBoolean(account.domain, signedIn)
        } else {
            edit.putBoolean(account.domain + EXPIRED, !signedIn && hasSessionCookie(account))
        }
        edit.apply()
    }

    fun hasSessionCookie(account: Account): Boolean {
        val name = account.sessionCookie ?: return false
        return cookies(account).orEmpty().split(';').any { it.substringBefore('=').contains(name) }
    }

    private fun cookies(account: Account): String? =
        CookieManager.getInstance().getCookie("https://www.${account.domain}/")
}
