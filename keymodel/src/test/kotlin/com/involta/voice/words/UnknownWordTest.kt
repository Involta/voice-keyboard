package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Набранное слово вне словаря: флаг unknown — можно оставить и добавить в «Словарь» (плашка «+ слово»). */
class UnknownWordTest {
    private val s = Suggester(buildTestDict(mapOf("привет" to 150, "двоек" to 120)))

    @Test
    fun unknownWordWithAutocorrectIsMarked() {
        val r = s.suggest("приветт", null, centreTouches("приветт"))
        assertEquals("привет", r.autocorrect)
        assertTrue(r.unknown)
    }

    @Test
    fun unknownWordWithoutFixIsMarked() {
        val r = s.suggest("длоилоплгнилот", null, centreTouches("длоилоплгнилот"))
        assertNull(r.autocorrect)
        assertTrue(r.unknown)
    }

    @Test
    fun knownWordIsNotUnknown() {
        assertFalse(s.suggest("привет", null, centreTouches("привет")).unknown)
    }

    @Test
    fun shortWordIsNotUnknown() {
        assertFalse(s.suggest("да", null, centreTouches("да")).unknown)
    }

    @Test
    fun userWordIsNotUnknown() {
        val u = Suggester(buildTestDict(mapOf("привет" to 150)), userWords = { listOf("двоекот") })
        val r = u.suggest("двоекот", null, centreTouches("двоекот"))
        assertFalse(r.unknown)
        assertNull(r.autocorrect)
    }
}
