package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceDragTest {
    private fun drag() = SpaceDrag(threshold = 14f, step = 11f).apply { down(100f) }

    @Test
    fun smallMoveIsStillASpace() {
        val d = drag()
        assertEquals(0, d.move(110f))
        assertEquals(0, d.move(95f))
        assertFalse(d.up())
    }

    @Test
    fun thresholdTurnsCursorModeOnAndCancelsSpace() {
        val d = drag()
        assertEquals(0, d.move(114f))
        assertTrue(d.active)
        assertTrue(d.up())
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
