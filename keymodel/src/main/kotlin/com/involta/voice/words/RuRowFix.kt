package com.involta.voice.words

/**
 * Русская раскладка: клавиша соседнего ряда (сборка 319) — «всегба» → «всегда», «виемя» → «время».
 * Английское правило — [EnRowFix].
 *
 * Работает, только когда остальные правила автозамену не дали ([Suggester]): набрано
 * [MIN_LEN]–[MAX_LEN] русских букв, слова нет ни в словаре, ни в «Словаре». Ровно одна буква заменена
 * на клавишу соседнего ряда рядом с касанием (не дальше [NEAR_DP] dp); пропуски, вставки и
 * перестановки сюда не входят. Замена — строчное обычное слово с частотой от [MIN_FREQ], и только
 * если вариант единственный: другого слова такой же заменой нет, и нет слова с частотой от
 * [SAME_ROW_FREQ] заменой на соседнюю клавишу своего ряда.
 */
object RuRowFix {
    const val MIN_LEN = 4
    const val MAX_LEN = 6
    /** Клавиша соседнего ряда — не дальше этого от касания, dp (наискосок из середины — около 33). */
    const val NEAR_DP = 36f
    const val MIN_FREQ = 100
    /** Слово заменой в своём ряду с такой частотой — соперник: правило не срабатывает. */
    const val SAME_ROW_FREQ = 60

    private fun letter(c: Char) = c in 'а'..'я' || c in 'А'..'Я' || c == 'ё' || c == 'Ё'

    /** Слово подходит по виду: 4–6 русских букв, не аббревиатура. */
    fun applies(typed: String): Boolean =
        typed.length in MIN_LEN..MAX_LEN && typed.all { letter(it) } && !typed.all { it.isUpperCase() }

    /** Почему так: замена, нет слова, вариантов несколько, соперник в своём ряду, редкое. */
    enum class Kind { FIX, NONE, MANY, RIVAL, RARE }

    /**
     * Итог: [word] — замена или null; [text], [short] — строка для отладки; [kind] — почему;
     * [words] — варианты (или соперники своего ряда); [freq] — частота найденного слова.
     */
    data class Result(val word: String?, val text: String, val short: String, val kind: Kind = Kind.NONE,
                      val words: List<String> = emptyList(), val freq: Int? = null)

    /**
     * Решение для [typed] по касаниям [touches] (точки; без них — середины клавиш) на клавишах
     * [rects]; [spellings] — написания слова в словаре.
     */
    fun decide(typed: String, touches: List<Touch?>?, rects: KeyRects, spellings: (String) -> List<WordDict.Entry>): Result? {
        if (!applies(typed)) return null
        val lower = typed.lowercase()
        val all = touches?.takeIf { it.size == lower.length }
        val cross = LinkedHashSet<String>()
        val same = LinkedHashSet<String>()
        for ((j, c) in lower.withIndex()) {
            val key = TouchKeys.base(c)
            val own = rects.of(key) ?: continue
            val row = rects.row(key) ?: continue
            val hit = all?.getOrNull(j)?.hit
            val x = hit?.x ?: own.centerX
            val y = hit?.y ?: own.centerY
            for (k in rects.letters) {
                if (k == key) continue
                val r = rects.of(k) ?: continue
                if (rects.distance(r, x, y) > NEAR_DP) continue
                val kr = rects.row(k) ?: continue
                val w = lower.substring(0, j) + k + lower.substring(j + 1)
                val found = spellings(w).filter { !it.notAWord }
                if (found.isEmpty()) continue
                if (kotlin.math.abs(kr - row) == 1) cross.add(w)
                else if (kr == row && found.any { it.word == w && it.freq >= SAME_ROW_FREQ }) same.add(w)
            }
        }
        if (cross.isEmpty()) return Result(null, "соседний ряд: нет слова заменой одной буквы на клавишу соседнего ряда", "соседний ряд: нет", Kind.NONE)
        if (cross.size > 1) return Result(null, "соседний ряд: вариантов несколько (${cross.joinToString(", ")}) — не трогать", "соседний ряд: несколько", Kind.MANY, cross.toList())
        if (same.isNotEmpty()) return Result(null, "соседний ряд: есть слово заменой в своём ряду (${same.joinToString(", ")}, част ≥ $SAME_ROW_FREQ) — не трогать", "соседний ряд: соперник", Kind.RIVAL, same.toList())
        val w = cross.single()
        val e = spellings(w).firstOrNull { it.word == w && !it.notAWord }
        if (e == null || e.freq < MIN_FREQ) return Result(null, "соседний ряд: «$w» — редкое или не обычное слово (част ${e?.freq ?: "—"} < $MIN_FREQ)", "соседний ряд: редкое", Kind.RARE, listOf(w), e?.freq)
        return Result(w, "соседний ряд: «$w» — единственный вариант, част ${e.freq} ≥ $MIN_FREQ", "соседний ряд", Kind.FIX, listOf(w), e.freq)
    }
}
