package com.involta.voice.words

import com.involta.voice.keys.Cell
import com.involta.voice.keys.Grid
import com.involta.voice.keys.GridOptions
import com.involta.voice.keys.KeyMetrics
import com.involta.voice.keys.LandscapeMetrics
import com.involta.voice.keys.Lang
import com.involta.voice.keys.Sheet
import com.involta.voice.keys.Sheets
import com.involta.voice.keys.Tap
import kotlin.math.sqrt

/** Прямоугольник клавиши в dp (нарисованная клавиша, без зазоров). */
data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    /** Расстояние в dp от точки до прямоугольника: внутри — 0. */
    fun distance(x: Float, y: Float): Float {
        val dx = maxOf(left - x, 0f, x - right)
        val dy = maxOf(top - y, 0f, y - bottom)
        return sqrt(dx * dx + dy * dy)
    }

    fun contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

    /** Зазор до прямоугольника [o] (0 — касаются или пересекаются), dp. */
    fun gap(o: Rect): Float {
        val dx = maxOf(0f, maxOf(o.left - right, left - o.right))
        val dy = maxOf(0f, maxOf(o.top - bottom, top - o.bottom))
        return sqrt(dx * dx + dy * dy)
    }
}

/**
 * Клавиши букв и цифр листа букв языка [lang] на экране, в dp от левого верхнего угла клавиатуры — так
 * же, как их раскладывает поле клавиш (KeyPadView): [KeyMetrics] и [Sheets]. Отсюда — списки
 * букв по касанию ([TouchKeys]). [space] — клавиша пробела: буква нижнего ряда, нажатая у её края,
 * может быть промахом по пробелу (сосед «␣»).
 */
