package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Таблица кандидатов: центр каждого значения — под центром заголовка своего столбца. */
class CandidateColumnsTest {
    private val s = Suggester(buildTestDict(mapOf("привет" to 81, "привел" to 74, "привесь" to 3)))
    /** Набранного нет в словаре. */
    private val x = s.explain("привеь", null, "привеь".map { touchOn(it) })

    @Test
    fun cellsShareTheHeaderCentres() {
        val head = DebugTable.candidateHeader()
        val rows = DebugTable.candidates(x)
        for (r in rows) {
            val cells = DebugTable.candidateCells(r)
            assertEquals(head.size, cells.size)
            // Слово — слева, как «Кандидаты:».
            assertTrue(cells[0].left && head[0].left)
            for (i in 1 until head.size) {
                assertFalse(cells[i].left || head[i].left)
                assertEquals("${r.word}: ${head[i].text}", head[i].x, cells[i].x, 0f)
            }
        }
    }

    @Test
    fun logLinesCarryTheSameCells() {
        val lines = ExplanationText.lines(x).filter { it.cells != null && it.cells!!.first().x == DebugTable.WORD_X }
        val head = lines.first()
        assertEquals("кандидат", head.cells!![0].text)
        for (l in lines.drop(1)) assertEquals(head.cells!!.map { it.x }, l.cells!!.map { it.x })
    }

    /** Центры последних [n] слов строки (значения столбцов справа налево — числа без пробелов). */
    private fun lastCentres(line: String, n: Int): List<Float> =
        Regex("\\S+").findAll(line).toList().takeLast(n).map { (it.range.first + it.range.last + 1) / 2f }

    @Test
    fun monospaceTextIsCentredUnderHeaders() {
        // Столбца «связь» нет ни в русском, ни в английском (сборки 314–315).
        val en = Suggester(buildTestDict(mapOf("hello" to 81, "help" to 74)), keys = { KeyRects.PHONE_EN }, lang = com.involta.voice.keys.Lang.EN)
            .explain("helo", null, "helo".map { touchOn(it, rects = KeyRects.PHONE_EN) })
        for ((ex, heads) in listOf(x to DebugTable.CAND_HEAD, en to DebugTable.CAND_HEAD)) {
            val lines = ExplanationText.lines(ex)
            val start = lines.indexOfFirst { it.text.startsWith(" кандидат") }
            val head = lines[start].text
            heads.forEach { assertTrue(it, head.contains(it)) }
            assertFalse(head.contains("связь"))
            val rows = lines.drop(start + 1).takeWhile { it.cells != null }
            assertTrue(rows.size >= 2)
            val titles = heads.map { t -> head.indexOf(t) + t.length / 2f }
            for (r in rows) {
                // Столбец «правило» у слова без правила пустой.
                val shown = titles.filterIndexed { i, _ -> r.cells!![i + 1].text.isNotEmpty() }
                val values = lastCentres(r.text, shown.size)
                for (i in shown.indices) assertEquals("${r.text} / $i", shown[i], values[i], 0.5f)
            }
        }
    }

    /** Старая запись лога со связью («link») читается: столбца нет, итог — как был записан. */
    @Test
    fun oldLogWithLinkStillReads() {
        val old = """{"time":1,"typed":"привеь","inserted":"привет","how":"autocorrect","undone":false,"touches":[],""" +
            """"candidates":[{"w":"привет","src":"correction","edits":"ь→т","cost":14,"freq":81,"link":5,"bonus":0,"total":-4}],""" +
            """"typedFreq":null,"auto":"привет","rule":"","checks":[]}"""
        val e = SuggestLogView.parse(old)!!
        val c = e.explanation.candidates.single()
        assertEquals(-4, c.total)
        assertEquals(81, c.freq)
        assertEquals(listOf("86", "+10", "", "96"), DebugTable.candidateCells(DebugTable.candidates(e.explanation).first()).drop(1).map { it.text })
    }
}
