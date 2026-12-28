package com.involta.voice.words

/**
 * Русская раскладка: слитно набранные слова — «приветкак» → «привет как», «уменя» → «у меня».
 * Английское правило — [EnSplit].
 *
 * Делит набранное слитно на два слова по пробелу (сборка 321). Условия ([decide]): только буквы,
 * ровно две части, обе — предлагаемые слова (не «не слово», не грубые): 3 буквы — частота от
 * [FREQ_THREE], от 4 букв — от [FREQ], 2 буквы — только из [TWO]; обе части по 1–2 буквы — не
 * делить. Одна буква отделяется только по списку [ONE]. Первая часть — не из [STOP].
 * Из нескольких мест деления — с большей суммой частот (не больше [CAP] каждая), связь «следующее
 * слово» — +[LINK], часть из двух букв — −[SHORT]. Когда делить (набранного нет в словарях,
 * приоритет перед заменой одним словом) — решает [Suggester].
 */
object RuSplit {
    const val FREQ_THREE = 100
    const val FREQ = 75
    /** Очень частая часть: деление главнее замены одним словом, если то реже хотя бы на [LESS]. */
    const val STRONG = 125
    const val LESS = 10
    const val CAP = 200
    const val LINK = 40
    const val SHORT = 15
    /**
     * Замена одним словом проигрывает очень частым частям, если части идут друг за другом (связь
     * «следующее слово») или она сама редкая — ниже этой частоты («киотам» для «ктотам»).
     */
    const val RIVAL_RARE = 100
    /** Опечатка частого слова (частота от этой, одна ошибка) главнее деления, если части не очень частые. */
    const val TYPO_FREQ = 70

    /** Двухбуквенные части. */
    val TWO: Set<String> = "по не из от ее он до за на но же во их то со её им об бы ни мы ей те ли да вы ты та ту уж ну ко".split(" ").toSet()

    /** Однобуквенная первая часть → с какими словами отделяется. */
    val ONE: Map<String, Set<String>> = mapOf(
        "у" to "меня тебя нас вас него неё нее них кого".split(" ").toSet(),
        "я" to "не тебя буду дома уже тоже знаю хочу могу думаю был была вас сам сама иду еду люблю".split(" ").toSet(),
        "и" to "что как так все всё".split(" ").toSet(),
        "а" to "что ты вы как мы он она они".split(" ").toSet(),
        "в" to "школе городе общем итоге смысле виде целом".split(" ").toSet(),
        "с" to "тобой вами ним ней ними нами".split(" ").toSet(),
        "к" to "тебе вам нам ним".split(" ").toSet(),
    )

    /** Первая часть — приставка или часть составного слова: не делить. */
    val STOP: Set<String> = "авто фото видео кино теле аудио радио электро энерго тепло микро макро мини макси супер мега гипер само много мало высоко низко био гео гидро нано кибер интернет веб транс демо евро нео псевдо ультра экстра поли моно спорт гос мос рос газ пром строй тех мед яндекс пол полу вице экс контр анти меж сверх благо право равно выше ниже".split(" ").toSet()

    /** Вторая часть — частая концовка составного слова: не делить. */
    val TAIL: Set<String> = "".split(" ").filter { it.isNotEmpty() }.toSet()

    /**
     * Слова словаря (редкие имена и названия), которые всё равно делятся: набранные строчными, а с
     * заглавной — только в начале предложения (перед словом нет другого). [LOWER_ONLY] — только строчными.
     */
    val NAMES: Map<String, String> = mapOf(
        "яне" to "я не",
        "аты" to "а ты",
        "анет" to "а нет",
        "янет" to "я нет",
        "амне" to "а мне",
        "авам" to "а вам",
        "анас" to "а нас",
        "атам" to "а там",
        "ато" to "а то",
        "аменя" to "а меня",
        "амной" to "а мной",
        "атот" to "а тот",
        "исам" to "и сам",
        "ини" to "и ни",
        "изот" to "из от",
        "кее" to "к ее",
        "кэтом" to "к этом",
        "тывам" to "ты вам",
        "неей" to "не ей",
        "данет" to "да нет"
    )
    val LOWER_ONLY: Map<String, String> = mapOf("толи" to "то ли")

    private fun letter(c: Char) = c in 'а'..'я' || c in 'А'..'Я' || c == 'ё' || c == 'Ё'

    /** Набранное — только буквы раскладки, не короче 3, не аббревиатура. */
    fun applies(typed: String): Boolean =
        typed.length >= 3 && typed.all { letter(it) } && !typed.all { it.isUpperCase() }

    /** Слово словаря [typed] всё равно делится ([NAMES]); [previous] — слово перед ним (null — начало предложения). */
    fun nameSplits(typed: String, previous: String?): Boolean {
        val lower = typed.lowercase()
        if (lower in LOWER_ONLY) return typed == lower
        if (lower !in NAMES) return false
        val rest = typed.substring(1)
        return typed == lower || typed[0].isUpperCase() && rest == rest.lowercase() && previous == null
    }

