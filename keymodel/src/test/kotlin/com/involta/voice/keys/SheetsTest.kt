package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.involta.voice.words.KeyRects
import org.junit.Test

class SheetsTest {
    private fun texts(row: List<Cell>) = row.mapNotNull { (it.tap as? Tap.Type)?.text }.joinToString("")
    private fun keys(row: List<Cell>) = row.filter { it.tap != Tap.Blank }
    /** Ряды клавиш листа без плоского ряда цифр. */
    private fun keyRows(g: Grid) = g.lines.filterIndexed { i, _ -> !g.isFlatRow(i) }

    @Test
    fun russianLetters() {
        val g = Sheets.build(Sheet.LETTERS, Lang.RU, GridOptions(digitsRow = false))
        assertEquals("йцукенгшщзх", texts(g.lines[0]))
        assertEquals("фывапролджэ", texts(g.lines[1]))
        assertEquals("ячсмитьбю", texts(g.lines[2]))
        assertEquals(Tap.Shift, g.lines[2].first().tap)
        assertEquals(Tap.Erase, g.lines[2].last().tap)
        // Все 11 колонок одинаковые: ⇧ и ⌫ — как буква, без отступов.
        assertEquals(11f, g.width, 0.001f)
        assertTrue(g.lines.take(3).flatten().all { it.span == 1f })
    }

    @Test
    fun englishLetters() {
        val g = Sheets.build(Sheet.LETTERS, Lang.EN, GridOptions(digitsRow = false))
        assertEquals("qwertyuiop", texts(g.lines[0]))
        assertEquals("asdfghjkl", texts(g.lines[1]))
        assertEquals("zxcvbnm", texts(g.lines[2]))
        // ASDF… по центру, ⇧ и ⌫ шире буквы и отделены от букв.
        assertEquals(Tap.Blank, g.lines[1].first().tap)
        val third = keys(g.lines[2])
        assertEquals(Tap.Shift, third.first().tap)
        assertEquals(Tap.Erase, third.last().tap)
        assertTrue(third.first().span > 1f && third.last().span > 1f)
        assertEquals(Tap.Blank, g.lines[2][1].tap)
    }

    @Test
    fun allRowsHaveSameWidth() {
        for (lang in Lang.entries) for (sheet in Sheet.entries) for (digits in listOf(false, true)) {
            val g = Sheets.build(sheet, lang, GridOptions(digits))
            for (row in g.lines) assertEquals("$lang $sheet", g.width, row.sumOf { it.span.toDouble() }.toFloat(), 0.001f)
        }
    }

    @Test
    fun longPressYoAndHardSign() {
        // Буквы русского листа.
        val cells = Sheets.build(Sheet.LETTERS, Lang.RU).lines.flatten().filter { !it.flat }.map { it.tap }.filterIsInstance<Tap.Type>()
        assertEquals(listOf("ё"), cells.first { it.text == "е" }.more)
        assertEquals(listOf("ъ"), cells.first { it.text == "ь" }.more)
        assertEquals(2, cells.count { it.more.isNotEmpty() })
    }

    /** У цифр вариантов нет (сборка 254: «°» у «0» убран) — окно над рядом цифр не открывается. */
    @Test
    fun digitsHaveNoVariants() {
        for (lang in Lang.entries) for (sheet in Sheet.entries) for (digits in listOf(true, false)) {
            for (t in Sheets.build(sheet, lang, GridOptions(digits)).lines.flatten().map { it.tap }.filterIsInstance<Tap.Type>()) {
                if (t.text.length == 1 && t.text[0].isDigit()) assertEquals("$lang $sheet «${t.text}»", emptyList<String>(), t.more)
            }
        }
    }

    /** «°» — по долгому нажатию на «*» в ряду [ ] { } # % ^ * + = листа «123» (он есть при ряде цифр); звёздочка нижнего ряда листа букв — переключатель листа, без вариантов. */
    @Test
    fun degreeOnStar() {
        for (lang in Lang.entries) {
            // Ряд [ ] { } … есть на «123» только с рядом цифр (без него на этом месте цифры).
            val sym = Sheets.build(Sheet.SYMBOLS, lang, GridOptions(digitsRow = true))
            val row = sym.lines.first { r -> r.any { (it.tap as? Tap.Type)?.text == "[" } }
            val star = row.map { it.tap }.filterIsInstance<Tap.Type>().single { it.text == "*" }
            assertEquals("$lang", listOf("°"), star.more)
            for (digits in listOf(true, false)) {
                val page = Sheets.build(Sheet.LETTERS, lang, GridOptions(digits)).lines.last().map { it.tap }.filterIsInstance<Tap.Page>()
                assertTrue("$lang: на листе букв звёздочка — переключатель «123»", page.any { it.star })
            }
        }
    }

