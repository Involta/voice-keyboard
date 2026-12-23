package com.involta.voice.edit

import org.junit.Assert.assertEquals
import org.junit.Test

class RangeSnapTest {
    // «мама мыла раму вчера»
    private val w = listOf(0 to 4, 5 to 9, 10 to 14, 15 to 20)

    @Test
    fun sameWord() = assertEquals(5 to 9, RangeSnap.snap(w, 1, 7))

    @Test
    fun forwardSnapsToWholeWords() {
        assertEquals(5 to 14, RangeSnap.snap(w, 1, 11))
        assertEquals(5 to 14, RangeSnap.snap(w, 1, 14))
        // Между словами — до последнего пройденного.
        assertEquals(5 to 9, RangeSnap.snap(w, 1, 9))
        assertEquals(5 to 20, RangeSnap.snap(w, 1, 100))
    }

    @Test
    fun backwardSnapsToWholeWords() {
        assertEquals(0 to 9, RangeSnap.snap(w, 1, 2))
        assertEquals(0 to 14, RangeSnap.snap(w, 2, 0))
        assertEquals(10 to 14, RangeSnap.snap(w, 2, 9))
    }
}
