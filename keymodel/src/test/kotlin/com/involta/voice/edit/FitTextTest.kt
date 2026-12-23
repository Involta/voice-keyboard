package com.involta.voice.edit

import org.junit.Assert.assertEquals
import org.junit.Test

class FitTextTest {
    /**
     * Модель текста: высота растёт как квадрат размера (строк больше и строки выше).
     * [fill] — во сколько раз текст при начальных 24 sp выше поля.
     */
    private fun fits(fill: Double) = { sp: Float -> fill * (sp / 24.0) * (sp / 24.0) <= 1.0 }

    private fun rec(current: Float, fill: Double) = FitText.size(current, recording = true, fits = fits(fill))

    @Test
    fun startsAt24() {
        assertEquals(24f, FitText.MAX_SP)
        assertEquals(18f, FitText.MIN_SP)
        // Не больше начального, даже если текущий почему-то крупнее.
        assertEquals(24f, rec(28f, 0.2))
    }

    @Test
    fun shortTextStaysLarge() {
        assertEquals(24f, rec(24f, 0.2))
        assertEquals(24f, rec(24f, 1.0))
    }

    @Test
    fun aboutHalfScreenAtSmallestGivesAbout21() {
        // При 18 sp такой текст занимает около 70 % поля.
        assertEquals(21f, rec(24f, 1.25))
    }

    @Test
    fun fullScreenAtSmallestGives18() {
        assertEquals(18f, rec(24f, 24.0 * 24 / (18 * 18)))
    }

    @Test
    fun overflowStaysAt18() {
        assertEquals(18f, rec(24f, 10.0))
        assertEquals(18f, rec(18f, 10.0))
    }

    @Test
    fun neverGrowsBack() {
        // Удалили текст: помещается и при 24, но размер остаётся текущим.
        assertEquals(21f, rec(21f, 0.1))
        // Добавили — уменьшается дальше по 1 sp.
        assertEquals(20f, rec(21f, 24.0 * 24 / (20 * 20)))
    }

    @Test
    fun frozenOnPause() {
        // Пауза: открылась клавиатура, поле стало вдвое ниже — текст «не влезает», размер тот же.
        var measured = false
        val paused = FitText.size(22f, recording = false) { measured = true; false }
        assertEquals(22f, paused)
        assertEquals(false, measured)
        // На паузе и стартовый размер не трогается.
        assertEquals(24f, FitText.size(24f, recording = false, fits = fits(10.0)))
    }

    @Test
    fun resumedRecordingContinuesFromCurrentSize() {
        // Пауза заморозила 22; запись продолжилась — подгонка от 22 вниз, не вверх.
        val paused = FitText.size(22f, recording = false, fits = fits(5.0))
        assertEquals(22f, paused)
        assertEquals(22f, rec(paused, 0.3))
        assertEquals(20f, rec(paused, 24.0 * 24 / (20 * 20)))
    }

    @Test
    fun measuresOnlyWhileNeeded() {
        var calls = 0
        FitText.size(24f, recording = true) { calls++; true }
        assertEquals(1, calls)
    }
}
