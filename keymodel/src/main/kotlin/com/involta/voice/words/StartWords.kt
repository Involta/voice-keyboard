package com.involta.voice.words

import com.involta.voice.keys.Lang

/** Начало предложения: где показывать слова по умолчанию и какие слова учитывать. */
object SentenceStart {
    private const val ENDS = ".!?…"

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '-' || c == '\''

    /**
     * Курсор в начале предложения: поле пустое (или только пробелы), после новой строки или после
     * «. », «! », «? », «… » (знак и хотя бы один пробел; «3.|» — не начало).
     */
    fun at(before: CharSequence): Boolean {
        var i = before.length
        while (i > 0 && (before[i - 1] == ' ' || before[i - 1] == '\t')) i--
        if (i == 0) return true
        val last = before[i - 1]
        if (last == '\n') return true
        return last in ENDS && i < before.length
    }

    /**
     * Только что введён разделитель (пробел или знак): слово перед ним, если оно начинало
     * предложение, иначе null. Слова с цифрами не учитываются.
     */
    fun finishedWord(before: CharSequence): String? {
        if (before.isEmpty() || isWordChar(before.last())) return null
        val end = before.length - 1
        var i = end
        while (i > 0 && isWordChar(before[i - 1])) i--
        val word = before.substring(i, end).trim('-', '\'')
        if (word.isEmpty() || word.length > MAX_WORD || !word.all { it.isLetter() || it == '-' || it == '\'' }) return null
        return if (at(before.subSequence(0, i))) word else null
    }

    const val MAX_WORD = 24
}

/**
 * Слова начала предложения. База — по языку ([base]); личные — сколько раз пользователь начинал
 * с них предложение ([counts], только сами первые слова, без текста). Своё слово выходит вперёд
 * базы, когда встречалось чаще её веса ([BASE_WEIGHTS]). Не больше [LIMIT] слов: лишние — самые
 * редкие; счёт выше [CAP] — все счётчики делятся пополам (старое забывается).
 */
class StartWords(private val lang: Lang, stored: String? = null) {
    private val counts = LinkedHashMap<String, Int>()

    init { stored?.let(::parse) }

    val base: List<String> get() = BASE[lang].orEmpty()

    /** Пользователь начал предложение словом [word]. */
    fun learn(word: String) {
        val key = word.lowercase()
        if (key.isEmpty() || key.length > SentenceStart.MAX_WORD) return
        counts[key] = (counts[key] ?: 0) + 1
        if (counts.getValue(key) > CAP) for (k in counts.keys.toList()) counts[k] = counts.getValue(k) / 2
        counts.entries.removeAll { it.value <= 0 }
        while (counts.size > LIMIT) counts.remove(counts.minByOrNull { it.value }!!.key)
    }

    /** Три слова для подсказок, лучшее — первым; с заглавной. */
    fun top(): List<String> {
        val score = HashMap<String, Double>()
        base.forEachIndexed { i, w -> score[w.lowercase()] = BASE_WEIGHTS.getOrElse(i) { 1.0 } }
        for ((w, c) in counts) score[w] = (score[w] ?: 0.0) + c
        val baseOrder = base.map { it.lowercase() }
        return score.entries
            .sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }
                .thenBy { baseOrder.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } })
            .take(3)
            .map { e -> base.firstOrNull { it.equals(e.key, ignoreCase = true) } ?: e.key.replaceFirstChar { it.uppercaseChar() } }
    }

    /** Для хранения на телефоне: «слово\tсчёт» по строкам. */
    fun serialize(): String = counts.entries.joinToString("\n") { "${it.key}\t${it.value}" }

    private fun parse(s: String) {
        for (line in s.lineSequence()) {
            val parts = line.split('\t')
            val n = parts.getOrNull(1)?.toIntOrNull() ?: continue
            val w = parts[0].lowercase()
            if (w.isNotEmpty() && n > 0 && w.length <= SentenceStart.MAX_WORD) counts[w] = n
        }
        while (counts.size > LIMIT) counts.remove(counts.minByOrNull { it.value }!!.key)
    }

    companion object {
        const val LIMIT = 100
        const val CAP = 1000
        /** Вес базовых слов: своё слово обгоняет первое базовое с 4-го раза. */
        val BASE_WEIGHTS = listOf(3.0, 2.5, 2.0)

        /**
         * В словаре (AOSP v2) нет данных о начале предложения, поэтому база — фиксированная:
         * частые начала сообщений, сверенные с частотами словаря («да» 136, «привет» 81; «я»
         * однобуквенное, частоты в словаре нет). Английская — по ТЗ (английского словаря нет).
         */
        val BASE = mapOf(
            Lang.RU to listOf("Я", "Привет", "Да"),
            Lang.EN to listOf("I", "The", "I'm"),
        )
    }
}
