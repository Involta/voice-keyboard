package com.involta.voice.words

/**
 * Буква вместо пробела: слово набрано, но вместо пробела палец задел букву над пробелом
 * («я ч с м и т ь б ю» — у нижнего края). Цена промаха — расстояние в dp от точки касания до
 * клавиши пробела ([TouchKeys.space]); не дороже [MAX_DP] — касание «у пробела».
 *
 * Варианты у такой буквы [i]:
 * - пробел задел вместе с буквой — буква остаётся, после неё пробел: «домтвой» → «дом твой»;
 * - буква вместо пробела — буква уходит: «приветмкак» → «привет как»;
 * - буква последняя — лишняя буква у пробела: «приветм» → «привет».
 * Части — слова словаря (или «Словаря» пользователя), не короче [MIN_PART] букв; исправление
 * одним словом побеждает, если оно не дороже по касаниям, чем промах по пробелу. Из вариантов
 * одной буквы — с оставленной буквой (меньше теряется набранного); из разных букв — дешевле по
 * касанию. Числа, знаки, слова словаря сюда не попадают (это решает [Suggester]).
 */
object SpaceFix {
    /** Порог деления: касание буквы не дальше этого от клавиши пробела, dp. */
    const val MAX_DP = 24
    /** Часть после деления — не короче, букв: «кот и» из «котми» не делается. */
    const val MIN_PART = 2
    /** Сосед «пробел» в списках касаний (окно отладки). */
    const val MARK = '␣'

    enum class Kind { KEEP, REPLACE, TRAILING }

    /** Замена [text]; деление у буквы [index] ([letter]) видом [kind]; [cost] — dp от касания до пробела. */
    data class Fix(val text: String, val index: Int, val letter: Char, val kind: Kind, val cost: Int) {
        /** Место деления для отладки: «␣ после «м»», «␣ вместо «м»», «лишняя «м» у ␣». */
        val label: String get() = when (kind) {
            Kind.KEEP -> "$MARK после «$letter» ${index + 1}"
            Kind.REPLACE -> "$MARK вместо «$letter» ${index + 1}"
            Kind.TRAILING -> "лишняя «$letter» у $MARK"
        }
    }

    /** Лучшее деление слова [typed] по касаниям [model]; [known] — слово есть в словаре. null — нет. */
    fun find(typed: String, model: TouchKeys, known: (String) -> Boolean): Fix? {
        var best: Fix? = null
        for (i in typed.indices) {
            val cost = model.space.getOrNull(i) ?: continue
            if (cost > model.tuning.spaceMax || !typed[i].isLetter()) continue
            val fix = at(typed, i, cost, known) ?: continue
            if (best == null || fix.cost < best.cost) best = fix
        }
        return best
    }

    private fun at(typed: String, i: Int, cost: Int, known: (String) -> Boolean): Fix? {
        fun ok(w: String) = w.length >= MIN_PART && known(w)
        val letter = typed[i].lowercaseChar()
        val rest = typed.substring(i + 1)
        if (rest.isEmpty()) {
            val head = typed.substring(0, i)
            return if (ok(head)) Fix(head, i, letter, Kind.TRAILING, cost) else null
        }
        val keepHead = typed.substring(0, i + 1)
        if (ok(keepHead) && ok(rest)) return Fix("$keepHead $rest", i, letter, Kind.KEEP, cost)
        val head = typed.substring(0, i)
        if (ok(head) && ok(rest)) return Fix("$head $rest", i, letter, Kind.REPLACE, cost)
        return null
    }

    /**
     * Строка условий для отладки: деление или почему его нет (буква у пробела есть). [word] —
     * исправление одним словом и его цена по касаниям: оно побеждает, если не дороже деления.
     * null — у пробела букв нет.
     */
    fun check(typed: String, model: TouchKeys, fix: Fix?, word: Pair<String, Int>? = null): Explanation.Check? {
        if (fix != null && word != null && word.second <= fix.cost) return Explanation.Check(false,
            "${fix.label} (${fix.cost} dp) — но «${word.first}» одним словом не дороже (${word.second} dp)",
            "${fix.label} ${fix.cost} ≥ «${word.first}» ${word.second}")
        if (fix != null) return Explanation.Check(true,
            "${fix.label}: касание ${fix.cost} ≤ ${model.tuning.spaceMax} dp от пробела → «${fix.text}» (части в словаре" +
                (word?.let { ", «${it.first}» одним словом дороже: ${it.second} dp" } ?: "") + ")",
            "${fix.label}, ${fix.cost} ≤ ${model.tuning.spaceMax} dp")
        val near = typed.indices.filter { (model.space.getOrNull(it) ?: TouchKeys.NO) <= model.tuning.reachDp }
            .minByOrNull { model.space[it] } ?: return null
        val d = model.space[near]
        val c = typed[near].lowercaseChar()
        return if (d > model.tuning.spaceMax) Explanation.Check(false, "«$c» ${near + 1}: касание $d > ${model.tuning.spaceMax} dp от пробела — не делить", "$MARK «$c» $d > ${model.tuning.spaceMax} dp")
            else Explanation.Check(false, "«$c» ${near + 1} у пробела ($d dp), но частей словаря нет — не делить", "$MARK «$c»: нет слов")
    }
}
