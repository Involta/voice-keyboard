package com.involta.voice.words

import com.involta.voice.keys.Lang

/**
 * Зона промаха мимо пробела (сборка 331): у букв над клавишей пробела касание от середины клавиши
 * (включительно) до её нижнего края и в промежутке под ней до пробела — «мог быть пробел», цена
 * пробела одинаковая ([RU_DP], [EN_DP]) вместо расстояния. Выше середины — это буква, пробелом не
 * считается. Границы — из геометрии клавиш ([KeyRects]): в портрете и в альбоме — по своей раскладке.
 */
object SpaceZone {
    /** Буквы над пробелом. */
    const val RU_LETTERS = "чсмить"
    const val EN_LETTERS = "zxcvbn"
    /**
     * Цена пробела в зоне, dp. Замер (SpaceWordsTest.sweep331): RU 10 и EN 10 — пары с касанием в зоне
     * делятся, опечатки не портятся, незнакомые слова — как в 330.
     */
    const val RU_DP = 10
    const val EN_DP = 10

    /** Для замеров «до/после»: false — как в 330 (цена пробела — расстояние до него). */
    @Volatile var on = true

    /** Слова отличаются одной ошибкой: замена, лишняя или пропущенная буква, перестановка соседних. */
    fun oneEdit(a: String, b: String, rects: KeyRects? = null): Boolean {
        if (a == b || kotlin.math.abs(a.length - b.length) > 1) return false
        if (a.length == b.length) {
            val diff = a.indices.filter { a[it] != b[it] }
            // Замена — только соседняя клавиша ([rects]): обычная опечатка, а не другое слово.
            fun near(x: Char, y: Char): Boolean {
                val r = rects ?: return true
                val p = r.of(TouchKeys.base(x)) ?: return false; val q = r.of(TouchKeys.base(y)) ?: return false
                return r.gap(p, q) <= r.tuning.adjacentDp
            }
            return diff.size == 1 && near(a[diff[0]], b[diff[0]]) || diff.size == 2 && diff[1] == diff[0] + 1 && a[diff[0]] == b[diff[1]] && a[diff[1]] == b[diff[0]]
        }
        val (s, l) = if (a.length < b.length) a to b else b to a
        val i = s.indices.firstOrNull { s[it] != l[it] } ?: return true
        return s.substring(i) == l.substring(i + 1)
    }

    /** Где касание буквы. */
    enum class Where { LOWER, UPPER, NONE }

    /** Русская раскладка: цена пробела у касания ([TouchKeys.NO] — не пробел) и где оно. */
    fun ru(rects: KeyRects, x: Float, y: Float): Pair<Int, Where> = at(rects, x, y, RU_LETTERS, rects.tuning.ruSpaceZoneDp)

    /** Английская раскладка. */
    fun en(rects: KeyRects, x: Float, y: Float): Pair<Int, Where> = at(rects, x, y, EN_LETTERS, rects.tuning.enSpaceZoneDp)

    fun of(rects: KeyRects, x: Float, y: Float): Pair<Int, Where> = if (rects.lang == Lang.EN) en(rects, x, y) else ru(rects, x, y)

    private fun at(rects: KeyRects, x: Float, y: Float, letters: String, dp: Int): Pair<Int, Where> {
        val bar = rects.space ?: return TouchKeys.NO to Where.NONE
        // Клавиша касания; в промежутке под буквой — буква над этим местом.
        val key = letters.firstOrNull { c -> rects.of(c)?.contains(x, y) == true }
            ?: letters.firstOrNull { c -> rects.of(c)?.let { r -> x in r.left..r.right && y > r.bottom && y < bar.top } == true }
            ?: return TouchKeys.NO to Where.NONE
        val r = rects.of(key)!!
        return if (y >= r.centerY) dp to Where.LOWER else TouchKeys.NO to Where.UPPER
    }
}
