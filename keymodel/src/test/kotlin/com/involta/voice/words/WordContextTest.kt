package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordContextTest {
    @Test
    fun typedAndPrevious() {
        assertEquals(WordContext("кно", "нажми"), WordContext.of("Ты нажми кно"))
        assertEquals(WordContext("", "привет"), WordContext.of("привет "))
        assertEquals(WordContext("как", null), WordContext.of("Привет. как"))
        assertEquals(WordContext("", null), WordContext.of("Привет, "))
        assertEquals(WordContext("", null), WordContext.of(""))
        assertEquals(WordContext("кто-то", "вот"), WordContext.of("вот кто-то"))
        assertEquals(WordContext("сло", null), WordContext.of("строка\nсло"))
    }

    @Test
    fun digitIsPartOfTheWord() {
        // Цифра не разрывает слово: подсказывается всё слово целиком, не хвост после цифры.
        assertEquals(WordContext("3дшка", null), WordContext.of("3дшка"))
        assertEquals(WordContext("1кнпка", "нажми"), WordContext.of("нажми 1кнпка"))
        assertEquals(WordContext("covid19", null), WordContext.of("covid19"))
        assertEquals(WordContext("iPhone15про", "мой"), WordContext.of("мой iPhone15про"))
        // Слово с цифрой — не «предыдущее» для следующих слов.
        assertEquals(WordContext("", null), WordContext.of("iPhone15 "))
        assertEquals(WordContext("кно", null), WordContext.of("covid19 кно"))
        assertEquals(WordContext("", null), WordContext.of("в 2024 "))
    }

    @Test
    fun revertOnlyRightAfterCorrection() {
        val a = AutoCorrection("прывет", "привет", " ")
        assertTrue(a.canRevert("Ну привет "))
        assertFalse(a.canRevert("Ну привет к"))
    }
}
