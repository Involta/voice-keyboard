package com.involta.voice.words

import kotlin.math.roundToInt

/**
 * Окно отладки: таблица касаний (координаты в dp от левого верхнего угла клавиатуры), кандидаты
 * и решение — строки ячеек, которые окно только рисует. На подсказки не влияет.
 */
object DebugTable {
    /** Нет данных (долгое нажатие, слово из лога, буква без касания). */
    const val NONE = "—"

    /**
     * Ячейка таблицы для рисования: [x] — доля ширины; [left] — от левого края (слово), иначе
     * центр текста ровно на [x] — как у заголовка столбца. Окно отладки и лог рисуют по ним.
     */
    data class Cell(val text: String, val x: Float, val left: Boolean = false)

    /** Таблица касаний: заголовки и центры столбцов (доли ширины, как в макете). */
    val TOUCH_HEAD = listOf("№", "нажато", "края x", "края y", "касание", "попадание", "выбрано")
    val TOUCH_X = listOf(0.041f, 0.123f, 0.249f, 0.388f, 0.543f, 0.712f, 0.886f)

    /** Кандидаты: слово — от левого края [WORD_X], числа — по центрам столбцов [CAND_X]. */
    const val WORD_X = 0.031f
    /** Сборка 335: сходство + частота + правило = итог; почему слово не поставлено — строками под таблицей. */
    val CAND_HEAD = listOf("сходство", "частота", "правило", "итог")
    val CAND_X = listOf(0.387f, 0.570f, 0.744f, 0.899f)
    /** Правый край таблицы: слово без чисел занимает место до него. */
    const val END_X = 0.969f

    /** Причина первой строки в файле экспорта: пробел поставит это слово или оставит набранное. */
    const val PUT = "ставим"
    const val TYPED = "набрано"
    /** Слово, которое поставила бы автозамена, будь она в этом поле включена. */
    const val OFF_HERE = "автозамены здесь нет"
    /** Причина окна «автозамена выключена» (проверка «Настройка»). */
    const val OFF = "автозамена выключена в настройках"
    /** Слово вернули свайпом: пробел его не заменит (проверка «Отмены»). */
    const val KEPT = "вы отменили замену этого слова"

    fun touchHeader(): List<Cell> = TOUCH_HEAD.mapIndexed { i, h -> Cell(h, TOUCH_X[i]) }

    fun touchCells(r: TouchRow): List<Cell> =
        listOf(r.n.toString(), r.pressed, r.xs, r.ys, r.touch, r.hit, r.chosen).mapIndexed { i, t -> Cell(t, TOUCH_X[i]) }

    fun candidateHeader(): List<Cell> = listOf(Cell("кандидат", WORD_X, left = true)) + CAND_HEAD.mapIndexed { i, h -> Cell(h, CAND_X[i]) }

    /** Строка кандидата: слово слева, числа — под центрами заголовков. */
    fun candidateCells(r: CandidateRow, wordChars: Int = 12): List<Cell> {
        // Длинное слово — с многоточием («Monday-Frid…»), чтобы обрезка не выглядела словом.
        val shown = if (r.word.length > wordChars) r.word.take(wordChars - 1) + "…" else r.word
        return listOf(Cell(shown, WORD_X, left = true)) +
            listOf(r.accuracy, r.freq, r.rule, r.total).mapIndexed { i, t -> Cell(t, CAND_X[i]) }
    }

    /**
     * Во сколько раз уменьшить шрифт таблицы шириной [width], чтобы ячейки по центру не наезжали друг на друга и не
     * выходили за края: [rows] — ячейки и «жирная ли строка», [gap] — зазор, [measure] — ширина текста обычным
     * шрифтом. Слово слева подгоняется отдельно ([room]).
     */
    fun scale(rows: List<Pair<List<Cell>, Boolean>>, width: Float, gap: Float, measure: (String, Boolean) -> Float): Float {
        var k = 1f
        for ((cells, bold) in rows) {
            val mid = cells.filter { !it.left && it.text.isNotEmpty() }
            val w = mid.map { measure(it.text, bold) }
            fun fit(need: Float, room: Float) { if (need > room && need > 0f) k = minOf(k, room / need) }
            for (i in mid.indices) {
                if (i > 0) fit((w[i] + w[i - 1]) / 2, (mid[i].x - mid[i - 1].x) * width - gap)
                else if (cells.first() === mid[0]) fit(w[0] / 2, mid[0].x * width)
                if (i == mid.lastIndex) fit(w[i] / 2, (1f - mid[i].x) * width)
            }
        }
        return k.coerceAtLeast(MIN_SCALE)
    }

