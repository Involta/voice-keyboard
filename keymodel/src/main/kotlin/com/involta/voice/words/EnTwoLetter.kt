package com.involta.voice.words

import kotlin.math.abs

/**
 * Автозамена двухбуквенных слов на английской раскладке («ib» → «in», «ti» → «to»). Своё правило,
 * отдельно от русского ([RuTwoLetter]), со своими константами. Слово исправляется, только если:
 * - набрано строчными латинскими буквами («US», «TV», «Ny» — не трогаются);
 * - строчного написания пары нет в словаре («of», «id», «ox» не трогаются); пара, которая есть
 *   в словаре только заглавными («OS», «NY»), набранная строчными, — опечатка, см. [uppercaseOnly];
 * - это не сленг ([EnglishRules.slang]), не «ok» ([KEEP]) и не сокращение с апострофом
 *   («im» → «I'm» решает [EnglishRules], этим правилом не перебивается) — это проверяет [Suggester];
 * - цель — частое слово из [WORDS], отличается ровно одна буква, и она на соседней клавише;
 * - касание у края, ближнего к нужной букве: не дальше [MAX_DP] от нужной клавиши в своём ряду и
 *   [MAX_DP_ROW] в соседнем;
 * - вариант однозначный: другое слово словаря той же правкой, само в пределах порога своего
 *   ряда, не ближе к касанию, чем на [MARGIN].
 */
object EnTwoLetter {
    /**
     * Частые двухбуквенные слова — цели замены. По частотам английского словаря (0–255): все
     * обычные слова с частотой от 155 и «am» (129), «oh» (101), «hi» (77). Без сокращений единиц
     * («km», «mm», «cm», «ft», «kg», «lb»), латыни и иностранных («de», «et», «la», «en»),
     * «ex», «vs», «pm», «ad», «al» и «ok».
     */
    val WORDS: Set<String> = linkedSetOf(
        "to", "of", "in", "is", "as", "on", "by", "at", "he", "an",
        "or", "it", "we", "me", "be", "go", "so", "us", "up", "no",
        "my", "if", "do", "am", "oh", "hi",
    )

    /** Не исправляются, хоть строчными их в словаре нет: «ok» (в словаре — «OK»). */
    val KEEP: Set<String> = setOf("ok")

    /** Нужная клавиша в том же ряду: касание не дальше этого от неё, dp. */
    const val MAX_DP = 12

    /** Нужная клавиша в соседнем ряду (выше или ниже): касание не дальше этого от неё, dp. */
    const val MAX_DP_ROW = 20

    /**
     * Другое слово той же правкой дороже по касанию хотя бы на столько, dp; иначе — спорно.
     * Соперник считается, только если он сам в пределах порога своего ряда.
     */
    const val MARGIN = 8

    enum class Why { FIX, OUTSIDE, DISPUTED, MIDDLE, NONE }

    /**
     * Итог: [word] — замена (только при [Why.FIX]); [text], [short] — строка для отладки;
     * [hints] — частые слова, между которыми касание не выбрало: они первыми в подсказках.
     */
    data class Result(val why: Why, val word: String?, val text: String, val short: String, val cost: Int = TouchKeys.NO, val hints: List<String> = emptyList(),
                      /** Все слова той же правкой, ближние первыми, и порог спора — для таблицы отладки (сборка 335). */
                      val options: List<Option> = emptyList(), val margin: Int = 0)

    /** Пара: ровно две строчные латинские буквы, не из [KEEP]. */
    fun applies(typed: String): Boolean = typed.length == 2 && typed.all { it in 'a'..'z' } && typed !in KEEP

    /**
     * В словаре у [typed] нет строчного написания — только заглавные («OS», «NY», «Os»): набранное
     * строчными — не они, правило применяется. [spellings] — написания словаря ([WordDict.spellings]).
     */
    fun uppercaseOnly(typed: String, spellings: List<WordDict.Entry>): Boolean =
        spellings.isNotEmpty() && spellings.none { it.word == typed }

    /** Слово [word] той же правкой: [cost] — dp от касания до нужной клавиши, [limit] — порог её ряда. */
    data class Option(val word: String, val cost: Int, val limit: Int, val row: Boolean, val freq: Int = 0)

    /**
     * Решение для [typed] по касаниям [model]; [find] — слово словаря или null; [rects] — клавиши
     * английской раскладки. null — правило не применяется.
     */
    fun decide(typed: String, model: TouchKeys, rects: KeyRects, find: (String) -> WordDict.Entry?): Result? {
        if (!applies(typed)) return null
        val options = ArrayList<Option>()
        val r = choose(typed, model, rects, find, options)
        return r.copy(options = options, margin = rects.tuning.twoMargin(true))
    }

    private fun choose(typed: String, model: TouchKeys, rects: KeyRects, find: (String) -> WordDict.Entry?, options: ArrayList<Option>): Result {
        for (i in 0..1) {
            val key = rects.of(typed[i]) ?: continue
            for (c in rects.letters) {
                if (c == typed[i]) continue
                val other = rects.of(c) ?: continue
                if (rects.gap(key, other) > rects.tuning.adjacentDp) continue
                val w = if (i == 0) "$c${typed[1]}" else "${typed[0]}$c"
                val e = find(w) ?: continue
                // Другой ряд — середины клавиш на разной высоте (средний ряд сдвинут — по прямоугольникам).
                val row = abs(other.centerY - key.centerY) > (key.bottom - key.top) / 2
                options.add(Option(e.word.lowercase(), model.substitution(i, c), if (row) rects.tuning.twoMaxRow(true) else rects.tuning.twoMax(true), row, e.freq))
            }
        }
        if (options.isEmpty()) return Result(Why.NONE, null, "двухбуквенное: на соседних клавишах слов нет", "2 буквы: нет соседних слов")
        options.sortBy { it.cost }
        val listed = options.filter { it.word in WORDS }
        val hints = listed.map { it.word }.distinct().take(2)
        val best = options.firstOrNull { it.cost <= it.limit }
        if (best == null) {
            val w = listed.firstOrNull() ?: return Result(Why.OUTSIDE, null,
                "двухбуквенное: «${options[0].word}» вне списка частых слов", "вне списка «${options[0].word}»", options[0].cost)
            return Result(Why.MIDDLE, null, "двухбуквенное: касание в середине — до «${w.word}» ${w.cost} > ${w.limit} dp${side(w)}",
                "касание в середине ${w.cost} > ${w.limit}", w.cost, hints)
        }
        val second = options.firstOrNull { it !== best && it.cost <= it.limit }
        if (second != null && second.cost - best.cost < rects.tuning.twoMargin(true)) return Result(Why.DISPUTED, null,
            "двухбуквенное: спорно — «${best.word}» ${best.cost} dp и «${second.word}» ${second.cost} dp, разница < ${rects.tuning.twoMargin(true)}",
            "спорно «${best.word}»/«${second.word}»", best.cost, hints)
        if (best.word !in WORDS) return Result(Why.OUTSIDE, null,
            "двухбуквенное: «${best.word}» вне списка частых слов", "вне списка «${best.word}»", best.cost)
        return Result(Why.FIX, best.word, "двухбуквенное: «${best.word}» — касание ${best.cost} ≤ ${best.limit} dp у края${side(best)}, вариант один",
            "«${best.word}» ${best.cost} ≤ ${best.limit} dp", best.cost)
    }

    private fun side(o: Option) = if (o.row) " (соседний ряд)" else " (свой ряд)"
}
