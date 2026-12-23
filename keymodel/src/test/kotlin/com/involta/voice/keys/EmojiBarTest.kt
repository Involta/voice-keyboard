package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiBarTest {
    @Test
    fun abcAndEraseStayOutOfEdges() {
        // Системные кнопки Android — в крайних 62 dp; ABC и ⌫ туда не заходят на любой ширине.
        for (w in listOf(320f, 360f, 411.4f, 600f)) {
            assertTrue(EmojiBar.abcLeft() >= 62f)
            assertTrue(w - EmojiBar.eraseRight(w) >= 62f)
        }
        // Сдвиг к центру по макету: ABC — с 6 dp на 62 (+56), ⌫ — с 7 dp на 62.
        assertEquals(62f, EmojiBar.abcLeft(), 0.001f)
        assertEquals(62f, 411.4f - EmojiBar.eraseRight(411.4f), 0.001f)
        // Ширина ⌫ прежняя.
        assertEquals(64f, EmojiBar.ERASE_WIDTH_DP, 0.001f)
    }
}