    /** Деление слова словаря из [NAMES] или [LOWER_ONLY] (когда [nameSplits]) — по списку, части любой длины. */
    fun nameSplit(typed: String): Result? {
        val lower = typed.lowercase()
        val parts = (NAMES[lower] ?: LOWER_ONLY[lower])?.split(" ") ?: return null
        return Result(cased(typed, parts[0], parts[1]), parts[0], parts[1], -1, -1, false, true,
            "«$lower» в словаре — редкое имя или слово, а слитно — частые «${parts[0]}» и «${parts[1]}» (по списку)")
    }

    /** Очень частая часть ([STRONG] или из [TWO]). */
    fun strong(word: String, freq: Int): Boolean = word in TWO || word.length >= 3 && freq >= STRONG

    /**
     * Деление: [text] — что поставить (null — не делить), [first]/[second] — части строчными, их
     * частоты, [link] — связь «следующее слово», [one] — по списку [ONE]; [why] — строка отладки.
     */
    data class Result(
        val text: String?, val first: String, val second: String, val freqFirst: Int, val freqSecond: Int,
        val link: Boolean, val one: Boolean, val why: String,
        /** Почти подошло ([text] null) — для таблицы отладки (сборка 335). */
        val almost: Almost? = null,
    )

    /** Деление «[a] [b]», которое не прошло условия: частоты частей; [stop] — часть составного слова ([STOP], [TAIL]). */
    data class Almost(val a: String, val b: String, val freqA: Int, val freqB: Int, val stop: String? = null)

    /**
     * Лучшее деление [typed] ([spellings] — написания в словаре, [next] — следующие слова). null —
     * ни одного места, где обе части были бы словами словаря; [Result.text] null — части почти
     * подошли (причина в [Result.why]).
     */
    fun decide(typed: String, spellings: (String) -> List<WordDict.Entry>, next: (String) -> List<String>): Result? {
        if (!applies(typed)) return null
        val t = typed.lowercase()
        fun freq(w: String) = spellings(w).filter { it.word == w && !it.notAWord && !it.offensive }.maxOfOrNull { it.freq } ?: -1
        val oneSet = ONE[t.substring(0, 1)]
        val rest1 = t.substring(1)
        if (oneSet != null && rest1 in oneSet) {
            val f = freq(rest1)
            return Result(cased(typed, t.substring(0, 1), rest1), t.substring(0, 1), rest1, -1, f, false, true,
                "«${t.substring(0, 1)}» + «$rest1»: короткое слово слитно с частым (по списку)")
        }
        var best: Result? = null
        var bestScore = Int.MIN_VALUE
        var almost: Triple<Int, String, Almost>? = null
        fun near(score: Int, why: String, x: Almost) { if (almost == null || score > almost!!.first) almost = Triple(score, why, x) }
        for (i in 2..t.length - 2) {
            val a = t.substring(0, i)
            val b = t.substring(i)
            if (a.length < 3 && b.length < 3) continue
            val fa = freq(a)
            val fb = freq(b)
            val inDict = (a.length > 2 && fa >= 0 || a in TWO) && (b.length > 2 && fb >= 0 || b in TWO)
            val sum = maxOf(fa, 0) + maxOf(fb, 0)
            if (a in STOP) { if (inDict) near(sum, "деление «$a $b»: «$a» — часть составного слова, не делится", Almost(a, b, fa, fb, a)); continue }
            if (b in TAIL) { if (inDict) near(sum, "деление «$a $b»: «$b» — часть составного слова, не делится", Almost(a, b, fa, fb, b)); continue }
            val bad = listOfNotNull(part(a, fa), part(b, fb))
            if (bad.isNotEmpty()) {
                if (inDict) near(sum, "деление «$a $b»: " + bad.joinToString("; "), Almost(a, b, fa, fb))
                continue
            }
            val link = next(a).any { it.equals(b, ignoreCase = true) }
            val score = minOf(fa, CAP) + minOf(fb, CAP) + (if (link) LINK else 0) - (if (minOf(a.length, b.length) == 2) SHORT else 0)
            if (score > bestScore) {
                bestScore = score
                best = Result(cased(typed, a, b), a, b, fa, fb, link, false,
                    "две частых слова слитно: «$a» ${fq(a, fa)} + «$b» ${fq(b, fb)}" + if (link) ", есть связь «следующее слово»" else "")
            }
        }
        return best ?: almost?.let { Result(null, "", "", -1, -1, false, false, it.second, it.third) }
    }

    private fun fq(w: String, f: Int) = if (w.length == 2) "(из списка)" else "част $f"

    /** Почему часть не подходит; null — подходит. */
    private fun part(w: String, f: Int): String? = when {
        w.length == 2 -> if (w in TWO) null else "«$w» — не из списка двухбуквенных"
        f < 0 -> "«$w» — не слово словаря"
        w.length == 3 && f < FREQ_THREE -> "«$w» редкое: част $f, нужно от $FREQ_THREE"
        w.length > 3 && f < FREQ -> "«$w» редкое: част $f, нужно от $FREQ"
        else -> null
    }

    /** Регистр: первая буква — как у набранного. */
    private fun cased(typed: String, a: String, b: String): String {
        val s = "$a $b"
        return if (typed[0].isUpperCase()) s.replaceFirstChar { it.uppercaseChar() } else s
    }
}
