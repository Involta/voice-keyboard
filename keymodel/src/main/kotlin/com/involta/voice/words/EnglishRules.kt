package com.involta.voice.words

/**
 * Правила английской раскладки поверх общих ([Suggester]):
 * - регистр по словарю: «i» → «I», «i'm» → «I'm», «monday» → «Monday» ([caseFix]);
 * - сокращения без апострофа: на листе букв клавиши «'» нет, поэтому «dont», «im», «youre»
 *   ([contraction]). Набранного нет в словаре — замена; набранное — само слово
 *   («its», «well», «were», «ill», «wont», «cant») — «it's» и т. п. только в подсказках;
 * - кириллица в английской раскладке — не английское слово: ни подсказок, ни замены ([foreign]).
 */
object EnglishRules {
    /**
     * Слова словаря, которые всё же меняются на сокращение: в словаре они есть (Leipzig собирает
     * и опечатки), но как самостоятельное слово почти не встречаются.
     */
    val FORCE: Set<String> = setOf("whats")

    /**
     * Слова переписки, которых нет в словаре (он собран из новостей и Википедии): набранное не
     * исправляется («lol» — не «Lola»). Только как набрано, в подсказки не добавляются.
     */
    val SLANG: Set<String> = setOf(
        "lol", "omg", "idk", "lmao", "brb", "thx", "plz", "tbh", "hahaha", "hehe", "jk", "smh",
        "bday", "xoxo", "cuz", "nite", "luv", "ttyl", "wtf", "ikr", "ily", "gtg", "nvm", "rn", "ofc",
    )

    /** Набранное — слово переписки из [SLANG]. */
    fun slang(typed: String): Boolean = typed.lowercase() in SLANG

    /** Заглавное написание выше строчного по частоте хотя бы на столько (0–255). */
    const val CASE_MORE = 60

    /** Строчное написание с частотой выше этой — обычное слово («us», «may», «u»): регистр не меняется. */
    const val CASE_LOW_MAX = 30

    /**
     * Языки и национальности, у которых в словаре есть и строчное написание выше [CASE_LOW_MAX]
     * (опечатки корпуса: «english» 67, «american» 72): всё равно с заглавной. «polish» — нет (глагол).
     */
    val CAPITAL: Set<String> = setOf("english", "french", "american", "german", "christian", "catholic", "dutch", "america")

    /**
     * [word] — имя, название или аббревиатура (с заглавной, кроме «I», «I'm»…), а [typed] набрано со
     * строчной: как исправление — слабое, уступает обычному слову ([Suggester]).
     */
    fun proper(word: String, typed: String): Boolean =
        typed.firstOrNull()?.isLowerCase() == true && word.firstOrNull()?.isUpperCase() == true &&
            word != "I" && !word.startsWith("I'")

    /** Притяжательное «…'s» (не «it's», «what's» — [S_BASES]): как исправление — слабое. */
    fun possessive(word: String): Boolean =
        word.endsWith("'s", ignoreCase = true) && word.dropLast(2).lowercase() !in S_BASES

    /** В слове есть кириллица: не английское слово. */
    fun foreign(typed: String): Boolean = typed.any { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.CYRILLIC }

    /**
     * Регистр по словарю: [typed] набрано строчными, а в словаре слово с заглавной первой (остальное
     * так же: «US» для «us» — нет), строчного написания нет или оно редкое (част ≤ [CASE_LOW_MAX]),
     * и заглавное употребимее хотя бы на [CASE_MORE]. Итог — написание словаря или null.
     */
    fun caseFix(typed: String, spellings: List<WordDict.Entry>): String? {
        if (typed.isEmpty() || typed.any { it.isUpperCase() } || !typed[0].isLetter()) return null
        val want = typed.replaceFirstChar { it.uppercaseChar() }
        val cap = spellings.filter { it.word == want && !it.notAWord }.maxByOrNull { it.freq } ?: return null
        if (typed in CAPITAL) return cap.word
        val low = spellings.filter { it.word == typed }.maxOfOrNull { it.freq } ?: -1
        if (low > CASE_LOW_MAX || cap.freq - maxOf(low, 0) < CASE_MORE) return null
        return cap.word
    }

    /**
     * Сокращения из [typed] одной вставкой апострофа («dont» → «don't», «im» → «I'm»): слова
     * словаря ([find]), частые первыми. Набранное с апострофом или с не буквами — нет; имена
     * с заглавной для набранного строчными ([proper]) — нет.
     */
    fun contractions(typed: String, find: (String) -> WordDict.Entry?): List<WordDict.Entry> {
        if (typed.length < 2 || !typed.all { it in 'a'..'z' || it in 'A'..'Z' }) return emptyList()
        // Все заглавные — аббревиатура («IM»), не сокращение.
        if (typed.all { it.isUpperCase() }) return emptyList()
        val out = ArrayList<WordDict.Entry>()
        for (i in 1 until typed.length) {
            if (!shape(typed.substring(0, i).lowercase(), typed.substring(i).lowercase())) continue
            val e = find(typed.substring(0, i) + "'" + typed.substring(i)) ?: continue
            // Притяжательное имени («maes» — не «Mae's») — не сокращение.
            if (!e.notAWord && !proper(e.word, typed) && out.none { it.word == e.word }) out.add(e)
        }
        return out.sortedByDescending { it.freq }
    }

    /**
     * Окончания сокращений: n't, 'm, 're, 've, 'll, 'd; 's — только у местоимений и вопросительных
     * слов ([S_BASES]: «it's», «what's», «let's»), не притяжательное («bad's», «ply's»). «ne'er» — нет.
     */
    private fun shape(base: String, tail: String): Boolean = when (tail) {
        "t" -> base.endsWith("n")
        "m", "re", "ve", "ll", "d" -> true
        "s" -> base in S_BASES
        else -> false
    }

    /** Слова, после которых «'s» — сокращение (is, has, us), а не притяжательное. */
    val S_BASES: Set<String> = setOf("it", "that", "what", "there", "here", "he", "she", "let", "who", "where", "how",
        "when", "why", "everyone", "everybody", "someone", "somebody", "nobody", "nothing", "something", "everything")

    /**
     * Сокращение — автозамена: набранного нет в словаре ([known] = false) или оно в [FORCE].
     * Иначе null (сокращение — только подсказкой).
     */
    fun contractionFix(typed: String, known: Boolean, found: List<WordDict.Entry>): String? {
        val best = found.firstOrNull() ?: return null
        if (known && typed.lowercase() !in FORCE) return null
        return Suggester.matchCase(best.word, typed)
    }
}
