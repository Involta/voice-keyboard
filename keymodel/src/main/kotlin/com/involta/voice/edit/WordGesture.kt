package com.involta.voice.edit

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Касание текста на паузе, которое начинается на слове (или на выделении) или на полосе
 * прокрутки справа (ТЗ II/02):
 * - короткий тап в пределах нейтральной зоны [neutral] ставит курсор в точку касания;
 * - удержание на слове показывает барабан сразу. Для смены строки нужен выход из нейтральной зоны;
 * - вышел вертикально (|dy| ≥ [steep]·|dx|) — барабан, дальше он едет за пальцем;
 * - вышел горизонтально или по диагонали — выделение диапазона со снапом к словам;
 * - на полосе прокрутки — прокрутка с первого касания.
 * Касание текста мимо слов ([Target.TEXT]: рядом со словом, после конца строки, в пустом месте):
 * - тап — курсор в точку касания (ставим сами, не EditText);
 * - вертикально — прокрутка поля ([Kind.FIELD], её ведёт EditText);
 * - горизонтально или по диагонали — курсор едет за пальцем ([Kind.CURSOR]); системный перенос
 *   курсора EditText не включается.
 * После удержания или выхода из нейтральной зоны вид жеста больше не меняется.
 */
class WordGesture(private val neutral: Float, private val steep: Float = STEEP) {
    enum class Target { WORD, SCROLLBAR, TEXT }
    enum class Kind { NONE, TAP, DRUM, RANGE, SCROLL, CURSOR, FIELD }

    private var target = Target.WORD

    private var active = false
    private var held = false
    private var x0 = 0f
    private var y0 = 0f

    var kind = Kind.NONE
        private set

    /** Точка, где жест получил вид: от неё считается сдвиг барабана (без скачка на нейтральную зону). */
    var anchorY = 0f
        private set

    fun down(x: Float, y: Float, target: Target) {
        active = true
        held = false
        x0 = x; y0 = y
        anchorY = y
        this.target = target
        kind = if (target == Target.SCROLLBAR) Kind.SCROLL else Kind.NONE
    }

    /** Истёк системный таймер удержания. Не переопределять уже начатый жест. */
    fun hold(): Boolean {
        if (!active || target != Target.WORD || kind != Kind.NONE) return false
        held = true
        // Удержание и свайп завершаются одинаково. Без движения выбрана исходная строка.
        kind = Kind.DRUM
        return true
    }

    /** Вокруг точки удержания оставляем зону, в которой точно выбрано исходное слово. */
    fun drumDelta(y: Float): Float {
        if (!held) return y - anchorY
        val dy = y - y0
        return dy - dy.coerceIn(-neutral, neutral)
    }

    fun cancel() {
        active = false
        held = false
        kind = Kind.NONE
    }

    /** Вид жеста после сдвига в [x], [y]; NONE — палец ещё в нейтральной зоне. */
    fun move(x: Float, y: Float): Kind {
        if (!active) return Kind.NONE
        if (kind != Kind.NONE) return kind
        val dx = x - x0
        val dy = y - y0
        if (hypot(dx, dy) <= neutral) return Kind.NONE
        val vertical = abs(dy) >= steep * abs(dx)
        kind = when (target) {
            Target.TEXT -> if (vertical) Kind.FIELD else Kind.CURSOR
            else -> if (vertical) Kind.DRUM else Kind.RANGE
        }
        anchorY = y
        return kind
    }

    /** При отпускании только короткое касание без движения остаётся тапом. */
    fun up(x: Float, y: Float): Kind {
        if (!active) return Kind.NONE
        move(x, y)
        val k = if (kind == Kind.NONE) Kind.TAP else kind
        active = false
        kind = Kind.NONE
        return k
    }

    companion object {
        /** Нейтральная зона, dp: сдвиг меньше — ещё тап, барабан и выделение не начинаются. */
        const val NEUTRAL_DP = 12f
        /** Вертикаль — если |dy| не меньше 1,5·|dx| (отклонение от вертикали до ~34°); иначе диапазон. */
        const val STEEP = 1.5f
        /** Ширина полосы прокрутки у правого края поля, dp. */
        const val SCROLLBAR_DP = 24f
    }
}
