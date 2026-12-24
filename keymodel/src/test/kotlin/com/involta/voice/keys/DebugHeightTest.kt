package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Test

/** Высота окна отладки (сборка 320): от содержимого не зависит. */
class DebugHeightTest {
    @Test
    fun landscapeTakesOnlyRoomAboveKeys() {
        // Эмулятор 2656×1220: окно клавиатуры 1220 − 78 (строка состояния) = 1142 px.
        val available = 1142
        val keys = 720
        val margin = 21
        val room = DebugHeight.room(available, keys, margin)
        assertEquals(401, room)
        val h = DebugHeight.of(room, portraitMax = (1220 * 0.42f).toInt(), landscape = true)
        assertEquals(room, h)
        // Окно и клавиатура вместе — ровно окно клавиатуры: ряд пробела не обрезается.
        assertEquals(available, h + margin + keys)
        // Места нет совсем — окно нулевое, клавиши не сдвигаются.
        assertEquals(0, DebugHeight.room(700, 720, 21))
    }

    @Test
    fun portraitConstant() {
        val max = (2400 * 0.42f).toInt()
        // Портрет: всегда 42 % экрана, что бы ни было в окне (высоты содержимого в расчёте нет).
        assertEquals(max, DebugHeight.of(1500, max, landscape = false))
        assertEquals(max, DebugHeight.of(null, max, landscape = false))
        // Но не больше места над клавиатурой.
        assertEquals(700, DebugHeight.of(700, max, landscape = false))
    }
}
