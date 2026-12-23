package com.involta.voice.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.involta.voice.keys.KeyText
import com.involta.voice.words.DebugWord
import com.involta.voice.words.HelpExample
import com.involta.voice.words.KeyLayout

/**
 * Картинка клавиатуры в тёмной теме (та же разметка, что у настоящей, — [KeyLayout.keys], шрифт
 * клавиш Involta): касания в логе подсказок и пример в справке «Как читать». Рисует в обычный
 * [Canvas] — им пользуются и окно отладки (View), и экраны настроек (Compose).
 */
object KeyboardPicture {
    private const val BG = 0xFF2A2B2E.toInt()
    private const val KEY = 0xFF6B6D70.toInt()
    private const val KEY_DARK = 0xFF46484C.toInt()
    private const val HIT = 0xFF4C8BF5.toInt()
    private const val NEAR = 0xFF34A853.toInt()
    private const val RED = 0xFFE53935.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val INK = 0xFF202124.toInt()

    /** Отношение высоты к ширине: вся клавиатура [layout] или ([lettersOnly]) только ряды букв. */
    fun aspect(layout: KeyLayout, lettersOnly: Boolean = false): Float =
        if (lettersOnly) (HelpExample.lettersBottom - HelpExample.lettersTop) / layout.widthDp else layout.heightDp / layout.widthDp

    /**
     * Клавиши [layout] шириной [width] px от (0, [top]); [fill] — цвет клавиши (null — обычный);
     * [fromDp] — верх картинки в dp (ряды выше не рисуются). Возвращает масштаб px/dp.
     */
    fun keys(c: Canvas, width: Float, layout: KeyLayout, font: Typeface, fromDp: Float = 0f, toDp: Float = Float.MAX_VALUE,
             fill: (Char?) -> Int? = { null }): Float {
        val k = width / layout.widthDp
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        p.color = BG
        c.drawRoundRect(RectF(0f, 0f, width, (minOf(toDp, layout.heightDp) - fromDp) * k), 8f * k, 8f * k, p)
        for (key in layout.keys()) {
            val r = key.rect
            if (r.top < fromDp || r.bottom > toDp) continue
            val left = r.left * k; val top = (r.top - fromDp) * k; val w = (r.right - r.left) * k; val h = (r.bottom - r.top) * k
            val letter = key.label.singleOrNull()?.lowercaseChar()?.takeIf { it.isLetter() }
            if (!key.flat) {
                p.color = fill(letter) ?: if (key.icon || key.label.length > 1) KEY_DARK else KEY
                c.drawRoundRect(RectF(left, top, left + w, top + h), 5f * k, 5f * k, p)
            }
            if (key.label.isEmpty()) continue
            p.color = WHITE
            // Значки — те же формы, что на клавиатуре (не знаки шрифта): ⇧ без Shift — контуром.
            val shape = icon(key.label)
            if (key.icon && shape != null) {
                IconShapes.draw(c, shape, left + w / 2f, top + h / 2f, h / IconShapes.KEY_HEIGHT, p,
                    outline = if (key.label == "⇧") 3.8f /* как SHIFT_OUTLINE_NARROW клавиатуры */ else 0f)
                continue
            }
            val keyH = if (key.flat) h * 1.6f else h
            p.typeface = font
            p.textSize = keyH * when {
                key.label.length > 1 -> KeyText.PAGE_BOTTOM
                key.flat -> KeyText.LETTER * 1.6f
                else -> KeyText.key(key.label)
            }
            p.textSize = KeyText.fit(p.textSize, p.measureText(key.label), w)
            p.color = WHITE
            c.drawText(key.label, left + w / 2f, top + h / 2f - (p.fontMetrics.ascent + p.fontMetrics.descent) / 2f, p)
        }
        return k
    }

    private fun icon(label: String): IconShapes.Shape? = when (label) {
        "⇧", "⇪" -> IconShapes.SHIFT_NARROW
        "⌫" -> IconShapes.ERASE_NARROW
        "↵" -> IconShapes.RETURN
        "✱" -> IconShapes.STAR
        "🌐" -> IconShapes.GLOBE
        "☺" -> IconShapes.SMILE
        else -> null
    }

    /** Клавиатура записи лога с красными пронумерованными точками касаний [dots]. */
    fun touches(c: Canvas, width: Float, layout: KeyLayout, font: Typeface, dots: List<DebugWord.Dot>, bold: Typeface) {
        val k = keys(c, width, layout, font)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = bold; textSize = 8.5f * k }
        for (d in dots) {
            val hit = d.touch.hit ?: continue
            dot(c, hit.x * k, hit.y * k, 6.5f * k, k, p)
            p.color = WHITE
            c.drawText(d.number.toString(), hit.x * k, hit.y * k - (p.fontMetrics.ascent + p.fontMetrics.descent) / 2f, p)
        }
    }

    /**
     * Пример справки: ряды букв, «ц» — синим (попадание), соседи — зелёным, красные линии от
     * точки до ближайшего края каждой клавиши и dp в углу клавиши.
     */
    fun example(c: Canvas, width: Float, font: Typeface, bold: Typeface) {
        val layout = HelpExample.layout
        val marks = HelpExample.marks()
        val top = HelpExample.lettersTop
        val k = keys(c, width, layout, font, top, HelpExample.lettersBottom) { ch ->
            marks.firstOrNull { it.key == ch }?.let { if (it.hit) HIT else NEAR }
        }
        val (px, py) = HelpExample.point
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RED; strokeWidth = 1.3f * k }
        for (m in marks) if (!m.hit || m.dp > 0) c.drawLine(px * k, (py - top) * k, m.edgeX * k, (m.edgeY - top) * k, line)
        val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = bold; textSize = 8f * k }
        for (m in marks) {
            val t = m.dp.toString()
            val bw = badge.measureText(t) + 5f * k; val bh = 11f * k
            val r = RectF(m.rect.right * k - bw - 1.5f * k, (m.rect.top - top) * k + 1.5f * k, m.rect.right * k - 1.5f * k, (m.rect.top - top) * k + 1.5f * k + bh)
            badge.color = WHITE
            c.drawRoundRect(r, 3f * k, 3f * k, badge)
            badge.color = INK
            c.drawText(t, r.centerX(), r.centerY() - (badge.fontMetrics.ascent + badge.fontMetrics.descent) / 2f, badge)
        }
        dot(c, px * k, (py - top) * k, 3.2f * k, k, Paint(Paint.ANTI_ALIAS_FLAG))
    }

    private fun dot(c: Canvas, x: Float, y: Float, radius: Float, k: Float, p: Paint) {
        p.color = WHITE
        c.drawCircle(x, y, radius + 1.2f * k, p)
        p.color = RED
        c.drawCircle(x, y, radius, p)
    }
}
