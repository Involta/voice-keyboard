package com.involta.voice.keys

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Эмодзи в альбомной (сборка 265): одна лента с горизонтальной прокруткой, [ROWS] ряда, заполнение
 * по столбцам сверху вниз; разделы — подряд, каждый с нового столбца, без подписей (266).
 * Всё в dp.
 *
 * По горизонтали: в начале ленты левый край первого столбца — левый край «АБВ», правый край
 * последнего видимого — правый край ⌫ ([EmojiBar]); столбцы — равномерно между ними, шаг около
 * [PITCH] размеров эмодзи. По высоте: зазоры от верха панели до верхнего ряда, между рядами и от
 * нижнего ряда до нижней строки — равные; эмодзи — [EMOJI_DP], остаток высоты — в зазоры (а если не
 * влезает — эмодзи меньше, зазоры не меньше [MIN_GAP_DP]).
 *
 * [widthDp] — ширина панели, [heightDp] — высота над нижней строкой (АБВ, разделы, ⌫),
 * [sections] — число эмодзи в разделах по порядку.
 */
class EmojiStrip(val widthDp: Float, val heightDp: Float, sections: List<Int>) {
    /** Левый край первого столбца и правый край последнего видимого (в начале ленты). */
    val left = EmojiBar.abcLeft()
    val right = EmojiBar.eraseRight(widthDp)

    /** Размер эмодзи (квадрат). */
    val emoji: Float = minOf(EMOJI_DP, ((heightDp - (ROWS + 1) * MIN_GAP_DP) / ROWS)).coerceAtLeast(MIN_EMOJI_DP)
    /** Равный зазор: сверху, между рядами, снизу. */
    val gap: Float = (heightDp - ROWS * emoji) / (ROWS + 1)
    /** Верх ряда [row]. */
    fun rowTop(row: Int): Float = gap + row * (emoji + gap)

    /** Видимых столбцов (в начале ленты). */
    val columns: Int = (((right - left - emoji) / (PITCH * emoji)).roundToInt() + 1).coerceAtLeast(1)
    /** Шаг столбцов: первый — у «АБВ», последний видимый — у ⌫. */
    val pitch: Float = if (columns > 1) (right - left - emoji) / (columns - 1) else emoji

    /** Первый столбец каждого раздела. */
    val sectionStart: List<Int>
    /** Столбцов во всей ленте. */
    val totalColumns: Int

    init {
        var c = 0
        sectionStart = sections.map { n -> c.also { c += ceil(n / ROWS.toFloat()).toInt() } }
        totalColumns = c
    }

    /** Наибольшая прокрутка: последний столбец ленты — у ⌫. */
    val maxScroll: Float = ((totalColumns - columns) * pitch).coerceAtLeast(0f)

    /** Левый край столбца [column] при прокрутке [scroll]. */
    fun columnLeft(column: Int, scroll: Float = 0f): Float = left + column * pitch - scroll

    /** Столбец и ряд эмодзи [index] раздела [section]. */
    fun cell(section: Int, index: Int): Pair<Int, Int> = (sectionStart[section] + index / ROWS) to (index % ROWS)

    /** Прокрутка к началу раздела [section] (не дальше [maxScroll]). */
    fun scrollTo(section: Int): Float = (sectionStart[section] * pitch).coerceAtMost(maxScroll)

    /** Раздел, который сейчас открыт при прокрутке [scroll]: последний, чьё начало не правее левого края. */
    fun sectionAt(scroll: Float): Int {
        val first = ((scroll + 0.5f) / pitch).toInt()
        return sectionStart.indexOfLast { it <= first }.coerceAtLeast(0)
    }

    /**
     * Эмодзи под точкой ([x], [y]) при прокрутке [scroll]: (раздел, номер) или null. Касание —
     * в ячейке столбца (шаг [pitch]) и ряда (эмодзи и половины зазоров).
     */
    fun hit(x: Float, y: Float, scroll: Float, sizes: List<Int>): Pair<Int, Int>? {
        val top0 = rowTop(0) - gap / 2f
        if (y < top0) return null
        val row = ((y - top0) / (emoji + gap)).toInt()
        if (row !in 0 until ROWS) return null
        val column = ((x + scroll - left + (pitch - emoji) / 2f) / pitch).let { if (it < 0f) return null else it.toInt() }
        val section = sectionStart.indexOfLast { it <= column }
        if (section < 0) return null
        val index = (column - sectionStart[section]) * ROWS + row
        return if (index < sizes[section]) section to index else null
    }

    companion object {
        const val ROWS = 3
        /** Эмодзи — крупнее портретных (там около 31 dp). */
        const val EMOJI_DP = 38f
        const val MIN_EMOJI_DP = 20f
        const val MIN_GAP_DP = 6f
        /** Шаг столбцов — около стольких размеров эмодзи (на макете 12 столбцов на ширину экрана). */
        const val PITCH = 1.8f
    }
}
