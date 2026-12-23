package com.involta.voice.words

import com.involta.voice.keys.Sheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordsGateTest {
    @Test
    fun signFromSymbolSheetsCorrects() {
        for (sheet in Sheet.values()) assertTrue("$sheet", WordsGate.correction(fieldOk = true, autocorrect = true, sheet = sheet))
        // «спасибр» + «)» с листа «123»: знак — повод исправить, слово исправляется.
        assertTrue(HelpText.correctsOn(')'))
        val s = Suggester(buildTestDict(mapOf("спасибо" to 150)))
        val fix = SeparatorFix.decide(WordContext.of("Спасибр"), null) { c, t -> s.suggest(c.typed, c.previous, t) }
        assertEquals("спасибо", fix?.corrected?.lowercase())
    }

    @Test
    fun offWhenFieldOrSettingForbids() {
        for (sheet in Sheet.values()) {
            assertFalse(WordsGate.correction(fieldOk = false, autocorrect = true, sheet = sheet))
            assertFalse(WordsGate.correction(fieldOk = true, autocorrect = false, sheet = sheet))
        }
        // Исключения — без замены и с листа знаков.
        for (c in "-_＠@`'0123456789") assertFalse(HelpText.correctsOn(c))
    }
}
