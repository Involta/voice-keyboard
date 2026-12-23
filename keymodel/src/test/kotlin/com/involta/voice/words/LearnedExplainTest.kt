package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Test

class LearnedExplainTest {
    private fun item(typed: String, word: String = "", count: Int = 0, forbidden: Boolean = false, undos: Int = 0) =
        Learned.Item(typed, word, count, forbidden, 0L, undos)

    @Test
    fun forbidden() {
        val i = item("кк", "как", forbidden = true, undos = 2)
        assertEquals("кк → как", LearnedExplain.title(i))
        assertEquals("Вы дважды отменили исправление «кк» на «как». Теперь клавиатура так не исправляет.", LearnedExplain.text(i))
    }

    @Test
    fun undone() {
        assertEquals("Вы отменили исправление «тв» на «то». Если отмените ещё раз, клавиатура перестанет так исправлять.",
            LearnedExplain.text(item("тв", "то", undos = 1)))
    }

    @Test
    fun pairLearned() {
        assertEquals("Вы 3 раза согласились с исправлением «привкт» на «привет». Теперь клавиатура предлагает его охотнее.",
            LearnedExplain.text(item("привкт", "привет", count = 3)))
        assertEquals("Вы 5 раз согласились с исправлением «привкт» на «привет». Теперь клавиатура предлагает его охотнее.",
            LearnedExplain.text(item("привкт", "привет", count = 5)))
    }

    @Test
    fun pairNotYet() {
        assertEquals("Вы 2 раза согласились с исправлением «приветм» на «привет». После 3 раз клавиатура будет предлагать его охотнее.",
            LearnedExplain.text(item("приветм", "привет", count = 2)))
        assertEquals("Вы 1 раз согласились с исправлением «приветм» на «привет». После 3 раз клавиатура будет предлагать его охотнее.",
            LearnedExplain.text(item("приветм", "привет", count = 1)))
    }

    @Test
    fun ownWord() {
        val i = item("Инвольта", count = 4)
        assertEquals("Инвольта", LearnedExplain.title(i))
        assertEquals("Вы 4 раза написали «Инвольта» без исправления. Теперь клавиатура считает его вашим словом и не исправляет.", LearnedExplain.text(i))
        assertEquals("Вы 21 раз написали «Инвольта» без исправления. Теперь клавиатура считает его вашим словом и не исправляет.",
            LearnedExplain.text(item("Инвольта", count = 21)))
    }

    @Test
    fun ownWordNotYet() {
        assertEquals("Вы 1 раз написали «Инвольта» без исправления. Ещё 2 раза — и клавиатура перестанет его исправлять.",
            LearnedExplain.text(item("Инвольта", count = 1)))
        assertEquals("Вы 2 раза написали «Инвольта» без исправления. Ещё 1 раз — и клавиатура перестанет его исправлять.",
            LearnedExplain.text(item("Инвольта", count = 2)))
    }

    @Test
    fun plural() {
        val expect = mapOf(1 to "1 раз", 2 to "2 раза", 4 to "4 раза", 5 to "5 раз", 11 to "11 раз", 12 to "12 раз",
            14 to "14 раз", 21 to "21 раз", 22 to "22 раза", 25 to "25 раз", 101 to "101 раз", 112 to "112 раз", 0 to "0 раз")
        for ((n, s) in expect) assertEquals(s, LearnedExplain.times(n))
    }
}