    /** Место для слова [c] слева — до соседней непустой ячейки; [half] — половина ширины соседней ячейки. */
    fun room(cells: List<Cell>, c: Cell, width: Float, gap: Float, half: (Cell) -> Float): Float {
        val next = cells.firstOrNull { !it.left && it.text.isNotEmpty() }
        return next?.let { it.x * width - half(it) - gap - c.x * width } ?: ((END_X - c.x) * width)
    }

    const val MIN_SCALE = 0.6f

    /**
     * Строка касания: [n] — номер буквы, [pressed] — нажатая буква, [xs]/[ys] — края клавиши,
     * [touch] — точка касания, [hit] — «внутри» или за каким краем и на сколько dp, [chosen] —
     * буква после автозамены («−» — убрана). [miss] — касание мимо клавиши (жёлтая строка),
     * [changed] — автозамена поменяла букву (красная строка, важнее жёлтой).
     */
    data class TouchRow(
        val n: Int, val pressed: String, val xs: String, val ys: String, val touch: String,
        val hit: String, val chosen: String, val miss: Boolean, val changed: Boolean,
    )

    private fun r(v: Float) = v.roundToInt()

    /** Сколько dp за краем: хотя бы 1, если за краем. */
    private fun beyond(v: Float) = r(v).coerceAtLeast(1)

    /** Попадание: «внутри» или «ниже на 4» (за двумя краями — через запятую); null — внутри. */
    fun outside(h: KeyHit): String? {
        val parts = ArrayList<String>()
        when {
            h.x < h.left -> parts.add("левее на ${beyond(h.left - h.x)}")
            h.x > h.right -> parts.add("правее на ${beyond(h.x - h.right)}")
        }
        when {
            h.y < h.top -> parts.add("выше на ${beyond(h.top - h.y)}")
            h.y > h.bottom -> parts.add("ниже на ${beyond(h.y - h.bottom)}")
        }
        return if (parts.isEmpty()) null else parts.joinToString(", ")
    }

    /**
     * Слово, которое поставит пробел: автозамена, если она будет (и разрешена в этом поле,
     * [autocorrectHere]), иначе — набранное.
     */
    fun result(x: Explanation, autocorrectHere: Boolean = true): String =
        (if (autocorrectHere) x.decision.autocorrect else null) ?: x.typed

    /**
     * Жирная в строке «Буквы по касаниям»: выбранная буква [chosen]; если вместо буквы выбран пробел
     * (в таблице «−») — «␣» (сборка 334); нет её в списке — первая.
     */
    fun bold(l: Explanation.Letter, chosen: String?): KeyCost? =
        (if (chosen == "−") l.keys.firstOrNull { it.key == SpaceFix.MARK } else null)
            ?: l.keys.firstOrNull { it.key.toString() == chosen } ?: l.keys.firstOrNull()

    fun touches(x: Explanation, autocorrectHere: Boolean = true): List<TouchRow> {
        val typed = x.typed.lowercase()
        // Деление пробелом: буквы сверяются без пробела («привет как» — «приветкак»).
        val word = result(x, autocorrectHere).lowercase().replace(" ", "")
        val chosen: List<Char?> = if (word == typed) typed.toList()
            else Edits.aligned(typed, word, TouchKeys.of(typed, x.letters.map { it.keys }))
        return x.letters.mapIndexed { i, l ->
            val h = l.touch?.hit
            val out = h?.let { outside(it) }
            val c = chosen.getOrNull(i)
            TouchRow(
                n = i + 1,
                pressed = l.letter.toString(),
                xs = h?.let { "${r(it.left)}–${r(it.right)}" } ?: NONE,
                ys = h?.let { "${r(it.top)}–${r(it.bottom)}" } ?: NONE,
                touch = h?.let { "${r(it.x)}, ${r(it.y)}" } ?: NONE,
                hit = if (h == null) NONE else out ?: "внутри",
                chosen = c?.toString() ?: "−",
                miss = out != null,
                changed = c == null || c != l.letter,
            )
        }
    }

    /** Баллы со знаком: «+9», «0». */
    fun plus(n: Int): String = if (n > 0) "+$n" else n.toString().replace('-', '−')

