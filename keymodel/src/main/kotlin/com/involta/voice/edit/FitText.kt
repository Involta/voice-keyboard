package com.involta.voice.edit

/**
 * Размер шрифта черновика под объём текста: самый крупный от [MAX_SP] до [MIN_SP] (шаг 1 sp),
 * при котором весь текст помещается в поле. Не больше текущего [current] — в пределах одной
 * диктовки шрифт не растёт обратно; не влезает и при [MIN_SP] — [MIN_SP] (дальше прокрутка).
 * Подгонка идёт только во время записи: на паузе ([recording] = false) размер заморожен —
 * клавиатура, ввод, правки и барабан его не меняют.
 * [fits] — помещается ли текст при размере (измеряется заранее, без перерисовки).
 */
object FitText {
    const val MAX_SP = 24f
    const val MIN_SP = 18f
    const val STEP_SP = 1f

    fun size(current: Float, recording: Boolean, fits: (Float) -> Boolean): Float {
        if (!recording) return current
        var s = minOf(current, MAX_SP)
        if (s < MIN_SP) return MIN_SP
        while (s > MIN_SP && !fits(s)) s = maxOf(MIN_SP, s - STEP_SP)
        return s
    }
}
