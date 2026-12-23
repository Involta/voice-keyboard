package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplanationTest {
    private val dict = buildTestDict(mapOf(
        "привет" to 81, "привел" to 74, "приветы" to 20, "кнопка" to 150, "кнопки" to 140,
        "кот" to 200, "код" to 180, "редкий" to 10, "редкие" to 9,
    ))

    private fun same(s: Suggester, typed: String, touches: List<Touch?>? = null) {
        val x = s.explain(typed, null, touches)
        assertEquals("подсказки «$typed»", s.suggest(typed, null, touches), x.suggestions)
        assertEquals("автозамена «$typed»", x.suggestions.autocorrect, x.decision.autocorrect)
    }

    @Test
    fun explanationMatchesSuggesterDecision() {
        val s = Suggester(dict) { listOf("Привеьчик") }
        for (w in listOf("привеь", "Привеь", "кнопка", "кнпока", "кгопка", "кот", "ко", "редкй", "АПК", "пр", "", "12", "Привеьч"))
            same(s, w)
        same(s, "привеь", centreTouches("приве") + touchOn('ь', dx = -12f))
        same(s, "привеь", "привеь".map { touchOn(it, dx = -9f, dy = 3f) })
    }

    @Test
    fun autocorrectExplainedWithNumbers() {
        val x = Suggester(dict).explain("привеь", null)
        assertEquals("привет", x.decision.autocorrect)
        assertTrue(x.decision.checks.all { it.ok })
        val best = x.candidates.first()
        assertEquals("привет", best.word)
        assertEquals(Explanation.Source.CORRECTION, best.source)
        assertEquals("ь→т (конец −${Suggester.LAST_NEIGHBOUR})", best.edits)
        // Итог = частота − правка + связь + бонус, и цена правки — та, что нашёл словарь.
        assertEquals(-best.cost + Suggester.weighted(best.freq) + best.link + best.bonus, best.total)
        assertEquals(81, best.freq)
        val dist = dict.near("привеь", Suggester.NEAR_DP, model = TouchKeys("привеь")).first { it.word == "привет" }.distance
        assertEquals(dist, Edits.describe("привеь", "привет").cost)
        // Последняя буква — соседняя клавиша нужной: замена дешевле на LAST_NEIGHBOUR.
        assertEquals(dist - Suggester.LAST_NEIGHBOUR, best.cost)
        assertNull(x.typedFreq)
    }

    @Test
    fun everyCandidateTotalAddsUp() {
        val s = Suggester(dict) { listOf("кнопочка") }
        for (w in listOf("кноп", "кнпока", "кот", "привеь")) for (c in s.explain(w, null).candidates)
            assertEquals("$w → ${c.word}", -c.cost + Suggester.weighted(c.freq) + c.link + c.bonus, c.total)
    }

    @Test
    fun noAutocorrectExplainsWhy() {
        val s = Suggester(dict)
        val known = s.explain("кнопка", null)
        assertNull(known.decision.autocorrect)
        assertTrue(known.decision.rule, known.decision.rule.startsWith("в словаре"))
        assertEquals(150, known.typedFreq)
        // Редкое слово через правку: касания подходят, итог — нет.
        val rare = s.explain("редкй", null)
        assertNull(rare.decision.autocorrect)
        assertTrue(rare.decision.checks.toString(), rare.decision.checks.any { !it.ok && it.text.startsWith("итог") })
        // Короткое и аббревиатура.
        assertFalse(s.explain("ко", null).decision.checks[1].ok)
        assertFalse(s.explain("КНПОКА", null).decision.checks[1].ok)
    }

    @Test
    fun editsDescribeKinds() {
        assertEquals("ь→т", Edits.describe("привеь", "привет").label)
        assertEquals("+н", Edits.describe("копка", "кнопка").label)
        assertEquals("−р", Edits.describe("ркнопка", "кнопка").label)
        assertEquals("по↔оп", Edits.describe("кнпока", "кнопка").label)
        assertEquals(0, Edits.describe("кот", "кот").cost)
    }

    @Test
    fun touchListsAreByDistance() {
        // Без касания — как в середине клавиши: сама клавиша 0, соседи в ряду ближе соседей по вертикали.
        val ь = TouchKeys("ь").lists[0]
        assertEquals(KeyCost('ь', 0), ь[0])
        val t = ь.first { it.key == 'т' }.dp
        val l = ь.first { it.key == 'л' }.dp
        assertTrue("т=$t < л=$l", t < l)
        assertTrue(ь.size <= 1 + TouchKeys.NEIGHBOURS)
        assertTrue(ь.zipWithNext().all { (a, b) -> a.dp <= b.dp })
        // Далёкой буквы в списке нет — такое прочтение не рассматривается.
        assertEquals(TouchKeys.NO, TouchKeys("ь").substitution(0, 'з'))
        assertEquals(TouchKeys.VARIANT, TouchKeys("ь").substitution(0, 'ъ'))
        // Касание у левого края Ь: Т дешевле, чем из середины.
        val edge = TouchKeys("ь", listOf(touchOn('ь', dx = -12f))).substitution(0, 'т')
        assertTrue("$edge < $t", edge < t)
        assertTrue("$edge", edge <= 10)
    }

    @Test
    fun missOutsideKeysIsMarked() {
        val r = KeyRects.PHONE.of('р')!!
        // Ниже клавиши Р на 4 dp (в зазоре): первая — Р, цена 4; касание мимо клавиш.
        val below = Touch(0f, 0.6f, KeyHit(r.left, r.top, r.right, r.bottom, r.centerX, r.bottom + 4f))
        val m = TouchKeys("р", listOf(below))
        assertEquals('р', m.lists[0][0].key)
        assertEquals(4, m.lists[0][0].dp)
        assertTrue(m.miss[0])
        assertFalse(TouchKeys("р", listOf(touchOn('р'))).miss[0])
    }

    // ---- лог ----

    private fun entry(word: String, how: SuggestLog.How = SuggestLog.How.TYPED) =
        SuggestLog.Entry(Suggester(dict).explain(word, null), word, how)

    @Test
    fun ringIsBounded() {
        val log = SuggestLog(capacity = 5)
        repeat(12) { log.finish(entry("привеь", SuggestLog.How.AUTOCORRECT)) }
        log.flush()
        assertEquals(5, log.size)
        val line = SuggestLog.json(entry("привеь", SuggestLog.How.AUTOCORRECT))
        repeat(20) { log.add(line) }
        assertEquals(5, log.size)
        assertEquals(SuggestLog.CAPACITY, SuggestLog().capacity)
    }

    @Test
    fun lastWordWaitsForUndo() {
        val log = SuggestLog()
        assertNull(log.finish(entry("привеь", SuggestLog.How.AUTOCORRECT)))
        log.undone()
        val line = log.finish(entry("кот"))!!
        assertTrue(line, line.contains("\"undone\":true"))
        assertTrue(line.contains("\"how\":\"autocorrect\""))
        assertTrue(line.contains("\"auto\":\"привет\""))
        // Слово без автозамены не ждёт и не пишется: отменять нечего.
        log.undone()
        assertNull(log.flush())
        assertEquals(1, log.size)
        log.finish(entry("привеь", SuggestLog.How.AUTOCORRECT))
        assertTrue(log.flush()!!.contains("\"undone\":false"))
        log.clear()
        assertEquals(0, log.size)
    }

    @Test
    fun jsonIsOneLineAndEscaped() {
        val e = SuggestLog.Entry(Suggester(dict).explain("кот", null), "a\"b\\\nc", SuggestLog.How.PICKED)
        val line = SuggestLog.json(e)
        assertFalse(line.contains('\n'))
        assertTrue(line.contains("a\\\"b\\\\\\u000ac"))
        assertTrue(line.startsWith("{") && line.endsWith("}"))
    }

    @Test
    fun notLoggedInPasswordsAndNoSuggestionFields() {
        val plain = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
        assertTrue(SuggestLog.allowed(Lang.RU, plain))
        assertFalse(SuggestLog.allowed(Lang.RU, plain.copy(password = true)))
        assertFalse(SuggestLog.allowed(Lang.RU, plain.copy(noSuggestions = true)))
        assertFalse(SuggestLog.allowed(Lang.RU, plain.copy(plainText = false)))
    }

    @Test
    fun rowSwipeDoesNotEatTaps() {
        val t = 48f
        assertEquals(0, RowSwipe.of(0f, 0f, t))
        assertEquals(0, RowSwipe.of(-20f, 5f, t))   // дрожание при тапе
        assertEquals(0, RowSwipe.of(-48f, 0f, t))   // ровно порог — ещё тап
        assertEquals(0, RowSwipe.of(-60f, 50f, t))  // наискосок/вниз — не свайп
        assertEquals(-1, RowSwipe.of(-80f, 10f, t))
        assertEquals(1, RowSwipe.of(80f, -10f, t))
    }

    @Test
    fun rareTypedWordDoesNotBlockTheFix() {
        val s = Suggester(buildTestDict(mapOf("лажно" to 10, "ладно" to 76, "ладна" to 20, "лажна" to 11)))
        // Част 10 — редкое: как слова нет, но кандидат употребимее на 50+.
        val x = s.explain("лажно", null)
        assertEquals("ладно", x.decision.autocorrect)
        assertEquals("набрано редкое слово (част 10): касания ≤ ${Suggester.AUTO_DP} dp, итог ≥ -${Suggester.AUTO_SCORE}, част +${Suggester.RARE_MORE}", x.decision.rule)
        assertTrue(x.decision.checks.any { it.short == "редкое, част 10 ≤ ${Suggester.RARE_FREQ}" })
        // Част 11 — уже не редкое: только подсказки.
        assertNull(s.suggest("лажна", null).autocorrect)
        // Кандидат употребимее меньше чем на 50 — не заменяется.
        val near = Suggester(buildTestDict(mapOf("лажно" to 10, "ладно" to 59)))
        assertNull(near.suggest("лажно", null).autocorrect)
        assertEquals("набрано редкое слово (част 10) — только подсказки", near.explain("лажно", null).decision.rule)
    }
}
