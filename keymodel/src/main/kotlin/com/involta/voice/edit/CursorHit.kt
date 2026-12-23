package com.involta.voice.edit

import kotlin.math.abs

/**
 * Куда ставить курсор по касанию текста (рядом со словом, после конца строки, в пустом месте):
 * - строка — та, на высоте которой палец; выше текста — первая, ниже — последняя;
 * - позиция — ближайшая к пальцу граница знаков этой строки; правее конца строки — её конец.
 * Конец строки — до перевода строки «\n»; у строки, перенесённой по ширине, — до последнего знака
 * (пробела переноса): позиция после него рисуется уже в начале следующей строки.
 */
object CursorHit {
    /** Номер строки для [y] по нижним краям строк [bottoms] (по возрастанию). */
    fun line(bottoms: List<Float>, y: Float): Int {
        if (bottoms.isEmpty()) return 0
        val i = bottoms.indexOfFirst { y < it }
        return if (i < 0) bottoms.size - 1 else i
    }

    /**
     * Последняя позиция курсора на строке [start, end) текста [text] ([last] — последняя строка):
     * без «\n» и без знака переноса по ширине.
     */
    fun lineEnd(text: CharSequence, start: Int, end: Int, last: Boolean): Int {
        if (end <= start) return start
        return if (text[end - 1] == '\n' || !last) end - 1 else end
    }

    /** Позиция в [start, end] с x-координатой [xs] (xs[i] — для start + i), ближайшая к [x]. */
    fun offset(start: Int, xs: List<Float>, x: Float): Int {
        if (xs.isEmpty()) return start
        var best = 0
        for (i in xs.indices) if (abs(xs[i] - x) < abs(xs[best] - x)) best = i
        return start + best
    }
}