    @Test
    fun longPressLikeIphone() {
        val en = Sheets.build(Sheet.LETTERS, Lang.EN).lines.flatten().map { it.tap }.filterIsInstance<Tap.Type>()
        assertEquals("à á â ä æ ã å ā".split(' '), en.first { it.text == "a" }.more)
        assertEquals(listOf("ł"), en.first { it.text == "l" }.more)
        val sym = Sheets.build(Sheet.SYMBOLS, Lang.RU).lines.flatten().map { it.tap }.filterIsInstance<Tap.Type>()
        assertEquals("$ € £ ¥ ₩ ₹".split(' '), sym.first { it.text == "₽" }.more)
        assertEquals("„ “ ” « »".split(' '), sym.first { it.text == "\"" }.more)
        assertEquals("≈ ≠".split(' '), sym.first { it.text == "=" }.more)
        assertEquals("‘ ’ `".split(' '), sym.first { it.text == "'" }.more)
    }

    @Test
    fun lettersBottomRowStarCommaSpaceDotEnter() {
        val m = KeyMetrics(1080f)
        for (lang in Lang.entries) for (digits in listOf(true, false)) {
            val g = Sheets.build(Sheet.LETTERS, lang, GridOptions(digitsRow = digits))
            val row = g.lines.last()
            assertEquals(listOf(Tap.Page(Sheet.SYMBOLS, "123", star = true), Tap.Type(","), Tap.Space, Tap.Type("."), Tap.Enter), row.map { it.tap })
            // Смайлика на листе букв нет.
            assertTrue(g.lines.flatten().none { it.tap == Tap.Emoji })
            // Ряд во всю ширину листа.
            assertEquals(g.width, row.sumOf { it.span.toDouble() }.toFloat(), 0.001f)
            // Ширины по макету (px на ширине 1080): звёздочка как прежняя «123», «,» и «.» по 99,8, Enter уже прежнего.
            val px = row.map { it.span * m.unit(g) - m.gapX }
            for ((want, got) in listOf(115.25f, 99.8f, 447.3f, 99.8f, 215.8f).zip(px)) assertEquals("$lang", want, got, 1.2f)
            assertTrue(px[4] < 249.25f)
        }
    }

    @Test
    fun symbolsBottomRowLikeLetters() {
        // Нижний ряд «123» — как на буквах (те же доли), «АБВ»/«ABC» на месте звёздочки; смайлик — только в третьем ряду.
        for (lang in Lang.entries) for (digits in listOf(true, false)) {
            val letters = Sheets.build(Sheet.LETTERS, lang, GridOptions(digits))
            val g = Sheets.build(Sheet.SYMBOLS, lang, GridOptions(digits))
            val row = g.lines.last()
            assertEquals(listOf(Tap.Page(Sheet.LETTERS, lang.lettersLabel), Tap.Type(","), Tap.Space, Tap.Type("."), Tap.Enter), row.map { it.tap })
            assertEquals(listOf(g.lines.size - 2), g.lines.indices.filter { r -> g.lines[r].any { it.tap == Tap.Emoji } })
            val m = KeyMetrics(1080f)
            val want = letters.lines.last().map { it.span * m.unit(letters) }
            val got = row.map { it.span * m.unit(g) }
            for ((w, x) in want.zip(got)) assertEquals("$lang", w, x, 0.01f)
        }
    }

    @Test
    fun digitsRowOnTopOfLetters() {
        for (lang in Lang.entries) {
            val g = Sheets.build(Sheet.LETTERS, lang, GridOptions(digitsRow = true))
            assertEquals("1234567890", texts(g.lines[0]))
            assertEquals(5, g.lines.size)
            assertTrue(g.isFlatRow(0))
            assertTrue((1 until g.lines.size).none { g.isFlatRow(it) })
        }
    }

