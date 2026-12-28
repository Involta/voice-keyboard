package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitDragTest {
    private fun drag() = DigitDrag(threshold = 14f, step = 11f).apply { down(100f) }

    @Test
    fun smallMoveIsStillADigit() {
        val d = drag()
        assertEquals(0, d.move(110f))
        assertEquals(0, d.move(95f))
        assertFalse(d.up())
    }

    @Test
    fun thresholdTurnsCursorModeOnAndCancelsDigit() {
        val d = drag()
        assertEquals(0, d.move(114f))
        assertTrue(d.active)
        assertTrue(d.up())
    }

    @Test
    fun downwardMoveIsNotCursor() {
        val d = drag()
        assertEquals(0, d.move(120f, dy = 40f))
        assertFalse(d.active)
        // Режим уже включён — вертикаль не мешает.
        d.move(130f, dy = 5f)
        assertEquals(1, d.move(141f, dy = 90f))
    }

    @Test
    fun onlyDigitsMoveCursor() {
        for (c in "1234567890") assertTrue(Tap.Type(c.toString()).digit)
        for (s in listOf("з", "o", "%", "")) assertFalse(Tap.Type(s).digit)
    }

    @Test
    fun stepsRightAndLeft() {
        val d = drag()
        d.move(114f)                 // порог
        assertEquals(1, d.move(125f))
        assertEquals(0, d.move(130f))
        assertEquals(2, d.move(147f))
        assertEquals(-1, d.move(136f))
        assertEquals(-3, d.move(103f))
    }

    @Test
    fun leftThresholdAndFastMove() {
        val d = drag()
        d.move(86f)                  // порог влево
        assertTrue(d.active)
        assertEquals(-4, d.move(42f))
    }

    @Test
    fun goingBackDoesNotTurnCursorModeOff() {
        val d = drag()
        d.move(120f)
        d.move(100f)
        assertTrue(d.up())
    }
}
