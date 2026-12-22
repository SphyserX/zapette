package fr.tele.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GuideTest {
    private val xml = """<?xml version="1.0" encoding="UTF-8"?><tv>
        <programme start="20261222211000 +0100" stop="20261222232000 +0100" channel="France2.fr">
          <title lang="fr">Les  chevaliers &amp; Cie</title><icon src="http://img.example/a.jpg"/></programme>
        <programme start="20261222232000 +0100" stop="20261223000000 +0100" channel="France2.fr"><title>Suite</title></programme>
        <programme start="20261222211000 +0100" stop="20261222232000 +0100" channel="Autre.fr"><title>Non</title></programme>
        <programme start="n'importe quoi" stop="" channel="France2.fr"><title>Abîmé</title></programme>
        </tv>"""
    private val at2110 = 1797970200000L // 2026-12-22 20:10 UTC

    private fun parse() = GuideParser.parse(xml.byteInputStream(), setOf("France2.fr"), 0, Long.MAX_VALUE)

    @Test
    fun readsTimesWithTheirOffset() = assertEquals(at2110, GuideParser.time("20261222211000 +0100"))

    @Test
    fun findsWhatIsOnAndSwitchesAtTheMinute() {
        val guide = parse()
        assertNull(guide.at("France2.fr", at2110 - 1))
        val now = guide.at("France2.fr", at2110)!!
        assertEquals("Les chevaliers & Cie", now.title)
        assertEquals("https://img.example/a.jpg", now.image)
        assertEquals("Suite", guide.at("France2.fr", now.end)!!.title)
        assertEquals(0.5f, now.progress((now.start + now.end) / 2), 0.001f)
        assertNull(guide.at("Autre.fr", at2110))
        assertNull(guide.at(null, at2110))
    }

    @Test
    fun survivesSaving() {
        val again = GuideData.deserialize(parse().serialize())
        assertEquals(parse().at("France2.fr", at2110), again.at("France2.fr", at2110))
        assertTrue(GuideData.deserialize("abîmé\n\t\t\t\t\n").isEmpty)
    }

    @Test
    fun everyVisibleChannelHasAGuideId() {
        val list = ChannelParser.parse(File("src/main/assets/channels.json").readText())
        assertTrue(list.visible.all { it.guide != null })
        assertEquals(list.channels.size, list.channels.map { it.guide }.toSet().size)
    }
}
