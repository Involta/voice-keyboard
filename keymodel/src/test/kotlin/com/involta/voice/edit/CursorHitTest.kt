package com.involta.voice.edit

import org.junit.Assert.assertEquals
import org.junit.Test

class CursorHitTest {
    // «hello world» моноширинно, 10 px на знак: границы знаков 0, 10, … 110.
    private val text = "hello world\ntest string"
    private fun xs(n: Int) = (0..n).map { it * 10f }

    @Test
    fun nearWordGivesNearestBoundary() {
        // Чуть правее «hello» (между «o» и пробелом) — после «hello»; чуть левее «world» — перед ним.
        assertEquals(5, CursorHit.offset(0, xs(11), 52f))
        assertEquals(6, CursorHit.offset(0, xs(11), 58f))
        assertEquals(0, CursorHit.offset(0, xs(11), -20f))
    }

    @Test
    fun afterLineEndGivesLineEnd() {
        // Первая строка заканчивается «\n» — курсор перед ним, не в начале следующей строки.
        val end = CursorHit.lineEnd(text, 0, 12, last = false)
        assertEquals(11, end)
        assertEquals(11, CursorHit.offset(0, xs(end), 690f))
        // Последняя строка — до самого конца текста.
        assertEquals(text.length, CursorHit.lineEnd(text, 12, text.length, last = true))
        assertEquals(text.length, CursorHit.offset(12, xs(text.length - 12), 690f))
    }

    @Test
    fun wrappedLineEndsBeforeWrapSpace() {
        // «hello world test string» перенесено после «world »: курсор правее строки — перед пробелом.
        val t = "hello world test string"
        assertEquals(11, CursorHit.lineEnd(t, 0, 12, last = false))
        assertEquals(12, CursorHit.lineEnd("", 12, 12, last = true))
    }

    @Test
    fun lineByHeight() {
        val bottoms = listOf(50f, 100f, 150f)
        assertEquals(0, CursorHit.line(bottoms, -10f))
        assertEquals(0, CursorHit.line(bottoms, 49f))
        assertEquals(1, CursorHit.line(bottoms, 50f))
        assertEquals(2, CursorHit.line(bottoms, 140f))
        // Ниже текста — последняя строка.
        assertEquals(2, CursorHit.line(bottoms, 900f))
        assertEquals(0, CursorHit.line(emptyList(), 10f))
    }
}
