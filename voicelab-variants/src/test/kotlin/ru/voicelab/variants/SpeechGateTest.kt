package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class SpeechGateTest {
    private val rate = 16_000

    /** Синус с амплитудой [amp] (доля полной шкалы), [ms] миллисекунд. */
    private fun tone(ms: Int, amp: Double): ShortArray =
        ShortArray(rate * ms / 1000) { i -> (sin(2 * PI * 220 * i / rate) * amp * 32767).toInt().toShort() }

    /** Шум фона примерно −60 dBFS. */
    private fun noise(ms: Int, seed: Int = 1): ShortArray {
        val r = Random(seed)
        return ShortArray(rate * ms / 1000) { (r.nextDouble(-1.0, 1.0) * 55).toInt().toShort() }
    }

    private fun feedInChunks(g: SpeechGate, pcm: ShortArray, chunk: Int = 1600) {
        var i = 0
        while (i < pcm.size) {
            val n = minOf(chunk, pcm.size - i)
            g.accept(pcm.copyOfRange(i, i + n))
            i += n
        }
    }

    @Test fun digitalSilence_isNotSpeech() {
        val g = SpeechGate()
        feedInChunks(g, ShortArray(rate * 3))
        assertFalse(g.speechDetected)
        assertEquals(0, g.loudMs)
    }

    @Test fun roomNoise_isNotSpeech() {
        val g = SpeechGate()
        feedInChunks(g, noise(3000))
        assertFalse(g.speechDetected)
    }

    @Test fun singleClick_isNotSpeech() {
        val g = SpeechGate()
        feedInChunks(g, noise(1000))
        feedInChunks(g, tone(40, 0.8)) // щелчок 40 мс
        feedInChunks(g, noise(1000, seed = 2))
        assertFalse(g.speechDetected)
    }

    @Test fun fewClicks_belowTotal_isNotSpeech() {
        val g = SpeechGate()
        repeat(3) {
            feedInChunks(g, tone(30, 0.8))
            feedInChunks(g, noise(500, seed = it + 3))
        }
        assertFalse(g.speechDetected)
    }

    @Test fun speech_isDetected() {
        val g = SpeechGate()
        feedInChunks(g, noise(500))
        assertFalse(g.speechDetected)
        feedInChunks(g, tone(600, 0.1)) // −20 dBFS
        assertTrue(g.speechDetected)
    }

    @Test fun quietSpeech_aboveThreshold_isDetected() {
        val g = SpeechGate()
        feedInChunks(g, tone(400, 0.02)) // около −37 dBFS
        assertTrue(g.speechDetected)
    }

    @Test fun shortWords_addUp() {
        val g = SpeechGate()
        repeat(3) {
            feedInChunks(g, tone(80, 0.1), chunk = 333)
            feedInChunks(g, noise(200, seed = it + 10), chunk = 333)
        }
        assertTrue(g.speechDetected)
    }

    @Test fun dbfs_fullScaleSine_isAboutMinus3() {
        val ms = 0.5 * 32767.0 * 32767.0
        assertEquals(-3.0, SpeechGate.dbfs(ms), 0.1)
    }
}
