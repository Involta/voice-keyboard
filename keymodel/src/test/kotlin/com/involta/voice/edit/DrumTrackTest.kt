package com.involta.voice.edit

import org.junit.Assert.assertEquals
import org.junit.Test

class DrumTrackTest {
    private val h = 80f
    // «Удалить», «Заменить», исходное, 5 вариантов.
    private val count = 8
    private val orig = 2

    private fun sel(dy: Float, up: Float = 1f, down: Float = 1f) =
        DrumTrack.selected(DrumTrack.offset(dy, up, down, h, orig, count), h, orig, count)

    @Test
    fun smallMoveKeepsOriginal() {
        assertEquals(orig, sel(0f))
        assertEquals(orig, sel(39f))
        assertEquals(orig, sel(-39f))
    }

    @Test
    fun nearestRowAtHalf() {
        // Полстроки — уже соседняя строка; палец вверх — к вариантам, вниз — «Заменить», «Удалить».
        assertEquals(orig + 1, sel(-40f))
        assertEquals(orig - 1, sel(40f))
        assertEquals(0, sel(160f))
        assertEquals(orig + 3, sel(-250f))
    }

    @Test
    fun listStopsAtItsEnds() {
        assertEquals(orig * h, DrumTrack.offset(1000f, 1f, 1f, h, orig, count), 0f)
        assertEquals(-(count - 1 - orig) * h, DrumTrack.offset(-5000f, 1f, 1f, h, orig, count), 0f)
        assertEquals(0, sel(1000f))
        assertEquals(count - 1, sel(-5000f))
    }

    @Test
    fun noVariantsMeansNoTravelUp() {
        assertEquals(0f, DrumTrack.offset(-300f, 1f, 1f, h, 2, 3), 0f)
        assertEquals(2, DrumTrack.selected(0f, h, 2, 3))
    }

    @Test
    fun gainNearScreenEdge() {
        // Хватает места — без усиления.
        assertEquals(1f, DrumTrack.gain(5, h, 1000f, 130f), 0f)
        // До края 330 px, запас 130 — остаётся 200 на 400 px хода: ход вдвое.
        assertEquals(2f, DrumTrack.gain(5, h, 330f, 130f), 0.001f)
        // Палец у самого края — ход не меньше строки на весь список.
        assertEquals(5f, DrumTrack.gain(5, h, 50f, 130f), 0.001f)
        assertEquals(1f, DrumTrack.gain(0, h, 10f, 130f), 0f)
        // С усилением доходит до последней строки.
        assertEquals(count - 1, sel(-200f, up = 2f))
    }
}
