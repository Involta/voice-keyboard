package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingInsertSendTest {
    private val field = PendingInsert.Field("com.app", 7, inputType = 0x1 or 0x20)

    @Test
    fun sendFlagTravelsWithText() {
        val p = PendingInsert()
        p.put(field, "привет", 0, send = true)
        val ins = p.take(PendingInsert.Field("com.app", 7), 10)
        assertEquals("привет", ins?.text)
        assertTrue(ins?.send == true)
        assertNull(p.take(PendingInsert.Field("com.app", 7), 20))
    }

    @Test
    fun defaultIsNotSend() {
        val p = PendingInsert()
        p.put(field, "привет", 0)
        val ins = p.take(field, 10)
        assertEquals("привет", ins?.text)
        assertFalse(ins?.send == true)
        assertNull(p.take(field, 30))
    }

    @Test
    fun newTextReplacesSendFlag() {
        val p = PendingInsert()
        p.put(field, "раз", 0, send = true)
        p.put(field, "два", 10, send = false)
        val ins = p.take(field, 20)
        assertEquals("два", ins?.text)
        assertFalse(ins?.send == true)
    }
}