class KeyRects(
    val keys: Map<Char, Rect>,
    val space: Rect? = null,
    val lang: Lang = Lang.RU,
    /**
     * Пороги касаний и масштаб расстояний ([TouchTuning]): портрет или альбом. В альбомной клавиши
     * шире и ниже — расстояния переводятся в «портретные» dp коэффициентами набора.
     */
    val tuning: TouchTuning = TouchTuning.PORTRAIT,
) {
    fun of(c: Char): Rect? = keys[c.lowercaseChar()]

    /** Ряды клавиш по высоте (объединённые полосы от верха до низа клавиш), dp. */
    private val bands: List<Pair<Float, Float>> = run {
        val all = (keys.values + listOfNotNull(space)).map { it.top to it.bottom }.sortedBy { it.first }
        val out = ArrayList<Pair<Float, Float>>()
        for ((t, b) in all) {
            val last = out.lastOrNull()
            if (last != null && t <= last.second) out[out.size - 1] = last.first to maxOf(last.second, b) else out.add(t to b)
        }
        out
    }

    /**
     * Вертикальный отрезок от [from] до [to] (dp) для порогов: часть в зазорах между рядами ×
     * [TouchTuning.gapScaleY], внутри клавиш — у края ряда (до [TouchTuning.inKeyEdgeDp] от края,
     * через который отрезок выходит к нужной клавише) × [TouchTuning.inKeyScaleY], глубже ×
     * [TouchTuning.deepScaleY]. В портрете — длина отрезка. [down] — нужная клавиша ниже точки.
     */
    private fun vertical(from: Float, to: Float, down: Boolean): Float {
        val len = to - from
        if (len <= 0f) return 0f
        val t = tuning
        if (t.gapScaleY == 1f && t.inKeyScaleY == 1f && t.deepScaleY == 1f) return len
        var inKey = 0f
        var scaled = 0f
        for ((top, bottom) in bands) {
            val a = maxOf(from, top); val b = minOf(to, bottom)
            if (b <= a) continue
            val part = b - a
            inKey += part
            // Край ряда, через который отрезок уходит к нужной клавише: вниз — низ ряда, вверх — верх.
            val fromEdge = if (down) bottom - b else a - top
            val edge = (t.inKeyEdgeDp - fromEdge).coerceIn(0f, part)
            scaled += edge * t.inKeyScaleY + (part - edge) * t.deepScaleY
        }
        return scaled + (len - inKey) * t.gapScaleY
    }

    /** Расстояние от точки ([x], [y]) до клавиши [r] для порогов — в масштабе набора [tuning]. */
    fun distance(r: Rect, x: Float, y: Float): Float {
        val dx = maxOf(r.left - x, 0f, x - r.right) * tuning.scaleX
        val dy = if (y < r.top) vertical(y, r.top, down = true) else if (y > r.bottom) vertical(r.bottom, y, down = false) else 0f
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /** Зазор между клавишами [a] и [b] для порогов — в масштабе набора [tuning]. */
    fun gap(a: Rect, b: Rect): Float {
        val dx = maxOf(0f, maxOf(b.left - a.right, a.left - b.right)) * tuning.scaleX
        val dy = if (b.top > a.bottom) vertical(a.bottom, b.top, down = true) else if (a.top > b.bottom) vertical(b.bottom, a.top, down = false) else 0f
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /** Номер ряда клавиши [c] сверху вниз (ряд цифр тоже считается); null — такой клавиши нет. */
    fun row(c: Char): Int? {
        val r = of(c) ?: return null
        return bands.indexOfFirst { r.top >= it.first && r.bottom <= it.second }.takeIf { it >= 0 }
    }

    /** Буквы клавиатуры (без цифр). */
    val letters: List<Char> = keys.keys.filter { it.isLetter() }

    companion object {
        /** Ширина экрана телефона пользователя (POCO, 1080 px при плотности 2,75). */
        const val PHONE_WIDTH_DP = 1080f / 2.75f

        /** Экран Xiaomi 17 (2656 × 1220 px при плотности 2,75): для тестов альбомной клавиатуры. */
        const val LAND_WIDTH_DP = 2656f / 2.75f
        const val LAND_SHORT_DP = 1220f / 2.75f

        private val cached = HashMap<Lang, Pair<Triple<Float, Boolean, Float?>, KeyRects>>()

        /**
         * Раскладка языка [lang] при ширине клавиатуры [widthDp] (с рядом цифр [digitsRow] или без);
         * [shortSideDp] — короткая сторона экрана, если клавиатура альбомная ([LandscapeMetrics]).
         */
        @Synchronized
        fun of(widthDp: Float, digitsRow: Boolean = true, lang: Lang = Lang.RU, shortSideDp: Float? = null): KeyRects {
            val key = Triple(widthDp, digitsRow, shortSideDp)
            cached[lang]?.let { (k, r) -> if (k == key) return r }
            val grid = Sheets.build(Sheet.LETTERS, lang, GridOptions(digitsRow = digitsRow))
            fun collect(placed: List<Pair<Cell, Rect>>): Pair<Map<Char, Rect>, Rect?> {
                val out = LinkedHashMap<Char, Rect>()
                var space: Rect? = null
                for ((cell, rect) in placed) {
                    if (cell.tap == Tap.Space) space = rect
                    val text = (cell.tap as? Tap.Type)?.text
                    if (text != null && text.length == 1 && text[0].isLetterOrDigit()) out[text[0].lowercaseChar()] = rect
                }
                return out to space
            }
            if (shortSideDp == null) {
                val (out, space) = collect(place(grid, widthDp, digitsRow))
                return KeyRects(out, space, lang).also { cached[lang] = key to it }
            }
            // Альбомная клавиатура — набор порогов [TouchTuning.LANDSCAPE] (коэффициенты — константы).
            val (out, space) = collect(placeLandscape(grid, widthDp, shortSideDp, digitsRow))
            return KeyRects(out, space, lang, TouchTuning.LANDSCAPE).also { cached[lang] = key to it }
        }

        /**
         * Все клавиши листа [grid] (кроме пустых мест) — нарисованные прямоугольники в dp, как их
         * раскладывает поле клавиш при ширине [widthDp].
         */
        fun place(grid: Grid, widthDp: Float, digitsRow: Boolean): List<Pair<Cell, Rect>> {
            val m = KeyMetrics(widthDp)
            val rows = m.rows(grid, digitsRow)
            val unit = m.unit(grid)
            val out = ArrayList<Pair<Cell, Rect>>()
            grid.lines.forEachIndexed { r, row ->
                var x = m.margin - m.gapX / 2f
                val band = rows[r]
                for (cell in row) {
                    val w = cell.span * unit
                    if (cell.tap != Tap.Blank) out.add(cell to Rect(x + m.gapX / 2f, band.top + m.gapY / 2f, x + w - m.gapX / 2f, band.top + band.height - m.gapY / 2f))
                    x += w
                }
            }
            return out
        }

        /** Альбомная клавиатура ([LandscapeMetrics]): нарисованные прямоугольники в dp. */
        fun placeLandscape(grid: Grid, widthDp: Float, shortSideDp: Float, digitsRow: Boolean): List<Pair<Cell, Rect>> =
            LandscapeMetrics(widthDp, shortSideDp, 1f).place(grid, digitsRow).map { it.cell to Rect(it.left, it.top, it.right, it.bottom) }

        /** Высота поля клавиш в dp (ряды и полоса глобуса). */
        fun height(widthDp: Float, digitsRow: Boolean): Float = KeyMetrics(widthDp).padHeight(digitsRow)

        /** Телефон пользователя, ряд цифр включён: для тестов и пока размер клавиатуры неизвестен. */
        val PHONE: KeyRects by lazy { of(PHONE_WIDTH_DP, true) }

        /** То же для английской раскладки. */
        val PHONE_EN: KeyRects by lazy { of(PHONE_WIDTH_DP, true, Lang.EN) }

        /** Xiaomi 17 в альбомной ориентации, ряд цифр включён. */
        val LAND: KeyRects by lazy { of(LAND_WIDTH_DP, true, Lang.RU, LAND_SHORT_DP) }
        val LAND_EN: KeyRects by lazy { of(LAND_WIDTH_DP, true, Lang.EN, LAND_SHORT_DP) }
    }
}
