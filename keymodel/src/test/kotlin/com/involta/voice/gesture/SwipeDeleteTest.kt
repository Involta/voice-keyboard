package com.involta.voice.gesture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Строка шириной 1080 px на эмуляторе с плотностью 2.625 (как в проверке 308). */
class SwipeDeleteTest {
    private val w = 1080f
    private val d = 2.625f
    private fun del(shift: Float, vx: Float) = SwipeDelete.shouldDelete(shift, w, vx, d)

    /** Случаи из 308: быстрые свайпы короче половины теперь удаляют. */
    @Test
    fun fastLeftSwipeDeletes() {
        assertTrue(del(400f, -400f / 0.08f))   // 400 px за 80 мс
        assertTrue(del(500f, -500f / 0.3f))    // 500 px за 300 мс
    }

    @Test
    fun pastHalfDeletesAtAnySpeed() {
        assertTrue(del(541f, 0f))
        assertTrue(del(600f, 0f))
        assertTrue(del(700f, +3000f))          // дотянул и дёрнул обратно — всё равно дальше половины
    }

    /** Медленный короткий свайп и остановка перед отпусканием — строка возвращается. */
    @Test
    fun slowShortSwipeReturns() {
        assertFalse(del(540f, 0f))
        assertFalse(del(300f, -100f))          // 38 dp/с — медленно
        assertFalse(del(300f, -(125f * d - 1f)))
    }

    /** Быстрый свайп вправо (возврат) — строка остаётся. */
    @Test
    fun fastRightSwipeReturns() {
        assertFalse(del(300f, +5000f))
        assertFalse(del(0f, +5000f))
    }

    /** Рывок на месте: скорость большая, сдвиг меньше 56 dp — не удаляется. */
    @Test
    fun tinyFlingDoesNotDelete() {
        assertFalse(del(56f * d - 1f, -5000f))
        assertTrue(del(56f * d, -5000f))
        assertTrue(del(200f, -(125f * d)))
    }

    @Test
    fun unknownWidthNeverDeletes() {
        assertFalse(SwipeDelete.shouldDelete(500f, 0f, -5000f, d))
        assertFalse(SwipeDelete.shouldDelete(0f, w, -5000f, d))
    }
    // ---- Сборка 310: скорость при отпускании, когда точек мало ----

    private fun release(trackerVx: Float, points: Int, dx: Float, ms: Long) = SwipeDelete.releaseVelocity(trackerVx, points, dx, ms)

    /** 400 px за 80 мс и за 50 мс: трекер получил 1–2 точки и вернул 0 — средняя скорость, удаление. */
    @Test
    fun fastSwipeWithFewPointsDeletes() {
        for ((points, ms) in listOf(1 to 80L, 2 to 80L, 2 to 50L, 3 to 50L)) {
            val vx = release(0f, points, -400f, ms)
            assertTrue("points=$points ms=$ms vx=$vx", del(400f, vx))
        }
    }

    /** Мало точек, но трекер насчитал больше средней — берётся трекер. */
    @Test
    fun fewPointsKeepsFasterTracker() {
        assertEquals(-9000f, release(-9000f, 2, -400f, 80), 0.01f)
        assertEquals(-5000f, release(0f, 2, -400f, 80), 0.01f)
    }

    /** Точек достаточно: трекер как есть — палец остановился, строка возвращается. */
    @Test
    fun manyPointsTrustTracker() {
        assertEquals(0f, release(0f, 30, -540f, 1000), 0f)
        assertFalse(del(540f, release(0f, 30, -540f, 1000)))
        // Медленный 300 px за 3 с: даже по средней — 38 dp/с, не удаляется.
        assertFalse(del(300f, release(0f, 2, -300f, 3000)))
    }

    /** Быстрый свайп вправо с малым числом точек — не удаляет; нулевое время — трекер. */
    @Test
    fun fewPointsRightOrZeroTime() {
        assertFalse(del(0f, release(0f, 2, +400f, 50)))
        assertEquals(0f, release(0f, 1, -400f, 0), 0f)
    }
}
