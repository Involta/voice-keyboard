package com.involta.voice.words

import com.involta.voice.keys.DoubleEnter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Enter: перенос строки исправляет как пробел; при отправке слово не исправляется (решение — в клавиатуре). */
class EnterFixTest {
    private val s = Suggester(buildTestDict(mapOf("пятница" to 93, "привет" to 150)))
    private fun plate(c: WordContext, t: List<Touch?>?) = s.suggest(c.typed, c.previous, t)

    @Test
    fun newLineFixesLikeSpace() {
        assertEquals("привет", SeparatorFix.decide(WordContext("прилвет", null), null, ::plate)?.corrected)
        assertEquals("пятница", SeparatorFix.decide(WordContext("пятнца", null), null, ::plate)?.corrected)
    }

    @Test
    fun helpSaysSendDoesNotFix() {
        val text = HelpText.parts().joinToString("\n") { it.text }
        assertTrue(text.contains("По пробелу, переносу строки и знакам . , ! ? ; : ) ( [ ] { } \" « » „ “ ” ‹ › — – … / \\ * & < > + = | # \$ % ~ ¿ ¡"))
        assertTrue(text.contains("Не исправляют: - _ @ ` ' и цифры. При отправке («Отправить», «Готово») слово не исправляется."))
        assertFalse(text.contains("до 22 dp: отменить"))
    }
}

/** Точка двойным переносом строки. */
class DoubleEnterTest {
    @Test
    fun periodAfterWord() {
        // «Привет, как дела» ↵ — точки нет (перед курсором ещё нет переноса).
        assertFalse(DoubleEnter.period("Привет, как дела"))
        // ↵ ещё раз — точка в конце строки.
        assertTrue(DoubleEnter.period("Привет, как дела\n"))
        assertTrue(DoubleEnter.period("Привет, как дела.\n\nЯ дома\n"))
    }

    @Test
    fun digitAtTheEnd() = assertTrue(DoubleEnter.period("встреча в 10\n"))

    @Test
    fun noPeriodAfterSignOrEmoji() {
        assertFalse(DoubleEnter.period("Как дела?\n"))
        assertFalse(DoubleEnter.period("Привет!\n"))
        assertFalse(DoubleEnter.period("Привет 😀\n"))
        assertFalse(DoubleEnter.period("слово \n"))
    }

    @Test
    fun noPeriodOnEmptyLine() {
        assertFalse(DoubleEnter.period("\n"))
        assertFalse(DoubleEnter.period("Привет.\n\n"))
        assertFalse(DoubleEnter.period(""))
    }

    @Test
    fun threeEntersPeriodOnce() {
        var text = "Привет"
        repeat(3) {
            text = if (DoubleEnter.period(text)) text.dropLast(1) + ".\n\n" else text + "\n"
        }
        assertEquals("Привет.\n\n\n", text)
        assertEquals(1, text.count { it == '.' })
    }
}

/** На каких знаках после слова исправляется опечатка. */
class CorrectSignsTest {
    private val s = Suggester(buildTestDict(mapOf("привет" to 150)))
    private fun plate(c: WordContext, t: List<Touch?>?) = s.suggest(c.typed, c.previous, t)

    @Test
    fun everyWordSeparatorCorrects() {
        val signs = ".,!?;:)([]{}\"«»„“”‹›—–…/\\*&<>+=|#\$%~¿¡"
        for (c in signs) assertTrue("знак $c", HelpText.correctsOn(c))
        assertEquals(signs.length, HelpText.CORRECT_SIGNS.length)
        // Слово перед знаком исправляется одинаково для любого знака: «прилвет» + знак → «привет» + знак.
        for (c in signs) {
            val ctx = WordContext.of("Я сказал прилвет")
            assertEquals("знак $c", "привет", SeparatorFix.decide(ctx, null, ::plate)?.corrected)
        }
    }

    @Test
    fun joinersAndDigitsDoNotCorrect() {
        for (c in "-_＠@`'0123456789") assertFalse("знак $c", HelpText.correctsOn(c))
        for (c in "ab") assertFalse(HelpText.correctsOn(c))
    }
}
