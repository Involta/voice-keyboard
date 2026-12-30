package ru.voicelab.variants

/**
 * Подсказка про звук в окне диктовки по уровню громкости (0..1, 10 раз в секунду):
 * [Hint.NOISY] — в комнате шумно (нижняя граница окна уровней высокая),
 * [Hint.QUIET] — речь есть, но тихая. Без моделей и лишнего веса.
 */
class NoiseMeter(
    private val noisyLevel: Float = 0.15f,
    private val quietPeak: Float = 0.35f,
    private val speechFloor: Float = 0.15f,
) {
    enum class Hint { QUIET, NOISY }

    private val window = ArrayDeque<Float>()
    private var recentPeak = 0f

    var hint: Hint? = null
        private set

    /** Нижняя граница громкости за последние 2 секунды (оценка фона). */
    val noiseLevel: Float get() = window.minOrNull() ?: 0f

    fun add(level: Float) {
        val l = level.coerceIn(0f, 1f)
        window.addLast(l)
        while (window.size > WINDOW) window.removeFirst()
        recentPeak = maxOf(l, recentPeak * 0.8f)
        val floor = window.minOrNull() ?: l
        val top = window.maxOrNull() ?: l
        hint = when {
            // Шумно — ровный высокий фон (речь за 2 с заметно гуляет по громкости).
            window.size >= MIN_WINDOW && floor >= noisyLevel && (top - floor) <= STEADY_SPAN -> Hint.NOISY
            floor < noisyLevel && recentPeak >= speechFloor && recentPeak < quietPeak -> Hint.QUIET
            else -> null
        }
    }

    fun reset() {
        window.clear()
        recentPeak = 0f
        hint = null
    }

    private companion object {
        const val WINDOW = 20
        /** Сколько кадров набрать, прежде чем говорить «шумно» (0,8 с). */
        const val MIN_WINDOW = 8
        /** Ровный фон: разброс громкости за окно не больше этого. */
        const val STEADY_SPAN = 0.12f
    }
}
