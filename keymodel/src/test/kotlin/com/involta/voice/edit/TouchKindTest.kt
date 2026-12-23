package com.involta.voice.edit

import com.involta.voice.edit.TouchKind.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchKindTest {
    private val slop = 16f

    @Test
    fun shortStillTouchIsTap() {
        val t = TouchKind(slop)
        t.down(100f, 100f, 0, flinging = false)
        assertEquals(Kind.TAP, t.up(100f, 100f, 120))
    }

    @Test
    fun jitterWithinSlopIsStillTap() {
        val t = TouchKind(slop)
        t.down(100f, 100f, 0, false)
        assertFalse(t.move(110f, 108f))
        assertEquals(Kind.TAP, t.up(105f, 112f, 200))
    }

    @Test
    fun movePastSlopIsScroll() {
        val t = TouchKind(slop)
        t.down(100f, 100f, 0, false)
        assertTrue(t.move(100f, 140f))
        assertEquals(Kind.SCROLL, t.up(100f, 400f, 150))
    }

    @Test
    fun scrollStaysScrollEvenIfFingerComesBack() {
        val t = TouchKind(slop)
        t.down(100f, 100f, 0, false)
        t.move(100f, 200f)
        assertEquals(Kind.SCROLL, t.up(100f, 101f, 150))
    }

    @Test
    fun quickFlickReleasedPastSlopIsScroll() {
        // MOVE могло не прийти — смещение видно только в UP.
        val t = TouchKind(slop)
        t.down(100f, 100f, 0, false)
        assertEquals(Kind.SCROLL, t.up(100f, 60f, 80))
    }

    @Test
    fun longHoldIsNotTap() {
        val t = TouchKind(slop)
        t.down(100f, 100f, 0, false)
        assertEquals(Kind.HOLD, t.up(101f, 101f, TouchKind.HOLD_MS))
        t.down(100f, 100f, 1000, false)
        assertEquals(Kind.TAP, t.up(100f, 100f, 1000 + TouchKind.HOLD_MS - 1))
    }

    @Test
    fun touchDuringFlingOnlyStopsIt() {
        val t = TouchKind(slop)
        t.down(100f, 100f, 0, flinging = true)
        assertEquals(Kind.STOP_FLING, t.up(100f, 100f, 50))
        // Следующее касание — снова обычный тап.
        t.down(100f, 100f, 500, flinging = false)
        assertEquals(Kind.TAP, t.up(100f, 100f, 550))
    }
}
