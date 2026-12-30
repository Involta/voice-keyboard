package ru.voicelab.variants

/**
 * Речь или тишина по окну уровней 0..1 (кадры по 100 мс): порог подстраивается под шум комнаты
 * (нижняя граница окна) и громкость речи (верхняя), чтобы пауза ловилась и в шумной комнате, и
 * при тихой речи, а непрерывная речь не считалась тишиной.
 */
class SpeechLevelWindow(
    private val window: Int = 20,
    private val minThreshold: Float = 0.11f,
    private val peakRatio: Float = 0.5f,
    private val floorRatio: Float = 1.25f,
    private val floorAdd: Float = 0.02f,
    private val floorCapRatio: Float = 0.55f,
) {
    private val levels = ArrayDeque<Float>()

    /** Добавить уровень [level] 0..1; true — в этом кадре речь (не тишина). */
    fun add(level: Float): Boolean {
        val l = level.coerceIn(0f, 1f)
        levels.addLast(l)
        while (levels.size > window) levels.removeFirst()
        val peak = levels.maxOrNull() ?: l
        val floor = levels.minOrNull() ?: l
        val effFloor = minOf(floor, peak * floorCapRatio)
        val threshold = maxOf(minThreshold, effFloor * floorRatio + floorAdd, peak * peakRatio)
        return l >= threshold
    }

    fun reset() = levels.clear()
}