    /** Частота словаря в баллах с десятыми: «+5,9». */
    private fun tenths(freq: Int) = "+" + String.format(java.util.Locale.ROOT, "%.1f", maxOf(freq, 0) * Suggester.FREQ_WEIGHT).replace('.', ',')

    private fun points(freq: Int) = Suggester.weighted(maxOf(freq, 0))

    /** Частота [freq] и порог [min] в баллах; порог не пройден, а числа после округления равны — с десятыми. */
    fun need(freq: Int, min: Int): Pair<String, String> =
        if (freq < min && points(freq) >= points(min)) tenths(freq) to tenths(min) else plus(points(freq)) to plus(points(min))

    /** Частоты [a] < [b] в баллах; после округления равны — с десятыми. */
    fun less(a: Int, b: Int): Pair<String, String> = need(a, b)

    /** Частоты [a] против [b] и на сколько нужно больше ([min]); округление обманывает — с десятыми. */
    fun more(a: Int, b: Int, min: Int): Triple<String, String, String> {
        val shown = points(a) - points(b) >= points(min)
        return if (shown == (a - b >= min)) Triple(plus(points(a)), plus(points(b)), points(min).toString())
            else Triple(tenths(a), tenths(b), tenths(min).drop(1))
    }

    /** Слово таблицы и его баллы за правило; [total] = сходство + частота + правило. */
    data class Row(val option: Explanation.Option, val rule: Int, val winner: Boolean) { val total: Int get() = option.total + rule }

    /**
     * Строки таблицы: первая — то, что вставит пробел ([auto] или набранное), дальше по итогу. Правило —
     * сколько не хватило первому слову, чтобы обойти лучшее из других на 1; хватает и так — 0. Повторы —
     * лучшая строка. Набранное слово при замене — только если оно есть в словаре. Строк не больше
     * [Explanation.MAX_CANDIDATES]: первая, лучшая из других, закреплённые ([Explanation.Option.pinned]) и дальше
     * по итогу; [all] — все.
     */
    fun rows(t: Explanation.Table, auto: String?, all: Boolean = false): List<Row> {
        val word = auto ?: t.typed.word
        val best = LinkedHashMap<String, Explanation.Option>()
        for (o in t.options + (if (auto != null && t.typedKnown) listOf(t.typed) else emptyList())) {
            val old = best[o.word.lowercase()]
            if (old == null || o.total > old.total) best[o.word.lowercase()] = o
        }
        val found = best.remove(word.lowercase())
        val win = if (auto == null) t.typed else (t.options.filter { it.word == auto }.maxByOrNull { it.total } ?: found ?: Explanation.Option(auto, 0, 0))
        val others = best.values.sortedByDescending { it.total }
        val top = others.firstOrNull()?.total
        val rule = if (top == null || win.total > top) 0 else top + 1 - win.total
        val seen = if (all) others else (others.take(1) + others.filter { it.pinned } + others).distinct().take(Explanation.MAX_CANDIDATES - 1).let { s -> others.filter { it in s } }
        return listOf(Row(win, rule, true)) + seen.map { Row(it, 0, false) }
    }

    /**
     * Строка кандидата; [winner] — первая: слово после пробела; [put] — это замена, а не набранное; [why] — почему нет, для экспорта.
     * [color] — цвет строки, один на окно и журнал: зелёная только замена, набранное
     * слово без замены — как остальные.
     */
    data class CandidateRow(val word: String, val accuracy: String, val freq: String, val rule: String, val total: String, val winner: Boolean, val why: String) {
        val put: Boolean get() = winner && why == PUT
        val color: ExplanationText.Kind get() = if (put) ExplanationText.Kind.BEST else ExplanationText.Kind.TEXT
    }

    fun candidates(x: Explanation, autocorrectHere: Boolean = true): List<CandidateRow> {
        val auto = if (autocorrectHere) x.decision.autocorrect else null
        val table = x.table ?: return old(x, auto)
        return rows(table, auto).map { cells(it, auto) }
    }

    /** «Почему нет» строки [r]; [auto] — что поставит пробел (null — набранное); в записи лога причины нет — «—». */
    fun why(r: Row, auto: String?): String = when {
        r.winner -> if (auto == null) TYPED else PUT
        r.option.why == PUT -> OFF_HERE
        else -> r.option.why ?: NONE
    }

