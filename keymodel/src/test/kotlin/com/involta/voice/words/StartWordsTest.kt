package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartWordsTest {
    @Test
    fun sentenceStartPlaces() {
        assertTrue(SentenceStart.at(""))
        assertTrue(SentenceStart.at("   "))
        assertTrue(SentenceStart.at("Готово. "))
        assertTrue(SentenceStart.at("Правда?  "))
        assertTrue(SentenceStart.at("Ура! "))
        assertTrue(SentenceStart.at("Ну… "))
        assertTrue(SentenceStart.at("строка\n"))
        assertTrue(SentenceStart.at("строка\n  "))
        // После слова, запятой, без пробела после точки — не начало.
        assertFalse(SentenceStart.at("привет "))
        assertFalse(SentenceStart.at("привет, "))
        assertFalse(SentenceStart.at("3."))
        assertFalse(SentenceStart.at("при"))
    }

    @Test
    fun finishedWordAtSentenceStart() {
        assertEquals("Привет", SentenceStart.finishedWord("Привет "))
        assertEquals("Ну", SentenceStart.finishedWord("Готово. Ну,"))
        assertEquals("ок", SentenceStart.finishedWord("да\nок "))
        assertNull(SentenceStart.finishedWord("Привет как "))
        assertNull(SentenceStart.finishedWord("Привет"))
        assertNull(SentenceStart.finishedWord("Привет. "))
        assertNull(SentenceStart.finishedWord("1кнопка "))
    }

    @Test
    fun baseWords() {
        assertEquals(listOf("Я", "Привет", "Да"), StartWords(Lang.RU).top())
        assertEquals(listOf("I", "The", "I'm"), StartWords(Lang.EN).top())
    }

    @Test
    fun ownWordComesForwardWithTime() {
        val s = StartWords(Lang.RU)
        s.learn("Короче")
        assertEquals(listOf("Я", "Привет", "Да"), s.top())
        repeat(3) { s.learn("короче") }
        assertEquals("Короче", s.top().first())
        // Базовое слово, с которого начинают, — тоже поднимается.
        repeat(5) { s.learn("Да") }
        assertEquals(listOf("Да", "Короче", "Я"), s.top())
    }

    @Test
    fun storedAndLimited() {
        val s = StartWords(Lang.RU)
        repeat(4) { s.learn("слушай") }
        val back = StartWords(Lang.RU, s.serialize())
        assertEquals("Слушай", back.top().first())
        val many = StartWords(Lang.RU)
        repeat(StartWords.LIMIT + 50) { many.learn("слово$it".filter { c -> c.isLetter() } + ('а' + it % 30) + ('а' + it / 30)) }
        assertTrue(many.serialize().lines().size <= StartWords.LIMIT)
        assertEquals(listOf("Я", "Привет", "Да"), StartWords(Lang.RU, "мусор\nбез\tчисла\n\t5").top())
    }
}
