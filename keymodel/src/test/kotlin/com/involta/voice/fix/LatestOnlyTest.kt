package com.involta.voice.fix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatestOnlyTest {
    @Test
    fun newerRequestReplacesWaitingOne() {
        val computed = ArrayList<String>()
        val r = LatestOnly<String, String> { s, _ -> computed += s; s.uppercase() }
        assertTrue(r.submit("а"))
        assertTrue(r.submit("аб"))
        assertEquals("аб" to "АБ", r.runNext())
        assertNull(r.runNext())
        assertEquals(listOf("аб"), computed)
    }

    @Test
    fun runningRequestIsCancelledByNewInput() {
        lateinit var r: LatestOnly<String, String>
        var sawCancel = false
        r = LatestOnly { s, job ->
            // Пока считалось — новый ввод.
            if (s == "старое") { r.submit("новое"); sawCancel = job.cancelled; null.takeIf { job.cancelled } ?: s } else s
        }
        assertTrue(r.submit("старое"))
        assertNull("устаревший итог не отдаётся", r.runNext())
        assertTrue(sawCancel)
        assertEquals("новое" to "новое", r.runNext())
    }

    @Test
    fun staleResultIsDroppedEvenIfComputed() {
        lateinit var r: LatestOnly<String, String>
        r = LatestOnly { s, _ -> if (s == "1") r.submit("2"); s }
        r.submit("1")
        assertNull(r.runNext())
        assertNull(r.resultFor("1"))
        assertEquals("2" to "2", r.runNext())
    }

    @Test
    fun sameInputIsNotComputedTwice() {
        var n = 0
        val r = LatestOnly<String, String> { s, _ -> n++; s }
        r.submit("текст"); r.runNext()
        assertFalse(r.submit("текст"))
        assertEquals("текст", r.resultFor("текст"))
        // Тот же вход ещё ждёт — повторный запрос его не сбрасывает.
        assertTrue(r.submit("другой"))
        assertTrue(r.submit("другой"))
        r.runNext()
        assertEquals(2, n)
    }

    @Test
    fun cancelDropsEverything() {
        val r = LatestOnly<String, String> { s, _ -> s }
        r.submit("а")
        r.cancel()
        assertNull(r.runNext())
    }
}
