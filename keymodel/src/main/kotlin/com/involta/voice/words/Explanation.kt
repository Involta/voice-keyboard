package com.involta.voice.words

/**
 * Разбор подсказок одного слова для окна отладки и лога: те же числа, по которым [Suggester]
 * выбрал подсказки и автозамену. На поведение подсказок не влияет.
 */
data class Explanation(
    val typed: String,
    /** Буквы по касаниям: список «буква dp» каждого касания. */
    val letters: List<Letter>,
    /** До [MAX_CANDIDATES] лучших кандидатов по итогу (как в строке подсказок). */
    val candidates: List<Candidate>,
    /** Набранное слово есть во встроенном словаре: его частота; нет — null. */
    val typedFreq: Int?,
    val decision: Decision,
    val suggestions: Suggestions,
    /** Только касания: подсказок здесь нет (английская раскладка, поле без подсказок) — без кандидатов. */
    val touchesOnly: Boolean = false,
    /** Набор порогов касаний, по которому решено ([TouchTuning.name]): портрет или альбом. */
    val tuning: String = TouchTuning.PORTRAIT.name,
) {
    companion object {
        const val MAX_CANDIDATES = 5

        /** Разбор без словаря: символы [typed] и их касания [touches]; [reason] — почему подсказок нет. */
        fun touchesOnly(typed: String, touches: List<Touch?>?, reason: String): Explanation {
            val all = touches?.takeIf { it.size == typed.length }
            val letters = typed.lowercase().mapIndexed { i, c -> Letter(c, all?.getOrNull(i), emptyList()) }
            return Explanation(typed, letters, emptyList(), null, Decision(null, listOf(Check(false, reason)), reason, listOf(Check(false, reason))), Suggestions.None, touchesOnly = true)
        }
    }

    /** Символ слова, его касание, список букв касания ([keys], первая — куда попал палец), [miss] — мимо клавиш. */
    data class Letter(val letter: Char, val touch: Touch?, val keys: List<KeyCost>, val miss: Boolean = false)

    enum class Source { USER, COMPLETION, CORRECTION }

    /**
     * Кандидат: [total] = −[cost] + частота × [Suggester.FREQ_WEIGHT] + [bonus] (связи с
     * предыдущим словом нет с сборки 315; в старых записях лога она входила в [total]).
     * [cost] — касания в dp: сумма dp букв по спискам касаний и правки ([TouchKeys.EDIT]).
     * Слово из «Словаря» — бонус [Suggester.USER_BONUS], недописанные буквы — в [cost].
     * Дополнение — [Suggester.COMPLETE_DP] за недописанную букву.
     */
    data class Candidate(
        val word: String,
        val source: Source,
        val edits: String,
        val cost: Int,
        val freq: Int,
        val bonus: Int,
        val total: Int,
    )

    /** Условие автозамены: [text] — полностью (лог), [short] — коротко (окно отладки). */
    data class Check(val ok: Boolean, val text: String, val short: String = text)

    /**
     * [autocorrect] — на что пробел заменит слово (null — без автозамены); [rule] — какое правило
     * сработало; [checks] — условия (лог). [why] — условия для окна отладки простыми словами: при
     * замене — только выполненные, без замены — выполненные и то, из-за чего замены нет (сборка 320).
     */
    data class Decision(val autocorrect: String?, val checks: List<Check>, val rule: String = "", val why: List<Check> = emptyList())

}
