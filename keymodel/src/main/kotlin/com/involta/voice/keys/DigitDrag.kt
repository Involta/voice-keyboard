package com.involta.voice.keys

import kotlin.math.abs

/**
 * Перемещение курсора рядом цифр: палец на цифре ушёл по горизонтали дальше [threshold] (и дальше,
 * чем по вертикали: вниз — свайп «убрать клавиатуру») — включается режим курсора (цифра при отпускании
 * не вводится), дальше каждые [step] — курсор на символ влево или вправо, вертикаль уже не учитывается.
 * Единицы — пиксели экрана.
 */
class DigitDrag(private val threshold: Float, private val step: Float) {
    private var startX = 0f
    private var anchor = 0f

    /** Режим курсора включён: цифра не вводится. */
    var active = false
        private set

    fun down(x: Float) {
        startX = x
        anchor = x
        active = false
    }

    /** Палец сдвинулся в [x], по вертикали от нажатия — на [dy]: сколько шагов курсора сделать (минус — влево). */
    fun move(x: Float, dy: Float = 0f): Int {
        if (!active) {
            if (abs(x - startX) < threshold || abs(x - startX) <= abs(dy)) return 0
            // Порог пройден: шаги отсчитываются от этой точки.
            active = true
            anchor = x
            return 0
        }
        val steps = ((x - anchor) / step).toInt()
        anchor += steps * step
        return steps
    }

    /** Палец отпущен: true — был режим курсора, цифру не вводить. */
    fun up(): Boolean = active
}
