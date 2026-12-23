package ru.voicelab.variants

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Была ли речь в записи: громкость (RMS, dBFS) по кадрам 10 мс; речь — если кадры громче
 * [thresholdDbfs] набрали в сумме не меньше [minSpeechMs]. Одиночный щелчок (несколько
 * громких кадров) речью не считается. Пока речи нет, распознанные слова не показываются,
 * а без речи за всю запись итог отбрасывается (модель на тишине выдаёт случайные слова).
 */
class SpeechGate(
    private val sampleRate: Int = 16_000,
    private val thresholdDbfs: Double = THRESHOLD_DBFS,
    private val minSpeechMs: Int = MIN_SPEECH_MS,
) {
    private val frame = sampleRate / 100 // 10 мс
    private var sum = 0.0
    private var filled = 0
    private var loudFrames = 0

    /** Речь уже была (за всё время с начала записи). */
    @Volatile var speechDetected = false
        private set

    /** Громкие кадры, мс (для тестов и логов). */
    val loudMs: Int get() = loudFrames * 10

    /** Очередной кусок PCM 16 бит mono. */
    fun accept(pcm: ShortArray, count: Int = pcm.size) {
        for (i in 0 until count) {
            val v = pcm[i].toDouble()
            sum += v * v
            if (++filled == frame) {
                if (dbfs(sum / frame) >= thresholdDbfs) {
                    loudFrames++
                    if (!speechDetected && loudFrames * 10 >= minSpeechMs) speechDetected = true
                }
                sum = 0.0
                filled = 0
            }
        }
    }

    companion object {
        /**
         * Порог громкости кадра. Тишина в комнате на микрофоне телефона — около −60…−50 dBFS,
         * обычная речь — −35…−15 dBFS; −42 dBFS отделяет речь от фона с запасом.
         */
        const val THRESHOLD_DBFS = -42.0

        /** Сколько громких кадров (в сумме) нужно, чтобы считать, что речь была. */
        const val MIN_SPEECH_MS = 180

        /** Средний квадрат отсчёта → dBFS (0 dBFS — полная шкала 16 бит). */
        fun dbfs(meanSquare: Double): Double {
            val rms = sqrt(meanSquare) / 32768.0
            return if (rms <= 1e-9) -180.0 else 20 * log10(rms)
        }
    }
}
