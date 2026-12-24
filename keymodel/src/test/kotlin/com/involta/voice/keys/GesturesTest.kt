package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturesTest {
    @Test
    fun doubleSpaceAfterWordGivesPeriod() {
        assertTrue(DoubleSpace.period("привет "))
        assertTrue(DoubleSpace.period("в 2024 "))
    }

    @Test
    fun noPeriodAfterPunctuationSpacesOrStart() {
        assertFalse(DoubleSpace.period(" "))
        assertFalse(DoubleSpace.period(""))
        assertFalse(DoubleSpace.period("привет"))
        assertFalse(DoubleSpace.period("привет.  "))
        assertFalse(DoubleSpace.period("привет, "))
        assertFalse(DoubleSpace.period("привет  "))
        assertFalse(DoubleSpace.period("строка\n "))
    }

    @Test
    fun swipes() {
        assertEquals(Swipe.LEFT, Swipe.of(-120f, 10f, 80f))
        assertEquals(Swipe.DOWN, Swipe.of(5f, 100f, 80f))
        assertEquals(Swipe.NONE, Swipe.of(-60f, 0f, 80f))      // коротко
        assertEquals(Swipe.RIGHT, Swipe.of(120f, -10f, 80f))   // вправо (сборка 325)
        assertEquals(Swipe.NONE, Swipe.of(60f, 0f, 80f))       // вправо коротко
        assertEquals(Swipe.NONE, Swipe.of(100f, 90f, 80f))     // вправо по диагонали
        assertEquals(Swipe.NONE, Swipe.of(0f, -120f, 80f))     // вверх
        assertEquals(Swipe.NONE, Swipe.of(-100f, 90f, 80f))    // по диагонали
    }
}
