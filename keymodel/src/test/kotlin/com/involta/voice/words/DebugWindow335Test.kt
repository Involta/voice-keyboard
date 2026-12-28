package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Font
import java.awt.font.FontRenderContext
import java.io.File

/** Окно отладки 335 на словах макета: причины, не больше 5 строк, только проверки этого слова, ширина столбцов. */
class DebugWindow335Test {
    private fun explain(lang: Lang, w: String, learned: Learned? = null): Explanation {
        val s = Debug335Set.suggester(lang, learned = learned)
        val t = Debug335Set.touches(w, lang, "середина")
        val x = s.explain(w, null, t)
        // Разбор решения не меняет.
        assertEquals(w, s.suggest(w, null, t).autocorrect, x.decision.autocorrect)
        return x
    }

    private fun why(x: Explanation) = DebugTable.candidates(x).associate { it.word to it.why }
    private fun checks(x: Explanation) = DebugTable.verdict(x, null).items.map { it.name }

    /** Решение — то же, что до переделки окна. */
    @Test fun decisionsAreTheSame() { assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val ru = mapOf("еривет" to null, "дотога" to null, "кажтый" to null, "мо" to null, "мозно" to "мощно", "6ими" to "ними", "приветкак" to "привет как", "какидела" to "как дела", "дома" to null)
        val en = mapOf("dont" to "don't", "paris" to "Paris", "gello" to "hello")
        for ((w, a) in ru) assertEquals(w, a, explain(Lang.RU, w).decision.autocorrect)
        for ((w, a) in en) assertEquals(w, a, explain(Lang.EN, w).decision.autocorrect)
    }

    @Test fun reasonsOfTheMock() { assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val hello = explain(Lang.RU, "еривет")
        assertEquals("набрано", why(hello)["еривет"])
        assertEquals("сходство 67, нужно от 76", why(hello)["привет"])
        assertEquals(listOf("Сходство", "Итог", "Соседний ряд"), checks(hello))
        // Отброшенные правилами деления — в таблице.
        val split = explain(Lang.RU, "дотога")
        assertEquals("«тога» редкое", why(split)["до тога"])
        assertEquals("есть «до тога»", why(split)["до она"])
        assertEquals(listOf("Два слова", "Пробел", "Сходство", "Итог"), checks(split))
        // Далёкое похожее слово: обычный поиск его не находит.
        val far = explain(Lang.RU, "кажтый")
        assertTrue(far.candidates.none { it.word == "каждый" })
        val dp = 100 - DebugTable.candidates(far).first { it.word == "каждый" }.accuracy.toInt()
        assertTrue(dp > Suggester.NEAR_DP)
        assertEquals("сходство ${100 - dp}, нужно от 76", why(far)["каждый"])
        assertEquals(listOf("Сходство", "Итог"), checks(far))
        // Две буквы — свои пределы: в ряду 12, через ряд 20.
        val two = explain(Lang.RU, "мо")
        assertEquals("сходство 80, нужно от 88", why(two)["со"])
        assertEquals("сходство 67, нужно от 80", why(two)["по"])
        assertEquals(listOf("Две буквы"), checks(two))
        assertEquals(listOf("ставим", "сходство 67, нужно от 76"), listOf("мощно", "можно").map { why(explain(Lang.RU, "мозно"))[it] })
        assertEquals(listOf("Цифра", "Сходство", "Итог"), checks(explain(Lang.RU, "6ими")))
        assertEquals(listOf("Словарь"), checks(explain(Lang.RU, "дома")))
        assertEquals("меньше итог", why(explain(Lang.EN, "dont"))["font"])
        assertEquals(listOf("Апостроф"), checks(explain(Lang.EN, "dont")))
        assertEquals(listOf("Заглавная"), checks(explain(Lang.EN, "paris")))
        val undone = explain(Lang.RU, "првет", Learned().apply { repeat(2) { undone("првет", "привет") } })
        assertNull(undone.decision.autocorrect)
        assertEquals("отменено дважды", why(undone)["привет"])
        assertEquals(setOf("Отмены"), checks(undone).toSet())
    }

    /** Нет замены — ни одной зелёной строки, набранное как остальные; есть — ровно одна. В журнале так же. */
    @Test fun greenOnlyForTheReplacement() { assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val green = ExplanationText.Kind.BEST
        fun check(x: Explanation, off: String?) {
            val put = x.decision.autocorrect != null && off == null
            val rows = DebugTable.candidates(x, off == null)
            assertEquals(x.typed, if (put) 1 else 0, rows.count { it.color == green })
            assertEquals(x.typed, if (put) green else ExplanationText.Kind.TEXT, rows.first().color)
            assertTrue(rows.drop(1).all { it.color == ExplanationText.Kind.TEXT })
            val log = ExplanationText.lines(x, off).filter { it.table }.drop(1).take(rows.size)
            assertEquals(rows.map { it.color }, log.map { it.kind })
        }
        for (w in listOf("еривет", "дотога", "кажтый", "мо", "мозно", "6ими", "приветкак", "дома")) for (off in listOf(null, DebugTable.OFF)) check(explain(Lang.RU, w), off)
        for (w in listOf("dont", "paris", "gello", "cant")) check(explain(Lang.EN, w), null)
    }

