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
    /** Слова таблицы отладки (сборка 335); null — старая запись лога. */
    val table: Table? = null,
) {
    companion object {
        const val MAX_CANDIDATES = 5

        /** Разбор без словаря: символы [typed] и их касания [touches]; [reason] — почему подсказок нет. */
        fun touchesOnly(typed: String, touches: List<Touch?>?, reason: String): Explanation {
            val all = touches?.takeIf { it.size == typed.length }
            val letters = typed.lowercase().mapIndexed { i, c -> Letter(c, all?.getOrNull(i), emptyList()) }
            return Explanation(typed, letters, emptyList(), null, Decision(null, listOf(Check(false, reason)), reason, listOf(Check(false, reason, name = "Поле"))), Suggestions.None, touchesOnly = true)
        }
    }

    /** Символ слова, его касание, список букв касания ([keys], первая — куда попал палец), [miss] — мимо клавиш. */
    data class Letter(val letter: Char, val touch: Touch?, val keys: List<KeyCost>, val miss: Boolean = false)

    /** Слово, которое мог бы поставить пробел: [touch] — касания в dp, [freq] — частота × [Suggester.FREQ_WEIGHT] и бонусы.
     * [why] — «почему нет» для экспорта, из решения автозамены (null — запись лога без него), [pinned] — видно в таблице
     * при любом итоге: вариант, отброшенный правилом, или похожее слово дальше предела. */
    data class Option(val word: String, val touch: Int, val freq: Int, val why: String? = null, val pinned: Boolean = false) {
        val accuracy: Int get() = 100 - touch
        /** Итог без правила. */
        val total: Int get() = accuracy + freq
    }

    /** Слова таблицы отладки: варианты замены, набранное слово и есть ли оно в словаре ([typedKnown]). */
    data class Table(val options: List<Option>, val typed: Option, val typedKnown: Boolean)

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

    /** Условие автозамены: [text] — полностью, [short] — коротко (лог); [rule] — жёлтая строка: решило правило или поправка; [name] — название проверки, левый столбец (пусто — старая запись). */
    data class Check(val ok: Boolean, val text: String, val short: String = text, val rule: Boolean = false, val name: String = "")

    /**
     * [autocorrect] — на что пробел заменит слово (null — без автозамены); [rule] — какое правило
     * сработало; [checks] — условия (записи лога до 335). [why] — строки окна отладки и лога: зелёные,
     * жёлтые ([Check.rule]), красные; у каждого слова с итогом выше поставленного есть причина (сборка 335).
     */
    data class Decision(val autocorrect: String?, val checks: List<Check>, val rule: String = "", val why: List<Check> = emptyList())

}
