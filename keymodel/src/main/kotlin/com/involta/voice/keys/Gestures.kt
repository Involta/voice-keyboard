package com.involta.voice.keys

import kotlin.math.abs

/** Точка двойным пробелом: «слово␣» + пробел → «слово.␣». */
object DoubleSpace {
    /**
     * Пробел нажат после [before] (текст перед курсором). true — заменить последний пробел на «. »:
     * перед ним ровно один пробел, а до пробела — буква или цифра (не знак и не начало строки).
     */
    fun period(before: CharSequence): Boolean {
        val n = before.length
        if (n < 2 || before[n - 1] != ' ') return false
        return before[n - 2].isLetterOrDigit()
    }
}

/** Точка двойным переносом строки: «строка↵» + ↵ → «строка.↵↵» (как двойной пробел). */
object DoubleEnter {
    /**
     * ↵ нажат после [before] (текст перед курсором). true — заменить последний перенос на «.↵↵»:
     * перед ним ровно один перенос, а до него — буква или цифра (не знак, не смайлик, не пустая строка).
     */
    fun period(before: CharSequence): Boolean {
        val n = before.length
        if (n < 2 || before[n - 1] != '\n') return false
        return before[n - 2].isLetterOrDigit()
    }
}

/**
 * Свайп по клавишам: вниз — убрать клавиатуру, влево — отменить автозамену, вправо — окно
 * отладки (сборка 325). Нажатие, с которого он начался, отменяется. Не с пробела (там курсор)
 * и не с ⌫, и не при открытой строке долгого нажатия.
 */
object PadSwipe {
    /** Сдвиг пальца не меньше, dp. */
    const val MIN_DP = 40f

    /** [dx], [dy] — сдвиг в px, [density] — px на dp, [start] — клавиша, с которой начали. */
    fun of(dx: Float, dy: Float, density: Float, start: Tap, chooserOpen: Boolean): Swipe {
        if (chooserOpen || start == Tap.Space || start == Tap.Erase) return Swipe.NONE
        return Swipe.of(dx, dy, MIN_DP * density)
    }
}

/** Жесты по клавишам ([PadSwipe]) и экрана диктовки вместо кнопок ⌫ и ↵ (там вправо — ничего). */
enum class Swipe {
    NONE, LEFT, RIGHT, DOWN;

    companion object {
        /**
         * Жест по сдвигу пальца ([dx], [dy] — вправо и вниз положительные): влево, вправо или вниз не
         * короче [min] и заметно больше, чем по другой оси.
         */
        fun of(dx: Float, dy: Float, min: Float): Swipe = when {
            -dx >= min && abs(dx) > 1.5f * abs(dy) -> LEFT
            dx >= min && abs(dx) > 1.5f * abs(dy) -> RIGHT
            dy >= min && abs(dy) > 1.5f * abs(dx) -> DOWN
            else -> NONE
        }
    }
}