    /** Похожее слово ищется только в разборе; нет его — ничего не добавляется. */
    @Test fun similarOnlyWhenThereIsOne() {
        val s = Suggester(buildTestDict(mapOf("каждый" to 150)))
        assertTrue(s.explain("кажтый", null).table!!.options.single().pinned)
        assertNull(s.suggest("кажтый", null).autocorrect)
        assertTrue(s.explain("гшщзх", null).table!!.options.isEmpty())
        // Редкое слово — не похожее.
        assertTrue(Suggester(buildTestDict(mapOf("каждый" to Suggester.RARE_FREQ))).explain("кажтый", null).table!!.options.isEmpty())
    }

    /** Не больше 5 строк; закреплённые видны при любом итоге, порядок — по итогу. */
    @Test fun fiveRowsWithThePinned() {
        fun o(w: String, touch: Int, pinned: Boolean = false) = Explanation.Option(w, touch, 0, "нет", pinned)
        val t = Explanation.Table(listOf(o("а", 10), o("б", 20), o("в", 30), o("г", 40), o("д", 50), o("е", 60, true), o("ж", 70, true)), o("х", 0), false)
        assertEquals(listOf("х", "а", "б", "е", "ж"), DebugTable.rows(t, null).map { it.option.word })
        assertEquals(8, DebugTable.rows(t, null, all = true).size)
    }

    /** Причины, закрепление и названия проверок переживают запись в лог; записи без них открываются. */
    @Test fun logKeepsReasons() { assumeTrue(Debug335Set.ru != null)
        for (w in listOf("мозно", "стрсна", "дотога")) {
            val x = explain(Lang.RU, w)
            val line = SuggestLog.json(SuggestLog.Entry(x, x.decision.autocorrect ?: w, SuggestLog.How.AUTOCORRECT, time = 1))
            val back = SuggestLogView.parse(line)!!.explanation
            assertEquals(x.table, back.table)
            assertEquals(x.decision.why, back.decision.why)
            assertEquals(DebugTable.candidates(x), DebugTable.candidates(back))
        }
        // Первая сборка 335: таблица без причин, проверки без названий.
        val old = """{"time":1,"typed":"мозно","inserted":"мощно","how":"autocorrect","undone":false,"touches":[],"candidates":[],"typedFreq":null,"auto":"мощно","rule":"","checks":[],""" +
            """"table":{"typed":["мозно",0,0],"known":false,"words":[["мощно",20,5],["можно",33,10]]},"why":[["ok","«мощно»: касания 20 dp, можно до 24"]]}"""
        val x = SuggestLogView.parse(old)!!.explanation
        assertEquals(listOf("ставим", DebugTable.NONE), DebugTable.candidates(x).map { it.why })
        val lines = ExplanationText.lines(x)
        assertTrue(lines.any { it.text == " ✓ «мощно»: касания 20 dp, можно до 24" && it.check == null })
    }

    /** Столбцы не слипаются и не выходят за край на экранах 320–430 dp: шрифт окна, все слова набора. */
    @Test fun columnsFitAnyScreen() { assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val dir = File("../app/build/generated/fontAssets/fonts")
        assumeTrue(File(dir, "InvoltaVolki-Regular.ttf").isFile)
        val frc = FontRenderContext(null, true, true)
        val fonts = listOf("Regular", "Bold").map { Font.createFont(Font.TRUETYPE_FONT, File(dir, "InvoltaVolki-$it.ttf")).deriveFont(11.5f) }
        fun width(s: String, bold: Boolean) = fonts[if (bold) 1 else 0].getStringBounds(s, frc).width.toFloat()
        val tables = Debug335Set.cases.map { DebugTable.candidates(Debug335Set.suggester(it.lang, it.shift == "альбом").explain(it.typed, null, it.touches)) }
        val gap = 5f
        val report = StringBuilder()
        for (screen in listOf(320f, 360f, 393f, 430f)) {
            var worst = 1f; var worstText = ""; var small = 0; var scale = 1f; var n = 0
            for (t in tables) {
                val rows = listOf(DebugTable.candidateHeader() to true) + t.map { DebugTable.candidateCells(it) to it.put }
                val k = DebugTable.scale(rows, screen, gap, ::width)
                scale = minOf(scale, k)
                for ((cells, bold) in rows) {
                    val mid = cells.filter { !it.left && it.text.isNotEmpty() }
                    for ((a, b) in mid.zipWithNext()) assertTrue("$screen: ${a.text} | ${b.text}", (b.x - a.x) * screen - k * (width(a.text, bold) + width(b.text, bold)) / 2 >= gap - 0.1f)
                    for (c in cells.filter { it.left && it.text.isNotEmpty() }) {
                        val room = DebugTable.room(cells, c, screen, gap) { k * width(it.text, bold) / 2 }
                        val r = room / (k * width(c.text, bold)); n++
                        if (r < 0.72f) small++
                        if (r < worst) { worst = r; worstText = c.text }
                    }
                }
            }
            report.append("$screen dp: шрифт ×${"%.2f".format(scale)}, самое узкое место ×${"%.2f".format(worst)} «$worstText», с многоточием $small из $n\n")
            if (screen >= 360f) assertTrue(report.toString(), small * 200 <= n)
        }
        println(report)
        assertFalse(tables.isEmpty())
    }
}
