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
    val CAND_HEAD = listOf("касания dp", "част", "связь", "итог")
    val CAND_X = listOf(0.42f, 0.58f, 0.70f, 0.82f)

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
            listOf(r.cost, r.freq, r.link, r.total).mapIndexed { i, t -> Cell(t, CAND_X[i]) }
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
        val word: String, val edits: String, val cost: String, val freq: String, val link: String,
        val total: String, val winner: Boolean, val typed: Boolean,
    )

    fun candidates(x: Explanation, autocorrectHere: Boolean = true): List<CandidateRow> {
        val win = (if (autocorrectHere) x.decision.autocorrect else null) ?: x.candidates.firstOrNull()?.word
        val rows = x.candidates.map { c ->
            CandidateRow(c.word, if (c.bonus > 0) "${c.edits} +${c.bonus}" else c.edits, c.cost.toString(), c.freq.toString(),
                "+${c.link}", c.total.toString(), winner = c.word == win, typed = false)
        }
        // Набранное слово, если его нет среди кандидатов: с прочерками.
        val typedRow = if (x.candidates.any { it.word.equals(x.typed, ignoreCase = true) }) emptyList()
            else listOf(CandidateRow(x.typed.lowercase(), "(набрано)", "–", x.typedFreq?.toString() ?: "–", "–", "–", winner = false, typed = true))
        return rows + typedRow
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
