package com.involta.voice.edit

import org.junit.Assert.assertEquals
import org.junit.Test

class DrumLensTest {
    private val h = 80f

    @Test
    fun originalRowSitsOnWordLine() {
        // «Удалить», «Заменить» выше слова: линза начинается на две строки выше.
        assertEquals(240f, DrumLens.top(400f, 2, h, 0f), 0f)
        assertEquals(640f, DrumLens.height(8, h), 0f)
    }

    @Test
    fun lensMovesWithFinger() {
        assertEquals(240f + 55f, DrumLens.top(400f, 2, h, 55f), 0f)
        assertEquals(240f - 300f, DrumLens.top(400f, 2, h, -300f), 0f)
    }

    @Test
    fun textStaysInPlaceUnderMovingLens() {
        val margin = 44f
        val textY = 24f - 500f // отступ 24, прокрутка 500
        for (offset in listOf(0f, 37f, -260f)) {
            val top = DrumLens.top(400f, 2, h, offset)
            // Точка текста в слое + положение слоя = та же точка в поле.
            val inLayer = DrumLens.textShiftY(textY, top, margin)
            assertEquals(textY, inLayer + top - margin, 0.001f)
        }
        assertEquals(20f - 100f + margin, DrumLens.textShiftX(20f, 100f, margin), 0f)
    }
}
