package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Font
import java.awt.font.FontRenderContext
import java.io.File

/**
 * Надписи шрифтом Involta: все знаки есть в шрифте, не вылезают за клавишу, высота — как у iPhone.
 * Шрифт — вне репозитория (fonts.lock): нет файла — тест пропускается.
 */
class KeyTextFitCheck {
    private val file = File(System.getenv("VOICELAB_FONTS_DIR") ?: "E:/voicelab/fonts", "involta-keys/Involta-Keys.ttf")
    private val frc = FontRenderContext(null, true, true)

    private fun font(): Font {
        assumeTrue("нет шрифта $file", file.isFile)
        return Font.createFont(Font.TRUETYPE_FONT, file)
    }

    /** Ширина рисунка [text] при кегле [size]. */
    private fun ink(font: Font, text: String, size: Float): Float =
        font.deriveFont(size).createGlyphVector(frc, text).visualBounds.width.toFloat()

    @Test
    fun labelsFitTheirKeys() {
        val font = font()
        val m = KeyMetrics(1080f)
        val h = m.keyHeight
        var worst = 0f
        for (lang in Lang.entries) for (sheet in Sheet.entries) for (upper in listOf(false, true)) {
            val g = Sheets.build(sheet, lang, GridOptions(digitsRow = true))
            val unit = m.unit(g)
            for ((r, row) in g.lines.withIndex()) for (cell in row) {
                val box = cell.span * unit - m.gapX
                val (text, size) = when (val t = cell.tap) {
                    is Tap.Type -> {
                        val label = KeyText.display(t.text).let { if (upper) it.uppercase() else it }
                        label to h * when {
                            cell.flat -> KeyText.LETTER
                            label.length > 1 -> KeyText.MULTI
                            else -> KeyText.key(label)
                        }
                    }
                    is Tap.Page -> t.label to h * KeyText.page(r == g.lines.size - 1)
                    else -> continue
                }
                val fill = ink(font, text, size) / box
                worst = maxOf(worst, fill)
                // Длинные подписи листов ужимаются KeyText.fit; остальные должны влезать сами.
                if (cell.tap !is Tap.Page) assertTrue("$sheet $lang «$text»: ${(fill * 100).toInt()} % ширины клавиши", fill <= KeyText.MAX_FILL + 0.001f)
            }
        }
        println("Самая широкая надпись: ${(worst * 100).toInt()} % клавиши")
    }

    @Test
    fun fontHasEveryKeyGlyph() {
        val font = font()
        for (lang in Lang.entries) for (sheet in Sheet.entries) for (cell in Sheets.build(sheet, lang).lines.flatten()) {
            when (val t = cell.tap) {
                is Tap.Type -> {
                    for (c in KeyText.display(t.text) + t.text.uppercase()) assertTrue("«$c» на клавише", font.canDisplay(c))
                    // Варианты долгого нажатия в обоих регистрах.
                    for (v in t.more - MORE_EMOJI) for (c in v + ShiftLatch.upper(v)) assertTrue("«$c» у «${t.text}»", font.canDisplay(c))
                }
                is Tap.Page -> for (c in t.label) assertTrue("«$c» в «${t.label}»", font.canDisplay(c))
                else -> {}
            }
        }
        for (lang in Lang.entries) for (c in lang.short) assertTrue("«$c» на пробеле", font.canDisplay(c))
    }

    @Test
    fun heightsMatchIphone() {
        val font = font().deriveFont(1000f)
        fun height(s: String) = font.createGlyphVector(frc, s).visualBounds.height.toFloat() / 1000f
        val k = KeyText.IPHONE_KEY
        // Высоты знаков при клавише 119,2 px — как на снимках iPhone.
        assertEquals(42.8f, height("Н") * KeyText.UPPER * k, 0.3f)
        assertEquals(42.8f, height("1") * KeyText.UPPER * k, 0.3f)
        assertEquals(36.6f, height("х") * KeyText.LOWER * k, 0.3f)
        assertEquals(37.7f, height("H") * KeyText.PAGE_BOTTOM * k, 0.3f)
        assertEquals(32.2f, height("1") * KeyText.PAGE_ROW * k, 0.3f)
        assertEquals(19f / 65.5f, height("Н") * KeyText.SUGGESTION, 0.003f)
    }
}
