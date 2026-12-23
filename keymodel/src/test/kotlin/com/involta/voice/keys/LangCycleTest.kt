package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LangCycleTest {
    private val both = setOf(Lang.RU, Lang.EN)

    @Test
    fun cyclesThroughEnabled() {
        assertEquals(Lang.EN, LangCycle.next(Lang.RU, both))
        assertEquals(Lang.RU, LangCycle.next(Lang.EN, both))
        assertEquals(Lang.RU, LangCycle.next(Lang.RU, setOf(Lang.RU)))
    }

    @Test
    fun atLeastOneLanguage() {
        assertEquals(Lang.entries.toList(), LangCycle.sanitize(emptySet()))
        assertFalse(LangCycle.canDisable(Lang.RU, setOf(Lang.RU)))
        assertTrue(LangCycle.canDisable(Lang.RU, both))
    }

    @Test
    fun disabledCurrentFallsBack() {
        assertEquals(Lang.EN, LangCycle.valid(Lang.RU, setOf(Lang.EN)))
        assertEquals(Lang.RU, LangCycle.valid(null, both))
    }

    @Test
    fun globeOnlyForSeveral() {
        assertTrue(LangCycle.showGlobe(both))
        assertFalse(LangCycle.showGlobe(setOf(Lang.EN)))
    }
}
