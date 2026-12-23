package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Портрет (строки подсказок нет): ⌫ сразу после замены пробелом или знаком возвращает исходное
 * слово одним нажатием, без разделителя; на пробеле после этого — обычная подпись языка.
 */
class PortraitEraseUndoTest {
    /** ⌫ как в портрете: сразу после замены — откат целиком, иначе один знак. */
    private fun erase(text: String, last: AutoCorrection?): String {
        val back = last?.let { CorrectionUndo.eraseBack(it, text) } ?: return text.dropLast(1)
        return text.dropLast(back.first) + back.second
    }

    @Test
    fun spaceReplacementReturnsOriginal() {
        val c = AutoCorrection("привкт", "Привет", " ")
        assertEquals("привкт", erase("Привет ", c))
        assertEquals("Ну привкт", erase("Ну Привет ", c))
    }

    @Test
    fun signReplacementReturnsOriginalWithoutSign() {
        assertEquals("Ну привкт", erase("Ну привет,", AutoCorrection("привкт", "привет", ",")))
        assertEquals("Ну привкт", erase("Ну привет.", AutoCorrection("привкт", "привет", ".")))
        assertEquals("Ну привкт", erase("Ну привет\n", AutoCorrection("привкт", "привет", "\n")))
    }

    /** Замены перед курсором уже нет (курсор ушёл, дописали) — обычное стирание. */
    @Test
    fun noLongerThere() {
        val c = AutoCorrection("привкт", "привет", " ")
        assertNull(CorrectionUndo.eraseBack(c, "привет м"))
        assertNull(CorrectionUndo.eraseBack(c, "привет"))
        assertEquals("привет", erase("привет ", null))
    }

    /** Замена без разделителя (её нет в клавиатуре) не откатывается этим ⌫. */
    @Test
    fun withoutSeparator() {
        assertNull(CorrectionUndo.eraseBack(AutoCorrection("привкт", "привет", ""), "привет"))
    }

    /** Слово выбрано тапом (подсказка, ✦): отката нет — ⌫ стирает как обычно. */
    @Test
    fun tapIsNotUndone() {
        assertNull(AutoCorrection.undoable("пришол", "пришёл", " ", AutoCorrection.By.TAP))
    }

    /** После отката исходное не предлагается снова, пробел показывает язык. */
    @Test
    fun afterUndo() {
        val c = AutoCorrection("привкт", "привет", " ")
        val t = erase("привет ", c)
        assertFalse(CorrectionUndo.offered(c, t))
        assertNull(CorrectionUndo.eraseBack(c, t))
        assertNull(SuggestionRow.spaceWord(Suggestions("привкт", null, null, null)))
    }
}
