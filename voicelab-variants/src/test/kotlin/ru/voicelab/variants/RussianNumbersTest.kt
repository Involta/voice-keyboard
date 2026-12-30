package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Test

class RussianNumbersTest {
    @Test
    fun datesFull() {
        assertEquals("15.12.2026", RussianNumbers.rewrite("пятнадцатое декабря две тысячи двадцать шестого"))
        assertEquals("15.12.2026", RussianNumbers.rewrite("пятнадцатого декабря две тысячи двадцать шестого года"))
        assertEquals("01.01.2025", RussianNumbers.rewrite("первое января две тысячи двадцать пятого"))
        assertEquals("31.12.2026", RussianNumbers.rewrite("тридцать первое декабря две тысячи двадцать шестого"))
        assertEquals("26.12.2025", RussianNumbers.rewrite("двадцать шестое декабря две тысячи двадцать пятого"))
        assertEquals("25.12", RussianNumbers.rewrite("двадцать пятое декабря"))
        assertEquals("05.06", RussianNumbers.rewrite("пятого июня"))
        assertEquals("01.05.2024", RussianNumbers.rewrite("первого мая две тысячи двадцать четвертого года"))
    }

    @Test
    fun datesWithDigitsFromModel() {
        assertEquals("15.12.2026", RussianNumbers.rewrite("15 декабря 2026"))
        assertEquals("15.12.2026", RussianNumbers.rewrite("15 декабря 2026."))
        assertEquals("15.12", RussianNumbers.rewrite("15 декабря"))
        assertEquals("01.01.2025", RussianNumbers.rewrite("1 января 2025"))
        assertEquals("15.12.2026, встреча", RussianNumbers.rewrite("15 декабря 2026, встреча"))
    }

    @Test
    fun moneyDigitsGetGroups() {
        assertEquals("5 000 рублей.", RussianNumbers.rewrite("5000 рублей."))
        assertEquals("1 250 000 долларов", RussianNumbers.rewrite("1250000 долларов"))
        assertEquals("500 рублей", RussianNumbers.rewrite("500 рублей"))
        assertEquals("5000", RussianNumbers.rewrite("5000"))
    }

    @Test
    fun dateInsideSentence() {
        assertEquals("встреча 15.12.2026, в 10 часов", RussianNumbers.rewrite("встреча пятнадцатое декабря две тысячи двадцать шестого, в десять часов"))
        assertEquals("15.12.2026", RussianNumbers.rewrite("пятнадцатое декабря две тысячи двадцать шестого."))
    }

    @Test
    fun cardinals() {
        assertEquals("25", RussianNumbers.rewrite("двадцать пять"))
        assertEquals("123", RussianNumbers.rewrite("сто двадцать три"))
        assertEquals("2026", RussianNumbers.rewrite("две тысячи двадцать шесть"))
        assertEquals("100000", RussianNumbers.rewrite("сто тысяч"))
        assertEquals("0", RussianNumbers.rewrite("ноль"))
        assertEquals("в 10 часов", RussianNumbers.rewrite("в десять часов"))
    }

    @Test
    fun money() {
        assertEquals("5 000 рублей", RussianNumbers.rewrite("пять тысяч рублей"))
        assertEquals("2 500 рублей", RussianNumbers.rewrite("две тысячи пятьсот рублей"))
        assertEquals("1 250 000 долларов", RussianNumbers.rewrite("миллион двести пятьдесят тысяч долларов"))
        assertEquals("100 рублей", RussianNumbers.rewrite("сто рублей"))
        assertEquals("500 евро", RussianNumbers.rewrite("пятьсот евро"))
    }

    @Test
    fun ordinalsOutsideDatesStayWords() {
        assertEquals("первый раз", RussianNumbers.rewrite("первый раз"))
        assertEquals("двадцать пятого", RussianNumbers.rewrite("двадцать пятого"))
        assertEquals("третий", RussianNumbers.rewrite("третий"))
    }
}
