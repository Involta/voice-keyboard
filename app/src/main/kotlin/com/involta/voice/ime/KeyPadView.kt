package com.involta.voice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import com.involta.voice.keys.Cell
import com.involta.voice.keys.EnterKind
import com.involta.voice.keys.Grid
import com.involta.voice.keys.KeyMetrics
import com.involta.voice.keys.Lang
import com.involta.voice.keys.LandscapeMetrics
import com.involta.voice.keys.LetterCase
import com.involta.voice.keys.Sheet
import com.involta.voice.keys.Tap

/** Куда уходят нажатия клавиатуры. */
interface KeySink {
    fun type(text: String)
    fun erase()
    fun enter()
    fun space()
    /** Курсор в поле на [delta] символов (минус — влево); false — дальше некуда. */
    fun moveCursor(delta: Int): Boolean
    fun shift()
    fun page(tap: Tap.Page)
    /** Глобус: следующий язык. */
    fun globe()
    /** Долгое нажатие на глобус — настройки клавиатуры. */
    fun globeHold()
    /** Смайлик — эмодзи. */
    fun emoji()
    /** Микрофон под клавишами — диктовка. */
    fun mic()
    /**
     * Одним движением: палец с «?123» провели на знак и отпустили — знак [text] вводится,
     * и клавиатура возвращается к листу [back].
     */
    fun slideType(text: String, back: Sheet)
    /**
     * Касание клавиши, которая сейчас будет введена: сдвиг от её центра в ширинах клавиши;
     * [hit] — клавиша и точка в dp (для окна отладки).
     */
    fun keyTouch(dx: Float, dy: Float, hit: com.involta.voice.words.KeyHit? = null) {}
    /**
     * Свайп по клавишам ([com.involta.voice.keys.PadSwipe]): вниз — убрать клавиатуру, влево — отменить
     * последнее действие, вправо — вернуть отменённое. false — ничего не сделано.
     */
    fun swipe(s: com.involta.voice.keys.Swipe): Boolean = false
    /** Есть что вернуть свайпом вправо. */
    val canRedo: Boolean get() = false
    /** Долгое нажатие на «0» — окно отладки. */
    fun debug() {}
    /** Тап по плашке нейросети ✦ между глобусом и микрофоном (портрет). */
    fun fix() {}
    /** Тап по плашке «+ слово»: оставить слово как набрано и добавить в «Словарь» (портрет). */
    fun keepTyped() {}
    /**
     * Свайп-ввод: палец провели по буквам без отрыва ([path] — точки пути в dp от левого
     * верхнего угла поля клавиш). Слово подберёт словарь; слова нет — выполнить [fallback]
     * (отмена, возврат, скрыть клавиатуру) или ничего.
     */
    fun swipeTyped(path: List<com.involta.voice.words.SwipePoint>, fallback: com.involta.voice.keys.Swipe) {}
}

/**
 * Поле клавиш в стиле клавиатуры iPhone: серая панель (фон рамки), все клавиши белые и плоские;
 * под нижним рядом — глобус слева и микрофон справа. Размеры — от ширины ([KeyMetrics]); высота
 * у всех листов одна. Буква вводится при отпускании (или когда следующий палец уже нажал другую
 * клавишу), ⌫ — сразу и с автоповтором, вариант (ё, ъ) — по долгому нажатию.
 */
@SuppressLint("ViewConstructor")
class KeyPadView(context: Context, private val sink: KeySink) : View(context) {
    private val dp = resources.displayMetrics.density

    var palette: Palette = Palette.system(context)
        set(value) { field = value; invalidate() }

    /** Ряд цифр над буквами (высота поля — с ним, на всех листах). */
    var digitsRow = true
        set(value) { if (field != value) { field = value; requestLayout() } }

    /** Место снизу, уже занятое системой (полоса навигации), px: полоса значков ниже на него. */
    var bottomInset = 0f
        set(value) { if (field != value) { field = value; requestLayout() } }

    var micVisible = true
        set(value) { field = value; invalidate() }

