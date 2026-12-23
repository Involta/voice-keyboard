package com.involta.voice.keys

import kotlin.math.abs

/**
 * Перемещение курсора пробелом: палец на пробеле ушёл по горизонтали дальше [threshold] —
 * включается режим курсора (пробел при отпускании не вводится), дальше каждые [step] — курсор
 * на символ влево или вправо. Вертикаль не учитывается. Единицы — пиксели экрана.
 */
class SpaceDrag(private val threshold: Float, private val step: Float) {
    private var startX = 0f
    private var anchor = 0f

    /** Режим курсора включён: пробел не вводится. */
    var active = false
        private set

    fun down(x: Float) {
        startX = x
        anchor = x
        active = false
    }

    /** Палец сдвинулся в [x]: сколько шагов курсора сделать (минус — влево). */
    fun move(x: Float): Int {
        if (!active) {
            if (abs(x - startX) < threshold) return 0
            // Порог пройден: шаги отсчитываются от этой точки.
            active = true
            anchor = x
            return 0
        }
        val steps = ((x - anchor) / step).toInt()
        anchor += steps * step
        return steps
    }

    /** Палец отпущен: true — был режим курсора, пробел не вводить. */
    fun up(): Boolean = active
}
