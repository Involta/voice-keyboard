package ru.voicelab.variants

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechLevelWindowTest {
    private fun w() = SpeechLevelWindow()

    @Test fun quietRoomSpeechAndPause() {
        val s = w()
        repeat(5) { assertFalse(s.add(0.03f)) }
        repeat(8) { assertTrue(s.add(0.6f)) }
        repeat(6) { assertFalse(s.add(0.03f)) }
        repeat(5) { assertTrue(s.add(0.5f)) }
    }

    @Test fun noisyRoomSpeechAndPause() {
        val s = w()
        repeat(10) { s.add(0.2f) } // ровный шум до речи не отличить от ровной речи
        repeat(10) { assertTrue(s.add(0.7f)) }
        repeat(5) { assertFalse(s.add(0.2f)) }
        repeat(5) { assertTrue(s.add(0.6f)) }
    }

    @Test fun continuousQuietSpeechIsNotSilence() {
        val s = w()
        repeat(30) { assertTrue(s.add(0.25f)) }
    }

    @Test fun continuousLoudSpeechIsNotSilence() {
        val s = w()
        for (i in 0 until 30) assertTrue(s.add(if (i % 2 == 0) 0.9f else 1f))
    }

    @Test fun quietSpeechInQuietRoom() {
        val s = w()
        repeat(5) { assertFalse(s.add(0.02f)) }
        repeat(10) { assertTrue(s.add(0.16f)) }
        repeat(5) { assertFalse(s.add(0.02f)) }
    }

    @Test fun longPauseStaysSilence() {
        val s = w()
        repeat(5) { assertFalse(s.add(0.03f)) }
        repeat(8) { assertTrue(s.add(0.7f)) }
        // Длинная пауза: порог не должен опуститься ниже шума и «разбудить» тишину.
        for (i in 0 until 30) {
            val loud = s.add(0.03f)
            assertFalse("кадр $i", loud)
        }
    }
}
