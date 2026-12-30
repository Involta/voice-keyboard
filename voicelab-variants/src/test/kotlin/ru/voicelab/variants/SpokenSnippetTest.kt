package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenSnippetTest {
    private val sn = listOf(
        Snippet("ИНН", "0000 0000 0000"),
        Snippet("паспорт", "мда589\nриполл976\nомегтл"),
    )
    private val o = DictationRewrite.Options(snippetsEnabled = true, snippets = sn, numbers = false)

    private fun run(words: List<String>, pauses: List<Double> = emptyList()): String {
        val starts = words.indices.map { 0.3 + it * 0.7 }
        val text = words.joinToString(" ")
        return DictationRewrite.rewrite(text, Snippets.Timing(words, starts, starts, 2.0, pauses), o)
    }

    @Test fun innWritten() { assertEquals("0000 0000 0000.", run(listOf("ИНН."))) }
    @Test fun innSpelledSeparateWords() { assertEquals("0000 0000 0000.", run(listOf("и", "эн", "эн."))) }
    @Test fun innJoinedLetters() { assertEquals("0000 0000 0000.", run(listOf("иэнэн."))) }
    @Test fun innPhonetic() { assertEquals("0000 0000 0000.", run(listOf("Инэнэн."))) }
    @Test fun innShort() { assertEquals("0000 0000 0000.", run(listOf("Ин."))) }
    @Test fun passportFuzzy() { assertEquals("мда589\nриполл976\nомегтл.", run(listOf("Паспорта."))) }
    @Test fun passportExact() { assertEquals("мда589\nриполл976\nомегтл.", run(listOf("Паспорт."))) }
    @Test fun multipleWithPunctuationBoundary() {
        val r = run(listOf("ИНН.", "Паспорт."))
        assertTrue(r.contains("0000 0000 0000"))
        assertTrue(r.contains("мда589"))
    }

    @Test fun openTailIsNotReplacedLive() {
        val words = listOf("ИНН")
        val starts = listOf(0.3)
        val tOpen = Snippets.Timing(words, starts, starts, 1.0, tailClosed = false)
        assertEquals("ИНН", DictationRewrite.rewrite("ИНН", tOpen, o))
        val tClosed = Snippets.Timing(words, starts, starts, 1.0, tailClosed = true)
        assertEquals("0000 0000 0000", DictationRewrite.rewrite("ИНН", tClosed, o))
    }
    @Test fun closedEarlierPhraseReplacedLive() {
        val words = listOf("ИНН.", "паспорт")
        val starts = listOf(0.3, 1.2)
        val tOpen = Snippets.Timing(words, starts, starts, 2.0, tailClosed = false)
        assertEquals("0000 0000 0000. паспорт", DictationRewrite.rewrite("ИНН. паспорт", tOpen, o))
    }

    @Test fun replacementHitsItsOwnOccurrenceNotEarlierOne() {
        // «Мой паспорт и потом» — не отдельная фраза; отдельно сказанный «паспорт» — последний.
        val words = listOf("Мой", "паспорт", "и", "потом", "паспорт")
        val starts = listOf(0.3, 0.7, 1.1, 1.5, 2.6)
        val t = Snippets.Timing(words, starts, starts, 3.2, pauses = listOf(2.05))
        val r = DictationRewrite.rewrite("Мой паспорт и потом паспорт", t, o)
        assertEquals("Мой паспорт и потом мда589\nриполл976\nомегтл", r)
    }
    @Test fun secondCodeWithSameCodeWordLater() {
        val words = listOf("ИНН", "паспорт", "мой", "паспорт")
        val starts = listOf(0.3, 0.8, 1.3, 1.9)
        val t = Snippets.Timing(words, starts, starts, 2.5, pauses = listOf(0.55, 1.05))
        val r = DictationRewrite.rewrite("ИНН паспорт мой паспорт", t, o)
        assertEquals("0000 0000 0000 мда589\nриполл976\nомегтл мой паспорт", r)
    }

    @Test fun detailedOffsetsAndSuppression() {
        val words = listOf("ИНН")
        val starts = listOf(0.3)
        val timing = Snippets.Timing(words, starts, starts, 1.0)
        val r = DictationRewrite.rewriteDetailed("ИНН", timing, o)
        assertEquals("0000 0000 0000", r.text)
        assertEquals(1, r.applied.size)
        assertEquals(0, r.applied[0].sourceStart)
        assertEquals(3, r.applied[0].sourceEnd)
        assertEquals(0, r.applied[0].outStart)
        assertEquals(r.text.length, r.applied[0].outEnd)
        val sup = o.copy(suppressed = listOf(0..2))
        val raw = DictationRewrite.rewriteDetailed("ИНН", timing, sup)
        assertEquals("ИНН", raw.text)
        assertTrue(raw.applied.isEmpty())
    }
}
