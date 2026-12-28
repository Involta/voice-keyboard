package com.involta.voice.words

/**
 * Разбор слова строками моноширинного текста — для окна отладки и экрана «Лог подсказок»
 * (цвет — по [Kind]).
 */
object ExplanationText {
    /** [MISS] — касание мимо клавиш (жёлтым), [CHANGED] — буква заменена (красным), [RULE] — решило правило (жёлтым). */
    enum class Kind { TITLE, HEADER, TEXT, MUTED, BEST, CONTESTED, OK, RULE, BAD, AUTO, NO_AUTO, MISS, CHANGED }

    /**
     * [table] — строка таблицы: не переносится, а уменьшается шрифтом. [cells] — её ячейки с
     * положением столбцов (таблицы касаний и кандидатов): по ним столбцы рисуются точно. [check] — проверка:
     * значок, название и числа двумя колонками.
     */
    data class Line(val text: String, val kind: Kind, val table: Boolean = false, val cells: List<DebugTable.Cell>? = null, val check: Explanation.Check? = null)

    /** Список касания: «п 0 · р 21 · а 21»; цифра — она сама и буквы под ней: «4 → к 3 · е 5». */
    fun keys(l: Explanation.Letter): String = when {
        l.keys.isEmpty() -> l.letter.toString()
        l.letter.isDigit() -> "${l.letter} → " + l.keys.joinToString(" · ") { "${it.key} ${it.dp}" }
        else -> l.keys.joinToString(" · ") { "${it.key} ${it.dp}" }
    }

    /** Текст по центру столбца ширины [w] (длиннее — как есть). */
    fun center(text: String, w: Int): String {
        if (text.length >= w) return text
        val left = (w - text.length) / 2
        return " ".repeat(left) + text + " ".repeat(w - text.length - left)
    }

    /**
     * Таблица текстом (моноширинным): ширина столбца — по самому длинному из заголовка и значений
     * (+2 пробела), центрированные ячейки — по центру столбца, ячейки [DebugTable.Cell.left] — слева.
     * Для каждой строки — её текст и ячейки (по ним экран лога рисует столбцы точно).
     */
    fun table(rows: List<List<DebugTable.Cell>>): List<String> {
        val n = rows.maxOf { it.size }
        val widths = IntArray(n) { i -> rows.maxOf { it.getOrNull(i)?.text?.length ?: 0 } + 2 }
        return rows.map { r ->
            r.mapIndexed { i, c -> if (c.left) " " + c.text.padEnd(widths[i] - 1) else center(c.text, widths[i]) }.joinToString("").trimEnd()
        }
    }

    /** Касания: таблица координат и буквы — ниже кандидатов и решения, как в окне отладки (сборка 335). */
    private fun touches(x: Explanation, noAutocorrect: String?): List<Line> {
        val out = ArrayList<Line>()
        if (x.letters.isNotEmpty()) {
            // Таблица координат касаний — как в окне отладки.
            val rows = DebugTable.touches(x, noAutocorrect == null)
            val cells = listOf(DebugTable.touchHeader()) + rows.map { DebugTable.touchCells(it) }
            val kinds = listOf(Kind.HEADER) + rows.map { r -> when { r.changed -> Kind.CHANGED; r.miss -> Kind.MISS; else -> Kind.TEXT } }
            table(cells).forEachIndexed { i, t -> out.add(Line(t, kinds[i], table = true, cells = cells[i])) }
            out.add(Line("Буквы по касаниям, dp:", Kind.HEADER))
            x.letters.forEachIndexed { i, l ->
                val line = " ${(i + 1).toString().padStart(2)} ${keys(l)}" + if (l.touch == null) "  (без точки)" else ""
                out.add(Line(line, if (l.miss) Kind.MISS else Kind.TEXT, table = true))
            }
        }
        return out
    }

    /** [noAutocorrect] — почему автозамены здесь нет вообще (настройки, адресная строка). */
    fun lines(x: Explanation, noAutocorrect: String? = null): List<Line> {
        val out = ArrayList<Line>()
        if (!x.touchesOnly) {
            val rows = DebugTable.candidates(x, noAutocorrect == null)
            val cells = listOf(DebugTable.candidateHeader()) + rows.map { DebugTable.candidateCells(it) }
            val kinds = listOf(Kind.HEADER) + rows.map { it.color }
            table(cells).forEachIndexed { i, t -> out.add(Line(t, kinds[i], table = true, cells = cells[i])) }
        }
        // Сборка 335: те же строки, что в окне отладки. Записи до неё — прежние строки.
        if (x.decision.why.isNotEmpty()) {
            val v = DebugTable.verdict(x, noAutocorrect)
            out.add(if (v.yes) Line("Автозамена: да", Kind.AUTO) else Line("Автозамена: нет", Kind.NO_AUTO))
            for (c in v.items) out.add(Line(" ${if (c.ok) "✓" else "✕"} ${if (c.name.isEmpty()) "" else c.name + ": "}${c.text}",
                if (!c.ok) Kind.BAD else if (c.rule) Kind.RULE else Kind.OK, check = c.takeIf { it.name.isNotEmpty() }))
            return out + touches(x, noAutocorrect)
        }
        val auto = x.decision.autocorrect
        out.add(when {
            noAutocorrect != null -> Line("Решение: без автозамены: $noAutocorrect", Kind.NO_AUTO)
            auto != null -> Line("Решение: АВТОЗАМЕНА → «$auto»", Kind.AUTO)
            else -> Line("Решение: без автозамены", Kind.NO_AUTO)
        })
        if (x.decision.rule.isNotEmpty()) out.add(Line(" правило: ${x.decision.rule}", Kind.MUTED))
        if (!x.touchesOnly) out.add(Line(" пороги касаний: ${x.tuning}", Kind.MUTED))
        for (c in x.decision.checks) out.add(Line(" ${if (c.ok) "✓" else "✗"} ${c.text}", if (c.ok) Kind.OK else Kind.BAD))
        return out + touches(x, noAutocorrect)
    }
}
