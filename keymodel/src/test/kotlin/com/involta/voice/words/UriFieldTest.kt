package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UriFieldTest {
    private val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
    private val uri = SuggestionRow.Field(plainText = false, password = false, noSuggestions = false, uri = true)
    private val email = SuggestionRow.Field(plainText = false, password = false, noSuggestions = false)
    private val s = Suggester(buildTestDict(mapOf("привет" to 81, "привел" to 74, "кнопка" to 150)))

    @Test
    fun uriFieldHasSuggestionsButNoAutocorrect() {
        assertTrue(SuggestionRow.allowed(true, Lang.RU, uri))
        assertFalse(SuggestionRow.autocorrectAllowed(uri))
        val shown = SuggestionRow.forField(s.suggest("привеь", null), uri)
        assertNull(shown.autocorrect)
        // Подсказки есть: исправление и дополнение.
        assertTrue(SuggestionRow.cells(null, shown).contains("привет"))
        assertTrue(SuggestionRow.cells(null, SuggestionRow.forField(s.suggest("кноп", null), uri)).contains("кнопка"))
        // Ни плашки, ни кавычек.
        assertFalse(SuggestionRow.autocorrectInMiddle(shown))
        assertTrue(SuggestionRow.labels(null, shown).none { it != null && it.startsWith("«") })
    }

    @Test
    fun spaceDoesNotChangeWordInUriField() {
        val w = WordTouches().apply { "привеь".forEach { typed(it.toString(), null) } }
        val fix = SeparatorFix.decide(WordContext("привеь", null), w) { c, t -> SuggestionRow.forField(s.suggest(c.typed, c.previous, t), uri) }
        assertNull(fix)
    }

    @Test
    fun uriFieldNoStartWordsAndNoWordsBeforeTyping() {
        assertFalse(SuggestionRow.showStart(true, Lang.RU, uri, ""))
        assertFalse(SuggestionRow.showStart(true, Lang.RU, uri, "привет. "))
        assertFalse(SuggestionRow.wordsBeforeTyping(uri))
    }

    @Test
    fun ordinaryFieldUnchanged() {
        assertTrue(SuggestionRow.allowed(true, Lang.RU, text))
        assertTrue(SuggestionRow.autocorrectAllowed(text))
        assertTrue(SuggestionRow.showStart(true, Lang.RU, text, ""))
        assertTrue(SuggestionRow.wordsBeforeTyping(text))
        val r = s.suggest("привеь", null)
        assertEquals(r, SuggestionRow.forField(r, text))
        assertEquals("привет", r.autocorrect)
        val w = WordTouches().apply { "привеь".forEach { typed(it.toString(), null) } }
        assertNotNull(SeparatorFix.decide(WordContext("привеь", null), w) { c, t -> SuggestionRow.forField(s.suggest(c.typed, c.previous, t), text) })
    }

    @Test
    fun emailPasswordNoSuggestionsAsBefore() {
        assertFalse(SuggestionRow.allowed(true, Lang.RU, email))
        assertFalse(SuggestionRow.allowed(true, Lang.RU, uri.copy(password = true)))
        assertFalse(SuggestionRow.allowed(true, Lang.RU, uri.copy(noSuggestions = true)))
        // С 285 обычный текст с запретом подсказок — подсказки есть (NoSuggestionsFieldTest).
        assertTrue(SuggestionRow.allowed(true, Lang.RU, text.copy(noSuggestions = true)))
    }

    @Test
    fun uriLogIsAllowedAndSaysNoAutocorrect() {
        assertTrue(SuggestLog.allowed(Lang.RU, uri))
        val x = SuggestionRow.withoutAutocorrect(s.explain("привеь", null), "адресная строка — автозамены нет")
        assertNull(x.decision.autocorrect)
        assertNull(x.suggestions.autocorrect)
        val line = SuggestLog.json(SuggestLog.Entry(x, "привеь", SuggestLog.How.TYPED))
        assertTrue(line.contains("\"auto\":null"))
        assertTrue(line.contains("адресная строка"))
    }
}
