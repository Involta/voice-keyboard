package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugWordTest {
    private val s = Suggester(buildTestDict(mapOf("кот" to 100, "кол" to 90)))

    private fun shown(typed: String, w: WordTouches) = s.explain(typed, null, w.forWord(typed))

    private fun typing(word: String) = WordTouches().apply {
        word.forEachIndexed { i, c -> typed(c.toString(), Touch(0.1f * i, -0.1f)) }
    }

    @Test
    fun erasedLettersLoseTheirDots() {
        val w = typing("кот")
        assertEquals(3, DebugWord.dots(shown("кот", w)).size)
        w.erased()
        val after = shown("ко", w)
        assertEquals(listOf('к', 'о'), DebugWord.dots(after).map { it.letter })
        assertEquals(2, after.letters.size)
        w.erased(); w.erased()
        // Слово стёрто целиком: касаний нет.
        assertNull(w.forWord("к"))
        assertTrue(DebugWord.dots(null).isEmpty())
        assertTrue(DebugWord.dots(shown("к", w)).isEmpty())
    }

    @Test
    fun otherWordAtCursorHasNoDots() {
        val w = typing("кот")
        // Курсор у другого слова или в середине этого: касания не подходят.
        assertNull(w.forWord("кол"))
        assertNull(w.forWord("ко"))
        assertTrue(DebugWord.dots(shown("кол", w)).isEmpty())
        // Смена поля — касания сброшены (и недавние слова тоже).
        w.reset()
        assertTrue(DebugWord.dots(shown("кот", w)).isEmpty())
    }

    @Test
    fun lastWordOnlyRightAfterIt() {
        assertTrue(DebugWord.lastVisible("мы кот ", "кот"))
        assertTrue(DebugWord.lastVisible("мы кот, ", "кот"))
        assertTrue(DebugWord.lastVisible("кот.\n", "кот"))
        assertTrue(DebugWord.lastVisible("Кот ", "Кот"))
        // Стёрли слово (и пробел), начали новое, другое слово, курсор ушёл.
        assertFalse(DebugWord.lastVisible("мы ", "кот"))
        assertFalse(DebugWord.lastVisible("мы", "кот"))
        assertFalse(DebugWord.lastVisible("мы кот", "кот"))
        assertFalse(DebugWord.lastVisible("мы скот ", "кот"))
        assertFalse(DebugWord.lastVisible("мы кот и ", "кот"))
        assertFalse(DebugWord.lastVisible("", "кот"))
    }
}
