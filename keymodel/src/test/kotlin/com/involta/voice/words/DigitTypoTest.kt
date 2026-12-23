package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Цифра внутри слова — промах по букве верхнего ряда под ней («интер4сно» → «интересно»). */
class DigitTypoTest {
    private val dict = buildTestDict(mapOf("интересно" to 200, "интерес" to 150, "привет" to 200, "пример" to 120, "кошка" to 150, "город" to 150))
    private val s = Suggester(dict)

    @Test
    fun onlyOneDigitBetweenLetters() {
        assertTrue(DigitTypo.inside("интер4сно"))
        assertTrue(DigitTypo.inside("пр4вет"))
        for (w in listOf("3дшка", "5г", "covid19", "2й", "ин4ер5сно", "1234", "кот4", "4кот", "к4"))
            assertFalse(w, DigitTypo.inside(w))
    }

    @Test
    fun digitAboveTheLetterIsFixed() {
        val r = s.suggest("интер4сно", null)
        assertEquals("интересно", r.autocorrect)
        // Плашка в середине, набранное («оставить») — слева.
        assertEquals("интересно", r.middle)
        assertEquals("интер4сно", r.left)
        assertEquals("Интересно", s.suggest("Интер4сно", null).autocorrect)
    }

    @Test
    fun digitBetweenKAndE() {
        // Под «4» — «к» и «е»: «прив4т» → «привет».
        val r = s.suggest("прив4т", null)
        assertEquals("привет", r.middle)
        assertEquals("привет", r.autocorrect)
    }

    @Test
    fun listFollowsTheDigitRow() {
        val m = TouchKeys("интер4сно")
        // Под «4» — «к» (ближайшая — DIGIT_DP) и «е»; буквы третьего ряда в списке нет.
        val list = m.lists[5]
        assertEquals(KeyCost('к', TouchKeys.DIGIT_DP), list[0])
        assertTrue(list.toString(), list.any { it.key == 'е' && it.dp <= Suggester.AUTO_DP })
        assertEquals(TouchKeys.NO, m.substitution(5, 'и'))
        // Цифра 1 — над й, 0 — над х (цифры на всю ширину 11 колонок).
        assertEquals('й', TouchKeys("а1б").lists[1][0].key)
        assertEquals('х', TouchKeys("а0б").lists[1][0].key)
    }

    @Test
    fun debugShowsTheDigitItself() {
        val x = s.explain("прив4т", null, centreTouches("прив4т"))
        val digit = x.letters[4]
        assertEquals('4', digit.letter)
        val text = ExplanationText.keys(digit)
        assertTrue(text, text.startsWith("4 → к ${TouchKeys.DIGIT_DP}"))
        assertFalse(text, text.contains("цифра"))
        assertTrue(ExplanationText.lines(x).none { it.text.contains("цифра") })
        // В таблице касаний — тоже сама цифра.
        assertEquals("4", DebugTable.touches(x)[4].pressed)
    }

    @Test
    fun othersAreLeftAlone() {
        for (w in listOf("5г", "covid19", "2й", "ин4ер5сно")) {
            assertEquals(w, Suggestions.None, s.suggest(w, null))
        }
        // Цифра в начале с тремя буквами и больше — промах (311), но без известного слова не исправляется.
        assertNull(s.suggest("3дшка", null).autocorrect)
    }

    @Test
    fun debugAndLogShowDigitEdit() {
        val x = s.explain("интер4сно", null)
        assertEquals("интересно", x.decision.autocorrect)
        val c = x.candidates.first { it.word == "интересно" }
        assertEquals("4→е", c.edits)
        val line = SuggestLog.json(SuggestLog.Entry(x, "интересно", SuggestLog.How.AUTOCORRECT))
        assertTrue(line, line.contains("4→е"))
    }

    @Test
    fun touchesKeptForDigitInside() {
        val t = WordTouches()
        for (c in "интер") t.typed(c.toString(), Touch(0f, 0f))
        t.typed("4", null)
        for (c in "сно") t.typed(c.toString(), Touch(0.1f, 0f))
        val got = t.forWord("интер4сно")
        assertNotNull(got)
        assertNull(got!![5])
        val sep = SeparatorFix.decide(WordContext.of("интер4сно"), t) { ctx, touches -> s.suggest(ctx.typed, ctx.previous, touches) }
        assertEquals("интересно", sep?.corrected)
        // Цифра в начале: касания есть; без известного слова под цифрой — не исправляется (311).
        val u = WordTouches()
        u.typed("3", null)
        for (c in "дшка") u.typed(c.toString(), Touch(0f, 0f))
        assertEquals(5, u.forWord("3дшка")!!.size)
        assertNull(s.suggest("3дшка", null, u.forWord("3дшка")).autocorrect)
    }
}
