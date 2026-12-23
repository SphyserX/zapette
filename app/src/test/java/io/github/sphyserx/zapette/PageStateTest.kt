package io.github.sphyserx.zapette

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class PageStateTest {

    @Test
    fun readsTheScriptsAnswer() {
        assertEquals(PageState.PLAYER, PageState.from("\"PLAYER\""))
        assertEquals(PageState.WAITING, PageState.from("null"))
        assertEquals(PageState.WAITING, PageState.from(null))
    }

    /** The script and the app must know the same states. */
    @Test
    fun scriptAndAppShareTheSameStates() {
        val script = File("src/main/assets/player.js").readText()
        val listed = Regex("(?m)^ \\* {3}([A-Z_]+) {2,}").findAll(script).map { it.groupValues[1] }.toSet()
        assertEquals(PageState.entries.map { it.name }.toSet(), listed)
        for (state in listed) assertEquals("'$state' is never returned", true, script.contains("'$state'"))
    }
}