    /**
     * Портрет (полосы подсказок нет): слово, которое поставит пробел, — на пробеле вместо языка;
     * null — обычная подпись «РУ»/«A».
     */
    var spaceWord: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Портрет: исправление нейросети — плашка ✦ между глобусом и микрофоном; null — пусто. */
    var fixWord: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Портрет: слово вне словаря — плашка «+ слово» (добавить в «Словарь» и оставить как набрано); null — пусто. */
    var keepWord: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }

    /** Портрет: слово только что добавлено в «Словарь» — недолгая отметка «✓ слово» на месте плашки. */
    var savedWord: String? = null
        set(value) { if (field != value) { field = value; invalidate() } }

    private var grid: Grid? = null
    private var letterCase = LetterCase.LOWER
    private var enterKind = EnterKind.NEW_LINE
    private var spaceLabel = ""

    /** Прямоугольники клавиш, по рядам (с половиной зазора вокруг клавиши). */
    private class Slot(val cell: Cell, val box: RectF, val bottomRow: Boolean = false)
    private var slots: List<List<Slot>> = emptyList()
    private var globeSlot: Slot? = null
    private var micSlot: Slot? = null
    /** Плашка нейросети ✦ (портрет): рамка пересчитывается под слово ([placePills]). */
    private val fixSlot = Slot(Cell(Tap.Blank), RectF())
    /** Плашка «+ слово» рядом с ✦ ([placePills]); тап — в «Словарь». */
    private val keepSlot = Slot(Cell(Tap.Blank), RectF())
    /** Отметка «✓ слово» после добавления ([placePills]); тап ничего не делает. */
    private val savedSlot = Slot(Cell(Tap.Blank), RectF())
    /** Верх полосы глобуса и микрофона. */
    private var stripTop = 0f
    /** Низ пустой полосы над рядами листа знаков (0 — полосы нет): касание там ничего не вводит. */
    private var bandBottom = 0f

    private var metrics = KeyMetrics(resources.displayMetrics.widthPixels.toFloat())
    /** Альбомная клавиатура ([LandscapeMetrics]); null — портретная ([metrics]). */
    private var land: LandscapeMetrics? = Landscape.of(resources, resources.displayMetrics.widthPixels)

    // Размеры, общие для портретной и альбомной: в портрете — [metrics], как всегда.
    private val gapX get() = land?.gapX ?: metrics.gapX
    private val gapY get() = land?.gapY ?: metrics.gapY
    private val keyRadius get() = land?.keyRadius ?: metrics.keyRadius
    /** Высота клавиши, от которой кегли знаков (в альбомной — портретная: знаки тех же размеров). */
    private val glyphH get() = land?.glyphHeight ?: metrics.keyHeight
    private val iconScale get() = land?.iconScale ?: metrics.iconScale

    /** Базовая линия знака: доля [k] высоты клавиши от её верха; в альбомной клавиша ниже — от середины. */
    private fun baseline(box: RectF, k: Float): Float = land?.let { box.centerY() + glyphH * (k - 0.5f) } ?: (box.top + metrics.keyHeight * k)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    // Субпиксельно: место и ширина подписей без округления до целых px (рамки сняты с точностью 0,1 px).
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = KeyFont.get(context)
    }
    private val keyBox = RectF()

    fun show(grid: Grid, case: LetterCase, enter: EnterKind, space: String) {
        this.grid = grid
        letterCase = case
        enterKind = enter
        spaceLabel = space
        placeKeys()
        invalidate()
    }

    /** Высота поля клавиш при ширине [width], px. */
    fun heightFor(width: Int): Int = Landscape.of(resources, width)?.padHeight(digitsRow, bottomInset)?.toInt()
        ?: KeyMetrics(width.toFloat()).padHeight(digitsRow, bottomInset).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, heightFor(w))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        metrics = KeyMetrics(w.toFloat())
        land = Landscape.of(resources, w)
        placeKeys()
    }

    private fun placeKeys() {
        val g = grid ?: return
        if (width == 0) return
        land?.let { placeLandscape(g, it); return }
        val m = metrics
        // Все листы — одной высоты, ряды — на местах рядов букв (над листом знаков — пустая полоса).
        val rows = m.rows(g, digitsRow)
        // Колонка листа: русские буквы — 11 на ширину, остальное — шире; зазор между клавишами один.
        val unit = m.unit(g)
        slots = g.lines.mapIndexed { r, row ->
            var x = m.margin - m.gapX / 2f
            val band = rows[r]
            val last = r == g.lines.size - 1
            row.map { cell ->
                val w = cell.span * unit
                val s = Slot(cell, RectF(x, band.top, x + w, band.top + band.height), last)
                x += w
                s
            }
        }
        val first = rows.firstOrNull()?.top ?: 0f
        bandBottom = if (first > m.gapY) first else 0f
        val top = m.gapY / 2f + m.rowsHeight(digitsRow)
        stripTop = top
        val iconTop = top - m.gapY / 2f + m.iconTopGap
        val d = m.iconDiameter
        globeSlot = Slot(Cell(Tap.Globe), RectF(m.globeCenterX - d / 2f, iconTop, m.globeCenterX + d / 2f, iconTop + d))
        micSlot = Slot(Cell(Tap.Blank), RectF(m.micCenterX - d / 2f, iconTop, m.micCenterX + d / 2f, iconTop + d))
    }

    /**
     * Альбомная: клавиши — по [LandscapeMetrics]; глобус и микрофон — по центру боковых полей на
     * высоте ряда ⇧ … ⌫; строки плашки ✦ нет (264).
     */
    private fun placeLandscape(g: Grid, l: LandscapeMetrics) {
        val keys = l.place(g, digitsRow)
        val last = g.lines.size - 1
        slots = g.lines.indices.map { r ->
            keys.filter { it.row == r }.map { k ->
                Slot(k.cell, RectF(k.left - l.gapX / 2f, k.top - l.gapY / 2f, k.right + l.gapX / 2f, k.bottom + l.gapY / 2f), r == last)
            }
        }
        val first = keys.minOfOrNull { it.top } ?: 0f
        bandBottom = if (first - l.top > l.gapY) first - l.gapY / 2f else 0f
        stripTop = l.rowsBottom(digitsRow) + l.gapY / 2f
        val cy = l.iconCenterY(digitsRow)
        val d = l.iconDiameter
        globeSlot = Slot(Cell(Tap.Globe), RectF(l.globeCenterX - d / 2f, cy - d / 2f, l.globeCenterX + d / 2f, cy + d / 2f))
        micSlot = Slot(Cell(Tap.Blank), RectF(l.micCenterX - d / 2f, cy - d / 2f, l.micCenterX + d / 2f, cy + d / 2f))
    }

    // ---- рисование ----

    override fun onDraw(canvas: Canvas) {
        // Фон — панель рамки (серая, со скруглёнными верхними углами).
        val p = palette
        val m = metrics
        // Открыта строка долгого нажатия: у клавиш, которые её подложка задевает, подписи нет —
        // иначе по краям строки торчат половинки соседних знаков. Сами клавиши остаются.
        val plate = chooserPlate()
        for (row in slots) for (s in row) {
            val tap = s.cell.tap
            if (tap == Tap.Blank) continue
            keyBox.set(s.box.left + gapX / 2f, s.box.top + gapY / 2f, s.box.right - gapX / 2f, s.box.bottom - gapY / 2f)
            val hidden = plate != null && RectF.intersects(plate, keyBox)
            // Цифрой ведут курсор — она не нажата: выделения нет.
            val pressed = pointers.values.any { it.slot === s && it.drag?.active != true || it.hover === s }
            if (s.cell.flat) {
                // Плоская клавиша (ряд цифр): только символ; при нажатии — круглая подложка.
                if (pressed) {
                    val d = minOf(keyBox.width(), keyBox.height())
                    keyBox.set(keyBox.centerX() - d / 2f, keyBox.centerY() - d / 2f, keyBox.centerX() + d / 2f, keyBox.centerY() + d / 2f)
                    fill.color = p.keyPressed
                    canvas.drawRoundRect(keyBox, d / 2f, d / 2f, fill)
                }
                if (!hidden) drawLabel(canvas, s, keyBox, p)
                continue
            }
            fill.color = if (pressed) p.keyPressed else p.key
            canvas.drawRoundRect(keyBox, keyRadius, keyRadius, fill)
            if (!hidden) drawLabel(canvas, s, keyBox, p)
        }
        drawStrip(canvas, p)
        drawSwipeTrail(canvas, p)
        drawDebugTouches(canvas)
        if (overlayHost == null) drawChooser(canvas, p)
    }

    /** Окно клавиатуры, которое рисует строку долгого нажатия поверх себя ([drawOverlay]). */
    var overlayHost: KeyboardFrame? = null

    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    /** След пальца при свайп-вводе: линия по пути от начала до пальца. */
    private fun drawSwipeTrail(canvas: Canvas, p: Palette) {
        for (t in pointers.values) {
            val path = t.path ?: continue
            if (path.size < 2) continue
            trail.color = p.accent
            trail.alpha = 170
            trail.strokeWidth = 4.5f * dp
            var px = path[0].x * dp
            var py = path[0].y * dp
            for (i in 1 until path.size) {
                val nx = path[i].x * dp
                val ny = path[i].y * dp
                canvas.drawLine(px, py, nx, ny, trail)
                px = nx
                py = ny
            }
        }
    }

    /** Строка долгого нажатия; [canvas] — в координатах клавиш, рисовать можно и выше них. */
    fun drawOverlay(canvas: Canvas) = drawChooser(canvas, palette)

    private fun redrawChooser() {
        invalidate()
        overlayHost?.invalidate()
    }

    /**
     * Окно отладки подсказок открыто: красная точка с номером на каждом касании букв слова.
     */
    var debugTouches: List<com.involta.voice.words.DebugWord.Dot> = emptyList()
        set(value) { field = value; invalidate() }

    private val debugText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = com.involta.voice.Volki.typeface(context, com.involta.voice.Volki.Weight.Bold)
        color = android.graphics.Color.WHITE
    }

    private fun drawDebugTouches(canvas: Canvas) {
        if (debugTouches.isEmpty()) return
        val red = android.graphics.Color.rgb(0xE5, 0x39, 0x35)
        for (d in debugTouches) {
            val t = d.touch
            // Точка — там, куда пришёл палец (dp от левого верхнего угла клавиатуры): у букв,
            // цифр и знаков одинаково. Старые касания без точки — от середины клавиши.
            val h = t.hit
            val x: Float
            val y: Float
            if (h != null) { x = h.x * dp; y = h.y * dp }
            else {
                val key = com.involta.voice.words.TouchKeys.base(d.letter)
                val slot = slots.asSequence().flatten().firstOrNull { s ->
                    (s.cell.tap as? Tap.Type)?.text?.lowercase() == key.toString()
                } ?: continue
                val b = slot.box
                x = b.centerX() + t.dx * b.width()
                y = b.centerY() + t.dy * b.width()
            }
            // Одна красная точка с номером — там, куда пришёл палец.
            fill.color = red
            canvas.drawCircle(x, y, 6.5f * dp, fill)
            fill.color = android.graphics.Color.WHITE
            fill.style = Paint.Style.STROKE
            fill.strokeWidth = 1f * dp
            canvas.drawCircle(x, y, 6.5f * dp, fill)
            fill.style = Paint.Style.FILL
            debugText.textSize = 8.5f * dp
            canvas.drawText(d.number.toString(), x, y - (debugText.descent() + debugText.ascent()) / 2f, debugText)
        }
    }

    private val fixText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(KeyFont.get(context), Typeface.BOLD)
        color = FIX_TEXT
    }
    private var fixShown: String? = null
    private var keepShown: String? = null
    private var savedShown: String? = null

    /** Текст плашки, обрезанный многоточием по ширине [maxWidth]; кегль уже выставлен в [fixText]. */
    private fun ellipsize(text: String, maxWidth: Float): String =
        android.text.TextUtils.ellipsize(text, android.text.TextPaint(fixText), maxWidth, android.text.TextUtils.TruncateAt.END).toString()

    /**
     * Плашки в полосе между глобусом и микрофоном (портрет): ✦ — исправление нейросети, «+ слово» —
     * оставить слово вне словаря и добавить в «Словарь», «✓ слово» — оно добавлено. Одна плашка —
     * по центру, две — рядом (слева «+ слово», справа ✦); обе ужимаются под место.
     * false — плашек нет (альбомная — полосы нет, 264; или показывать нечего).
     */
    private fun placePills(): Boolean {
        val g = globeSlot
        val keep = keepWord
        val saved = savedWord
        val fix = fixWord
        if (land != null || g == null || (keep == null && saved == null && fix == null)) {
            fixShown = null; keepShown = null; savedShown = null
            return false
        }
        val m = metrics
        val h = m.keyHeight * FIX_HEIGHT
        val base = glyphH * com.involta.voice.keys.KeyText.SUGGESTION
        val cy = g.box.centerY() + GLOBE_DY * iconScale
        val top = cy - h / 2f
        val maxW = (m.micCenterX - m.globeCenterX) - 2f * m.iconDiameter
        val padX = h * 0.55f
        val leftLabel = when {
            keep != null -> KEEP_PREFIX + keep
            saved != null -> SAVED_PREFIX + saved
            else -> null
        }
        fixText.textSize = base
        if (leftLabel == null) {
            val label = ellipsize("✦ $fix", maxW - 2 * padX)
            val w = fixText.measureText(label) + 2 * padX
            fixSlot.box.set(width / 2f - w / 2f, top, width / 2f + w / 2f, top + h)
            fixShown = label; keepShown = null; savedShown = null
            return true
        }
        if (fix == null) {
            val label = ellipsize(leftLabel, maxW - 2 * padX)
            val w = fixText.measureText(label) + 2 * padX
            val box = if (keep == null) savedSlot.box else keepSlot.box
            box.set(width / 2f - w / 2f, top, width / 2f + w / 2f, top + h)
            keepShown = if (keep != null) label else null
            savedShown = if (keep == null) label else null
            fixShown = null
            return true
        }
        // Две плашки рядом: слева слово (в «Словарь»), справа ✦. Не влезают — слово слева
        // обрезается (✦ остаётся целым); совсем мало места — обе ужимаются.
        val rightLabel = "✦ $fix"
        var size = base
        var pad = padX
        var gap = h * 0.22f
        fun rawW(label: String, sz: Float, pd: Float): Float {
            fixText.textSize = sz
            return fixText.measureText(label) + 2 * pd
        }
        val w1base = rawW(leftLabel, base, padX)
        val w2base = rawW(rightLabel, base, padX)
        var w1 = w1base
        var w2 = w2base
        if (w1base + gap + w2base > maxW) {
            val rest = maxW - gap - w2base
            if (rest >= maxW * 0.42f) {
                w1 = rest
            } else {
                val k = maxW / (w1base + gap + w2base)
                size = base * k; pad = padX * k; gap *= k
                w1 = rawW(leftLabel, size, pad); w2 = rawW(rightLabel, size, pad)
            }
        }
        val total = w1 + gap + w2
        val left = (width - total) / 2f
        fixText.textSize = size
        keepShown = ellipsize(leftLabel, (w1 - 2 * pad).coerceAtLeast(1f))
        savedShown = null
        fixShown = ellipsize(rightLabel, (w2 - 2 * pad).coerceAtLeast(1f))
        keepSlot.box.set(left, top, left + w1, top + h)
        fixSlot.box.set(left + w1 + gap, top, left + total, top + h)
        return true
    }

    /** Глобус и микрофон под клавишами: серые контуры; нажатый — с круглой подложкой. */
    private fun drawStrip(canvas: Canvas, p: Palette) {
        if (placePills()) {
            keepShown?.let { label ->
                val b = keepSlot.box
                fill.color = if (pointers.values.any { it.slot === keepSlot }) p.keyPressed else p.key
                canvas.drawRoundRect(b, b.height() / 2f, b.height() / 2f, fill)
                fixText.color = p.label
                canvas.drawText(label, b.centerX(), b.centerY() - (fixText.descent() + fixText.ascent()) / 2f, fixText)
            }
            savedShown?.let { label ->
                val b = savedSlot.box
                fill.color = p.key
                canvas.drawRoundRect(b, b.height() / 2f, b.height() / 2f, fill)
                fixText.color = p.label
                canvas.drawText(label, b.centerX(), b.centerY() - (fixText.descent() + fixText.ascent()) / 2f, fixText)
            }
            fixShown?.let { label ->
                val b = fixSlot.box
                fill.color = if (pointers.values.any { it.slot === fixSlot }) FIX_PRESSED else FIX_BG
                canvas.drawRoundRect(b, b.height() / 2f, b.height() / 2f, fill)
                fixText.color = FIX_TEXT
                canvas.drawText(label, b.centerX(), b.centerY() - (fixText.descent() + fixText.ascent()) / 2f, fixText)
            }
        }
        for (s in listOfNotNull(globeSlot, micSlot.takeIf { micVisible })) {
            val b = s.box
            if (pointers.values.any { it.slot === s }) {
                fill.color = p.keyPressed
                canvas.drawCircle(b.centerX(), b.centerY(), b.width() * 0.75f, fill)
            }
            // Формы и толщины линий — как у iPhone ([IconShapes]); центр — по краю значка (13 %).
            // По высоте — как у iPhone: глобус выше центра полосы на 3,3 px, микрофон — на 7,3.
            fill.color = p.icon
            if (s === globeSlot) drawIcon(canvas, IconShapes.GLOBE, b, 0f, GLOBE_DY) else drawIcon(canvas, IconShapes.MIC, b, 0f, MIC_DY)
        }
    }

    /**
     * Строка вариантов долгого нажатия: над клавишей, выбранный — цветом акцента. Знаки — Involta
     * кеглем своей группы на общей базовой линии строки; рисунок знака — по центру ячейки.
     */
    private fun drawChooser(canvas: Canvas, p: Palette) {
        val c = chooser ?: return
        val radius = keyRadius
        keyBox.set(chooserPlate() ?: return)
        val pad = CHOOSER_PAD * dp
        fill.color = p.key
        canvas.drawRoundRect(keyBox, radius + pad, radius + pad, fill)
        val h = glyphH
        val shown = c.options.map { if (letterCase == LetterCase.LOWER) it else com.involta.voice.keys.ShiftLatch.upper(it) }
        val align = text.textAlign
        val face = text.typeface
        text.textAlign = Paint.Align.LEFT
        for ((i, b) in c.boxes.withIndex()) {
            val selected = i == c.selected
            if (selected) {
                fill.color = p.accent
                canvas.drawRoundRect(b, radius, radius, fill)
            }
            text.color = if (selected) p.onAccent else p.label
            text.typeface = KeyFont.forText(context, shown[i])  // запасной путь: Inter не подключился к Volki
            text.textSize = h * com.involta.voice.keys.KeyText.key(shown[i])
            text.getTextBounds(shown[i], 0, shown[i].length, inkBounds)
            canvas.drawText(shown[i], b.centerX() - inkBounds.exactCenterX(), baseline(b, com.involta.voice.keys.KeyText.BASELINE), text)
        }
        text.textAlign = align
        text.typeface = face
    }

    private val inkBounds = android.graphics.Rect()

    /** Подложка строки долгого нажатия (ячейки с полями [CHOOSER_PAD]); null — строка закрыта. */
    private fun chooserPlate(): RectF? {
        val c = chooser ?: return null
        val pad = CHOOSER_PAD * dp
        return RectF(c.boxes.first().left - pad, c.boxes.first().top - pad, c.boxes.last().right + pad, c.boxes.first().bottom + pad)
    }

    /** Выбор варианта долгого нажатия: [options] в [boxes], палец двигает [selected]; -1 — палец ушёл со строки. */
    private class Chooser(val touch: Touch, val options: List<String>, val boxes: List<RectF>) {
        var selected = 0
    }
    private var chooser: Chooser? = null

    private fun openChooser(t: Touch, options: List<String>) {
        val key = t.slot.box
        val m = metrics
        val l = land
        // В альбомной ячейка строки — шириной с клавишу (клавиши шире портретных).
        val w = if (l != null) key.width() else m.keyWidth + m.gapX
        val h = key.height() - gapY
        val total = w * options.size
        // По центру над клавишей, не за краями клавиатуры; по высоте — над клавишей.
        // У края экрана строка сдвигается внутрь, как у iPhone; подложка (CHOOSER_PAD) — тоже на экране.
        val edge = maxOf(l?.side ?: m.margin, CHOOSER_PAD * dp + dp)
        val left = (key.centerX() - total / 2f).coerceIn(edge, maxOf(edge, width - edge - total))
        // Над клавишей; выше клавиш — поверх строки подсказок, но не выше окна клавиатуры.
        val ceiling = -(overlayHost?.padTop() ?: 0f) + CHOOSER_PAD * dp + dp
        val top = (key.top + gapY / 2f - h - gapY).coerceAtLeast(ceiling)
        chooser = Chooser(t, options, options.indices.map { RectF(left + it * w, top, left + (it + 1) * w, top + h) })
        // Сначала выбран вариант над пальцем (у крайних клавиш строка сдвинута).
        chooser?.selected = options.indices.minByOrNull { kotlin.math.abs(left + (it + 0.5f) * w - key.centerX()) } ?: 0
        redrawChooser()
    }

    private fun moveChooser(x: Float, y: Float) {
        val c = chooser ?: return
        // Палец — на строке или на своей клавише под ней (с запасом в полклавиши); дальше — ничего.
        val first = c.boxes.first()
        val last = c.boxes.last()
        val key = c.touch.slot.box
        val pad = first.width() / 2f
        val inside = x >= minOf(first.left, key.left) - pad && x <= maxOf(last.right, key.right) + pad &&
            y >= first.top - first.height() / 2f && y <= key.bottom + pad
        val i = if (!inside) -1 else c.boxes.indexOfFirst { x < it.right }.let { if (it < 0) c.boxes.size - 1 else it }
        if (i != c.selected) { c.selected = i; redrawChooser() }
    }

    private fun letterSize() = glyphH * com.involta.voice.keys.KeyText.LETTER

    /** Значок [shape] по центру клавиши [box] со сдвигом ([dx], [dy]) px при высоте клавиши 119,2. */
    private fun drawIcon(canvas: Canvas, shape: IconShapes.Shape, box: RectF, dx: Float, dy: Float, outline: Float = 0f) {
        val k = iconScale
        IconShapes.draw(canvas, shape, box.centerX() + dx * k, box.centerY() + dy * k, k, fill, outline)
    }

    private fun drawLabel(canvas: Canvas, slot: Slot, box: RectF, p: Palette) {
        val tap = slot.cell.tap
        val h = glyphH
        val kt = com.involta.voice.keys.KeyText
        val sheet = grid?.sheet ?: Sheet.LETTERS
        // ⇧ и ⌫ узкие на русских буквах (клавиша ~76 px при ширине 1080), широкие — на остальных.
        // В альбомной все клавиши шире: узкие — так же, на русских буквах.
        val narrow = if (land != null) grid?.lang == Lang.RU && sheet == Sheet.LETTERS else box.width() < width * NARROW_KEY
        fill.color = p.label
        text.color = p.label
        when (tap) {
            is Tap.Type -> {
                val label = kt.display(tap.text)
                val shown = if (letterCase == LetterCase.LOWER) label else label.uppercase()
                if (!slot.cell.flat && shown.length == 1) {
                    // Знак на клавише: кегль и базовая линия — по снимкам iPhone, по x — по ширине знака.
                    text.textSize = h * kt.key(shown)
                    canvas.drawText(shown, box.centerX(), baseline(box, kt.BASELINE), text)
                    return
                }
                text.textSize = if (shown.length > 1) h * kt.MULTI else letterSize()
                canvas.drawText(shown, box.centerX(), box.centerY() - (text.descent() + text.ascent()) / 2f, text)
            }
            is Tap.Page -> {
                // Лист букв: звёздочка вместо «123»; по высоте — как ↵ (центр значка на той же линии).
                if (tap.star) { drawIcon(canvas, IconShapes.STAR, box, 0f, -3.1f); return }
                text.textSize = h * kt.page(slot.bottomRow)
                text.textSize = kt.fit(text.textSize, text.measureText(tap.label), box.width())
                canvas.drawText(tap.label, box.centerX(), baseline(box, kt.pageBaseline(slot.bottomRow)), text)
            }
            Tap.Space -> {
                // В правом нижнем углу — язык («РУ», «A»), светлым и узким, как у iPhone; и при слове
                // автозамены тоже (сборка 260).
                var labelLeft: Float? = null
                if (spaceLabel.isNotEmpty()) {
                    text.color = p.spaceLang
                    text.textSize = h * kt.LANG
                    text.textAlign = Paint.Align.LEFT
                    text.getTextBounds(spaceLabel, 0, spaceLabel.length, inkBounds)
                    // Правый край рисунка — у правого края пробела, как у iPhone.
                    val x = box.right - h * kt.LANG_RIGHT - inkBounds.right
                    canvas.drawText(spaceLabel, x, box.bottom - h * kt.LANG_BOTTOM, text)
                    text.textAlign = Paint.Align.CENTER
                    labelLeft = x + inkBounds.left
                }
                // Слово автозамены — тем же шрифтом, темнее подписи языка: по центру пробела, а длинное —
                // до метки языка, обрезанное «…» ([com.involta.voice.keys.SpaceText]).
                val word = spaceWord ?: return
                text.color = p.hint
                text.textSize = h * kt.SUGGESTION
                val place = com.involta.voice.keys.SpaceText.word(word, box.left, box.right, labelLeft,
                    SPACE_WORD_PAD_DP * dp, SPACE_WORD_GAP_DP * dp) { text.measureText(it) }
                canvas.drawText(place.text, place.centerX, box.centerY() - (text.descent() + text.ascent()) / 2f, text)
            }
            Tap.Shift -> {
                val shape = if (narrow) IconShapes.SHIFT_NARROW else IconShapes.SHIFT_WIDE
                val dx = if (narrow) 0.6f else -1.2f
                val dy = if (narrow) 0.6f else 1.8f
                // Без Shift — контур стрелки, с Shift — заливка, Caps Lock — ещё и черта снизу.
                drawIcon(canvas, shape, box, dx, dy, outline = if (letterCase != LetterCase.LOWER) 0f else if (narrow) SHIFT_OUTLINE_NARROW else SHIFT_OUTLINE_WIDE)
                if (letterCase == LetterCase.UPPER_LOCKED) {
                    val k = iconScale
                    val b = shape.bounds
                    val cx = box.centerX() + (dx + b.centerX()) * k
                    val top = box.centerY() + (dy + b.bottom + 3.5f) * k
                    canvas.drawRect(cx - b.width() * 0.25f * k, top, cx + b.width() * 0.25f * k, top + 3.5f * k, fill)
                }
            }
            Tap.Erase -> if (narrow) drawIcon(canvas, IconShapes.ERASE_NARROW, box, -1.2f, 1.2f)
                else drawIcon(canvas, IconShapes.ERASE_WIDE, box, 1.1f, 1.8f)
            Tap.Enter -> if (enterKind == EnterKind.NEW_LINE) drawIcon(canvas, IconShapes.RETURN, box, 0.8f, -2.9f)
                else Glyphs.draw(canvas, Glyphs.enterPath(enterKind), box, h * kt.ENTER_ICON, fill)
            Tap.Emoji -> drawIcon(canvas, IconShapes.SMILE, box, 0.85f, -2.9f)
            Tap.Globe -> drawIcon(canvas, IconShapes.GLOBE, box, 0f, 0f)
            Tap.Blank -> {}
        }
    }

    // ---- касания ----

    private class Touch(val slot: Slot, val x: Float, val y: Float) {
        var done = false
        /** Свайп вправо ничего не вернул — для этого нажатия он уже не жест. */
        var noRedo = false
        /** Цифра: палец вбок ведёт курсор. */
        var drag: com.involta.voice.keys.DigitDrag? = null
        /** Нажат переключатель листа: палец может провести на знак нового листа ([hover]). */
        var slideFrom: Sheet? = null
        var hover: Slot? = null
        /** Свайп-ввод с буквы: путь пальца (dp от левого верхнего угла поля); null — не с буквы. */
        var path: ArrayList<com.involta.voice.words.SwipePoint>? = null
        /** Палец ушёл на другую букву — это свайп по буквам, а не нажатие. */
        var crossed = false
    }

    private val pointers = HashMap<Int, Touch>()
    private val timers = Handler(Looper.getMainLooper())
    private var longPressFor: Touch? = null
    private var repeatFor: Touch? = null

    private val longPress = Runnable {
        val t = longPressFor ?: return@Runnable
        if (t.done) return@Runnable
        val tap = t.slot.cell.tap
        if (tap == Tap.Globe) {
            t.done = true
            buzz()
            sink.globeHold()
            return@Runnable
        }
        if (tap is Tap.Type && tap.holdDebug) {
            t.done = true
            buzz()
            invalidate()
            sink.debug()
            return@Runnable
        }
        if (tap is Tap.Type && tap.more.isNotEmpty()) {
            t.done = true
            buzz()
            openChooser(t, tap.more)
        }
    }

    private val repeatErase = object : Runnable {
        override fun run() {
            val t = repeatFor ?: return
            if (pointers.values.none { it === t }) return
            sink.erase()
            timers.postDelayed(this, ERASE_REPEAT_MS)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = ev.actionIndex
                val slot = slotAt(ev.getX(i), ev.getY(i)) ?: return true
                // Быстрый набор: следующий палец нажал — предыдущая буква вводится сразу.
                for (t in pointers.values) if (!t.done && t.slot.cell.tap is Tap.Type) {
                    t.done = true
                    if (t.path == null || !t.crossed) release(t)
                }
                val t = Touch(slot, ev.getX(i), ev.getY(i))
                val tap = slot.cell.tap
                if (grid?.sheet == Sheet.LETTERS && tap is Tap.Type && tap.text.length == 1 && tap.text[0].isLetter()) {
                    t.path = ArrayList<com.involta.voice.words.SwipePoint>().also { it.add(swipePoint(ev.getX(i), ev.getY(i), ev.eventTime)) }
                }
                pointers[ev.getPointerId(i)] = t
                press(t, ev.getX(i))
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until ev.pointerCount) {
                    val t = pointers[ev.getPointerId(i)] ?: continue
                    if (t.path != null && !t.done) {
                        // Свайп-ввод: копим путь и следим, ушёл ли палец на другую букву.
                        val x = ev.getX(i)
                        val y = ev.getY(i)
                        addSwipePoint(t, x, y, ev.eventTime)
                        if (!t.crossed) {
                            val h = slotAt(x, y)?.cell?.tap as? Tap.Type
                            if (h != null && h.text.length == 1 && h.text[0].isLetter() && h !== t.slot.cell.tap) {
                                t.crossed = true
                            }
                        }
                        // Палец повели — долгое нажатие (варианты буквы) уже не срабатывает.
                        if (t === longPressFor && kotlin.math.abs(x - t.x) + kotlin.math.abs(y - t.y) > HOLD_SLOP_DP * dp) {
                            timers.removeCallbacks(longPress)
                            longPressFor = null
                        }
                        invalidate()
                        continue
                    }
                    t.drag?.let { d ->
                        if (t.done && !d.active) return@let
                        val steps = d.move(ev.getX(i), ev.getY(i) - t.y)
                        // Повели вбок — цифра не вводится, долгое нажатие («0») не срабатывает.
                        if (d.active && !t.done) { t.done = true; invalidate() }
                        if (t === longPressFor && kotlin.math.abs(ev.getX(i) - t.x) > HOLD_SLOP_DP * dp) { timers.removeCallbacks(longPress); longPressFor = null }
                        // По символу за шаг; вибрация — только если курсор сдвинулся.
                        repeat(kotlin.math.abs(steps)) { if (sink.moveCursor(if (steps > 0) 1 else -1)) buzz() }
                    }
                    if (swiped(t, ev.getX(i), ev.getY(i))) {
                        pointers.remove(ev.getPointerId(i))
                        continue
                    }
                    if (t.slideFrom != null) {
                        val h = slotAt(ev.getX(i), ev.getY(i))?.takeIf { it.cell.tap is Tap.Type }
                        if (h !== t.hover) { t.hover = h; invalidate() }
                    }
                }
                val c = chooser
                if (c != null) {
                    for (i in 0 until ev.pointerCount) if (pointers[ev.getPointerId(i)] === c.touch) moveChooser(ev.getX(i), ev.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val upX = ev.getX(ev.actionIndex)
                val upY = ev.getY(ev.actionIndex)
                val t = pointers.remove(ev.getPointerId(ev.actionIndex))
                // Свайп-ввод: палец провели по буквам и отпустили — слово подберёт словарь.
                if (t != null && t.path != null && !t.done) {
                    addSwipePoint(t, upX, upY, ev.eventTime)
                    if (t.crossed) {
                        finishLetterPath(t, upX, upY)
                        t.done = true
                    }
                }
                // Резкий жест по цифрам может прийти без движений между нажатием и отпусканием — тоже не цифра.
                val d = t?.drag
                if (t != null && d != null && !t.done) {
                    d.move(upX, upY - t.y)
                    if (d.up()) t.done = true
                }
                // Так же и резкий свайп по клавишам: жест, а не буква.
                if (t != null && t.slideFrom == null) swiped(t, upX, upY)
                val c = chooser
                if (c != null && t === c.touch) {
                    chooser = null
                    overlayHost?.invalidate()
                    val pick = c.options.getOrNull(c.selected)
                    if (pick != null) sink.type(pick)
                }
                // С переключателя листа провели на знак — знак и назад.
                val from = t?.slideFrom
                val hover = t?.hover?.cell?.tap as? Tap.Type
                if (from != null && hover != null) sink.slideType(hover.text, from)
                if (t != null && !t.done) { t.done = true; release(t) }
                if (t === longPressFor) { timers.removeCallbacks(longPress); longPressFor = null }
                if (t === repeatFor) { timers.removeCallbacks(repeatErase); repeatFor = null }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                pointers.clear()
                if (chooser != null) { chooser = null; overlayHost?.invalidate() }
                timers.removeCallbacks(longPress)
                timers.removeCallbacks(repeatErase)
                longPressFor = null
                repeatFor = null
                invalidate()
            }
        }
        return true
    }

    /**
     * Свайп вниз, влево или вправо с клавиши [t], палец сейчас в ([x], [y]): нажатие отменяется (буква не
     * печатается, поп-ап гаснет). Вернуть не вышло (текст поля уже другой) — вправо не жест.
     */
    private fun swiped(t: Touch, x: Float, y: Float): Boolean {
        if (t.done) return false
        val sw = com.involta.voice.keys.PadSwipe.of(x - t.x, y - t.y, dp, t.slot.cell.tap, chooser != null,
            redo = !t.noRedo && sink.canRedo)
        if (sw == com.involta.voice.keys.Swipe.NONE) return false
        val made = sink.swipe(sw)
        if (sw == com.involta.voice.keys.Swipe.RIGHT && !made) { t.noRedo = true; return false }
        t.done = true
        if (t === longPressFor) { timers.removeCallbacks(longPress); longPressFor = null }
        invalidate()
        return true
    }

    private fun swipePoint(x: Float, y: Float, time: Long) = com.involta.voice.words.SwipePoint(x / dp, y / dp, time)

    /** Копит точки пути свайпа: ближе [SWIPE_MIN_DP] — дрожание пальца, не движение. */
    private fun addSwipePoint(t: Touch, x: Float, y: Float, time: Long) {
        val path = t.path ?: return
        val p = swipePoint(x, y, time)
        val last = path[path.size - 1]
        val dx = p.x - last.x
        val dy = p.y - last.y
        if (dx * dx + dy * dy >= SWIPE_MIN_DP * SWIPE_MIN_DP) path.add(p)
    }

    /**
     * Палец отпущен после свайпа по буквам: слово подберёт словарь ([KeySink.swipeTyped]), а если
     * слова нет — [fallback] (отмена, возврат, скрыть). Вниз за пределы букв — скрыть сразу.
     */
    private fun finishLetterPath(t: Touch, x: Float, y: Float) {
        val path = t.path ?: return
        val sw = com.involta.voice.keys.PadSwipe.of(x - t.x, y - t.y, dp, t.slot.cell.tap, chooser != null,
            redo = !t.noRedo && sink.canRedo)
        val end = slotAt(x, y)?.cell?.tap as? Tap.Type
        val endLetter = end != null && end.text.length == 1 && end.text[0].isLetter()
        if (sw == com.involta.voice.keys.Swipe.DOWN && !endLetter) { sink.swipe(sw); return }
        if (path.size >= 2) sink.swipeTyped(path, sw) else if (sw != com.involta.voice.keys.Swipe.NONE) sink.swipe(sw)
    }

    /** Ближайшая клавиша в ряду под пальцем (отступы ряда тоже ведут к соседней клавише). */
    private fun slotAt(x: Float, y: Float): Slot? {
        if (slots.isEmpty()) return null
        // Альбомная: в ряду ⇧ … ⌫ боковые поля — глобус слева, микрофон справа.
        land?.let { l ->
            val top = l.top + l.iconRow(digitsRow) * l.rowPitch - l.gapY / 2f
            if (y >= top && y < top + l.rowPitch) {
                if (x < l.side - l.gapX / 2f) return globeSlot
                if (x > width - l.side + l.gapX / 2f) return if (micVisible) micSlot else null
            }
        }
        if (y >= stripTop) {
            // Альбомная: под рядами ничего нет (строки ✦ нет; глобус и микрофон — сбоку, в ряду ⇧ … ⌫).
            if (land != null) return null
            // Полоса под клавишами: от края до трети ширины за значком — глобус слева, микрофон справа.
            val m = metrics
            return when {
                x < m.globeCenterX + width / 6f -> globeSlot
                x > m.micCenterX - width / 6f && micVisible -> micSlot
                // Между ними — плашки (портрет): «+ слово» и ✦, если они есть.
                placePills() -> listOfNotNull(
                    keepSlot.takeIf { keepShown != null },
                    savedSlot.takeIf { savedShown != null },
                    fixSlot.takeIf { fixShown != null },
                ).firstOrNull { it.box.contains(x, y) }
                else -> null
            }
        }
        // Пустая полоса над рядами листа знаков — ничего.
        if (y < bandBottom) return null
        // Ряд под пальцем; выше первого — первый ряд.
        val r = slots.indexOfFirst { row -> row.isNotEmpty() && y < row[0].box.bottom }.let { if (it < 0) slots.size - 1 else it }
        return slots[r].filter { it.cell.tap != Tap.Blank }.minByOrNull { s ->
            when {
                x < s.box.left -> s.box.left - x
                x > s.box.right -> x - s.box.right
                else -> 0f
            }
        }
    }

    /** Нажатие: служебные клавиши срабатывают сразу, буквы — при отпускании. */
    private fun press(t: Touch, downX: Float) {
        buzz()
        when (val tap = t.slot.cell.tap) {
            Tap.Erase -> {
                t.done = true
                sink.erase()
                repeatFor = t
                timers.postDelayed(repeatErase, ERASE_DELAY_MS)
            }
            Tap.Shift -> { t.done = true; sink.shift() }
            is Tap.Page -> {
                t.done = true
                t.slideFrom = grid?.sheet
                sink.page(tap)
            }
            is Tap.Type -> {
                if (tap.digit) t.drag = com.involta.voice.keys.DigitDrag(DRAG_THRESHOLD_DP * dp, DRAG_STEP_DP * dp).apply { down(downX) }
                if (tap.more.isNotEmpty() || tap.holdDebug) {
                    timers.removeCallbacks(longPress)
                    longPressFor = t
                    timers.postDelayed(longPress, LONG_PRESS_MS)
                }
            }
            Tap.Globe -> {
                timers.removeCallbacks(longPress)
                longPressFor = t
                timers.postDelayed(longPress, GLOBE_HOLD_MS)
            }
            else -> {}
        }
    }

    private fun release(t: Touch) {
        when (val tap = t.slot.cell.tap) {
            is Tap.Type -> {
                val b = t.slot.box
                if (b.width() > 0f) {
                    val hit = com.involta.voice.words.KeyHit((b.left + gapX / 2f) / dp, (b.top + gapY / 2f) / dp,
                        (b.right - gapX / 2f) / dp, (b.bottom - gapY / 2f) / dp, t.x / dp, t.y / dp)
                    sink.keyTouch((t.x - b.centerX()) / b.width(), (t.y - b.centerY()) / b.width(), hit)
                }
                sink.type(tap.text)
            }
            Tap.Space -> sink.space()
            Tap.Enter -> sink.enter()
            Tap.Globe -> sink.globe()
            Tap.Emoji -> sink.emoji()
            Tap.Blank -> when {
                t.slot === micSlot -> sink.mic()
                t.slot === fixSlot -> sink.fix()
                t.slot === keepSlot -> sink.keepTyped()
                else -> {}
            }
            else -> {}
        }
    }

    private fun buzz() = Haptics.tick(context)

    override fun onDetachedFromWindow() {
        timers.removeCallbacksAndMessages(null)
        pointers.clear()
        super.onDetachedFromWindow()
    }

    private companion object {
        /** Сдвиг пальца по ряду цифр, после которого он ведёт курсор, dp. */
        const val DRAG_THRESHOLD_DP = 14f
        /** Шаг курсора при ведении по цифрам, dp. */
        const val DRAG_STEP_DP = 11f
        /** Палец на «0» ушёл вбок дальше — это не удержание (отладка не откроется), dp. */
        const val HOLD_SLOP_DP = 8f
        const val LONG_PRESS_MS = 380L
        const val GLOBE_HOLD_MS = 500L
        const val ERASE_DELAY_MS = 420L
        const val ERASE_REPEAT_MS = 55L
        /** Сдвиг глобуса и микрофона по высоте (px при высоте клавиши 119,2), замер по iPhone. */
        const val GLOBE_DY = com.involta.voice.keys.LandscapeMetrics.FIX_DY
        /** Слово на пробеле: от краёв пробела и до метки языка, dp. */
        const val SPACE_WORD_PAD_DP = 6f
        const val SPACE_WORD_GAP_DP = 6f
        /** Плашка нейросети: высота — доля высоты клавиши; цвета — как у плашки в строке подсказок. */
        const val FIX_HEIGHT = com.involta.voice.keys.LandscapeMetrics.FIX_HEIGHT
        /** Плашка «+ слово»: оставить слово вне словаря и добавить в «Словарь». */
        const val KEEP_PREFIX = "+ "
        /** Отметка после добавления в «Словарь». */
        const val SAVED_PREFIX = "✓ "
        val FIX_BG = 0xFFDCE8FC.toInt()
        val FIX_PRESSED = 0xFFC2D6F7.toInt()
        val FIX_TEXT = 0xFF1A5FD0.toInt()
        const val MIC_DY = -7.3f
        /** Клавиша уже этой доли ширины — узкие ⇧ и ⌫ (95 px при ширине 1080). */
        const val NARROW_KEY = 95f / 1080f
        /** Подложка строки долгого нажатия вокруг ячеек, dp. */
        const val CHOOSER_PAD = 4f
        /** Точки пути свайп-ввода чаще этого — дрожание пальца, dp. */
        const val SWIPE_MIN_DP = 1f
        /** Толщина контура ⇧ без Shift, px при высоте клавиши 119,2 (как у ⌫). */
        /** Толщина контура ⇧ без Shift — по ширине линии на снимках iPhone (у широкой ⇧ толще). */
        const val SHIFT_OUTLINE_NARROW = 3.8f
        const val SHIFT_OUTLINE_WIDE = 4.3f
    }
}
