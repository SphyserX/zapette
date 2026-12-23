package io.github.sphyserx.zapette

import android.app.Application
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebView
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Back on an account's sign-in page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SignInBackTest {
    private val site = "https://www.france.tv/"

    @After
    fun forgetTheSession() = CookieManager.getInstance().removeAllCookies(null)

    private fun signInPage(): Pair<PlayerActivity, WebView> {
        setOnline(RuntimeEnvironment.getApplication() as Application, true)
        val intent = Intent().putExtra(PlayerActivity.EXTRA_ACCOUNT, "france.tv")
        val activity = Robolectric.buildActivity(PlayerActivity::class.java, intent).setup().get()
        val web = activity.window.decorView.all<WebView>().first()
        shadowOf(web).pushEntryToHistory(site + "connexion/")
        shadowOf(web).pushEntryToHistory(site + "suite/")
        return activity to web
    }

    private fun signIn(web: WebView) {
        CookieManager.getInstance().setCookie(site, "better-auth.session_token=x")
        web.webViewClient.doUpdateVisitedHistory(web, site, false)
    }

    @Suppress("DEPRECATION")
    private fun back(activity: PlayerActivity): Boolean {
        activity.onBackPressed()
        return activity.isFinishing
    }

    @Test
    fun beforeSigningInItGoesToThePreviousPage() {
        val (activity, _) = signInPage()
        assertFalse(back(activity))
    }

    /** The previous page is the empty form, which would look like a failed sign-in. */
    @Test
    fun onceSignedInItReturnsToTheAccounts() {
        val (activity, web) = signInPage()
        signIn(web)
        assertTrue(back(activity))
    }

    @Test
    fun whileManagingAnAccountItStillGoesToThePreviousPage() {
        CookieManager.getInstance().setCookie(site, "better-auth.session_token=x")
        val (activity, web) = signInPage()
        web.webViewClient.doUpdateVisitedHistory(web, site, false)
        assertFalse(back(activity))
    }
}