    private fun cells(r: Row, auto: String?) = CandidateRow(r.option.word, r.option.accuracy.toString(), plus(r.option.freq), if (r.rule > 0) "+${r.rule}" else "", r.total.toString(), r.winner, why(r, auto))

    /**
     * Запись лога до 335: слов таблицы нет, строки — из кандидатов. Дополнения не показываются; всё, что
     * было в итоге кроме касаний (частота, бонусы, старая «связь»), — в столбце «частота».
     */
    private fun old(x: Explanation, auto: String?): List<CandidateRow> {
        val options = x.candidates.filter { it.source == Explanation.Source.CORRECTION || it.word == auto }.map { Explanation.Option(it.word, it.cost, it.total + it.cost) }
        val typed = x.candidates.firstOrNull { it.word.equals(x.typed, ignoreCase = true) }?.let { Explanation.Option(x.typed, it.cost, it.total + it.cost) }
            ?: Explanation.Option(x.typed, 0, Suggester.weighted(x.typedFreq ?: 0))
        val rows = rows(Explanation.Table(options, typed, x.typedFreq != null), auto).map { cells(it, auto) }
        // Поставленного слова не было среди записанных кандидатов: его чисел нет.
        return if (auto == null || options.any { it.word.equals(auto, ignoreCase = true) }) rows
            else listOf(CandidateRow(auto, NONE, NONE, "", NONE, true, PUT)) + rows.drop(1)
    }

    /**
     * Итог для окна отладки: [yes] — будет ли автозамена (то же слово, что поставит пробел),
     * [items] — условия: ✓ выполнено, ✕ — только то, из-за чего замены нет (при замене их нет).
     */
    data class Verdict(val yes: Boolean, val items: List<Explanation.Check>)

    /** Итог по разбору [x]; [noAutocorrect] — почему автозамены в этом поле нет вообще (null — есть). */
    fun verdict(x: Explanation, noAutocorrect: String?): Verdict {
        val yes = x.decision.autocorrect != null
        if (noAutocorrect != null) {
            val here = Explanation.Check(false, noAutocorrect, name = when (noAutocorrect) { OFF -> "Настройка"; KEPT -> "Отмены"; else -> "Поле" })
            // Замены не было бы и без запрета — видны и её причины.
            return Verdict(false, listOf(here) + if (yes) emptyList() else x.decision.why)
        }
        // Старые разборы (без списка) — по условиям лога.
        val all = x.decision.why.ifEmpty { x.decision.checks.map { Explanation.Check(it.ok, it.text) } }
        if (yes) return Verdict(true, all.filter { it.ok })
        val items = if (all.any { !it.ok }) all else all + Explanation.Check(false, "подходящего исправления нет")
        return Verdict(false, items)
    }

    /**
     * Цвет буквы по расстоянию [dp] от касания (ARGB): плавно зелёный около 0, жёлтый около 20,
     * оранжевый около 30–35, красный от 40.
     */
    fun dpColor(dp: Int): Int {
        val stops = DP_STOPS
        if (dp <= stops.first().first) return stops.first().second
        for (i in 1 until stops.size) {
            val (d1, c1) = stops[i]
            if (dp <= d1) {
                val (d0, c0) = stops[i - 1]
                return mix(c0, c1, (dp - d0).toFloat() / (d1 - d0))
            }
        }
        return stops.last().second
    }

    /** Точки шкалы цвета: dp → цвет. */
    val DP_STOPS = listOf(
        0 to 0xFF81C995.toInt(),   // зелёный
        20 to 0xFFFDD663.toInt(),  // жёлтый
        32 to 0xFFFCAD70.toInt(),  // оранжевый
        40 to 0xFFF28B82.toInt(),  // красный
    )

    private fun mix(a: Int, b: Int, k: Float): Int {
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun m(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * k).roundToInt()
        return (0xFF shl 24) or (m(16) shl 16) or (m(8) shl 8) or m(0)
    }

    /** «АВТОЗАМЕНА → «Привет»» или «только подсказки» (с причиной, если автозамены здесь нет вообще). */
    fun decision(x: Explanation, noAutocorrect: String?): String {
        val auto = x.decision.autocorrect
        return when {
            noAutocorrect != null -> "только подсказки ($noAutocorrect)"
            auto != null -> "АВТОЗАМЕНА → «$auto»"
            else -> "только подсказки"
        }
    }
}
