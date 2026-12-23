package com.involta.voice.edit

import kotlin.math.hypot

/**
 * Касание текста на паузе: тап, прокрутка, удержание или остановка прокрутки.
 * Тап — палец не сдвинулся дальше [slop] и отпущен раньше [holdMs]. Касание во время
 * инерционной прокрутки только её останавливает. Барабан открывается сразу при касании
 * слова ([DrumTap]), не по этому разбору.
 */
class TouchKind(private val slop: Float, private val holdMs: Long = HOLD_MS) {
    enum class Kind { TAP, SCROLL, HOLD, STOP_FLING }

    private var x0 = 0f
    private var y0 = 0f
    private var t0 = 0L
    private var stoppedFling = false

    /** Палец сдвинулся дальше [slop] за это касание — это прокрутка. */
    var scrolling = false
        private set

    fun down(x: Float, y: Float, timeMs: Long, flinging: Boolean) {
        x0 = x; y0 = y; t0 = timeMs
        scrolling = false
        stoppedFling = flinging
    }

    fun move(x: Float, y: Float): Boolean {
        if (!scrolling && hypot(x - x0, y - y0) > slop) scrolling = true
        return scrolling
    }

    fun up(x: Float, y: Float, timeMs: Long): Kind {
        move(x, y)
        return when {
            stoppedFling -> Kind.STOP_FLING
            scrolling -> Kind.SCROLL
            timeMs - t0 >= holdMs -> Kind.HOLD
            else -> Kind.TAP
        }
    }

    companion object {
        const val HOLD_MS = 300L
    }
}
