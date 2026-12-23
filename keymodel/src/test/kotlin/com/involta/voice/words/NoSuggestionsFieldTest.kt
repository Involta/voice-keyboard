package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Сборка 285: флаг TYPE_TEXT_FLAG_NO_SUGGESTIONS в обычном текстовом поле (личные сообщения
 * Instagram) не слушается — подсказки есть, нажатием слово вставляется; автозамены нет, как в
 * адресной строке. Пароль, почта, адрес и «сырое» поле с этим флагом — строка пустая, как раньше.
 */
class NoSuggestionsFieldTest {
    private val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
    private val noSug = text.copy(noSuggestions = true)
    private val uri = SuggestionRow.Field(plainText = false, password = false, noSuggestions = false, uri = true)
    private val email = SuggestionRow.Field(plainText = false, password = false, noSuggestions = false)

    @Test
    fun plainTextWithFlagShowsWordsWithoutAutocorrect() {
        for (lang in listOf(Lang.RU, Lang.EN)) assertTrue(SuggestionRow.allowed(true, lang, noSug))
        assertTrue(SuggestionRow.showStart(true, Lang.RU, noSug, ""))
        assertTrue(SuggestionRow.wordsBeforeTyping(noSug))
        assertFalse(SuggestionRow.autocorrectAllowed(noSug))
        assertEquals("поле запретило подсказки", SuggestionRow.noAutocorrectReason(noSug))
        val s = Suggestions("привеь", "привет", "приветы", "привет")
        val shown = SuggestionRow.forField(s, noSug)
        assertNull(shown.autocorrect)
        assertEquals("привет", shown.middle)
        // Подсказки выключены в настройках — строка пустая и здесь.
        assertFalse(SuggestionRow.allowed(false, Lang.RU, noSug))
    }

    @Test
    fun passwordEmailUriRawWithFlagStayEmpty() {
        assertFalse(SuggestionRow.allowed(true, Lang.RU, noSug.copy(password = true)))
        assertFalse(SuggestionRow.allowed(true, Lang.RU, email.copy(noSuggestions = true)))
        assertFalse(SuggestionRow.allowed(true, Lang.RU, uri.copy(noSuggestions = true)))
        assertFalse(SuggestionRow.allowed(true, Lang.RU, noSug.copy(plainText = false)))
    }

    @Test
    fun withoutFlagAsBefore() {
        assertTrue(SuggestionRow.allowed(true, Lang.RU, text))
        assertTrue(SuggestionRow.autocorrectAllowed(text))
        assertNull(SuggestionRow.noAutocorrectReason(text))
        assertTrue(SuggestionRow.allowed(true, Lang.RU, uri))
        assertFalse(SuggestionRow.autocorrectAllowed(uri))
        assertEquals("адресная строка", SuggestionRow.noAutocorrectReason(uri))
        assertFalse(SuggestionRow.allowed(true, Lang.RU, email))
    }

    @Test
    fun notLoggedOrLearnedInFlaggedFields() {
        assertFalse(SuggestLog.allowed(Lang.RU, noSug))
        assertFalse(Learned.allowed(Lang.RU, noSug))
        assertTrue(SuggestLog.allowed(Lang.RU, text))
        assertTrue(Learned.allowed(Lang.RU, text))
    }
}
