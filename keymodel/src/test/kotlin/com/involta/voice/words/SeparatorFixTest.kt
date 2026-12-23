package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeparatorFixTest {
    /** Набрать [word] с касаниями [taps] (по букве), как клавиатура. */
    private fun typed(word: String, taps: List<Touch?>): WordTouches =
        WordTouches().apply { word.forEachIndexed { i, c -> typed(c.toString(), taps[i]) } }

    private fun plateOf(s: Suggester) = { c: WordContext, t: List<Touch?>? -> s.suggest(c.typed, c.previous, t) }

    @Test
    fun spaceTakesThePlateComputedWithTouches() {
        // «коь»: Ь — сосед Т в ряду; касание у правого края Ь (к Б) делает Т далёкой.
        val s = Suggester(buildTestDict(mapOf("кот" to 100)))
        val ctx = WordContext("коь", null)
        val away = typed("коь", listOf(null, null, touchOn('ь', dx = 12f)))
        // Без касаний решение было бы «кот», с касаниями плашки нет.
        assertEquals("кот", s.suggest("коь", null, null).autocorrect)
        assertNull(s.suggest("коь", null, away.forWord("коь")).autocorrect)
        assertNull(SeparatorFix.decide(ctx, away, plateOf(s)))
        // Касаний нет (другое поле) — пересчёт без них дал бы замену.
        val cleared = typed("коь", listOf(null, null, touchOn('ь', dx = 12f))).apply { reset() }
        assertNotNull(SeparatorFix.decide(ctx, cleared, plateOf(s)))
    }

    @Test
    fun touchTowardsUpperKeyGivesThePlateWord() {
        // Л — над Ь: без касаний правка дорогая (плашки нет), касание у верхнего края — дёшево.
        val s = Suggester(buildTestDict(mapOf("кол" to 100)))
        val ctx = WordContext("коь", null)
        assertNull(s.suggest("коь", null, null).autocorrect)
        val up = typed("коь", listOf(null, null, touchOn('ь', dy = -20f)))
        val plate = s.suggest("коь", null, up.forWord("коь"))
        assertEquals("кол", plate.autocorrect)
        val fix = SeparatorFix.decide(ctx, up, plateOf(s))!!
        assertEquals("коь", fix.original)
        assertEquals(plate.autocorrect, fix.corrected)
    }

    @Test
    fun noPlateNoReplacement() {
        val s = Suggester(buildTestDict(mapOf("кот" to 100, "кнопка" to 150)))
        val taps = listOf<Touch?>(null, null, null, null, null, null)
        // Слово есть в словаре, короткое, пусто — замены нет.
        assertNull(SeparatorFix.decide(WordContext("кнопка", null), typed("кнопка", taps), plateOf(s)))
        assertNull(SeparatorFix.decide(WordContext("ко", null), typed("ко", taps), plateOf(s)))
        assertNull(SeparatorFix.decide(WordContext("", null), WordTouches(), plateOf(s)))
        // Плашка ещё не посчитана (словарь открывается) — тоже без замены.
        assertNull(SeparatorFix.decide(WordContext("коь", null), typed("коь", taps)) { _, _ -> null })
    }

    @Test
    fun punctuationDecidesLikeSpace() {
        // Знак и пробел зовут одно и то же решение с одними и теми же касаниями слова.
        val s = Suggester(buildTestDict(mapOf("кол" to 100)))
        val up = listOf<Touch?>(null, null, touchOn('ь', dy = -20f))
        val seen = ArrayList<List<Touch?>?>()
        val plate = { c: WordContext, t: List<Touch?>? -> seen.add(t); s.suggest(c.typed, c.previous, t) }
        val bySpace = SeparatorFix.decide(WordContext("коь", null), typed("коь", up), plate)
        // Клавиатура: касания берутся до того, как знак их сбросит.
        val w = typed("коь", up)
        val before = w.forWord("коь")
        w.typed(",", null)
        val byComma = SeparatorFix.decide(WordContext("коь", null), before, plate)
        assertEquals(bySpace, byComma)
        assertEquals(seen[0], seen[1])
        assertEquals("кол", byComma!!.corrected)
    }

    @Test
    fun backspaceUndoAsBefore() {
        val fix = SeparatorFix.decide(WordContext("коь", null), typed("коь", listOf(null, null, touchOn('ь', dy = -20f))),
            plateOf(Suggester(buildTestDict(mapOf("кол" to 100)))))!!
        val done = AutoCorrection(fix.original, fix.corrected, " ")
        assertTrue(done.canRevert("мы кол "))
        assertFalse(done.canRevert("мы кол д"))
    }
}
