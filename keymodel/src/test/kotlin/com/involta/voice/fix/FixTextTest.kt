package com.involta.voice.fix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FixTextTest {
    @Test
    fun currentSentenceUpToCursorWithTypedWord() {
        val before = "Первое предложение. Я пришол домой и сра"
        val cursor = 100 + before.length
        val input = FixText.sentence(before, cursor)!!
        // Набираемое слово — тоже: исправление готово к пробелу.
        assertEquals("Я пришол домой и сра", input.text)
        // Курсор внутри слова — это слово не берётся.
        assertEquals("Я пришол домой и", FixText.sentence(before, cursor, wordContinues = true)!!.text)
        assertEquals(100 + before.indexOf("Я"), input.start)
        assertEquals("Новая строка", FixText.sentence("старое\nНовая строка ", 20)!!.text)
        assertNull(FixText.sentence("Конец. ", 7))
    }

    @Test
    fun clipKeepsTheEndWithinTokens() {
        val input = FixText.Input(5, "раз два три четыре пять")
        // «токен» — слово: не больше трёх.
        val c = FixText.clip(input, 3) { it.split(' ').size }
        assertEquals("три четыре пять", c.text)
        assertEquals(5 + input.text.indexOf("три"), c.start)
    }

    @Test
    fun tapReplacesThatWordByPosition() {
        // Одно и то же слово дважды: заменяется именно найденное (второе), курсор на месте.
        val text = "кот пришол и пришол"
        val cursor = 50 + text.length
        val second = text.lastIndexOf("пришол")
        val fix = Fix(50 + second, 50 + second + 6, "пришол", "пришёл")
        val e = FixApply.plan(text, cursor, fix)!!
        assertEquals(50 + second, e.start)
        assertEquals(50 + second + 6, e.end)
        assertEquals("пришёл", e.text)
        assertEquals(cursor, e.cursor)
        val after = text.substring(0, second) + e.text + text.substring(second + 6)
        assertEquals("кот пришол и пришёл", after)
        // Длина изменилась — курсор сдвигается на разницу.
        assertEquals(cursor + 1, FixApply.plan(text, cursor, fix.copy(to = "пришедл"))!!.cursor)
    }

    @Test
    fun textChangedNothingIsReplaced() {
        val fix = Fix(10, 16, "пришол", "пришёл")
        // Исправили сами.
        assertNull(FixApply.plan("кот пришёл домой", 10 + 16 - 4 + 6, fix))
        // Слово стало частью другого.
        assertNull(FixApply.plan("кот пришолся", 10 + 12 - 4, Fix(14, 20, "пришол", "пришёл")))
        assertNull(FixApply.plan("кот", 3, fix))
    }

    @Test
    fun nearestToCursor() {
        val a = Fix(0, 3, "ааа", "ббб")
        val b = Fix(10, 13, "ввв", "ггг")
        assertEquals(b, FixApply.nearest(listOf(a, b)))
        assertNull(FixApply.nearest(emptyList()))
    }
}
