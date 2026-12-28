package com.involta.voice.words

import kotlin.math.abs

/**
 * Автозамена двухбуквенных слов («тв» → «ты», «нк» → «не»). Слово исправляется, только если:
 * - набранной пары нет в словарях (словарные «мы», «то», «ок», «пж» не трогаются никогда);
 *   сокращение заглавными («ТВ», «ЖК», «РФ») строчную пару «тв» не защищает, см. [abbreviation];
 * - цель — частое слово из [WORDS];
 * - отличается ровно одна буква, и она на соседней клавише ([TouchKeys.ADJACENT_DP]);
 * - касание у края, ближнего к нужной букве: от точки касания до нужной клавиши не дальше
 *   [MAX_DP] в своём ряду и [MAX_DP_ROW] в соседнем ряду (между рядами зазор шире);
 * - вариант однозначный: другое слово словаря той же правкой, само в пределах порога своего ряда,
 *   не ближе к касанию, чем на [MARGIN].
 * Однобуквенные, аббревиатуры («ТВ», «ПК»), пары с цифрами и латиница сюда не попадают.
 */
object RuTwoLetter {
    /**
     * Частые двухбуквенные слова — цели замены. По частотам словаря (0–255): все обычные слова
     * с частотой от 130, кроме сокращений единиц («км», «см», «мм», «кг», «ул», «ст», «др»,
     * «кв», «мг», «га»), «ок» (сленг), «юг», «ум», «ее»/«её», «ею» (не служебные или вариант Ё),
     * плюс «уж» (117) и «ну» (101).
     */
    val WORDS: Set<String> = linkedSetOf(
        "по", "из", "не", "от", "до", "он", "за", "на", "но", "во",
        "же", "их", "то", "со", "им", "об", "бы", "ни", "ей", "мы",
        "те", "ли", "да", "ко", "вы", "ты", "та", "ту", "уж", "ну",
    )

    /** Нужная клавиша в том же ряду: касание не дальше этого от неё, dp. */
    const val MAX_DP = 12

    /**
     * Нужная клавиша в соседнем ряду (выше или ниже, с учётом сдвига нижнего ряда): касание не
     * дальше этого от неё, dp. Зазор между рядами — около 11 dp, так что это ~9 dp внутри
     * нажатой клавиши у края к нужной.
     */
    const val MAX_DP_ROW = 20

    /**
     * Другое слово той же правкой дороже по касанию хотя бы на столько, dp; иначе — спорно.
     * Соперник считается, только если он сам в пределах порога своего ряда.
     */
    const val MARGIN = 8

    enum class Why { FIX, DICTIONARY, OUTSIDE, DISPUTED, MIDDLE, NONE }

    /**
     * Итог: [word] — замена (только при [Why.FIX]); [text], [short] — строка для отладки;
     * [hints] — частые слова, между которыми касание не выбрало (в середине, спорно): они первыми
     * в подсказках.
     */
    data class Result(val why: Why, val word: String?, val text: String, val short: String, val cost: Int = TouchKeys.NO, val hints: List<String> = emptyList(),
                      /** Все слова той же правкой, ближние первыми, и порог спора — для таблицы отладки (сборка 335). */
                      val options: List<Option> = emptyList(), val margin: Int = 0)

