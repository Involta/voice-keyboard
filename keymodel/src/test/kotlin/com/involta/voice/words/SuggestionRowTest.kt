package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionRowTest {
    private val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)

    @Test
    fun startWordsWhereSentenceBegins() {
        assertTrue(SuggestionRow.showStart(true, Lang.RU, text, ""))
        assertTrue(SuggestionRow.showStart(true, Lang.RU, text, "Готово. "))
        assertTrue(SuggestionRow.showStart(true, Lang.EN, text, "line\n"))
        // После слова и пробела — как раньше (следующие слова словаря).
        assertFalse(SuggestionRow.showStart(true, Lang.RU, text, "Привет "))
        assertFalse(SuggestionRow.showStart(true, Lang.RU, text, "При"))
    }

    @Test
    fun notInPasswordAndOtherFields() {
        assertFalse(SuggestionRow.showStart(true, Lang.RU, text.copy(password = true), ""))
        assertFalse(SuggestionRow.showStart(true, Lang.RU, text.copy(plainText = false), ""))
        assertFalse(SuggestionRow.showStart(true, Lang.RU, text.copy(noSuggestions = true, password = true), ""))
        assertFalse(SuggestionRow.showStart(false, Lang.RU, text, ""))
    }

    @Test
    fun emptyFieldShowsBaseWithBestInMiddle() {
        val s = SuggestionRow.start(StartWords(Lang.RU).top())
        assertEquals(listOf("Привет", "Я", "Да"), SuggestionRow.cells(null, s))
    }

    @Test
    fun clipboardFirstThenStartWords() {
        val s = SuggestionRow.start(StartWords(Lang.RU).top())
        assertEquals(listOf("код 1234", "Я", "Да"), SuggestionRow.cells("код 1234", s))
        assertEquals(listOf("код 1234", null, null), SuggestionRow.cells("код 1234", null))
    }
}

class SuggestionLabelsTest {
    private val auto = Suggestions("Привеь", "Привет", "Приведь", "Привет")

    @Test
    fun typedWordInQuotesOnlyOnScreen() {
        assertEquals(listOf("«Привеь»", "Привет", "Приведь"), SuggestionRow.labels(null, auto))
        // Вставляется без кавычек: тап по левой — набранное как есть.
        assertEquals(listOf("Привеь", "Привет", "Приведь"), SuggestionRow.cells(null, auto))
        assertTrue(SuggestionRow.cells(null, auto).none { it!!.contains('«') || it.contains('»') })
        assertTrue(SuggestionRow.autocorrectInMiddle(auto))
    }

    @Test
    fun noQuotesWithoutAutocorrect() {
        val plain = Suggestions("кнопки", "кнопка", "кнопкой", null)
        assertEquals(SuggestionRow.cells(null, plain), SuggestionRow.labels(null, plain))
        assertFalse(SuggestionRow.autocorrectInMiddle(plain))
        assertFalse(SuggestionRow.autocorrectInMiddle(null))
    }

    @Test
    fun withClipboardTheTypedWordKeepsQuotes() {
        val only = Suggestions("Привеь", "Привет", null, "Привет")
        assertEquals(listOf("Привеь скопировано", "Привет", "«Привеь»"), SuggestionRow.labels("Привеь скопировано", only))
        assertEquals(listOf("Привеь скопировано", "Привет", "Привеь"), SuggestionRow.cells("Привеь скопировано", only))
    }
}
