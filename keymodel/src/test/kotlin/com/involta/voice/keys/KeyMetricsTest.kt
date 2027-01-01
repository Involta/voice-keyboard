package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyMetricsTest {
    @Test
    fun elevenRussianKeysFillTheWidthWithMargins() {
        val m = KeyMetrics(1080f)
        // 11 клавиш и 10 зазоров между ними + два края = ширина.
        assertEquals(1080f, 2 * m.margin + 11 * m.keyWidth + 10 * m.gapX, 0.5f)
        assertEquals(16.24f / 80.15f, m.gapX / m.keyWidth, 0.001f)
        assertEquals(119.1f / 80.15f, m.keyHeight / m.keyWidth, 0.001f)
        // Как на скриншоте iPhone (пересчёт на 1080): край 17,97, клавиша 80,15 × 119,1, зазор 16,24, шаг рядов 149,6.
        val ref = KeyMetrics(1080f)
        assertEquals(17.97f, ref.margin, 0.01f)
        assertEquals(80.15f, ref.keyWidth, 0.05f)
        assertEquals(16.24f, ref.gapX, 0.05f)
        assertEquals(119.1f, ref.keyHeight, 0.1f)
        assertEquals(149.6f, ref.rowPitch, 0.1f)
        assertEquals(75f, ref.iconDiameter, 0.1f)
    }

    @Test
    fun globeCentredOnEmojiMicMirrored() {
        for (w in listOf(591f, 1080f, 1440f)) {
            val m = KeyMetrics(w)
            // Центр глобуса — где был смайлик листа «123» (iPhone, px на 1080: «АБВ» 115,25, смайлик 116,05,
            // пробел 513,55, Enter 249,25, каждая с зазором 16,24) в колонках листа шириной 10.
            val unit = (w - 2 * m.margin + m.gapX) / 10f
            val x = m.margin - m.gapX / 2f + (131.49f + 132.29f / 2f) / 1059.06f * 10f * unit
            assertEquals(x, m.globeCenterX, 0.01f)
            // Микрофон: отступ справа равен отступу глобуса слева.
            assertEquals(m.globeCenterX - m.globeHalf, w - (m.micCenterX + m.micHalf), 0.01f)
            assertEquals(m.iconEdge, w - (m.micCenterX + m.micHalf), 0.01f)
            // Глобус шире микрофона — центры на разном расстоянии от краёв.
            assertTrue(m.globeHalf > m.micHalf)
            assertTrue(m.globeCenterX > w - m.micCenterX)
        }
        // Замер со скриншота 222 на 1080 px: смайлик 150–265 (центр 207,5), левый край глобуса ~172.
        val shot = KeyMetrics(1080f)
        assertEquals(207.5f, shot.globeCenterX, 1.5f)
        assertEquals(172f, shot.iconEdge, 1.5f)
        assertEquals(1080f - 172f, shot.micCenterX + shot.micHalf, 1.5f)
        // Глобус — круг диаметром значка (41 px на рефе) с линией.
        val ref = KeyMetrics(591f)
        assertEquals(41f, 2 * ref.globeHalf, 3f)
    }

    @Test
    fun sameHeightForAllSheets() {
        val m = KeyMetrics(1080f)
        assertTrue(m.padHeight(true) > m.padHeight(false))
        // Система уже отдала место снизу — полоса значков ниже, но не исчезает.
        assertTrue(m.iconsHeight(200f) > m.iconDiameter)
    }

    @Test
    fun micStripIsAboveTheSwitcherEvenWithALargeBottomInset() {
        val m = KeyMetrics(1272f)
        val density = 3.5f
        val strip = m.iconStrip(true, 44f * density, density)
        assertTrue(strip.bottom - strip.centerY >= 28f * density)
        assertTrue(strip.centerY - m.iconDiameter / 2f > strip.top)
        assertTrue(strip.centerY + m.iconDiameter / 2f < strip.bottom)
        // На широком экране не сжимаем полосу до минимума.
        val wide = KeyMetrics(1440f)
        assertEquals(wide.padHeight(true).toInt(), wide.iconStrip(true, 0f, 3f).bottom)
    }

    @Test
    fun panelSpaceIsReservedOnlyOnceWhenFrameInsetsChange() {
        val m = KeyMetrics(720f)
        val full = m.iconStrip(true, 108f, 2.25f)
        // Рамка может уточнить свой отступ после показа клавиатуры.
        for (reserved in listOf(0, 54, 108)) {
            val strip = m.iconStrip(true, reserved.toFloat(), 2.25f, systemBottom = 108f)
            assertEquals(full.padHeight + 108, strip.padHeight + reserved)
            assertEquals(full.centerY, strip.centerY, 0f)
            assertFalse(strip.hitsMic(m.micCenterX, strip.bottom.toFloat()))
            assertFalse(strip.hitsMic(m.micCenterX, strip.bottom + 1f))
        }
        assertEquals(full, m.iconStrip(true, 108f, 2.25f, systemBottom = 54f))
    }

    @Test
    fun micTargetStaysBetweenEnterAndSystemPanel() {
        for ((w, dp) in listOf(720f to 2.25f, 1080f to 2.75f, 1272f to 3.5f, 1440f to 3f)) {
            val m = KeyMetrics(w)
            for (digits in listOf(false, true)) {
                val keys = Sheets.build(Sheet.LETTERS, Lang.RU, GridOptions(digitsRow = digits))
                val enter = m.rows(keys, digits).last()
                for (nav in listOf(0f, 16f, 32f, 44f, 48f, 64f)) {
                    val strip = m.iconStrip(digits, nav * dp, dp)
                    assertEquals(enter.top + enter.height, strip.top, 0.01f)
                    assertTrue(strip.bottom - strip.top >= 56f * dp)
                    assertTrue(strip.hitsMic(m.micCenterX, strip.centerY))
                    assertTrue(strip.hitsMic(w * 0.625f, strip.top))
                    assertTrue(strip.hitsMic(w - 1, strip.bottom - 1f))
                    assertFalse(strip.hitsMic(w * 0.625f - 1f, strip.centerY))
                    assertFalse(strip.hitsMic(m.globeCenterX, strip.centerY))
                    assertFalse(strip.hitsMic(m.micCenterX, strip.top - 1f))
                    assertFalse(strip.hitsMic(m.micCenterX, strip.bottom.toFloat()))
                }
            }
        }
    }

    @Test
    fun symbolThenSpaceReturnsToLetters() {
        val r = SymbolReturn()
        r.typed(Sheet.SYMBOLS)
        assertTrue(r.space(Sheet.SYMBOLS, numericField = false))
        // Пробел без знака — остаёмся.
        assertFalse(r.space(Sheet.SYMBOLS, numericField = false))
        // В поле для цифр — не возвращаемся.
        r.typed(Sheet.SYMBOLS)
        assertFalse(r.space(Sheet.SYMBOLS, numericField = true))
        // Буква — не знак.
        r.typed(Sheet.LETTERS)
        assertFalse(r.space(Sheet.LETTERS, numericField = false))
    }
}
