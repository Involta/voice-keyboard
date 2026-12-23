package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Таблица кандидатов: центр каждого значения — под центром заголовка своего столбца. */
class CandidateColumnsTest {
    private val s = Suggester(buildTestDict(mapOf("привет" to 81, "привел" to 74, "привесь" to 3)))
    /** «набирац»-подобное: набранного нет в словаре — есть строка «(набрано)» с прочерками. */
    private val x = s.explain("привеь", null, "привеь".map { touchOn(it) })

    @Test
    fun cellsShareTheHeaderCentres() {
        val head = DebugTable.candidateHeader()
        val rows = DebugTable.candidates(x)
        assertTrue(rows.any { it.typed })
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
        assertEquals("Кандидаты:", head.cells!![0].text)
        for (l in lines.drop(1)) assertEquals(head.cells!!.map { it.x }, l.cells!!.map { it.x })
    }

    /** Центры последних [n] слов строки (значения столбцов справа налево — числа без пробелов). */
    private fun lastCentres(line: String, n: Int): List<Float> =
        Regex("\\S+").findAll(line).toList().takeLast(n).map { (it.range.first + it.range.last + 1) / 2f }

    @Test
    fun monospaceTextIsCentredUnderHeaders() {
        val lines = ExplanationText.lines(x)
        val start = lines.indexOfFirst { it.text.startsWith(" Кандидаты:") }
        val head = lines[start].text
        val rows = lines.drop(start + 1).takeWhile { it.cells != null }
        assertTrue(rows.size >= 3)
        val titles = DebugTable.CAND_HEAD.map { t -> head.indexOf(t) + t.length / 2f }
        for (r in rows) {
            val values = lastCentres(r.text, titles.size)
            for (i in titles.indices) assertEquals("${r.text} / ${DebugTable.CAND_HEAD[i]}", titles[i], values[i], 0.5f)
        }
    }
}
