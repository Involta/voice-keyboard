package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Лента эмодзи в альбомной (сборка 265): поля, столбцы, зазоры, разделы. */
class EmojiStripTest {
    private data class Screen(val name: String, val width: Float, val height: Float, val density: Float)

    private val screens = listOf(
        Screen("Xiaomi 17", 2656f, 1220f, 2.75f),
        Screen("2400×1080", 2400f, 1080f, 2.625f),
        Screen("2000×909", 2000f, 909f, 2.2f),
    )

    /** Высота над нижней строкой (48 dp) — как у панели эмодзи: высота клавиш альбомной. */
    private fun strip(s: Screen, sections: List<Int> = listOf(3, 170, 300)): EmojiStrip {
        val pad = LandscapeMetrics(s.width, s.height, s.density).padHeight(true, 48f * s.density) / s.density
        return EmojiStrip(s.width / s.density, pad - 48f, sections)
    }

    private fun near(msg: String, want: Float, got: Float, tol: Float = 0.01f) =
        assertTrue("$msg: надо $want, а $got", abs(want - got) <= tol)

    @Test
    fun edgesAtAbcAndErase() {
        for (s in screens) {
            val e = strip(s)
            near("${s.name}: первый столбец у «АБВ»", EmojiBar.abcLeft(), e.columnLeft(0))
            near("${s.name}: последний видимый у ⌫", EmojiBar.eraseRight(e.widthDp), e.columnLeft(e.columns - 1) + e.emoji)
            // Столбцы — равномерно.
            for (c in 1 until e.columns) near("${s.name}: шаг", e.pitch, e.columnLeft(c) - e.columnLeft(c - 1))
            assertTrue("${s.name}: между эмодзи есть зазор", e.pitch > e.emoji * 1.4f)
        }
    }

    /** На макете — 12 столбцов на ширину экрана; число — от ширины, не под телефон. */
    @Test
    fun columnsFromWidth() {
        // Экраны 2000–2400 px (914 dp и уже) — 12, как на макете; Xiaomi 17 шире (966 dp) — 13.
        assertEquals(13, strip(screens[0]).columns)
        assertEquals(12, strip(screens[1]).columns)
        assertEquals(12, strip(screens[2]).columns)
        // Шире экран — больше столбцов, уже — меньше.
        assertTrue(EmojiStrip(1300f, 170f, listOf(100)).columns > 12)
        assertTrue(EmojiStrip(700f, 170f, listOf(100)).columns < 12)
    }

    @Test
    fun equalVerticalGaps() {
        for (s in screens) {
            val e = strip(s)
            near("${s.name}: сверху до верхнего ряда", e.gap, e.rowTop(0))
            for (r in 1 until EmojiStrip.ROWS) near("${s.name}: между рядами", e.gap, e.rowTop(r) - (e.rowTop(r - 1) + e.emoji))
            near("${s.name}: снизу до кнопок", e.gap, e.heightDp - (e.rowTop(EmojiStrip.ROWS - 1) + e.emoji))
            assertTrue("${s.name}: зазор ${e.gap}", e.gap >= EmojiStrip.MIN_GAP_DP - 0.01f)
            // 38 dp, как в 265 (крупнее портретных, около 31 dp); остаток высоты — в зазоры.
            near("${s.name}: эмодзи", EmojiStrip.EMOJI_DP, e.emoji)
        }
        // Низкая панель — эмодзи меньше, зазоры не меньше наименьших.
        val low = EmojiStrip(900f, 120f, listOf(10))
        assertTrue(low.emoji < EmojiStrip.EMOJI_DP)
        near("низкая: зазор", EmojiStrip.MIN_GAP_DP, low.gap)
    }

    /** Разделы подряд, каждый с нового столбца; по столбцам сверху вниз. */
    @Test
    fun sectionsAndCells() {
        val e = strip(screens[1], listOf(3, 170, 4))
        assertEquals(listOf(0, 1, 58), e.sectionStart)
        assertEquals(60, e.totalColumns)
        assertEquals(0 to 2, e.cell(0, 2))
        assertEquals(1 to 0, e.cell(1, 0))
        assertEquals(1 to 1, e.cell(1, 1))
        assertEquals(2 to 0, e.cell(1, 3))
        // Перемотка к разделу, в конце — не дальше последнего столбца у ⌫.
        assertEquals(e.pitch, e.scrollTo(1), 0.01f)
        assertEquals(e.maxScroll, e.scrollTo(2), 0.01f)
        near("конец ленты", (60 - e.columns) * e.pitch, e.maxScroll)
        assertEquals(0, e.sectionAt(0f))
        assertEquals(1, e.sectionAt(e.scrollTo(1)))
        assertEquals(1, e.sectionAt(e.pitch * 10))
    }

    @Test
    fun tapHitsEmoji() {
        val sizes = listOf(3, 170, 4)
        val e = strip(screens[1], sizes)
        fun centre(col: Int, row: Int, scroll: Float = 0f) = e.columnLeft(col, scroll) + e.emoji / 2f to e.rowTop(row) + e.emoji / 2f
        val (x, y) = centre(1, 1)
        assertEquals(1 to 1, e.hit(x, y, 0f, sizes))
        val (x2, y2) = centre(3, 2, e.pitch * 2)
        assertEquals(1 to 8, e.hit(x2, y2, e.pitch * 2, sizes))
        // Над верхним рядом (в верхнем зазоре) и пустое место в столбце «Недавних» — ничего.
        assertNull(e.hit(x, e.gap / 4f, 0f, sizes))
        val small = listOf(2, 170, 4)
        val (x3, y3) = centre(0, 2)
        assertNull(e.hit(x3, y3, 0f, small))
    }
}
