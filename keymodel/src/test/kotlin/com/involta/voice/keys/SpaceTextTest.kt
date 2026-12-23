package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Метка языка на пробеле при слове автозамены (сборка 260, вариант А). */
class SpaceTextTest {
    // Пробел портрета 1080 px: 459 px; «ру» — 36 px от правого края; буква слова — 26 px (кегль подсказки).
    private val left = 300f
    private val right = 759f
    private val labelLeft = right - 60f
    private val pad = 16f
    private val gap = 16f
    private val measure: (String) -> Float = { it.length * 26f }

    @Test
    fun shortWordStaysCentred() {
        val w = SpaceText.word("привет", left, right, labelLeft, pad, gap, measure)
        assertEquals("привет", w.text)
        assertFalse(w.cut)
        assertEquals((left + right) / 2f, w.centerX, 0.01f)
        assertTrue("не налезает на метку", w.right <= labelLeft - gap)
    }

    @Test
    fun longWordCutBeforeLabel() {
        val w = SpaceText.word("достопримечательность", left, right, labelLeft, pad, gap, measure)
        assertTrue(w.cut)
        assertTrue(w.text, w.text.startsWith("достоприме") && w.text.endsWith(SpaceText.ELLIPSIS))
        // Не пересекается с меткой языка и не выходит за левый край пробела.
        assertTrue("${w.right} < $labelLeft", w.right <= labelLeft - gap)
        assertTrue(w.left >= left + pad)
        // По центру места от левого края до метки.
        assertEquals((left + pad + labelLeft - gap) / 2f, w.centerX, 0.01f)
    }

    /** Слово по центру пробела налезло бы на метку, но в место до неё помещается — не режется, сдвигается. */
    @Test
    fun mediumWordShiftsLeftWithoutCut() {
        val word = "автомобилистка"   // 364 px: по центру — до 711,5 > 683; места до метки — 367
        val c = (left + right) / 2f
        assertTrue(c + measure(word) / 2f > labelLeft - gap)
        val w = SpaceText.word(word, left, right, labelLeft, pad, gap, measure)
        assertEquals(word, w.text)
        assertFalse(w.cut)
        assertTrue(w.right <= labelLeft - gap)
    }

    /** Метки нет — слово по-прежнему по ширине всего пробела. */
    @Test
    fun noLabelUsesWholeSpace() {
        val w = SpaceText.word("достопримечательность", left, right, null, pad, gap, measure)
        assertTrue(w.right <= right - pad)
        assertEquals((left + right) / 2f, w.centerX, 0.01f)
    }
}
