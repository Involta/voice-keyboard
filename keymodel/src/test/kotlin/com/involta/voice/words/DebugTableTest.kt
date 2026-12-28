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
        // Первая — то, что поставит пробел; набранного нет в словаре — его строки нет.
        assertEquals("привет", rows.first().word)
        assertEquals(listOf(true) + List(rows.size - 1) { false }, rows.map { it.winner })
        assertTrue(rows.none { it.word == "привеь" })
        assertEquals("АВТОЗАМЕНА → «привет»", DebugTable.decision(x, null))
        assertEquals("только подсказки (адресная строка)", DebugTable.decision(x, "адресная строка"))
        val best = x.candidates.first()
        assertEquals(listOf("нет в словарях", "3+ буквы", "касания ${best.cost} ≤ ${Suggester.AUTO_DP} dp", "итог ${best.total} ≥ -${Suggester.AUTO_SCORE}", "конец −${Suggester.LAST_NEIGHBOUR}"),
            x.decision.checks.map { it.short })
        assertTrue(x.decision.rule.startsWith("нет в словаре"))
    }

    private fun table(typed: Explanation.Option, known: Boolean, vararg o: Explanation.Option) = Explanation.Table(o.toList(), typed, known)
    private fun o(w: String, touch: Int, freq: Int) = Explanation.Option(w, touch, freq)
    private fun text(t: Explanation.Table, auto: String?) = DebugTable.rows(t, auto).map { "${it.option.word} ${it.option.accuracy} ${it.option.freq} ${it.rule} ${it.total}" }

    /** Точность + частота + правило = итог; правило — ровно до победы на 1 (сборка 335). */
    @Test
    fun ruleFillsTheGapToTheBestRival() {
        // Хватает своего итога — правила нет; набранного нет в словаре — его строки нет.
        assertEquals(listOf("мир 79 9 0 88", "стр 79 6 0 85"), text(table(o("мтр", 0, 0), false, o("стр", 21, 6), o("мир", 21, 9)), "мир"))
        // Не хватает — столько, чтобы обойти лучшего на 1.
        assertEquals(listOf("страна 65 8 34 107", "стр сна 100 6 0 106"), text(table(o("стрсна", 0, 0), false, o("стр сна", 0, 6), o("страна", 35, 8)), "страна"))
        // Поровну — тоже правило: первым должно быть одно слово.
        assertEquals(listOf("а 80 5 1 86", "б 80 5 0 85"), text(table(o("в", 0, 0), false, o("б", 20, 5), o("а", 20, 5)), "а"))
        // Замены нет: набранное сверху, при нужде — с правилом.
        assertEquals(listOf("cant 100 6 2 108", "can't 97 10 0 107"), text(table(o("cant", 0, 6), true, o("can't", 3, 10)), null))
        // Набранное из словаря при замене — соперник и видно.
        assertEquals(listOf("ладно 80 5 17 102", "лажно 100 1 0 101"), text(table(o("лажно", 0, 1), true, o("ладно", 20, 5)), "ладно"))
        // Повтор — лучшая строка; регистр — поставленного слова.
        assertEquals(listOf("были дома 100 9 0 109"), text(table(o("былидома", 0, 0), false, o("были дома", 10, 9), o("были дома", 0, 9)), "были дома"))
        assertEquals(listOf("Paris 100 8 0 108"), text(table(o("paris", 0, 8), true, o("Paris", 0, 8)), "Paris"))
    }

    /** Округление прячет разницу — числа с десятыми. */
    @Test
    fun tenthsWhenRoundingHidesTheGap() {
        assertEquals("+5" to "+6", DebugTable.need(90, 100))
        assertEquals("+5,9" to "+6,0", DebugTable.need(99, 100))
        assertEquals("+6" to "+6", DebugTable.need(100, 100))
        assertEquals(Triple("+9", "+2", "6"), DebugTable.more(150, 33, 100))
        assertEquals(Triple("+9,2", "+3,3", "6,0"), DebugTable.more(153, 55, 100))
    }

    @Test
    fun columnsAreTheAgreedWidths() {
        assertEquals(listOf("кандидат", "сходство", "частота", "правило", "итог"), DebugTable.candidateHeader().map { it.text })
    }
}
