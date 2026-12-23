package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Отмена замены, как у iPhone: ⌫ стирает разделитель, исходное — в подсказках, тап его возвращает. */
class CorrectionUndoTest {
    private val c = AutoCorrection("Набирац", "Набирай", " ")

    /** ⌫ как в клавиатуре: сразу после замены — только разделитель, иначе один знак. */
    private fun erase(text: String, last: AutoCorrection?): Pair<String, AutoCorrection?> {
        val n = last?.let { CorrectionUndo.eraseSeparator(it, text) }
        return if (n != null) text.dropLast(n) to last else text.dropLast(1) to null
    }

    @Test
    fun backspaceAfterSpaceReplacementErasesOnlySpace() {
        val (t, offer) = erase("Я Набирай ", c)
        assertEquals("Я Набирай", t)
        assertTrue(CorrectionUndo.offered(offer!!, t))
        val row = CorrectionUndo.row(offer)
        assertEquals(listOf("«Набирац»", "Набирай", null), SuggestionRow.labels(null, row))
        // Вставляется без кавычек; плашки (замены пробелом) нет.
        assertEquals("Набирац", SuggestionRow.cells(null, row)[0])
        assertNull(row.autocorrect)
    }

    @Test
    fun tapOnOriginalBringsItBackWithoutSpace() {
        val t = erase("Я Набирай ", c).first
        val restored = t.dropLast(CorrectionUndo.restoreLength(c)) + c.original
        assertEquals("Я Набирац", restored)
        // Исходное уже стоит — второй раз не предлагается.
        assertFalse(CorrectionUndo.offered(c, restored))
    }

    @Test
    fun secondBackspaceErasesLetter() {
        val (t, offer) = erase("Я Набирай ", c)
        val (t2, _) = erase(t, null)
        assertEquals("Я Набира", t2)
        assertFalse(CorrectionUndo.offered(offer!!, t2))
    }

    @Test
    fun typingOnDropsTheOffer() {
        val t = erase("Я Набирай ", c).first
        assertFalse(CorrectionUndo.offered(c, t + "т"))
        assertFalse(CorrectionUndo.offered(c, "$t "))
    }

    @Test
    fun punctuationReplacementWorksTheSame() {
        val comma = AutoCorrection("пришол", "пришёл", ",")
        val (t, offer) = erase("Я пришёл,", comma)
        assertEquals("Я пришёл", t)
        assertTrue(CorrectionUndo.offered(offer!!, t))
    }

    @Test
    fun replacedWordAlreadyChangedNothingToUndo() {
        assertNull(CorrectionUndo.eraseSeparator(c, "Я Набирай д"))
        // Слово — лишь конец другого: не предлагать.
        assertFalse(CorrectionUndo.offered(c, "Я ПереНабирай"))
    }
}
