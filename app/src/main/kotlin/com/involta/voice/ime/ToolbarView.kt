package com.involta.voice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import com.involta.voice.keys.KeyMetrics
import com.involta.voice.words.Suggestions

/**
 * Строка подсказок над клавишами: слева шестерёнка настроек (видна всегда), за ней тонкий
 * разделитель и три серых слова через такие же разделители. Свежий скопированный текст ([clip]) — первой подсказкой; тап — [onClip]. Подсказок
 * нет — строка пустая (только разделители).
 */
@SuppressLint("ViewConstructor")
class ToolbarView(
    context: Context,
    private val onWord: (String) -> Unit,
    private val onClip: () -> Unit,
    /** Свайп по строке: −1 — влево (отменить автозамену), +1 — вправо (окно отладки), как по клавишам. */
    private val onSwipe: (Int) -> Unit = {},
    /** Тап по плашке нейросети ✦ — заменить слово. */
    private val onFix: () -> Unit = {},
) : View(context) {
    private val dp = resources.displayMetrics.density
    var palette: Palette = Palette.system(context)
        set(value) { field = value; invalidate() }

    var suggestions: Suggestions? = null
        set(value) { field = value; invalidate() }

    /** Свежий скопированный текст: первая подсказка. */
    var clip: String? = null
        set(value) { field = value; invalidate() }

    /** Исправление нейросети: правая ячейка — исправленное слово синим жирным со ✦ на голубой плашке. */
    var fix: com.involta.voice.fix.Fix? = null
        set(value) { field = value; invalidate() }

    private fun fixShown(): Boolean = fix != null

    private var pressed = -1
    private var downX = 0f
    private var downY = 0f
    private var swiped = false
    private val wordPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = KeyFont.get(context)
    }
    private val regularFont = KeyFont.get(context)
    private val fixFont = com.involta.voice.Volki.typeface(context, com.involta.voice.Volki.Weight.Bold)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        // Строки подсказок нет ни в портрете, ни в альбомной (сборка 258): слово автозамены — на
        // пробеле, ✦ — плашкой под клавишами.
        setMeasuredDimension(w, 0)
    }

    /** Поле слева и справа от подсказок: как у клавиш (в альбомной — боковые поля). */
    private fun margin(): Float = Landscape.of(resources, width)?.side ?: KeyMetrics(width.toFloat()).margin
    /** Скругление плашки — как у клавиш. */
    private fun radius(): Float = Landscape.of(resources, width)?.keyRadius ?: KeyMetrics(width.toFloat()).keyRadius
    /** Высота клавиши, от которой кегль подсказок (в альбомной — портретная: те же размеры в dp). */
    private fun glyphH(): Float = Landscape.of(resources, width)?.glyphHeight ?: KeyMetrics(width.toFloat()).keyHeight

    /** Три подсказки делят строку поровну. */
    private fun cell(i: Int): RectF {
        val margin = margin()
        val w = (width - 2 * margin) / 3f
        return RectF(margin + i * w, 0f, margin + (i + 1) * w, height.toFloat())
    }

    private fun words(): List<String?> {
        val base = com.involta.voice.words.SuggestionRow.cells(clip, suggestions)
        val f = fix ?: return base
        // Левая и средняя — обычные подсказки (или свежая копия слева); правая — исправление.
        return listOf(base[0], base[1], f.to)
    }

    override fun onDraw(canvas: Canvas) {
        // Фон — панель рамки. Все слова серые, обычным шрифтом; замена, которую сделает пробел, —
        // тёмным на белой плашке (как клавиша); набранное слово при автозамене — в кавычках.
        val ws = words()
        // С исправлением нейросети пробел ставит его: белой плашки автозамены и кавычек нет.
        val shown = if (fixShown()) ws.mapIndexed { i, w -> if (i == FIX_CELL && w != null) "✦ $w" else w }
            else com.involta.voice.words.SuggestionRow.labels(clip, suggestions)
        val plate = !fixShown() && com.involta.voice.words.SuggestionRow.autocorrectInMiddle(suggestions)
        val keyRadius = radius()
        val keyHeight = glyphH()
        val padY = height * 0.12f
        for (i in 0..2) {
            val r = cell(i)
            val onPlate = plate && i == 1
            val onFix = fixShown() && i == FIX_CELL
            if (onFix) {
                paint.style = Paint.Style.FILL
                paint.color = if (i == pressed) FIX_PRESSED else FIX_BG
                box.set(r.left + 3f * dp, r.top + padY, r.right - 3f * dp, r.bottom - padY)
                canvas.drawRoundRect(box, keyRadius, keyRadius, paint)
            } else if ((onPlate || i == pressed) && ws[i] != null) {
                paint.style = Paint.Style.FILL
                paint.color = if (i == pressed) palette.keyPressed else palette.key
                box.set(r.left + 3f * dp, r.top + padY, r.right - 3f * dp, r.bottom - padY)
                canvas.drawRoundRect(box, keyRadius, keyRadius, paint)
            }
            // Разделители — между словами, но не у плашки.
            if (i > 0 && !(plate && (i == 1 || i == 2)) && !(fixShown() && i == FIX_CELL)) {
                paint.color = palette.hint
                paint.alpha = 90
                paint.strokeWidth = 1f * dp
                val half = keyHeight * com.involta.voice.keys.KeyText.DIVIDER / 2f
                canvas.drawLine(r.left, height / 2f - half, r.left, height / 2f + half, paint)
                paint.alpha = 255
            }
            val w = shown[i] ?: continue
            wordPaint.color = when {
                onFix -> FIX_TEXT
                onPlate -> palette.label
                else -> palette.hint
            }
            wordPaint.textSize = keyHeight * com.involta.voice.keys.KeyText.SUGGESTION
            // Исправление нейросети — жирным (Inter Regular, утолщённый системой).
            wordPaint.typeface = if (onFix) fixFont else regularFont
            val oneLine = w.replace('\n', ' ').trim()
            val text = TextUtils.ellipsize(oneLine, wordPaint, r.width() - 12f * dp, TextUtils.TruncateAt.END).toString()
            canvas.drawText(text, r.centerX(), r.centerY() - (wordPaint.descent() + wordPaint.ascent()) / 2f, wordPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; swiped = false
                pressed = (0..2).firstOrNull { cell(it).contains(ev.x, ev.y) && words()[it] != null } ?: -1
                if (pressed >= 0) Haptics.tick(context)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val dir = com.involta.voice.words.RowSwipe.of(ev.x - downX, ev.y - downY, SWIPE_DP * dp)
                if (!swiped && dir != 0) {
                    swiped = true
                    pressed = -1
                    invalidate()
                    onSwipe(dir)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (swiped) return true
                val i = pressed
                pressed = -1
                invalidate()
                if (i < 0 || !cell(i).contains(ev.x, ev.y)) return true
                if (i == 0 && clip != null) onClip()
                else if (i == FIX_CELL && fixShown()) onFix()
                else words()[i]?.let(onWord)
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; invalidate() }
        }
        return true
    }

    private companion object {
        const val SWIPE_DP = 48f
        /** Ячейка исправления нейросети — правая. */
        const val FIX_CELL = 2
        /** Плашка нейросети: светло-синяя, текст синий (как на макете). */
        val FIX_BG = 0xFFDCE8FC.toInt()
        val FIX_PRESSED = 0xFFC2D6F7.toInt()
        val FIX_TEXT = 0xFF1A5FD0.toInt()
    }
}
