package io.github.sphyserx.zapette

import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Uses a made-up site, so the device's real sign-ins stay untouched. */
@RunWith(AndroidJUnit4::class)
class AccountStatusDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun followsTheCookieThenWhatThePagesShow() = instrumentation.runOnMainSync {
        val site = Account("essai-${System.nanoTime()}.example", "Essai", null, 0, sessionCookie = "s.token")
        val url = "https://www.${site.domain}/"
        assertEquals(false, AccountStatus.get(context, site))
        AccountStatus.set(context, site, false) // a sign-in button seen before signing in is not an expired session
        CookieManager.getInstance().setCookie(url, "autre=s.token; path=/")
        assertEquals("a value is not a name", false, AccountStatus.get(context, site))
        CookieManager.getInstance().setCookie(url, "__Secure-s.token_1=x; path=/; secure")
        assertEquals(true, AccountStatus.get(context, site))
        AccountStatus.set(context, site, false) // the site asked to sign in again
        assertEquals(false, AccountStatus.get(context, site))
        AccountStatus.set(context, site, true)
        assertEquals(true, AccountStatus.get(context, site))
        CookieManager.getInstance().setCookie(url, "__Secure-s.token_1=; path=/; secure; max-age=0")
        assertEquals(false, AccountStatus.get(context, site))

        val plain = Account("autre-${System.nanoTime()}.example", "Autre", null, 0)
        assertEquals(false, AccountStatus.get(context, plain))
        CookieManager.getInstance().setCookie("https://www.${plain.domain}/", "visite=1; path=/")
        assertEquals(null, AccountStatus.get(context, plain))
        context.getSharedPreferences("accounts", 0).edit().remove(site.domain + ".expired").apply()
    }
}
