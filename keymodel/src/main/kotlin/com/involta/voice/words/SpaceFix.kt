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
    data class Fix(val text: String, val index: Int, val letter: Char, val kind: Kind, val cost: Int,
                   /** Другое прочтение, не ставшее заменой (сборка 331) — в подсказках. */
                   val other: String? = null) {
        /** Место деления для отладки: «␣ после «м»», «␣ вместо «м»», «лишняя «м» у ␣». */
        val label: String get() = when (kind) {
            Kind.KEEP -> "$MARK после «$letter» ${index + 1}"
            Kind.REPLACE -> "$MARK вместо «$letter» ${index + 1}"
            Kind.TRAILING -> "лишняя «$letter» у $MARK"
        }
    }

    /** Лучшее деление слова [typed] по касаниям [model]; [known] — слово есть в словаре. null — нет. */
    fun find(typed: String, model: TouchKeys, known: (String) -> Boolean, freq: ((String) -> Int)? = null, less: Int? = null, use: Int = 0): Fix? {
        if (less != null && freq != null && model.zone.any { it == SpaceZone.Where.LOWER }) return zone(typed, model, known, freq, less, use)
        var best: Fix? = null
        for (i in typed.indices) {
            val cost = model.space.getOrNull(i) ?: continue
            if (cost > model.tuning.spaceMax || !typed[i].isLetter()) continue
            val fix = at(typed, i, cost, known, freq) ?: continue
            if (best == null || fix.cost < best.cost) best = fix
        }
        return best
    }

    /**
     * Касания в нижней половине букв над пробелом ([SpaceZone], сборка 331): цена у всех одна, поэтому
     * выбор — по частотам. «␣ после буквы» (все буквы на месте) против «␣ вместо буквы»: замена побеждает,
     * если меньшая из частот её частей выше (сборка 327, «потом скажу», не «потом искажу») или, поровну,
     * части «␣ после» в сумме реже хотя бы на [less] (правило 326: «скоро буду», не «скором буду»), но
     * не отрезая букву до слова из двух букв («дом твой», не «до твой»). Пробел на месте другой буквы
     * побеждает «␣ после», только если у того часть неупотребимая (реже [use]: «искажу»): «дом твой», не
     * «дом вой». Другое прочтение — в подсказках.
     */
    private fun zone(typed: String, model: TouchKeys, known: (String) -> Boolean, freq: (String) -> Int, less: Int, use: Int): Fix? {
        fun ok(w: String) = w.length >= MIN_PART && known(w)
        val keeps = ArrayList<Fix>(); val cuts = ArrayList<Fix>()
        for (i in typed.indices) {
            if (model.zone.getOrNull(i) != SpaceZone.Where.LOWER || !typed[i].isLetter()) continue
            val cost = model.space[i]
            val letter = typed[i].lowercaseChar()
            val head = typed.substring(0, i); val keepHead = typed.substring(0, i + 1); val rest = typed.substring(i + 1)
            if (rest.isEmpty()) { if (ok(head)) cuts.add(Fix(head, i, letter, Kind.TRAILING, cost)); continue }
            if (ok(keepHead) && ok(rest)) keeps.add(Fix("$keepHead $rest", i, letter, Kind.KEEP, cost))
            if (ok(head) && ok(rest)) cuts.add(Fix("$head $rest", i, letter, Kind.REPLACE, cost))
        }
        fun sum(t: String) = t.lowercase().split(' ').sumOf { maxOf(freq(it), 0) }
        val keep = keeps.maxByOrNull { pairFreq(it.text, freq) }
        val cut = cuts.maxByOrNull { if (it.kind == Kind.TRAILING) freq(it.text.lowercase()) else pairFreq(it.text, freq) }
        if (keep == null || cut == null) return keep ?: cut
        if (cut.kind == Kind.TRAILING) return keep.copy(other = cut.text)
        val pk = pairFreq(keep.text, freq); val pc = pairFreq(cut.text, freq)
        val cutWins = if (cut.index == keep.index) pc > pk || pc == pk && sum(cut.text) - sum(keep.text) >= less && cut.text.split(' ').all { it.length >= 3 }
            else pk < use && pc > pk
        return if (cutWins) cut.copy(other = keep.text) else keep.copy(other = cut.text)
    }

    /**
     * Меньшая из частот частей деления [text] ([freq] — частота слова, −1 — нет); для спора
     * «буква остаётся» / «буква вместо пробела» и с частой парой [SpaceWords].
     */
    fun pairFreq(text: String, freq: (String) -> Int): Int = text.lowercase().split(' ').minOf { freq(it) }

    private fun at(typed: String, i: Int, cost: Int, known: (String) -> Boolean, freq: ((String) -> Int)?): Fix? {
        fun ok(w: String) = w.length >= MIN_PART && known(w)
        val letter = typed[i].lowercaseChar()
        val rest = typed.substring(i + 1)
        if (rest.isEmpty()) {
            val head = typed.substring(0, i)
            return if (ok(head)) Fix(head, i, letter, Kind.TRAILING, cost) else null
        }
        val keepHead = typed.substring(0, i + 1)
        val head = typed.substring(0, i)
        val keep = if (ok(keepHead) && ok(rest)) Fix("$keepHead $rest", i, letter, Kind.KEEP, cost) else null
        val replace = if (ok(head) && ok(rest)) Fix("$head $rest", i, letter, Kind.REPLACE, cost) else null
        // Возможны оба: более частая пара (по меньшей из частот частей), поровну — буква остаётся
        // («какидела»: «каки дела» 10 против «как дела» — «как дела», сборка 327).
        if (keep != null && replace != null && freq != null && pairFreq(replace.text, freq) > pairFreq(keep.text, freq)) return replace
        return keep ?: replace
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
        if (fix != null && model.zone.getOrNull(fix.index) == SpaceZone.Where.LOWER) return Explanation.Check(true,
            "${fix.label}: касание в нижней половине «${fix.letter}» — мог быть пробел (${fix.cost} dp) → «${fix.text}» (части в словаре" +
                (word?.let { ", «${it.first}» одним словом дороже: ${it.second} dp" } ?: "") + ")",
            "${fix.label}, низ «${fix.letter}»")
        if (fix != null) return Explanation.Check(true,
            "${fix.label}: касание ${fix.cost} ≤ ${model.tuning.spaceMax} dp от пробела → «${fix.text}» (части в словаре" +
                (word?.let { ", «${it.first}» одним словом дороже: ${it.second} dp" } ?: "") + ")",
            "${fix.label}, ${fix.cost} ≤ ${model.tuning.spaceMax} dp")
        model.zone.indexOfFirst { it == SpaceZone.Where.LOWER }.takeIf { it >= 0 }?.let { j ->
            val c = typed[j].lowercaseChar()
            return Explanation.Check(false, "касание в нижней половине «$c» ${j + 1} — мог быть пробел, но частей словаря нет — не делить", "$MARK низ «$c»: нет слов")
        }
        model.zone.indexOfFirst { it == SpaceZone.Where.UPPER }.takeIf { it >= 0 }?.let { j ->
            val c = typed[j].lowercaseChar()
            return Explanation.Check(false, "касание в верхней половине «$c» ${j + 1} — это буква, не пробел", "$MARK верх «$c»: буква")
        }
        val near = typed.indices.filter { (model.space.getOrNull(it) ?: TouchKeys.NO) <= model.tuning.reachDp }
            .minByOrNull { model.space[it] } ?: return null
        val d = model.space[near]
        val c = typed[near].lowercaseChar()
        return if (d > model.tuning.spaceMax) Explanation.Check(false, "«$c» ${near + 1}: касание $d > ${model.tuning.spaceMax} dp от пробела — не делить", "$MARK «$c» $d > ${model.tuning.spaceMax} dp")
            else Explanation.Check(false, "«$c» ${near + 1} у пробела ($d dp), но частей словаря нет — не делить", "$MARK «$c»: нет слов")
    }
}
