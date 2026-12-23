package com.involta.voice.edit

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Касание текста на паузе, которое начинается на слове (или на выделении) или на полосе
 * прокрутки справа (ТЗ II/02):
 * - палец не вышел из нейтральной зоны [neutral] — короткий тап (курсор в точку касания);
 * - вышел вертикально (|dy| ≥ [steep]·|dx|) — барабан, дальше он едет за пальцем;
 * - вышел горизонтально или по диагонали — выделение диапазона со снапом к словам;
 * - на полосе прокрутки — прокрутка с первого касания.
 * Касание текста мимо слов ([Target.TEXT]: рядом со словом, после конца строки, в пустом месте):
 * - тап — курсор в точку касания (ставим сами, не EditText);
 * - вертикально — прокрутка поля ([Kind.FIELD], её ведёт EditText);
 * - горизонтально или по диагонали — курсор едет за пальцем ([Kind.CURSOR]); системный перенос
 *   курсора EditText не включается.
 * Вид жеста решается один раз, на выходе из нейтральной зоны; дальше не меняется.
 */
class WordGesture(private val neutral: Float, private val steep: Float = STEEP) {
    enum class Target { WORD, SCROLLBAR, TEXT }
    enum class Kind { NONE, TAP, DRUM, RANGE, SCROLL, CURSOR, FIELD }

    private var target = Target.WORD

    private var x0 = 0f
    private var y0 = 0f

    var kind = Kind.NONE
        private set

    /** Точка, где жест получил вид: от неё считается сдвиг барабана (без скачка на нейтральную зону). */
    var anchorY = 0f
        private set

    fun down(x: Float, y: Float, target: Target) {
        x0 = x; y0 = y
        anchorY = y
        this.target = target
        kind = if (target == Target.SCROLLBAR) Kind.SCROLL else Kind.NONE
    }

    /** Вид жеста после сдвига в [x], [y]; NONE — палец ещё в нейтральной зоне. */
    fun move(x: Float, y: Float): Kind {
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

    /** Палец отпущен: вид жеста; не вышел из нейтральной зоны — тап. */
    fun up(x: Float, y: Float): Kind {
        move(x, y)
        val k = if (kind == Kind.NONE) Kind.TAP else kind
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