    @Test
    fun digitsRowSameOnSymbols() {
        // Цифры «123» на тех же местах и той же высоты, что на листе букв; лист не прыгает по высоте.
        val m = KeyMetrics(1080f)
        for (lang in Lang.entries) {
            fun digits(sheet: Sheet) = Sheets.build(sheet, lang).let { g ->
                KeyRects.place(g, 1080f, true).filter { it.first.flat }.map { it.second }
            }
            val letters = digits(Sheet.LETTERS)
            val got = digits(Sheet.SYMBOLS)
            assertEquals(10, letters.size)
            assertEquals(10, got.size)
            for ((a, b) in letters.zip(got)) {
                assertEquals("$lang", a.left, b.left, 0.01f)
                assertEquals("$lang", a.top, b.top, 0.01f)
                assertEquals("$lang", a.right, b.right, 0.01f)
                assertEquals("$lang", a.bottom, b.bottom, 0.01f)
            }
            val s = Sheets.build(Sheet.SYMBOLS, lang)
            assertEquals("1234567890", texts(s.lines[0]))
            assertTrue(s.isFlatRow(0))
            assertEquals(m.rowsHeight(true), m.rows(s, true).sumOf { it.height.toDouble() }.toFloat(), 0.01f)
        }
    }

    @Test
    fun symbolsSheetLayout() {
        for (lang in Lang.entries) {
            val s = keyRows(Sheets.build(Sheet.SYMBOLS, lang))
            assertEquals(4, s.size)
            assertEquals("[]{}#%^*+=", texts(s[0]))
            assertEquals("-/:;()₽&@\"", texts(s[1]))
            assertEquals("_<>?!'", texts(s[2]))
            val third = keys(s[2])
            assertEquals(Tap.Emoji, third.first().tap)
            assertEquals(Tap.Erase, third.last().tap)
            // Шесть знаков третьего ряда шире обычной клавиши.
            assertTrue(third.drop(1).dropLast(1).all { it.span > 1f })
        }
        // Без ряда цифр (настройка) на месте скобок — цифры клавишами.
        val noDigits = Sheets.build(Sheet.SYMBOLS, Lang.RU, GridOptions(digitsRow = false))
        assertEquals(4, noDigits.lines.size)
        assertEquals("1234567890", texts(noDigits.lines[0]))
    }

    @Test
    fun onlyLettersAndSymbolsSheets() {
        // Второго листа знаков нет: клавиши ведут только на буквы и «123»; убранных знаков нет.
        assertEquals(listOf(Sheet.LETTERS, Sheet.SYMBOLS), Sheet.entries)
        for (lang in Lang.entries) for (digits in listOf(true, false)) {
            val all = Sheet.entries.flatMap { Sheets.build(it, lang, GridOptions(digits)).lines.flatten() }
            val pages = all.mapNotNull { it.tap as? Tap.Page }.map { it.to }.toSet()
            assertEquals(setOf(Sheet.LETTERS, Sheet.SYMBOLS), pages)
            val typed = all.mapNotNull { (it.tap as? Tap.Type)?.text }
            for (gone in listOf("\\", "|", "~", "$", "€", "£", "•")) assertTrue(gone, gone !in typed)
        }
    }

    @Test
    fun englishShiftAndEraseWide() {
        // ⇧ и ⌫ английской раскладки — 120,75 px при ширине 1080, буквы Z…M — на прежних местах.
        val m = KeyMetrics(1080f)
        val g = Sheets.build(Sheet.LETTERS, Lang.EN)
        val unit = m.unit(g)
        val third = g.lines.last { row -> row.any { it.tap == Tap.Shift } }
        assertEquals(120.75f, third.first().span * unit - m.gapX, 0.6f)
        assertEquals(120.75f, third.last().span * unit - m.gapX, 0.6f)
        // Z — по центру ряда, как раньше: семь букв посередине.
        val left = third.takeWhile { (it.tap as? Tap.Type)?.text != "z" }.sumOf { it.span.toDouble() }.toFloat()
        assertEquals((g.width - 7f) / 2f, left, 0.001f)
    }

    @Test
    fun quoteLabelsAreTypographic() {
        assertEquals("\u201D", KeyText.display("\""))
        assertEquals("\u2019", KeyText.display("'"))
        assertEquals("a", KeyText.display("a"))
        // На пробеле — всегда заглавными: «РУ», «A» (решение пользователя).
        assertEquals("A", Lang.EN.short)
        assertEquals("РУ", Lang.RU.short)
    }

