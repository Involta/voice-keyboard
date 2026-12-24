package com.involta.voice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.MotionEvent
import android.view.View
import com.involta.voice.words.Explanation
import com.involta.voice.words.DebugTable
import com.involta.voice.words.HelpText
import com.involta.voice.words.Suggester
import com.involta.voice.words.TouchKeys
import kotlin.math.abs

/**
 * Окно отладки подсказок над клавиатурой (тёмная панель): таблица касаний в dp, кандидаты с
 * числами, решение об автозамене; «?» — карточка «Как читать»; шестерёнка — настройки клавиатуры.
 * Закрыть — ✕ или свайп вправо. Только показ: на подсказки не влияет.
 */
@SuppressLint("ViewConstructor")
class DebugPanelView(
    context: Context,
    private val onClose: () -> Unit,
    /** Шестерёнка в шапке (слева от «?») — настройки клавиатуры. */
    private val onSettings: () -> Unit = {},
) : View(context) {
    private val dp = resources.displayMetrics.density

    /** Разбор слова; null — слова ещё нет. */
    var explanation: Explanation? = null
        private set

    /** Подсказки ещё не готовы (словарь открывается) или их нет в этом поле. */
    var note: String? = null
        private set

    /** Почему автозамены здесь нет вообще (настройки, адресная строка); null — она есть. */
    var noAutocorrect: String? = null
        private set

    /** Причина, заметка и разбор — за один раз; не изменились — окно не перестраивается. */
    fun show(noAutocorrect: String?, note: String?, explanation: Explanation?) {
        if (noAutocorrect == this.noAutocorrect && note == this.note && explanation == this.explanation) return
        this.noAutocorrect = noAutocorrect
        this.note = note
        this.explanation = explanation
        rebuild()
    }

    /** Место над клавиатурой, px ([KeyboardFrame]); null — неизвестно. */
    var room: Int? = null
    /** Альбомная: окно — ровно на оставшееся место, при наборе не меняется. */
    var landscape = false

    private var help = false
    private var layout: HelpBlocks? = null

    /** Справка: куски текста ([StaticLayout]) и картинка примера между ними (её высота, px). */
    private inner class HelpBlocks(val width: Int, val items: List<Any>) {
        val height: Int = items.sumOf { if (it is StaticLayout) it.height else (it as Float).toInt() }

        fun draw(c: Canvas) {
            var top = 0f
            for (it in items) {
                c.save(); c.translate(0f, top)
                if (it is StaticLayout) { it.draw(c); top += it.height }
                else { c.translate(0f, PIC_GAP * dp); KeyboardPicture.example(c, width.toFloat(), KeyFont.get(context), com.involta.voice.Volki.typeface(context, com.involta.voice.Volki.Weight.Bold)); top += it as Float }
                c.restore()
            }
        }
    }
    private var scroll = 0f

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BG }
    private val btn = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = 1.8f * resources.displayMetrics.density }
    private val helpText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = com.involta.voice.Volki.typeface(context)
        textSize = 13.5f * resources.displayMetrics.scaledDensity
        color = INK
    }
    private val box = RectF()

    private val pad get() = 12f * dp
    private val btnR get() = 14f * dp
    private fun helpBtn() = RectF(width - pad - 4 * btnR - 8 * dp, pad - 4 * dp, width - pad - 2 * btnR - 8 * dp, pad - 4 * dp + 2 * btnR)
    /** Шестерёнка — в шапке слева от «?», тот же круг: таблицы ниже шапки, ей не мешает. */
    private fun gearBtn() = RectF(width - pad - 6 * btnR - 16 * dp, pad - 4 * dp, width - pad - 4 * btnR - 16 * dp, pad - 4 * dp + 2 * btnR)
    private val gear = GearIcon()
    private fun closeBtn() = RectF(width - pad - 2 * btnR, pad - 4 * dp, width - pad.toFloat(), pad - 4 * dp + 2 * btnR)

    private fun maxHeight() = (resources.displayMetrics.heightPixels * 0.42f).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, com.involta.voice.keys.DebugHeight.of(room, maxHeight(), landscape))
    }

    /** Высота окна от содержимого не зависит (сборка 320): перемерять не нужно, только перерисовать. */
    private fun rebuild() { layout = null; lines = null; scroll = 0f; invalidate() }

    /** Справка «Как читать» (белая карточка). */
    private fun build(w: Int): HelpBlocks? {
        if (w <= 0) return null
        val tw = textWidth(w)
        layout?.let { if (it.width == tw) return it }
        // Картинка — по ширине текста, высота по пропорции (и зазоры сверху и снизу).
        val pic = tw * KeyboardPicture.aspect(com.involta.voice.words.HelpExample.layout, lettersOnly = true) + 2 * PIC_GAP * dp
        val items = helpSpans().map { src ->
            if (src == null) pic else StaticLayout.Builder.obtain(src, 0, src.length, helpText, tw)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.12f).build()
        }
        return HelpBlocks(tw, items).also { layout = it }
    }

    private fun textWidth(w: Int) = (w - 4 * pad).toInt().coerceAtLeast(1)

    // ---- содержимое: таблица касаний, кандидаты, решение ----

    /** Строка окна: высота и как её нарисовать от [top]. */
    private class Line(val height: Float, val draw: (Canvas, Float) -> Unit)

    private enum class Align { LEFT, CENTER }

    /** Ячейка строки: [x] — доля ширины окна (центр столбца или левый край). */
    private class Cell(val text: String, val x: Float, val align: Align = Align.CENTER, val color: Int = WHITE, val bold: Boolean = false)

    private var lines: List<Line>? = null
    private var linesWidth = 0
    private var contentHeight = 0f

    private val mono = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = com.involta.voice.Volki.typeface(context); color = WHITE }
    private val monoBold = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = com.involta.voice.Volki.typeface(context, com.involta.voice.Volki.Weight.Bold); color = WHITE }
    private val rule = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = RULE; strokeWidth = 1f * resources.displayMetrics.density }

    private fun paint(bold: Boolean, color: Int) = (if (bold) monoBold else mono).also { it.color = color }

    private fun autocorrectHere() = noAutocorrect == null

    private fun touchRows(x: Explanation): List<List<Cell>> {
        val head = DebugTable.touchHeader().map { Cell(it.text, it.x, color = BLUE, bold = true) }
        val rows = DebugTable.touches(x, autocorrectHere()).map { r ->
            val color = when { r.changed -> RED; r.miss -> ORANGE; else -> WHITE }
            DebugTable.touchCells(r).map { Cell(it.text, it.x, color = color) }
        }
        return listOf(head) + rows
    }

    private fun candidateRows(x: Explanation): List<List<Cell>> {
        val head = DebugTable.candidateHeader().map { Cell(it.text, it.x, if (it.left) Align.LEFT else Align.CENTER, BLUE, true) }
        // Без строки набранного слова «(набрано)» (сборка 320); лучший — зелёным жирным.
        val rows = DebugTable.candidates(x, autocorrectHere(), withTyped = false).map { r ->
            val color = if (r.winner) GREEN else WHITE
            // Числа — центром ровно под центром заголовка столбца (те же доли, что у заголовка).
            DebugTable.candidateCells(r, WORD_CHARS).map { Cell(it.text, it.x, if (it.left) Align.LEFT else Align.CENTER, color, r.winner) }
        }
        return listOf(head) + rows
    }

    /**
     * Размер шрифта, при котором все ячейки таблиц помещаются в свои столбцы (не больше
     * обычного [TEXT_SP]): ширина столбца — до соседних.
     */
    private fun fitSize(w: Int, tables: List<List<List<Cell>>>): Float {
        val base = TEXT_SP * resources.displayMetrics.scaledDensity
        var k = 1f
        for (t in tables) for (row in t) for ((i, c) in row.withIndex()) {
            val xs = row.map { it.x * w }
            val x = xs[i]
            val prev = if (i > 0) xs[i - 1] else 0f
            val next = if (i + 1 < xs.size) xs[i + 1] else w - pad / 2
            val room = when (c.align) {
                Align.LEFT -> next - x - (if (i + 1 < row.size && row[i + 1].align == Align.CENTER) 0f else 4 * dp)
                Align.CENTER -> 2 * minOf(x - prev, next - x) - 6 * dp
            }
            if (c.align == Align.LEFT && i + 1 < row.size && row[i + 1].align == Align.CENTER) {
                // Слева от столбца по центру: место — до левого края его текста (≈ половина столбца).
                val p = paint(c.bold, c.color).apply { textSize = base }
                val need = p.measureText(c.text) + p.measureText(row[i + 1].text) / 2 + 6 * dp
                if (need > next - x) k = minOf(k, (next - x) / need)
                continue
            }
            val p = paint(c.bold, c.color).apply { textSize = base }
            val m = p.measureText(c.text)
            if (m > room && m > 0f) k = minOf(k, room / m)
        }
        return base * k.coerceAtLeast(0.6f)
    }

    private fun buildLines(w: Int): List<Line> {
        lines?.let { if (linesWidth == w) return it }
        val x = explanation
        val touch = x?.takeIf { it.letters.isNotEmpty() }?.let { touchRows(it) }
        val cands = x?.takeIf { !it.touchesOnly }?.let { candidateRows(it) }
        val size = fitSize(w, listOfNotNull(touch, cands))
        mono.textSize = size
        monoBold.textSize = size
        val lh = size * 1.85f
        val out = ArrayList<Line>()
        fun cells(row: List<Cell>, ruleBelow: Boolean = false) = out.add(Line(lh) { c, top ->
            val base = top + lh / 2 - (mono.descent() + mono.ascent()) / 2
            for (cell in row) {
                val p = paint(cell.bold, cell.color)
                p.textAlign = if (cell.align == Align.CENTER) Paint.Align.CENTER else Paint.Align.LEFT
                c.drawText(cell.text, cell.x * w, base, p)
                p.textAlign = Paint.Align.LEFT
            }
            if (ruleBelow) c.drawLine(pad, top + lh - 1 * dp, w - pad, top + lh - 1 * dp, rule)
        })
        fun gap(h: Float) = out.add(Line(h) { _, _ -> })
        fun para(text: String, color: Int, bold: Boolean = false) {
            val p = TextPaint(paint(bold, color))
            val l = StaticLayout.Builder.obtain(text, 0, text.length, p, (w - 2 * pad).toInt().coerceAtLeast(1)).build()
            out.add(Line(l.height + lh - size * 1.2f) { c, top -> c.save(); c.translate(pad, top + (lh - size * 1.2f) / 2); l.draw(c); c.restore() })
        }
        // Заголовок — слева от кнопок (шестерёнка, «?», «×»); длинный — с многоточием до шестерёнки.
        val title = "Отладка: «${x?.typed?.lowercase().orEmpty()}»"
        out.add(Line(2 * btnR + 8 * dp) { c, top ->
            val p = paint(true, WHITE)
            val room = (w - pad - 6 * btnR - 16 * dp) - pad - 8 * dp
            val t = android.text.TextUtils.ellipsize(title, p, room.coerceAtLeast(0f), android.text.TextUtils.TruncateAt.END).toString()
            c.drawText(t, pad, top + btnR - (p.descent() + p.ascent()) / 2, p)
        })
        note?.let { para(it, GREY) }
        if (touch != null) {
            cells(touch[0], ruleBelow = true)
            for (r in touch.drop(1)) cells(r)
            // Списки букв по касаниям: первая — куда попал палец (жирным), мимо клавиш — жёлтым.
            gap(size * 0.4f)
            cells(listOf(Cell("Буквы по касаниям, dp:", WORD_X, Align.LEFT, BLUE, true)))
            val chosen = DebugTable.touches(x!!, autocorrectHere()).map { it.chosen }
            x.letters.forEachIndexed { i, l -> keysLine(out, w, lh, i + 1, l, chosen.getOrNull(i)) }
        }
        if (x != null && cands != null) {
            gap(size * 0.4f)
            for (r in cands) cells(r)
        }
        if (x != null) {
            // Итог: «Автозамена: да / нет» и условия: ✓ — выполнено, ✕ — из-за чего замены нет.
            val v = DebugTable.verdict(x, noAutocorrect)
            gap(size * 0.4f)
            para(if (v.yes) "Автозамена: да" else "Автозамена: нет", if (v.yes) GREEN else RED, bold = true)
            for (item in v.items) mark(out, w, lh, size, item.ok, item.text)
        }
        linesWidth = w
        contentHeight = out.sumOf { it.height.toDouble() }.toFloat() + 2 * pad
        return out.also { lines = it }
    }

    /**
     * Строка списка касания [n]: «а 0 · в 21 · п 22»; цифра — она сама: «4 → к 3 · е 4». Цвет буквы —
     * по расстоянию ([DebugTable.dpColor]), выбранная буква [chosen] — жирная (нет её в списке — первая).
     */
    private fun keysLine(out: MutableList<Line>, w: Int, lh: Float, n: Int, l: Explanation.Letter, chosen: String?) {
        val head = when {
            l.letter.isDigit() -> "${l.letter} →"
            l.keys.isEmpty() -> l.letter.toString()
            else -> null
        }
        val bold = l.keys.firstOrNull { it.key.toString() == chosen } ?: l.keys.firstOrNull()
        out.add(Line(lh) { c, top ->
            val base = top + lh / 2 - (mono.descent() + mono.ascent()) / 2
            val num = paint(false, WHITE).apply { textAlign = Paint.Align.CENTER }
            c.drawText(n.toString(), TOUCH_X[0] * w, base, num)
            num.textAlign = Paint.Align.LEFT
            var at = LIST_X * w
            if (head != null) { c.drawText(head, at, base, paint(false, WHITE)); at += mono.measureText("$head ") }
            l.keys.forEachIndexed { i, k ->
                if (i > 0) { val d = paint(false, GREY); c.drawText(" · ", at, base, d); at += d.measureText(" · ") }
                val p = paint(k === bold, DebugTable.dpColor(k.dp))
                val s = "${k.key} ${k.dp}"
                c.drawText(s, at, base, p)
                at += p.measureText(s)
            }
        })
    }

    /** Условие: «✓ текст» зелёным или «✕ текст» красным, длинное — с переносом под текст. */
    private fun mark(out: MutableList<Line>, w: Int, lh: Float, size: Float, ok: Boolean, text: String) {
        val color = if (ok) GREEN else RED
        val sign = if (ok) "✓" else "✕"
        val p = TextPaint(paint(false, color))
        val indent = p.measureText("✓  ")
        val l = StaticLayout.Builder.obtain(text, 0, text.length, p, (w - 2 * pad - indent).toInt().coerceAtLeast(1)).build()
        val inset = (lh - size * 1.2f) / 2
        out.add(Line(l.height + lh - size * 1.2f) { c, top ->
            val sp = paint(false, color)
            c.drawText(sign, pad, top + inset - sp.ascent(), sp)
            c.save(); c.translate(pad + indent, top + inset); l.draw(c); c.restore()
        })
    }

    private fun SpannableStringBuilder.head(s: String, color: Int = BLUE_DARK, size: Float = 1.08f): SpannableStringBuilder {
        val start = length
        append(s)
        setSpan(ForegroundColorSpan(color), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(StyleSpan(Typeface.BOLD), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        setSpan(RelativeSizeSpan(size), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return this
    }

    /** «Как читать»: числа — из кода подсказок ([TouchKeys], пороги [Suggester]). */
    /** Справка «Как читать» — общий текст [HelpText] (тот же, что в логе подсказок). */
    private fun helpSpans(): List<CharSequence?> {
        val out = ArrayList<CharSequence?>()
        var sb = SpannableStringBuilder()
        for (p in HelpText.parts(explanation?.candidates?.firstOrNull())) when (p.style) {
            HelpText.Style.PICTURE -> { out.add(sb.trimEnd()); out.add(null); sb = SpannableStringBuilder() }
            HelpText.Style.SUBHEAD -> sb.head(p.text + "\n", INK, 1f)
            HelpText.Style.CAPTION -> {
                val start = sb.length
                sb.append(p.text).append("\n")
                sb.setSpan(ForegroundColorSpan(GREY_DARK), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(0.92f), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            HelpText.Style.TITLE -> sb.head(p.text + "\n", INK, 1.15f)
            HelpText.Style.HEAD -> sb.head(p.text + "\n")
            HelpText.Style.EXAMPLE -> {
                val start = sb.length
                sb.append(p.text).append("\n")
                sb.setSpan(ForegroundColorSpan(GREEN_DARK), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(TypefaceSpan("monospace"), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(StyleSpan(Typeface.BOLD), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            HelpText.Style.TEXT, HelpText.Style.BULLET -> sb.append(p.text).append("\n")
        }
        out.add(sb.trimEnd())
        return out
    }

    // ---- рисование ----

    override fun onDraw(canvas: Canvas) {
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, 14 * dp, 14 * dp, bg)
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        if (help) {
            val l = build(width) ?: return canvas.restore()
            box.set(pad / 2, pad / 2, width - pad / 2, height - pad / 2)
            bg.color = CARD
            canvas.drawRoundRect(box, 12 * dp, 12 * dp, bg)
            bg.color = BG
            canvas.save()
            canvas.clipRect(box)
            canvas.translate(pad * 2, pad * 1.5f - scroll)
            l.draw(canvas)
            canvas.restore()
            drawCross(canvas, closeBtn(), INK, null)
        } else {
            var top = pad - 4 * dp - scroll
            for (line in buildLines(width)) { line.draw(canvas, top); top += line.height }
            drawGearBtn(canvas, gearBtn())
            drawHelp(canvas, helpBtn())
            drawCross(canvas, closeBtn(), WHITE, BTN)
        }
        canvas.restore()
    }

    private fun drawHelp(canvas: Canvas, r: RectF) {
        btn.color = if (help) ACCENT else BTN
        canvas.drawCircle(r.centerX(), r.centerY(), btnR, btn)
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = com.involta.voice.Volki.typeface(context, com.involta.voice.Volki.Weight.Bold); color = WHITE; textSize = 13f * dp }
        canvas.drawText("?", r.centerX(), r.centerY() - (p.descent() + p.ascent()) / 2, p)
    }

    private fun drawGearBtn(canvas: Canvas, r: RectF) {
        btn.color = BTN
        canvas.drawCircle(r.centerX(), r.centerY(), btnR, btn)
        btn.color = WHITE
        gear.draw(canvas, btn, r.centerX(), r.centerY(), btnR * 0.6f)
    }

    private fun drawCross(canvas: Canvas, r: RectF, color: Int, fill: Int?) {
        if (fill != null) { btn.color = fill; canvas.drawCircle(r.centerX(), r.centerY(), btnR, btn) }
        glyph.color = color
        val s = btnR * 0.38f
        canvas.drawLine(r.centerX() - s, r.centerY() - s, r.centerX() + s, r.centerY() + s, glyph)
        canvas.drawLine(r.centerX() + s, r.centerY() - s, r.centerX() - s, r.centerY() + s, glyph)
    }

    // ---- касания: кнопки, прокрутка, свайп вправо ----

    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val slop = 8 * dp
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; lastY = ev.y; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(ev.y - downY) > slop && abs(ev.y - downY) > abs(ev.x - downX)) dragging = true
                if (dragging) {
                    val full = if (help) (layout?.height ?: 0) + 5 * pad else contentHeight + pad
                    val extra = (full - height).coerceAtLeast(0f)
                    scroll = (scroll + lastY - ev.y).coerceIn(0f, extra)
                    invalidate()
                }
                lastY = ev.y
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                when {
                    dx > SWIPE_DP * dp && abs(dx) > 1.5f * abs(dy) -> onClose()
                    dragging -> {}
                    grow(closeBtn()).contains(ev.x, ev.y) -> if (help) toggleHelp() else onClose()
                    !help && grow(helpBtn()).contains(ev.x, ev.y) -> toggleHelp()
                    !help && grow(gearBtn()).contains(ev.x, ev.y) -> onSettings()
                }
            }
        }
        return true
    }

    private fun grow(r: RectF) = RectF(r.left - 8 * dp, r.top - 8 * dp, r.right + 8 * dp, r.bottom + 8 * dp)

    private fun toggleHelp() { help = !help; rebuild() }

    companion object {
        const val SWIPE_DP = 48f
        private val BG = Color.rgb(0x20, 0x21, 0x24)
        private val BTN = Color.rgb(0x3C, 0x3D, 0x41)
        private val WHITE = Color.rgb(0xE8, 0xEA, 0xED)
        private val GREY = Color.rgb(0x9A, 0xA0, 0xA6)
        private val BLUE = Color.rgb(0x8A, 0xB4, 0xF8)
        private val GREEN = Color.rgb(0x81, 0xC9, 0x95)
        private val RED = Color.rgb(0xF2, 0x8B, 0x82)
        private val ORANGE = Color.rgb(0xFD, 0xD6, 0x63)
        private val ACCENT = Color.rgb(0x4C, 0x8B, 0xF5)
        private val CARD = Color.WHITE
        private val INK = Color.rgb(0x20, 0x21, 0x24)
        private val BLUE_DARK = Color.rgb(0x1A, 0x73, 0xE8)
        private val GREEN_DARK = Color.rgb(0x18, 0x80, 0x38)
        private val RULE = Color.rgb(0x3C, 0x40, 0x46)
        private val GREY_DARK = Color.rgb(0x80, 0x86, 0x8B)
        /** Зазор над и под картинкой примера в справке, dp. */
        private const val PIC_GAP = 6f

        /** Обычный размер текста таблиц; на узком экране — меньше, чтобы столбцы поместились. */
        const val TEXT_SP = 12f

        /** Столбцы таблиц — общие с логом подсказок ([DebugTable]). */
        private val TOUCH_X = DebugTable.TOUCH_X
        private const val WORD_X = DebugTable.WORD_X
        private const val WORD_CHARS = 12
        /** Списки букв по касаниям — от этой доли ширины. */
        private const val LIST_X = 0.09f
    }
}
