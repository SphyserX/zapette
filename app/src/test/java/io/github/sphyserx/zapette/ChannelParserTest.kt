package io.github.sphyserx.zapette

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ChannelParserTest {

    private fun channel(
        id: String = "tf1",
        number: Any = 1,
        name: String = "TF1",
        url: String = "https://www.tf1.fr/tf1/direct",
        mode: String = "webview",
        extra: String = "",
    ) = """{"id":"$id","number":$number,"name":"$name","url":"$url","mode":"$mode"$extra}"""

    private fun doc(vararg channels: String, version: Int = 1) =
        """{"version":$version,"channels":[${channels.joinToString(",")}]}"""

    private fun assertInvalid(text: String) {
        try {
            ChannelParser.parse(text)
            fail("expected InvalidChannelsException for: $text")
        } catch (e: InvalidChannelsException) {
            // expected
        }
    }

    @Test
    fun embeddedFileIsValid() {
        val list = ChannelParser.parse(File("src/main/assets/channels.json").readText())
        assertEquals(25, list.channels.size)
        assertEquals((1..25).toList().filter { it != 17 && it != 21 }, list.visible.map { it.number })
        assertTrue(list.channels.all { it.url.startsWith("https://") })
    }

    @Test
    fun parsesAllFields() {
        val list = ChannelParser.parse(doc(channel(extra = ""","package":"fr.tf1.mytf1","color":"#0B4EA2","enabled":true""")))
        val c = list.channels.single()
        assertEquals("tf1", c.id)
        assertEquals(1, c.number)
        assertEquals(ChannelMode.WEBVIEW, c.mode)
        assertEquals("fr.tf1.mytf1", c.packageName)
        assertEquals(0xFF0B4EA2.toInt(), c.color)
        assertTrue(c.enabled)
    }

    @Test
    fun optionalFieldsHaveDefaults() {
        val c = ChannelParser.parse(doc(channel())).channels.single()
        assertNull(c.packageName)
        assertTrue(c.enabled)
    }

    @Test
    fun visibleIsSortedAndSkipsDisabled() {
        val list = ChannelParser.parse(doc(
            channel(id = "m6", number = 6, name = "M6", url = "https://www.m6.fr/M6/direct"),
            channel(id = "tf1", number = 1),
            channel(id = "off", number = 3, name = "Off", url = "https://example.org/", extra = ""","enabled":false"""),
        ))
        assertEquals(listOf("tf1", "m6"), list.visible.map { it.id })
    }

    @Test
    fun rejectsBrokenJson() = assertInvalid("{\"version\":1,\"channels\":[")

    @Test
    fun rejectsMissingVersion() = assertInvalid("""{"channels":[${channel()}]}""")

    @Test
    fun rejectsEmptyList() = assertInvalid(doc())

    @Test
    fun rejectsHttp() = assertInvalid(doc(channel(url = "http://www.tf1.fr/tf1/direct")))

    @Test
    fun rejectsOtherSchemes() {
        assertInvalid(doc(channel(url = "javascript:alert(1)")))
        assertInvalid(doc(channel(url = "file:///sdcard/x.html")))
        assertInvalid(doc(channel(url = "https://user:pass@www.tf1.fr/")))
    }

    @Test
    fun rejectsUnknownMode() = assertInvalid(doc(channel(mode = "stream")))

    @Test
    fun rejectsNumberAsString() = assertInvalid(doc(channel(number = "\"1\"")))

    @Test
    fun rejectsDuplicateIds() = assertInvalid(doc(channel(), channel(number = 2)))

    @Test
    fun rejectsDuplicateNumbersAmongEnabled() =
        assertInvalid(doc(channel(), channel(id = "other", name = "Other")))

    @Test
    fun allowsDuplicateNumberWhenOneIsDisabled() {
        ChannelParser.parse(doc(channel(), channel(id = "old", extra = ""","enabled":false""")))
    }

    @Test
    fun rejectsAllDisabled() = assertInvalid(doc(channel(extra = ""","enabled":false""")))

    @Test
    fun rejectsBadPackageAndColor() {
        assertInvalid(doc(channel(extra = ""","package":"not a package"""")))
        assertInvalid(doc(channel(extra = ""","color":"blue"""")))
    }

    /** What a later file format may add without being refused by the versions already installed. */
    @Test
    fun unknownFieldsAreIgnoredButNotUnknownModes() {
        val later = """{"version":9,"region":"fr","channels":[${channel(extra = ""","logo":{"dp":48},"tags":["a"]""")}]}"""
        assertEquals("tf1", ChannelParser.parse(later).channels.single().id)
        assertInvalid("""{"version":9,"channels":[${channel()},${channel(id = "new", number = 2, mode = "cast", extra = ""","enabled":false""")}]}""")
    }

    @Test
    fun drmDomainIsTheSiteDomain() {
        assertEquals("tf1.fr", registrableDomain("www.tf1.fr"))
        assertEquals("france.tv", registrableDomain("www.france.tv"))
        assertEquals("m6.fr", registrableDomain("m6.fr"))
    }

    @Test
    fun hostMatchingIsSuffixSafe() {
        assertTrue(hostMatches("www.tf1.fr", "tf1.fr"))
        assertTrue(hostMatches("tf1.fr", "tf1.fr"))
        assertTrue(hostMatches("player.france.tv", "france.tv"))
        assertFalse(hostMatches("eviltf1.fr", "tf1.fr"))
        assertFalse(hostMatches("tf1.fr.evil.com", "tf1.fr"))
    }
}
