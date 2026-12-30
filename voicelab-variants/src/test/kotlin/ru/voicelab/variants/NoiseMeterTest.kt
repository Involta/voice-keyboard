package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseMeterTest {
    @Test
    fun quietSpeechShowsQuietHint() {
        val m = NoiseMeter()
        repeat(10) { m.add(0.03f) }
        assertNull(m.hint)
        repeat(5) { m.add(0.25f) }
        assertEquals(NoiseMeter.Hint.QUIET, m.hint)
    }

    @Test
    fun loudSpeechNoHint() {
        val m = NoiseMeter()
        repeat(10) { m.add(0.03f) }
        repeat(5) { m.add(1f) }
        assertNull(m.hint)
    }

    @Test
    fun noisyRoomShowsNoisyHint() {
        val m = NoiseMeter()
        repeat(20) { m.add(0.2f) }
        assertEquals(NoiseMeter.Hint.NOISY, m.hint)
    }

    @Test
    fun speakingLoudlyWithFluctuationIsNotNoise() {
        val m = NoiseMeter()
        repeat(15) { m.add(if (it % 2 == 0) 0.25f else 0.9f) }
        assertNull(m.hint)
    }

    @Test
    fun saturatedSteadyNoiseIsNoisy() {
        val m = NoiseMeter()
        repeat(12) { m.add(1f) }
        assertEquals(NoiseMeter.Hint.NOISY, m.hint)
    }

    @Test
    fun resetClears() {
        val m = NoiseMeter()
        repeat(20) { m.add(0.2f) }
        m.reset()
        assertNull(m.hint)
        assertEquals(0f, m.noiseLevel)
    }

    @Test
    fun autoGainBoostsQuietSpeechNotNoise() {
        val g = AutoGain()
        repeat(12) { g.apply(ShortArray(1600) { ((it % 20) * 60 - 570).toShort() }) } // ~0.01 rms
        assertTrue("gain ${g.gain}", g.gain > 1.5)
        g.reset()
        val noise = ShortArray(1600) { if (it % 2 == 0) 10 else -10 }
        repeat(12) { g.apply(noise) }
        assertEquals(1.0, g.gain, 0.001)
    }
}