    @Test
    fun symbolSheetsInPixelsLikeIphone() {
        val m = KeyMetrics(1080f)
        run {
            val g = Sheets.build(Sheet.SYMBOLS, Lang.RU)
            val rows = keyRows(g)
            val unit = m.unit(g)
            // Ряды 1–2: 10 клавиш по 89,8 (замер iPhone 89,3–89,9).
            for (r in 0..1) for (c in rows[r]) assertEquals(89.8f, c.span * unit - m.gapX, 0.5f)
            // Третий ряд: смайлик 120,75, отступ 38,05, шесть по 107,5 через зазор, отступ 38,05, 120,75.
            val third = rows[2]
            val px = third.map { it.span * unit }
            assertEquals(120.75f, px[0] - m.gapX, 1f)
            assertEquals(38.05f, px[1] + m.gapX, 1f)
            for (k in 2..7) assertEquals(107.5f, px[k] - m.gapX, 1f)
            assertEquals(38.05f, px[8] + m.gapX, 1f)
            assertEquals(120.75f, px[9] - m.gapX, 1f)
        }
    }

    @Test
    fun rowsStandOnLetterRowsOnAllSheets() {
        // «Й», «Ф», «Я» и нижний ряд на всех листах — на одной высоте.
        for (digits in listOf(true, false)) {
            val m = KeyMetrics(1080f)
            val letters = m.rows(Sheets.build(Sheet.LETTERS, Lang.RU, GridOptions(digits)), digits).takeLast(4)
            for (lang in Lang.entries) for (sheet in Sheet.entries) {
                val rows = m.rows(Sheets.build(sheet, lang, GridOptions(digits)), digits).takeLast(4)
                for ((a, b) in letters.zip(rows)) {
                    assertEquals("$lang $sheet", a.top, b.top, 0.01f)
                    assertEquals("$lang $sheet", a.height, b.height, 0.01f)
                }
            }
            // «123» целиком на тех же рядах, что буквы (с рядом цифр — и он на том же месте).
            val all = m.rows(Sheets.build(Sheet.LETTERS, Lang.RU, GridOptions(digits)), digits)
            assertEquals(all, m.rows(Sheets.build(Sheet.SYMBOLS, Lang.RU, GridOptions(digits)), digits))
        }
    }

    @Test
    fun smileThenUnderscoreWithoutLongPress() {
        for (lang in Lang.entries) for (digits in listOf(true, false)) {
            val third = keys(Sheets.build(Sheet.SYMBOLS, lang, GridOptions(digits)).lines.let { it[it.size - 2] })
            // Смайлик открывает эмодзи, рядом «_» — без вариантов долгого нажатия.
            assertEquals(listOf(Tap.Emoji, Tap.Type("_")), third.take(2).map { it.tap })
        }
    }

    /** Долгое нажатие на «0» — окно отладки: на буквах и на «123», в обеих раскладках; у других клавиш — нет. */
    @Test
    fun holdZeroOpensDebug() {
        for (lang in Lang.entries) for (sheet in Sheet.entries) {
            val hold = Sheets.build(sheet, lang).lines.flatten().map { it.tap }.filterIsInstance<Tap.Type>().filter { it.holdDebug }
            assertEquals("$lang $sheet", listOf("0"), hold.map { it.text })
        }
    }

    @Test
    fun otherLongPressVariantsUnchanged() {
        // Варианты всех клавиш — как до сборки 236; у «_» вариантов нет.
        val want = mapOf(
            "е" to "ё", "ь" to "ъ",
            "a" to "à á â ä æ ã å ā", "e" to "è é ê ë ē ė ę", "i" to "ì í î ï ī į",
            "o" to "ò ó ô ö õ ø ō œ", "u" to "ù ú û ü ū", "c" to "ç ć č", "n" to "ñ ń",
            "s" to "ß ś š", "y" to "ÿ", "z" to "ž ź ż", "l" to "ł",
            "-" to "– — •", "/" to "\\", "&" to "§", "?" to "¿", "!" to "¡",
            "'" to "‘ ’ `", "\"" to "„ “ ” « »", "%" to "‰", "*" to "°",
            "₽" to "$ € £ ¥ ₩ ₹", "=" to "≈ ≠",
        ).mapValues { it.value.split(' ') }
        for (lang in Lang.entries) for (sheet in Sheet.entries) for (digits in listOf(true, false)) {
            for (t in Sheets.build(sheet, lang, GridOptions(digits)).lines.flatten().map { it.tap }.filterIsInstance<Tap.Type>()) {
                assertEquals("$lang $sheet «${t.text}»", want[t.text].orEmpty(), t.more)
            }
        }
    }
}
