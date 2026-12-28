package com.involta.voice.words

/**
 * Английская раскладка: цифра вместо буквы в коротком слове — одна цифра и одна-две латинские
 * буквы, цифра в любом месте («5o» → «to», «5he» → «the», «no5» → «not»; сборка 315). Русское
 * правило — [ShortDigit], у них разные буквы под цифрами и разные списки слов.
 *
 * Меняется только цифра и только на букву под ней ([BELOW]: «1» — q … «0» — p). Других правок нет.
 * Два знака — только частые двухбуквенные слова [EnTwoLetter.WORDS] и [TWO_EXTRA]; три — обычное слово словаря
 * строчными, не «не слово», частота не ниже [MIN_FREQ], не сокращение из [ABBREVIATIONS].
 */
object EnShortDigit {
    /** Буква под каждой цифрой ряда цифр. */
    val BELOW: Map<Char, Char> = mapOf(
        '1' to 'q', '2' to 'w', '3' to 'e', '4' to 'r', '5' to 't',
        '6' to 'y', '7' to 'u', '8' to 'i', '9' to 'o', '0' to 'p',
    )

    /** Букв в коротком слове: больше — уже [DigitTypo]. */
    const val MAX_LETTERS = 2

    /**
     * Ещё двухбуквенные слова — только для замены цифры (сборка 317): «3x» → «ex», «8d» → «id».
     * [EnTwoLetter.WORDS] не трогаем: по нему исправляются опечатки в буквах.
     */
    val TWO_EXTRA: Set<String> = setOf("ex", "id", "um", "uh", "eh", "ya")

    /** Трёхбуквенная замена — слово не реже этого (частота 0–255). */
    const val MIN_FREQ = 90

    /** Сокращения и обрывки (латынь, домены), которые в словаре строчными и часты: цифрой их не подставлять. */
    val ABBREVIATIONS: Set<String> = setOf(
        "mph", "pct", "ppg", "edu", "etc", "com", "ext", "min", "max", "dei", "der", "qui", "quo", "hoc", "non",
    )

    private fun latin(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

    /** Одна цифра и одна-две латинские буквы, больше ничего: «5o», «5he», «no5», «y9u»; не «10s», «mp3s», «5я». */
    fun applies(word: String): Boolean {
        val digits = word.count { it.isDigit() }
        val letters = word.count { latin(it) }
        return digits == 1 && letters in 1..MAX_LETTERS && digits + letters == word.length
    }

    /**
     * Начало предложения перед словом: [before] — текст поля до слова. Пусто, перенос строки или
     * «. », «! », «? », «… » — да. Так же, как автозаглавная Shift в начале поля или предложения.
     */
    fun sentenceStart(before: CharSequence): Boolean {
        if (before.isEmpty()) return true
        if (!before.last().isWhitespace()) return false
        val t = before.trimEnd { it == ' ' || it == '\u00A0' || it == '\t' }
        return t.isEmpty() || t.last() == '\n' || t.last() in ".!?…"
    }

    /**
     * Замена [fix] слова [typed] с цифрой первой: у цифры нет регистра, и автозаглавная Shift на ней
     * гаснет. Если слово начинает предложение ([sentenceStart]) в поле с автозаглавной ([capsField]),
     * замена — с заглавной: «5he» → «The». Иначе [fix] как есть.
     */
    fun capital(fix: String, typed: String, before: CharSequence, capsField: Boolean): String =
        if (capsField && (applies(typed) || appliesTwo(typed)) && typed[0].isDigit() && sentenceStart(before)) fix.replaceFirstChar { it.uppercaseChar() } else fix

    /**
     * Две цифры в коротком слове (сборка 318): 4–5 знаков, ровно две цифры не подряд и две-три
     * латинские буквы — «h9us3» → «house», «5h3re» → «there». Длинные — [DigitTypo].
     */
    fun appliesTwo(word: String): Boolean {
        if (word.length !in 4..5) return false
        val digits = word.indices.filter { word[it].isDigit() }
        val letters = word.count { latin(it) }
        return digits.size == 2 && digits[1] - digits[0] >= 2 && letters in 2..3 && letters + 2 == word.length
    }

    /** Вариант: [word] — слово, [cost] — dp касания до буквы, [freq] — частота, [label] — «5→t». */
    data class Option(val word: String, val cost: Int, val freq: Int, val label: String)

    /**
     * Слово из замены цифры на букву под ней или null. [model] — касания, [spellings] — все
     * написания в словаре: берётся строчное, даже если с заглавной чаще («new» и «New»).
     */
    fun option(typed: String, model: TouchKeys, spellings: (String) -> List<WordDict.Entry>): Option? {
        if (appliesTwo(typed)) return twoOption(typed, model, spellings)
        if (!applies(typed)) return null
        val lower = typed.lowercase()
        val i = lower.indexOfFirst { it.isDigit() }
        val c = BELOW[lower[i]] ?: return null
        val cost = model.substitution(i, c)
        if (cost >= TouchKeys.NO) return null
        val w = lower.substring(0, i) + c + lower.substring(i + 1)
        val e = spellings(w).firstOrNull { it.word == w }
        val ok = if (w.length == 2) w in EnTwoLetter.WORDS || w in TWO_EXTRA
            else e != null && !e.notAWord && e.freq >= MIN_FREQ && w !in ABBREVIATIONS
        return if (ok) Option(w, cost, e?.freq ?: 0, "${lower[i]}→$c") else null
    }

    /** Слово словаря под цифрами, которое не подошло — для таблицы отладки (сборка 335); [option] его не дал. */
    fun almost(typed: String, spellings: (String) -> List<WordDict.Entry>): List<WordDict.Entry> =
        listOfNotNull(spellings(typed.lowercase().map { c -> if (c.isDigit()) BELOW[c] ?: c else c }.joinToString("")).maxByOrNull { it.freq })

    /** Две цифры — обе на букву под ней; слово строчными, не «не слово», от [MIN_FREQ], не сокращение. */
    private fun twoOption(typed: String, model: TouchKeys, spellings: (String) -> List<WordDict.Entry>): Option? {
        val lower = typed.lowercase()
        val (i, j) = lower.indices.filter { lower[it].isDigit() }
        val a = BELOW[lower[i]] ?: return null
        val b = BELOW[lower[j]] ?: return null
        val ca = model.substitution(i, a)
        val cb = model.substitution(j, b)
        if (ca >= TouchKeys.NO || cb >= TouchKeys.NO) return null
        val w = lower.substring(0, i) + a + lower.substring(i + 1, j) + b + lower.substring(j + 1)
        val e = spellings(w).firstOrNull { it.word == w } ?: return null
        if (e.notAWord || e.freq < MIN_FREQ || w in ABBREVIATIONS) return null
        return Option(w, ca + cb, e.freq, "${lower[i]}→$a, ${lower[j]}→$b")
    }
}