    /** Пара: буквы — русские, ровно две, не обе заглавные (не аббревиатура). */
    fun applies(typed: String): Boolean =
        typed.length == 2 && typed.all { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' } && !typed.all { it.isUpperCase() }

    /**
     * Набранное [typed] совпало со словарным [e] только как сокращение заглавными («ТВ», «ЖК»), а
     * набрано всё строчными («тв»): это опечатка, правило применяется. «ТВ» и «Тв» — не трогаются.
     */
    fun abbreviation(typed: String, e: WordDict.Entry): Boolean =
        e.word.length == 2 && e.word.all { it.isUpperCase() } && typed.all { it.isLowerCase() }

    /** Слово [word] той же правкой: [cost] — dp от касания до нужной клавиши, [limit] — порог её ряда. */
    data class Option(val word: String, val cost: Int, val limit: Int, val row: Boolean, val freq: Int = 0)

    /**
     * Решение для [typed] (не из словаря: это проверяет [Suggester]) по касаниям [model];
     * [find] — слово словаря или null; [rects] — клавиши. null — правило не применяется.
     */
    fun decide(typed: String, model: TouchKeys, rects: KeyRects, find: (String) -> WordDict.Entry?): Result? {
        if (!applies(typed)) return null
        val options = ArrayList<Option>()
        val r = choose(typed, model, rects, find, options)
        return r.copy(options = options, margin = rects.tuning.twoMargin(false))
    }

    private fun choose(typed: String, model: TouchKeys, rects: KeyRects, find: (String) -> WordDict.Entry?, options: ArrayList<Option>): Result {
        val t = typed.lowercase()
        for (i in 0..1) {
            val key = rects.of(TouchKeys.base(t[i])) ?: continue
            for (c in rects.letters) {
                if (c == TouchKeys.base(t[i])) continue
                val other = rects.of(c) ?: continue
                if (rects.gap(key, other) > rects.tuning.adjacentDp) continue
                val w = if (i == 0) "$c${t[1]}" else "${t[0]}$c"
                val e = find(w) ?: continue
                // Другой ряд — середины клавиш на разной высоте (нижний ряд сдвинут — по прямоугольникам).
                val row = abs(other.centerY - key.centerY) > (key.bottom - key.top) / 2
                options.add(Option(e.word.lowercase(), model.substitution(i, c), if (row) rects.tuning.twoMaxRow(false) else rects.tuning.twoMax(false), row, e.freq))
            }
        }
        if (options.isEmpty()) return Result(Why.NONE, null, "двухбуквенное: на соседних клавишах слов нет", "2 буквы: нет соседних слов")
        options.sortBy { it.cost }
        val listed = options.filter { it.word in WORDS }
        val hints = listed.map { it.word }.distinct().take(2)
        // Ближайшее слово из тех, что в пределах порога своего ряда. Соперник — следующее по касанию,
        // но только если оно само в пределах порога своего ряда: «не» в 20 dp при пороге 12 dp не
        // мешает «на» низом «к».
        val best = options.firstOrNull { it.cost <= it.limit }
        if (best == null) {
            val w = listed.firstOrNull() ?: return Result(Why.OUTSIDE, null,
                "двухбуквенное: «${options[0].word}» вне списка частых слов", "вне списка «${options[0].word}»", options[0].cost)
            return Result(Why.MIDDLE, null, "двухбуквенное: касание в середине — до «${w.word}» ${w.cost} > ${w.limit} dp${side(w)}",
                "касание в середине ${w.cost} > ${w.limit}", w.cost, hints)
        }
        val second = options.firstOrNull { it !== best && it.cost <= it.limit }
        if (second != null && second.cost - best.cost < rects.tuning.twoMargin(false)) return Result(Why.DISPUTED, null,
            "двухбуквенное: спорно — «${best.word}» ${best.cost} dp и «${second.word}» ${second.cost} dp, разница < ${rects.tuning.twoMargin(false)}",
            "спорно «${best.word}»/«${second.word}»", best.cost, hints)
        if (best.word !in WORDS) return Result(Why.OUTSIDE, null,
            "двухбуквенное: «${best.word}» вне списка частых слов", "вне списка «${best.word}»", best.cost)
        return Result(Why.FIX, best.word, "двухбуквенное: «${best.word}» — касание ${best.cost} ≤ ${best.limit} dp у края${side(best)}, вариант один",
            "«${best.word}» ${best.cost} ≤ ${best.limit} dp", best.cost)
    }

    private fun side(o: Option) = if (o.row) " (соседний ряд)" else " (свой ряд)"
}
