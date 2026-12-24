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
    const val WORD_X = 0.027f
    /** Столбца «связь» нет (сборки 314–315). */
    val CAND_HEAD = listOf("касания dp", "част", "итог")
    val CAND_X = listOf(0.46f, 0.64f, 0.82f)

    fun touchHeader(): List<Cell> = TOUCH_HEAD.mapIndexed { i, h -> Cell(h, TOUCH_X[i]) }

    fun touchCells(r: TouchRow): List<Cell> =
        listOf(r.n.toString(), r.pressed, r.xs, r.ys, r.touch, r.hit, r.chosen).mapIndexed { i, t -> Cell(t, TOUCH_X[i]) }

    fun candidateHeader(): List<Cell> = listOf(Cell("Кандидаты:", WORD_X, left = true)) + CAND_HEAD.mapIndexed { i, h -> Cell(h, CAND_X[i]) }

    /** Строка кандидата: слово слева (у набранного — «(набрано)»), числа — под центрами заголовков. */
    fun candidateCells(r: CandidateRow, wordChars: Int = 12): List<Cell> {
        // Длинное слово — с многоточием («Monday-Frid…»), чтобы обрезка не выглядела словом.
        val shown = if (r.word.length > wordChars) r.word.take(wordChars - 1) + "…" else r.word
        val word = if (r.typed) "$shown ${r.edits}" else shown
        return listOf(Cell(word, WORD_X, left = true)) +
            listOf(r.cost, r.freq, r.total).mapIndexed { i, t -> Cell(t, CAND_X[i]) }
    }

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

    /** Строка кандидата; [winner] — слово, которое выбрано (зелёное). */
    data class CandidateRow(
        val word: String, val edits: String, val cost: String, val freq: String,
        val total: String, val winner: Boolean, val typed: Boolean,
    )

    /** [withTyped] — строка набранного слова с прочерками (лог); окно отладки её не показывает (сборка 320). */
    fun candidates(x: Explanation, autocorrectHere: Boolean = true, withTyped: Boolean = true): List<CandidateRow> {
        val win = (if (autocorrectHere) x.decision.autocorrect else null) ?: x.candidates.firstOrNull()?.word
        val rows = x.candidates.map { c ->
            CandidateRow(c.word, if (c.bonus > 0) "${c.edits} +${c.bonus}" else c.edits, c.cost.toString(), c.freq.toString(),
                c.total.toString(), winner = c.word == win, typed = false)
        }
        // Набранное слово, если его нет среди кандидатов: с прочерками.
        val typedRow = if (!withTyped || x.candidates.any { it.word.equals(x.typed, ignoreCase = true) }) emptyList()
            else listOf(CandidateRow(x.typed.lowercase(), "(набрано)", "–", x.typedFreq?.toString() ?: "–", "–", winner = false, typed = true))
        return rows + typedRow
    }

    /**
     * Итог для окна отладки: [yes] — будет ли автозамена (то же слово, что поставит пробел),
     * [items] — условия: ✓ выполнено, ✕ — только то, из-за чего замены нет (при замене их нет).
     */
    data class Verdict(val yes: Boolean, val items: List<Explanation.Check>)

    /** Итог по разбору [x]; [noAutocorrect] — почему автозамены в этом поле нет вообще (null — есть). */
    fun verdict(x: Explanation, noAutocorrect: String?): Verdict {
        if (noAutocorrect != null) return Verdict(false, listOf(Explanation.Check(false, noAutocorrect)))
        val yes = x.decision.autocorrect != null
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
