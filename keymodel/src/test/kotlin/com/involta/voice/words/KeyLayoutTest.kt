package com.involta.voice.words

import com.involta.voice.keys.Lang
import com.involta.voice.keys.LetterCase
import com.involta.voice.keys.Sheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Раскладка в логе подсказок и картинка клавиатуры с касаниями на экране записи. */
class KeyLayoutTest {
    private val s = Suggester(buildTestDict(mapOf("привет" to 81, "привел" to 74)))
    private val touches = "привеь".mapIndexed { i, c -> touchOn(c, dx = -2f * i, dy = -3f) }

    private fun line(e: SuggestLog.Entry): String = SuggestLog().run { finish(e); flush()!! }

    @Test
    fun layoutIsSavedAndRead() {
        val layout = KeyLayout(Lang.RU, Sheet.LETTERS, LetterCase.UPPER_ONCE, digitsRow = false, widthDp = 411.4f)
        val e = SuggestLog.Entry(s.explain("Привеь", null, touches), "Привет", SuggestLog.How.AUTOCORRECT, time = 1, layout = layout)
        val r = SuggestLogView.parse(line(e))!!
        assertEquals(layout.copy(widthDp = r.layout!!.widthDp), r.layout)
        assertEquals(411.4f, r.layout!!.widthDp, 0.01f)
        assertEquals(r.layout, r.pictureLayout)
        assertTrue(r.hasTouches)
    }

    @Test
    fun recordsWithoutLayoutUseTheRussianLetters() {
        // Записи 204–207: касания в dp есть, раскладки нет — обычная русская, регистр по слову.
        val e = SuggestLog.Entry(s.explain("привеь", null, touches), "привет", SuggestLog.How.AUTOCORRECT, time = 1)
        val r = SuggestLogView.parse(line(e))!!
        assertNull(r.layout)
        assertEquals(KeyLayout(), r.pictureLayout)
        assertTrue(r.hasTouches)
    }

    @Test
    fun recordsWithoutCoordinatesHaveNoPicture() {
        // До 204: касания без точки в dp — вместо картинки «касаний нет».
        val e = SuggestLog.Entry(s.explain("привеь", null), "привет", SuggestLog.How.AUTOCORRECT, time = 1)
        assertFalse(SuggestLogView.parse(line(e))!!.hasTouches)
    }

    @Test
    fun pictureKeysAreTheRealLayout() {
        val keys = KeyLayout().keys()
        val letters = keys.filter { it.label.length == 1 && it.label[0].isLetter() }
        assertEquals(31, letters.size)
        // Те же прямоугольники, что у автозамены.
        for (k in letters) assertEquals(KeyRects.PHONE.of(k.label[0]), k.rect)
        assertEquals(10, keys.count { it.flat && it.label[0].isDigit() })
        assertTrue(keys.any { it.label == "⌫" })
        // Заглавные — на картинке тоже заглавные.
        assertTrue(KeyLayout(case = LetterCase.UPPER_ONCE).keys().any { it.label == "П" })
    }

    @Test
    fun touchDotsLandOnTheirKeys() {
        val x = s.explain("привеь", null, touches)
        val dots = DebugWord.dots(x)
        assertEquals((1..6).toList(), dots.map { it.number })
        val rects = KeyLayout().keys().associate { it.label to it.rect }
        for (d in dots) assertTrue(d.letter.toString(), rects.getValue(d.letter.toString()).contains(d.touch.hit!!.x, d.touch.hit!!.y))
    }

    @Test
    fun caseOfTypedWord() {
        assertEquals(LetterCase.LOWER, KeyLayout.caseOf("привет"))
        assertEquals(LetterCase.UPPER_ONCE, KeyLayout.caseOf("Привет"))
        assertEquals(LetterCase.UPPER_LOCKED, KeyLayout.caseOf("ВПН"))
    }

    @Test
    fun onlyTableLinesKeepTheirColumns() {
        val lines = ExplanationText.lines(s.explain("привеь", null, touches))
        assertTrue(lines.filter { it.table }.any { it.text.startsWith(" Кандидаты:") })
        assertTrue(lines.first { it.text.startsWith(" правило:") || it.text.startsWith("Решение") }.let { !it.table })
        assertNotNull(lines.firstOrNull { it.table && it.text.contains("п 0") })
    }

    @Test
    fun logHasTheCoordinatesTableAboveTheLetterLists() {
        val lines = ExplanationText.lines(s.explain("привеь", null, touches))
        val head = lines.indexOfFirst { it.text.contains("края x") && it.text.contains("попадание") }
        val letters = lines.indexOfFirst { it.text.startsWith("Буквы по касаниям") }
        assertTrue(head in 0 until letters)
        // Строки 1..6 — координаты в dp, ь заменена на т (красным).
        assertEquals(6, letters - head - 1)
        assertEquals(ExplanationText.Kind.CHANGED, lines[letters - 1].kind)
        assertTrue(lines[head + 1].text.contains("внутри"))
    }
}
