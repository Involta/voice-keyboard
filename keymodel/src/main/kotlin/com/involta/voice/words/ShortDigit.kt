package com.involta.voice.words

/**
 * Русская раскладка: цифра вместо буквы в коротком слове — одна цифра и одна-две русские
 * буквы («5у» → «ну», «5ет» → «нет», «н5» → «не», «т3т» → «тут»; сборка 314). Длинные слова —
 * [DigitTypo].
 *
 * Меняется только цифра и только на одну из двух букв под ней ([BELOW]): «1» — й/ц, «2» — ц/у …
 * «0» — з/х. Других правок нет: «5г» не станет «ну». Замена — только обычное слово словаря:
 * не «не слово», не сокращение (заглавными или из [ABBREVIATIONS]), не имя с заглавной, частота
 * не ниже [MIN_FREQ] (из трёх букв — [MIN_FREQ_THREE]: «9ря» → «зря»).
 * Из двух подходящих — ближе по касанию; если разница не больше [TIE_DP] — более частое.
 */
object ShortDigit {
    /** Две буквы под каждой цифрой ряда цифр. */
    val BELOW: Map<Char, String> = mapOf(
        '1' to "йц", '2' to "цу", '3' to "ук", '4' to "ке", '5' to "ен",
        '6' to "нг", '7' to "гш", '8' to "шщ", '9' to "щз", '0' to "зх",
    )

    /** Букв в коротком слове: меньше — не слово, больше — уже [DigitTypo]. */
    const val MAX_LETTERS = 2

    /** Двухбуквенная замена — слово не реже этого (частота 0–255): редкий мусор словаря не подставляется. */
    const val MIN_FREQ = 75

    /** Трёхбуквенная замена — не реже этого («зря» 98, «увы»). */
    const val MIN_FREQ_THREE = 90

    /**
     * Сокращения, которые в словаре записаны строчными и часты: единицы, «ул», «руб», «млн», «хз».
     * Цифрой их не подставлять: «3м» — «ум», не «км»; «4г» — не «кг».
     */
    val ABBREVIATIONS: Set<String> = setOf(
        "км", "см", "мм", "кг", "мг", "гр", "ул", "кв", "ст", "др", "га", "хз",
        "млн", "тыс", "руб", "коп", "изд", "сек", "сут", "мес", "дес", "ред", "зав", "зам", "дер",
        "впн", "гпт", "гл", "ед",
    )

    /** Касания двух вариантов почти равны (разница не больше, dp) — выбирает частота. */
    const val TIE_DP = 6

    private fun russian(c: Char) = c in 'а'..'я' || c in 'А'..'Я' || c == 'ё' || c == 'Ё'

    /** Одна цифра и одна-две русские буквы, больше ничего: «5у», «5ет», «н5», «к4к»; не «10й», «3-х», «5G». */
    fun applies(word: String): Boolean {
        val digits = word.count { it.isDigit() }
        val letters = word.count { russian(it) }
        return digits == 1 && letters in 1..MAX_LETTERS && digits + letters == word.length
    }

    /**
     * Две цифры в коротком слове (сборка 318): 4–5 знаков, ровно две цифры не подряд и две-три
     * русские буквы — «4о7да» → «когда», «6уж5о» → «нужно». Длинные слова с двумя цифрами — [DigitTypo].
     */
    fun appliesTwo(word: String): Boolean {
        if (word.length !in 4..5) return false
        val digits = word.indices.filter { word[it].isDigit() }
        val letters = word.count { russian(it) }
        return digits.size == 2 && digits[1] - digits[0] >= 2 && letters in 2..3 && letters + 2 == word.length
    }

    /** Вариант: [word] — слово словаря, [cost] — dp касания до буквы, [freq] — частота, [label] — «5→н». */
    data class Option(val word: String, val cost: Int, val freq: Int, val label: String)

    /**
     * Слова, которые получаются заменой цифры на букву под ней (по возрастанию цены). [model] —
     * касания, [spellings] — все написания слова в словаре: берётся строчное, даже если имя с
     * заглавной чаще («дон» и «Дон»).
     */
    fun options(typed: String, model: TouchKeys, spellings: (String) -> List<WordDict.Entry>): List<Option> {
        if (appliesTwo(typed)) return twoOptions(typed, model, spellings)
        if (!applies(typed)) return emptyList()
        val lower = typed.lowercase()
        val i = lower.indexOfFirst { it.isDigit() }
        val digit = lower[i]
        val out = ArrayList<Option>()
        for (c in BELOW[digit].orEmpty()) {
            val cost = model.substitution(i, c)
            if (cost >= TouchKeys.NO) continue
            val w = lower.substring(0, i) + c + lower.substring(i + 1)
            val e = spellings(w).firstOrNull { it.word == w } ?: continue
            if (!usable(e, w)) continue
            out.add(Option(w, cost, e.freq, "$digit→$c"))
        }
        return out.sortedBy { it.cost }
    }

    /** Две цифры: каждая — на одну из букв под ней, другие буквы не меняются; слово от [MIN_FREQ_THREE]. */
    private fun twoOptions(typed: String, model: TouchKeys, spellings: (String) -> List<WordDict.Entry>): List<Option> {
        val lower = typed.lowercase()
        val (i, j) = lower.indices.filter { lower[it].isDigit() }
        val out = ArrayList<Option>()
        for (a in BELOW[lower[i]].orEmpty()) for (b in BELOW[lower[j]].orEmpty()) {
            val ca = model.substitution(i, a)
            val cb = model.substitution(j, b)
            if (ca >= TouchKeys.NO || cb >= TouchKeys.NO) continue
            val w = lower.substring(0, i) + a + lower.substring(i + 1, j) + b + lower.substring(j + 1)
            val e = spellings(w).firstOrNull { it.word == w } ?: continue
            if (!usable(e, w)) continue
            out.add(Option(w, ca + cb, e.freq, "${lower[i]}→$a, ${lower[j]}→$b"))
        }
        return out.sortedBy { it.cost }
    }

    /** Обычное слово: написано так же строчными (не имя, не сокращение заглавными), не «не слово», не редкое. */
    fun usable(e: WordDict.Entry, w: String): Boolean = e.word == w && !e.notAWord && e.freq >= (if (w.length <= 2) MIN_FREQ else MIN_FREQ_THREE) && w !in ABBREVIATIONS

    /** Слова словаря под цифрами, которые не подошли ([usable]) — для таблицы отладки (сборка 335). */
    fun almost(typed: String, spellings: (String) -> List<WordDict.Entry>): List<WordDict.Entry> {
        var words = listOf("")
        for (c in typed.lowercase()) words = words.flatMap { w -> (if (c.isDigit()) BELOW[c].orEmpty().toList() else listOf(c)).map { w + it } }
        return words.mapNotNull { w -> spellings(w).maxByOrNull { it.freq }?.takeIf { e -> spellings(w).none { usable(it, w) } } }
    }

    /** Лучший из [options]: ближе по касанию; при разнице не больше [TIE_DP] — частее. */
    fun best(options: List<Option>): Option? {
        val first = options.firstOrNull() ?: return null
        return options.filter { it.cost - first.cost <= TIE_DP }.maxWithOrNull(compareBy<Option> { it.freq }.thenBy { -it.cost })
    }
}
