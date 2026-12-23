package io.github.sphyserx.zapette

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseParserTest {

    private fun release(
        tag: String = "v0.2.0",
        assetName: String = "tele-0.2.0.apk",
        url: String = "https://github.com/SphyserX/zapette/releases/download/v0.2.0/tele-0.2.0.apk",
        extra: String = "",
    ) = """{"tag_name":"$tag","html_url":"https://github.com/SphyserX/zapette/releases/tag/$tag",
        "draft":false,"prerelease":false$extra,
        "assets":[{"name":"notes.txt","browser_download_url":"https://github.com/n.txt","size":3},
                  {"name":"$assetName","browser_download_url":"$url","size":654321}]}"""

    @Test
    fun versionsCompareNumerically() {
        assertTrue(Version.parse("0.10.0")!! > Version.parse("0.9.9")!!)
        assertTrue(Version.parse("v1.0")!! > Version.parse("0.99.99")!!)
        assertEquals(Version(1, 2, 0), Version.parse("1.2"))
        assertEquals(Version(1, 2, 3), Version.parse("v1.2.3-beta"))
        assertNull(Version.parse("latest"))
        assertNull(Version.parse(""))
    }

    @Test
    fun readsApkAsset() {
        val r = ReleaseParser.parse(release())!!
        assertEquals(Version(0, 2, 0), r.version)
        assertTrue(r.apkUrl.endsWith(".apk"))
        assertEquals(654321L, r.apkSize)
    }

    @Test
    fun readsTheChecksumOnlyWhenWellFormed() {
        val hex = "ab".repeat(32)
        fun with(digest: String) = ReleaseParser.parse(release().replace("\"size\":654321", "\"size\":654321,\"digest\":\"$digest\""))!!.sha256
        assertEquals(hex, with("sha256:$hex"))
        assertEquals(hex, with("sha256:${hex.uppercase()}"))
        assertNull(with("sha256:abc"))
        assertNull(with("md5:$hex"))
        assertNull(ReleaseParser.parse(release())!!.sha256)
    }

    @Test
    fun ignoresDraftsPrereleasesAndBadTags() {
        assertNull(ReleaseParser.parse(release(extra = ""","draft":true""")))
        assertNull(ReleaseParser.parse(release().replace("\"prerelease\":false", "\"prerelease\":true")))
        assertNull(ReleaseParser.parse(release(tag = "nightly")))
        assertNull(ReleaseParser.parse("not json"))
    }

    @Test
    fun refusesApkOutsideGithubOrHttps() {
        assertNull(ReleaseParser.parse(release(url = "https://evil.example/tele.apk")))
        assertNull(ReleaseParser.parse(release(url = "http://github.com/x/tele.apk")))
        assertNull(ReleaseParser.parse(release(assetName = "tele.zip")))
    }

    @Test
    fun githubHostsAccepted() {
        assertTrue(ReleaseParser.isGithubDownload("https://objects.githubusercontent.com/abc"))
        assertTrue(ReleaseParser.isGithubDownload("https://api.github.com/repos/a/b/releases/latest"))
        assertFalse(ReleaseParser.isGithubDownload("https://github.com.evil.io/a.apk"))
    }

    @Test
    fun offersOnlyNewerVersions() {
        val r = ReleaseParser.parse(release())
        assertEquals(r, ReleaseParser.newer(r, "0.1.0"))
        assertNull(ReleaseParser.newer(r, "0.2.0"))
        assertNull(ReleaseParser.newer(r, "0.3.1"))
        assertNull(ReleaseParser.newer(null, "0.1.0"))
    }
}
