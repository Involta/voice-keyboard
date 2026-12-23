package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Test

/** Сборка 270: языков в настройках нет — всегда русский и английский. */
class LangAlwaysTest {
    @Test
    fun bothLanguagesAlways() {
        val both = listOf(Lang.RU, Lang.EN).sortedBy { it.ordinal }
        assertEquals(both, LangCycle.always(null))
        assertEquals(both, LangCycle.always(listOf(Lang.RU)))
        assertEquals(both, LangCycle.always(listOf(Lang.EN)))
        assertEquals(both, LangCycle.always(emptyList()))
        assertEquals(both, LangCycle.always(listOf(Lang.EN, Lang.RU)))
        assertEquals(2, Lang.entries.size)
    }
}
