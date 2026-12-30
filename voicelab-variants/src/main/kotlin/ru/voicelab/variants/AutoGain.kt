package ru.voicelab.variants

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Простое цифровое усиление тихого микрофона (AGC) без новых моделей: тихая речь
 * подтягивается к целевому уровню, громкая не меняется. Тише порога речи (шум) не усиливается.
 */
class AutoGain(
    private val targetRms: Double = 0.06,
    private val maxGain: Double = 3.0,
    private val speechRms: Double = 0.008,
) {
    var gain: Double = 1.0
        private set

    /** Усилить кусок PCM 16 бит на месте; [count] отсчётов. */
    fun apply(pcm: ShortArray, count: Int = pcm.size) {
        if (count <= 0) return
        var sum = 0.0
        for (i in 0 until count) {
            val v = pcm[i].toDouble()
            sum += v * v
        }
        val rms = sqrt(sum / count) / 32768.0
        val target = if (rms >= speechRms) (targetRms / rms).coerceIn(1.0, maxGain) else 1.0
        val rate = if (target > gain) 0.35 else 0.1
        gain += (target - gain) * rate
        // Тишину и шум ниже порога речи не усиливаем вовсе; громкую речь — тоже.
        if (rms < speechRms || rms >= targetRms) return
        val use = minOf(gain, targetRms / rms)
        if (use <= 1.001) return
        for (i in 0 until count) {
            pcm[i] = (pcm[i] * use).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    fun reset() { gain = 1.0 }
}
