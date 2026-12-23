package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnterRuleTest {
    private val text = 0x1
    private val multiLine = 0x1 or 0x20000

    @Test
    fun actionsFromImeOptions() {
        assertEquals(EnterKind.SEND, EnterRule.of(4, text).kind)
        assertEquals(EnterKind.NEXT, EnterRule.of(5, text).kind)
        assertEquals(EnterKind.SEARCH, EnterRule.of(3, text).kind)
        assertEquals(EnterKind.DONE, EnterRule.of(6, text).kind)
        assertEquals(EnterKind.GO, EnterRule.of(2, text).kind)
        assertEquals(EnterKind.PREVIOUS, EnterRule.of(7, text).kind)
        assertEquals(4, EnterRule.of(4, text).actionId)
    }

    @Test
    fun noEnterActionMeansNewLine() {
        assertEquals(EnterKind.NEW_LINE, EnterRule.of(4 or 0x40000000, multiLine).kind)
    }

    @Test
    fun unspecifiedOrNoneMeansNewLine() {
        assertEquals(EnterKind.NEW_LINE, EnterRule.of(0, multiLine).kind)
        assertEquals(EnterKind.NEW_LINE, EnterRule.of(1, text).kind)
    }

    @Test
    fun multiLineDetection() {
        assertTrue(EnterRule.isMultiLine(multiLine))
        assertFalse(EnterRule.isMultiLine(text))
        assertFalse(EnterRule.isMultiLine(0x2 or 0x20000))
    }

    @Test
    fun passwordFields() {
        assertTrue(EnterRule.isPassword(0x1 or 0x80))
        assertTrue(EnterRule.isPassword(0x1 or 0x90))
        assertTrue(EnterRule.isPassword(0x1 or 0xe0))
        assertTrue(EnterRule.isPassword(0x2 or 0x10))
        assertFalse(EnterRule.isPassword(0x1 or 0x20))
        assertFalse(EnterRule.isPassword(0x1))
    }

    @Test
    fun numberFieldsStartOnDigits() {
        assertEquals(Sheet.SYMBOLS, EnterRule.startSheet(0x2))
        assertEquals(Sheet.SYMBOLS, EnterRule.startSheet(0x3))
        assertEquals(Sheet.LETTERS, EnterRule.startSheet(text))
    }
}
