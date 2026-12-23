package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugTableTest {
    private val dict = buildTestDict(mapOf("привет" to 81, "привел" to 74, "кот" to 200, "кнопка" to 150))

    /** Касание внутри клавиши по центру. */
    private fun inside(l: Float, t: Float) = Touch(0f, 0f, KeyHit(l, t, l + 30f, t + 45f, l + 15f, t + 22f))

    @Test
    fun hitInsideOrBeyondEdge() {
        assertNull(DebugTable.outside(KeyHit(190f, 156f, 221f, 201f, 205f, 180f)))
        assertEquals("ниже на 4", DebugTable.outside(KeyHit(190f, 156f, 221f, 201f, 205f, 205f)))
        assertEquals("выше на 3", DebugTable.outside(KeyHit(190f, 156f, 221f, 201f, 205f, 153f)))
        assertEquals("левее на 4", DebugTable.outside(KeyHit(264f, 213f, 294f, 258f, 260f, 238f)))
        assertEquals("правее на 2", DebugTable.outside(KeyHit(264f, 213f, 294f, 258f, 296f, 238f)))
        // Чуть за краем — хотя бы 1 dp.
        assertEquals("ниже на 1", DebugTable.outside(KeyHit(0f, 0f, 30f, 45f, 15f, 45.2f)))
        assertEquals("левее на 2, ниже на 5", DebugTable.outside(KeyHit(10f, 0f, 40f, 45f, 8f, 50f)))
    }

    @Test
    fun autocorrectedLetterIsRedMissIsYellow() {
        val ph = KeyRects.PHONE
        val р = ph.of('р')!!
        val ь = ph.of('ь')!!
        val touches = centreTouches("п") +
            touchOn('р', dy = (р.bottom - р.top) / 2 + 4f) +       // ниже клавиши Р на 4 dp
            centreTouches("иве") +
            touchOn('ь', dx = -(ь.right - ь.left) / 2 - 4f)         // левее Ь на 4 dp — к Т
        val x = Suggester(dict).explain("привеь", null, touches)
        assertEquals("привет", x.decision.autocorrect)
        val rows = DebugTable.touches(x)
        assertEquals(6, rows.size)
        assertEquals(listOf("п", "р", "и", "в", "е", "ь"), rows.map { it.pressed })
        assertEquals(listOf("п", "р", "и", "в", "е", "т"), rows.map { it.chosen })
        val p = rows[0]
        val п = ph.of('п')!!
        assertEquals("${Math.round(п.left)}–${Math.round(п.right)}", p.xs)
        assertEquals("${Math.round(п.top)}–${Math.round(п.bottom)}", p.ys)
        assertEquals("${Math.round(п.centerX)}, ${Math.round(п.centerY)}", p.touch)
        assertEquals("внутри", p.hit)
        assertFalse(p.miss || p.changed)
        assertTrue(rows[1].miss); assertFalse(rows[1].changed); assertEquals("ниже на 4", rows[1].hit)
        assertTrue(rows[5].changed); assertEquals("левее на 4", rows[5].hit)
        assertEquals(listOf(false, false, false, false, false, true), rows.map { it.changed })
    }

    @Test
    fun withoutAutocorrectChosenIsPressed() {
        val x = Suggester(dict).explain("кот", null)
        val rows = DebugTable.touches(x)
        assertEquals(listOf("к", "о", "т"), rows.map { it.chosen })
        assertTrue(rows.none { it.changed || it.miss })
        // Касаний нет (долгое нажатие, лог) — прочерки.
        assertEquals(DebugTable.NONE, rows[0].xs)
        assertEquals(DebugTable.NONE, rows[0].hit)
        // Адресная строка: автозамены нет — буквы не меняются.
        val typo = Suggester(dict).explain("привеь", null)
        assertTrue(DebugTable.touches(typo, autocorrectHere = false).none { it.changed })
    }

    @Test
    fun transposedAndExtraLetters() {
        assertEquals(listOf('к', 'н', 'о', 'п', 'к', 'а'), Edits.aligned("кнпока", "кнопка"))
        assertEquals(listOf('к', 'о', 'т', null), Edits.aligned("кото", "кот"))
        assertEquals(listOf('п', 'р', 'и', 'в', 'е', 'т'), Edits.aligned("привеь", "привет"))
    }

    @Test
    fun candidatesWinnerAndTypedRow() {
        val x = Suggester(dict).explain("привеь", null)
        val rows = DebugTable.candidates(x)
        assertEquals("привет", rows.first { it.winner }.word)
        assertEquals(1, rows.count { it.winner })
        val typed = rows.last()
        assertTrue(typed.typed)
        assertEquals("привеь", typed.word)
        assertEquals("(набрано)", typed.edits)
        assertEquals("АВТОЗАМЕНА → «привет»", DebugTable.decision(x, null))
        assertEquals("только подсказки (адресная строка)", DebugTable.decision(x, "адресная строка"))
        val best = x.candidates.first()
        assertEquals(listOf("нет в словарях", "3+ буквы", "касания ${best.cost} ≤ ${Suggester.AUTO_DP} dp", "итог ${best.total} ≥ -${Suggester.AUTO_SCORE}", "конец −${Suggester.LAST_NEIGHBOUR}"),
            x.decision.checks.map { it.short })
        assertTrue(x.decision.rule.startsWith("нет в словаре"))
    }
}
