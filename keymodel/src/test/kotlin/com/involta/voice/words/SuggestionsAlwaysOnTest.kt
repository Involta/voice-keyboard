package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Переключателя «Подсказки» нет: подсказки всегда, автокоррекция — своим переключателем. */
class SuggestionsAlwaysOnTest {
    private val s = Suggestions("приветик", "привет", "приветствия", "привет")

    @Test
    fun autocorrectOnShowsSpaceWord() {
        val shown = SuggestionRow.shown(s, "пркмет", null, autocorrectOn = true)
        assertEquals("привет", SuggestionRow.spaceWord(shown))
        assertTrue(SuggestionRow.autocorrectInMiddle(shown))
    }

    /** Автокоррекция выключена: подсказки остаются, а слова на пробеле и плашки нет (пробел не заменяет). */
    @Test
    fun autocorrectOffHidesSpaceWord() {
        val shown = SuggestionRow.shown(s, "пркмет", null, autocorrectOn = false)
        assertNull(SuggestionRow.spaceWord(shown))
        assertFalse(SuggestionRow.autocorrectInMiddle(shown))
        assertEquals(listOf("приветик", "привет", "приветствия"), SuggestionRow.cells(null, shown))
        // Решение пробела — по тем же подсказкам: замены нет.
        assertNull(SeparatorFix.decide(WordContext.of("пркмет"), null) { _, _ -> shown })
    }

    @Test
    fun keptWordHasNoReplacement() {
        assertNull(SuggestionRow.spaceWord(SuggestionRow.shown(s, "пркмет", "пркмет", autocorrectOn = true)))
    }

    @Test
    fun migration() {
        // Подсказки были выключены — автокоррекция у них не работала: теперь включается.
        assertTrue(SuggestionRow.autocorrectAfterUpdate(suggestions = false, autocorrect = true))
        assertTrue(SuggestionRow.autocorrectAfterUpdate(suggestions = false, autocorrect = false))
        // Включены или не трогали — сохранённое значение автокоррекции.
        assertTrue(SuggestionRow.autocorrectAfterUpdate(suggestions = true, autocorrect = true))
        assertFalse(SuggestionRow.autocorrectAfterUpdate(suggestions = true, autocorrect = false))
        assertTrue(SuggestionRow.autocorrectAfterUpdate(suggestions = null, autocorrect = true))
    }
}
