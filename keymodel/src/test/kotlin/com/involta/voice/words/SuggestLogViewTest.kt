package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestLogViewTest {
    private val s = Suggester(buildTestDict(mapOf("привет" to 81, "привел" to 74, "кнопка" to 150, "кот" to 200)))

    private fun lines(vararg e: SuggestLog.Entry): List<String> {
        val log = SuggestLog()
        e.forEach { log.finish(it) }
        log.flush()
        return log.lines()
    }

    private val touches = "привеь".mapIndexed { i, c -> touchOn(c, dx = -2f * i, dy = -3f) }
    private val auto = SuggestLog.Entry(s.explain("привеь", null, touches), "привет", SuggestLog.How.AUTOCORRECT, time = 1_000)
    private val plain = SuggestLog.Entry(s.explain("кнопка", null), "кнопка", SuggestLog.How.TYPED, time = 2_000)
    private val picked = SuggestLog.Entry(s.explain("кно", null), "кнопка", SuggestLog.How.PICKED, time = 3_000)

    private val auto2 = SuggestLog.Entry(s.explain("кнпока", null), "кнопка", SuggestLog.How.AUTOCORRECT, time = 4_000)

    /** Строка прежней версии: слово без автозамены. */
    private fun old(e: SuggestLog.Entry) = SuggestLog.json(e)

    @Test
    fun onlyAutocorrectIsLogged() {
        val log = SuggestLog()
        log.finish(auto)
        log.finish(plain)
        log.finish(picked)
        log.finish(auto2)
        log.undone()
        log.finish(plain)
        log.flush()
        val r = SuggestLogView.records(log.lines())
        assertEquals(listOf("кнпока", "привеь → привет"), r.map { it.title })
        assertEquals(listOf(SuggestLogView.Outcome.UNDONE, SuggestLogView.Outcome.AUTOCORRECT), r.map { it.outcome })
        assertEquals(listOf(4_000L, 1_000L), r.map { it.time })
        assertTrue(r.all { it.highlighted })
    }

    @Test
    fun oldRecordsWithoutAutocorrectAreHidden() {
        val file = listOf(old(plain), SuggestLog.json(auto), old(picked))
        // Экран не показывает их, даже если строки ещё в файле.
        assertEquals(listOf("привеь → привет"), SuggestLogView.records(file).map { it.title })
        // При чтении файла в кольцо они не берутся.
        val log = SuggestLog()
        assertEquals(listOf(false, true, false), file.map { log.add(it) })
        assertEquals(1, log.size)
    }

    @Test
    fun undoneAutocorrectIsHighlighted() {
        val log = SuggestLog()
        log.finish(auto.copy(undone = false))
        log.undone()
        log.flush()
        val r = SuggestLogView.records(log.lines()).single()
        assertEquals(SuggestLogView.Outcome.UNDONE, r.outcome)
        assertTrue(r.highlighted)
        assertEquals("автозамена отменена", r.outcome.label)
        // Отменили — в тексте осталось набранное.
        assertEquals("привеь", r.title)
    }

    @Test
    fun detailMatchesTheDebugWindow() {
        val r = SuggestLogView.records(lines(auto)).single()
        val x = r.explanation
        val orig = auto.explanation
        assertEquals(orig.typed, x.typed)
        assertEquals(orig.candidates, x.candidates)
        assertEquals(orig.decision.autocorrect, x.decision.autocorrect)
        assertEquals(orig.decision.checks, x.decision.checks)
        assertEquals(orig.typedFreq, x.typedFreq)
        assertEquals(orig.letters.map { it.letter }, x.letters.map { it.letter })
        assertEquals(orig.letters.map { it.keys }, x.letters.map { it.keys })
        assertEquals(orig.letters.map { it.miss }, x.letters.map { it.miss })
        assertEquals(orig.decision.rule, x.decision.rule)
        orig.letters.zip(x.letters).forEach { (a, b) ->
            assertEquals(a.touch!!.dx, b.touch!!.dx, 0.001f)
            assertEquals(a.touch!!.dy, b.touch!!.dy, 0.002f)
            assertEquals(a.touch!!.hit!!.x, b.touch!!.hit!!.x, 0.01f)
            assertEquals(a.touch!!.hit!!.bottom, b.touch!!.hit!!.bottom, 0.01f)
        }
        // Те же строки разбора, что в окне отладки (вероятности — с точностью лога).
        val shown = ExplanationText.lines(x)
        assertEquals(ExplanationText.lines(orig).map { it.kind }, shown.map { it.kind })
        assertTrue(shown.any { it.kind == ExplanationText.Kind.AUTO } && shown.any { it.kind == ExplanationText.Kind.BEST && it.text.contains("привет") })
    }

    @Test
    fun searchByTypedOrInserted() {
        val all = lines(auto, auto2)
        assertEquals(listOf("привеь → привет"), SuggestLogView.records(all, "привет").map { it.title })
        assertEquals(listOf("кнпока → кнопка"), SuggestLogView.records(all, "КНОП").map { it.title })
        assertEquals(2, SuggestLogView.records(all, "  ").size)
        assertTrue(SuggestLogView.records(all, "дом").isEmpty())
    }

    @Test
    fun emptyAndBrokenLinesAndOldLinesWithoutTime() {
        assertTrue(SuggestLogView.records(emptyList()).isEmpty())
        assertNull(SuggestLogView.parse("{не json"))
        assertNull(SuggestLogView.parse("{}"))
        val old = SuggestLog.json(auto).replace("\"time\":1000,", "")
        val r = SuggestLogView.parse(old)!!
        assertNull(r.time)
        assertEquals("привеь → привет", r.title)
        assertEquals(1, SuggestLogView.records(listOf("мусор", old)).size)
    }

    // ---- удаление ----

    /** Лог «после перезапуска»: заново из строк файла. */
    private fun reload(lines: List<String>) = SuggestLog().apply { lines.forEach { add(it) } }

    @Test
    fun deleteOneRecordKeepsOthersAndSurvivesRestart() {
        val log = reload(lines(auto, auto2, auto.copy(time = 5_000)))
        val target = SuggestLogView.records(log.lines())[1]
        assertEquals(4_000L, target.time)
        assertTrue(log.remove(target.line))
        val after = SuggestLogView.records(reload(log.lines()).lines())
        assertEquals(listOf(5_000L, 1_000L), after.map { it.time })
        assertFalse(log.remove(target.line))
    }

    @Test
    fun deleteFromFilteredListRemovesThatRecord() {
        val log = reload(lines(auto, auto2, auto.copy(time = 5_000)))
        val found = SuggestLogView.records(log.lines(), "привет")
        assertEquals(listOf(5_000L, 1_000L), found.map { it.time })
        // Удаляем вторую в отфильтрованном списке — это запись 1000, не вторая во всём логе (4000).
        assertTrue(log.remove(found[1].line))
        assertEquals(listOf(5_000L, 4_000L), SuggestLogView.records(log.lines()).map { it.time })
    }

    @Test
    fun clearRemovesEverything() {
        val log = reload(lines(auto, auto2))
        log.finish(auto)
        log.clear()
        assertEquals(0, log.size)
        assertTrue(SuggestLogView.records(log.lines()).isEmpty())
        assertEquals(null, log.flush())
    }
}
