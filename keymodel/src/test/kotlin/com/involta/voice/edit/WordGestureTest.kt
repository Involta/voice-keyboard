package com.involta.voice.edit

import com.involta.voice.edit.WordGesture.Kind
import com.involta.voice.edit.WordGesture.Target
import org.junit.Assert.assertEquals
import org.junit.Test

class WordGestureTest {
    private val n = 30f

    private fun g() = WordGesture(n).also { it.down(100f, 500f, Target.WORD) }

    @Test
    fun shortTapIsTap() {
        val g = g()
        assertEquals(Kind.NONE, g.move(110f, 515f))
        assertEquals(Kind.TAP, g.up(110f, 515f))
    }

    @Test
    fun neutralZoneBoundary() {
        // Ровно на границе — ещё тап; дальше — жест.
        assertEquals(Kind.TAP, g().up(100f, 500f + n))
        assertEquals(Kind.DRUM, g().up(100f, 500f + n + 1f))
    }

    @Test
    fun verticalIsDrumAndStays() {
        val g = g()
        assertEquals(Kind.DRUM, g.move(105f, 440f))
        assertEquals(440f, g.anchorY, 0f)
        // Дальше уходит вбок — всё равно барабан.
        assertEquals(Kind.DRUM, g.move(400f, 430f))
        assertEquals(Kind.DRUM, g.up(400f, 430f))
    }

    @Test
    fun horizontalAndDiagonalAreRange() {
        assertEquals(Kind.RANGE, g().move(160f, 500f))
        assertEquals(Kind.RANGE, g().move(130f, 530f))
        val back = g()
        assertEquals(Kind.RANGE, back.move(40f, 480f))
        assertEquals(Kind.RANGE, back.up(300f, 200f))
    }

    @Test
    fun steepBoundary() {
        // |dy| = 1,5·|dx| — вертикаль; чуть положе — диапазон.
        assertEquals(Kind.DRUM, g().move(120f, 530f))
        assertEquals(Kind.RANGE, g().move(121f, 530f))
    }

    @Test
    fun scrollbarScrollsAtOnce() {
        val g = WordGesture(n)
        g.down(1000f, 500f, Target.SCROLLBAR)
        assertEquals(Kind.SCROLL, g.move(1000f, 505f))
        assertEquals(Kind.SCROLL, g.up(1000f, 505f))
    }

    @Test
    fun nextTouchStartsFresh() {
        val g = g()
        g.move(100f, 300f)
        g.up(100f, 300f)
        g.down(100f, 500f, Target.WORD)
        assertEquals(Kind.TAP, g.up(101f, 501f))
    }

    private fun text() = WordGesture(n).also { it.down(100f, 500f, Target.TEXT) }

    @Test
    fun textTouchTapCursorOrField() {
        // Мимо слов: тап — тап; вбок и по диагонали — курсор за пальцем; вертикаль — прокрутка поля.
        assertEquals(Kind.TAP, text().up(110f, 510f))
        assertEquals(Kind.CURSOR, text().up(40f, 500f))
        assertEquals(Kind.CURSOR, text().up(50f, 540f))
        assertEquals(Kind.FIELD, text().up(105f, 440f))
        // Вид решается один раз: курсор так и едет, даже если потом палец ушёл вниз.
        val g = text()
        assertEquals(Kind.CURSOR, g.move(60f, 505f))
        assertEquals(Kind.CURSOR, g.move(60f, 700f))
        // Касание слова после касания текста — снова барабан, не курсор.
        assertEquals(Kind.DRUM, g().up(100f, 600f))
    }

    @Test fun holdShowsChoicesBeforeReleaseAndAcceptsSmallDrift() {
        val g = g()
        assertEquals(true, g.hold())
        assertEquals(Kind.DRUM, g.kind)
        assertEquals(false, g.hold())
        assertEquals(Kind.DRUM, g.move(104f, 526f))
        assertEquals(0f, g.drumDelta(526f), 0f)
        assertEquals(Kind.DRUM, g.up(103f, 490f))
        assertEquals(false, g.hold())
    }

    @Test fun releasingOnTheInitialWordFinishesTheDrum() {
        for (dy in listOf(0f, -n, n)) {
            val g = g()
            assertEquals(true, g.hold())
            val y = 500f + dy
            assertEquals(Kind.DRUM, g.up(100f, y))
            assertEquals(0f, g.drumDelta(y), 0f)
            assertEquals(Kind.NONE, g.kind)
            assertEquals(false, g.hold())
        }
    }

    @Test fun heldDrumCanReturnToOriginalFromEitherDirection() {
        val g = g()
        g.hold()
        assertEquals(Kind.DRUM, g.move(100f, 420f))
        assertEquals(-50f, g.drumDelta(420f), 0f)
        assertEquals(50f, g.drumDelta(580f), 0f)
        assertEquals(Kind.DRUM, g.up(110f, 498f))
        assertEquals(0f, g.drumDelta(498f), 0f)
        g.down(100f, 500f, Target.WORD)
        assertEquals(Kind.TAP, g.up(100f, 500f))
    }

    @Test fun timerCannotStealOtherGesturesOrSurviveCancel() {
        assertEquals(false, text().hold())
        assertEquals(false, g().apply { down(100f, 500f, Target.SCROLLBAR) }.hold())
        assertEquals(false, g().apply { move(200f, 500f) }.hold())
        assertEquals(false, g().apply { move(100f, 420f) }.hold())
        assertEquals(false, g().apply { up(100f, 500f) }.hold())
        val cancelled = g().apply { hold(); cancel() }
        assertEquals(false, cancelled.hold())
        assertEquals(Kind.NONE, cancelled.move(100f, 200f))
        assertEquals(Kind.NONE, cancelled.up(100f, 200f))
    }

    @Test fun ordinarySwipeKeepsItsAnchor() {
        val g = g()
        g.move(99f, 460f)
        assertEquals(-40f, g.drumDelta(420f), 0f)
    }
}
