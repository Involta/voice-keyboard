package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftLatchTest {
    @Test
    fun singleTapUppercasesOneLetter() {
        val s = ShiftLatch()
        assertEquals(LetterCase.UPPER_ONCE, s.tap(0))
        assertEquals("Я", s.apply("я"))
        s.consumed()
        assertEquals(LetterCase.LOWER, s.case)
        assertEquals("я", s.apply("я"))
    }

    @Test
    fun doubleTapLocksCaps() {
        val s = ShiftLatch(350)
        s.tap(1000)
        assertEquals(LetterCase.UPPER_LOCKED, s.tap(1200))
        s.consumed()
        s.consumed()
        assertEquals(LetterCase.UPPER_LOCKED, s.case)
        assertEquals(LetterCase.LOWER, s.tap(5000))
    }

    @Test
    fun slowSecondTapTurnsShiftOff() {
        val s = ShiftLatch(350)
        s.tap(1000)
        assertEquals(LetterCase.LOWER, s.tap(2000))
    }

    @Test
    fun autoCapitalDoesNotBreakCapsLock() {
        val s = ShiftLatch()
        s.suggest(true)
        assertEquals(LetterCase.UPPER_ONCE, s.case)
        s.suggest(false)
        assertEquals(LetterCase.LOWER, s.case)
        s.tap(0); s.tap(100)
        s.suggest(false)
        assertEquals(LetterCase.UPPER_LOCKED, s.case)
    }

    @Test
    fun tapAfterAutoCapitalTurnsItOff() {
        val s = ShiftLatch()
        s.suggest(true)
        assertEquals(LetterCase.LOWER, s.tap(10))
    }

    @Test
    fun lowerPlusTwoQuickTapsLocksCaps() {
        val s = ShiftLatch(350)
        assertEquals(LetterCase.UPPER_ONCE, s.tap(1000))
        assertEquals(LetterCase.UPPER_LOCKED, s.tap(1200))
    }

    @Test
    fun autoCapitalPlusTwoQuickTapsLocksCaps() {
        val s = ShiftLatch(350)
        s.suggest(true)
        // Первый тап снимает автозаглавную, второй быстрый — Caps Lock.
        assertEquals(LetterCase.LOWER, s.tap(1000))
        assertEquals(LetterCase.UPPER_LOCKED, s.tap(1200))
        assertEquals("Я", s.apply("я"))
    }

    @Test
    fun twoSlowTapsAsBefore() {
        val s = ShiftLatch(350)
        assertEquals(LetterCase.UPPER_ONCE, s.tap(1000))
        assertEquals(LetterCase.LOWER, s.tap(1500))
        val a = ShiftLatch(350)
        a.suggest(true)
        assertEquals(LetterCase.LOWER, a.tap(1000))
        assertEquals(LetterCase.UPPER_ONCE, a.tap(1500))
    }

    @Test
    fun tapInCapsLockTurnsItOffWithoutRelock() {
        val s = ShiftLatch(350)
        s.tap(1000); s.tap(1100)
        assertEquals(LetterCase.UPPER_LOCKED, s.case)
        // Третий быстрый тап выключает Caps Lock, четвёртый быстрый — только заглавная на одну букву.
        assertEquals(LetterCase.LOWER, s.tap(1200))
        assertEquals(LetterCase.UPPER_ONCE, s.tap(1300))
        // Медленный тап при Caps Lock тоже выключает.
        val b = ShiftLatch(350)
        b.tap(0); b.tap(100)
        assertEquals(LetterCase.LOWER, b.tap(5000))
    }

    @Test
    fun letterBetweenQuickTapsIsNotDoubleTap() {
        // Shift, «Я», сразу Shift — снова заглавная на одну букву, не Caps Lock.
        val s = ShiftLatch(350)
        s.tap(1000)
        s.consumed()
        assertEquals(LetterCase.UPPER_ONCE, s.tap(1200))
    }
}
