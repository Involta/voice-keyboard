package com.involta.voice.fix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordAlignTest {
    @Test
    fun wordReplacementIsFound() {
        val f = WordAlign.fixes("Я пришол домой и", "Я пришёл домой и...", offset = 10)
        assertEquals(listOf(Fix(12, 18, "пришол", "пришёл")), f)
    }

    @Test
    fun punctuationAndCaseAreIgnored() {
        // Модель добавила запятые, точку и заглавную — это не исправления слов.
        assertTrue(WordAlign.fixes("скинь мне пожалуйста ссылку", "Скинь мне, пожалуйста, ссылку.").isEmpty())
        assertTrue(WordAlign.fixes("ЗАВТРА ВСТРЕЧА", "Завтра встреча.").isEmpty())
        // Регистр замены — как у набранного.
        assertEquals("Здравствуйте", WordAlign.fixes("Здраствуйте, Иван", "здравствуйте, Иван").single().to)
        assertEquals("молоко", WordAlign.fixes("хлеб и малоко", "Хлеб и Молоко.").single().to)
    }

    @Test
    fun insertedAndDeletedWordsAreNotOffered() {
        // «незнаю» → «не знаю»: слово разбито — не предлагается.
        assertTrue(WordAlign.fixes("Я незнаю что делать", "Я не знаю, что делать.").isEmpty())
        assertTrue(WordAlign.fixes("в этот день", "в этот самый день").isEmpty())
        assertTrue(WordAlign.fixes("в этот самый день", "в этот день").isEmpty())
        // Рядом со вставкой — замена всё равно находится.
        assertEquals(listOf("дела"), WordAlign.fixes("Привет как дила", "Привет, ну как дела").map { it.to })
    }

    @Test
    fun severalFixesInOrderWithPositions() {
        val text = "сегодня холодно на улеце завтро"
        val f = WordAlign.fixes(text, "Сегодня холодно на улице, завтра.")
        assertEquals(listOf("улице", "завтра"), f.map { it.to })
        for (x in f) assertEquals(x.from, text.substring(x.start, x.end))
    }

    @Test
    fun unrelatedRewriteIsNotAWordFix() {
        // Модель переписала слово целиком — не опечатка.
        assertTrue(WordAlign.fixes("купил хлеб", "купил батон").isEmpty())
    }

    @Test
    fun wordsOfOneOrTwoLettersAreNeverFixed() {
        // «У меня»: на набираемом «У» модель предлагала «Уо» — не предлагать.
        assertTrue(WordAlign.fixes("У", "Уо").isEmpty())
        assertTrue(WordAlign.fixes("Привет. У", "Привет. Уо").isEmpty())
        // «на» → «но» — ни для набираемого, ни для слова раньше в предложении.
        assertTrue(WordAlign.fixes("Я на", "Я но").isEmpty())
        assertTrue(WordAlign.fixes("Я на работе", "Я но работе").isEmpty())
        // Регистр не важен.
        assertTrue(WordAlign.fixes("НА работе", "НО работе").isEmpty())
        // Слово из 3 букв по-прежнему исправляется.
        assertEquals(listOf(Fix(2, 5, "жыл", "жил")), WordAlign.fixes("Я жыл там", "Я жил там"))
    }

    @Test
    fun skipDigitsLatinAndUserWords() {
        assertTrue(WordAlign.fixes("номер 89991234567", "номер 899912344567").isEmpty())
        assertTrue(WordAlign.fixes("файл reprot", "файл report").isEmpty())
        assertTrue(WordAlign.fixes("встреча с Вастей", "встреча с Васей") { it.lowercase() == "вастей" }.isEmpty())
        assertEquals(1, WordAlign.fixes("встреча с Вастей", "встреча с Васей").size)
    }
}
