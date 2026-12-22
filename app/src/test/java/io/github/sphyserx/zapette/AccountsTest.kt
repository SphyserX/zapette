package io.github.sphyserx.zapette

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AccountsTest {
    private val list = ChannelParser.parse(File("src/main/assets/channels.json").readText())

    @Test
    fun everyAccountCoversItsChannels() {
        val groups = Accounts.all.associate { a -> a.name to Accounts.channels(list, a).map { it.id } }
        assertEquals(listOf("tf1", "tmc", "tfx", "lci", "tf1seriesfilms"), groups["TF1+"])
        assertEquals(listOf("m6", "w9", "gulli", "6ter"), groups["M6+"])
        assertEquals(listOf("rmcstory", "rmcdecouverte", "rmclife"), groups["RMC+"])
        assertTrue(groups.getValue("france.tv").containsAll(listOf("france2", "france3", "france5", "lcp", "franceinfo")))
    }

    @Test
    fun signInPagesStayOnTheAccountsOwnSite() {
        for (a in Accounts.all) {
            val url = a.loginUrl ?: continue
            assertTrue(url, ChannelParser.isHttpsUrl(url) && hostMatches(java.net.URI(url).host, a.domain))
        }
    }
}
