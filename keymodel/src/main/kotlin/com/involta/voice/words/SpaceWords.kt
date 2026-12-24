package com.involta.voice.words

/**
 * Буква вместо пробела у очень частых слов (сборка 325): «уакидела» → «как дела». Палец промахнулся
 * по пробелу и попал в букву нижнего ряда — не только у её края ([SpaceFix], до 24 dp), но и дальше,
 * вплоть до середины клавиши: до [TouchTuning.ruSpaceWordsMax] / [TouchTuning.enSpaceWordsMax] dp
 * от пробела. Буква уходит, слева и справа — слова. В каждой части допустима одна замена буквы на
 * соседнюю, если касание не дальше [TouchTuning.spaceSubDp] dp от неё («у» между «у» и «к» → «к»).
 * Цена = касание до пробела + замены.
 *
 * Части — слова словаря от 2 букв (не «не слово», не грубые; сборка 326): такая пара всегда в
 * кандидатах и подсказках. Обе части очень частые ([RuSplit.strong], [EnSplit.strong], [Fix.strong]) —
 * с заменой одним словом спорит [Suggester]: побеждает более дешёвое по касаниям, при равенстве —
 * деление, если меньшая из частот частей выше частоты слова. Иначе деление ставится, только если
 * другой замены нет. Связь «следующее слово» не нужна. Правило отдельное для русской ([ru]) и
 * английской ([en]) раскладки: свои пределы.
 */
object SpaceWords {
    /** Русская раскладка: касание буквы не дальше, dp от пробела (портрет). */
    const val RU_MAX_DP = 42
    /** Английская раскладка: то же (замер — SpaceWordsTest.sweep). */
    const val EN_MAX_DP = 42
    /** Замена буквы в части: касание не дальше, dp от нужной клавиши. */
    const val SUB_DP = 6
    /**
     * Дальняя замена — на соседнюю клавишу, как в обычной опечатке ([Suggester.AUTO_DP]): палец попал в
     * середину соседней буквы («уакидела»: «у» вместо «к», 22 dp). Не больше одной на пару; пара с ней
     * ставится, только если обе части очень частые, иначе — только в подсказках (сборка 327).
     */
    // Сборка 332: вся соседняя клавиша того же ряда (касание у дальнего края своей — до ~37 dp от середины
    // соседней); граница — по геометрии ([TouchKeys.rowNeighbour]), число — потолок списка касаний.
    const val RU_FAR_DP = TouchKeys.REACH_DP.toInt()
    const val EN_FAR_DP = TouchKeys.REACH_DP.toInt()
    /** Для замеров «до/после»: false — как в 326 (без дальней замены, без выбора KEEP/REPLACE по частоте в [SpaceFix]). */
    @Volatile var farOn = true

    /** Для замеров «до/после»: false — как в 327 (дальняя замена только у очень частых, [SpaceFix] без спора со словом). */
    @Volatile var on328 = true
    /**
     * Буква у пробела ([SpaceFix]) против исправления одним словом (сборка 328): слово побеждает, если
     * оно чаще меньшей из частей деления хотя бы на столько («morbing»: «morning» против «mor ing»).
     * Замер (1000 слов с опечаткой в нижнем ряду у нижнего края, 1000 частых пар с буквой у пробела у края,
     * SpaceWordsTest.sweep328): RU 0 — зря делится 7 (при 40 — 29, без правила — 106), частые пары не
     * теряются ни при каком пороге; EN 20 — делится 4 (при 0 тоже 4, без правила — 151).
     */
    const val RU_WORD_MORE = 0
    const val EN_WORD_MORE = 20
    /** Для замеров. */
    @Volatile var wordMoreRu = RU_WORD_MORE
    @Volatile var wordMoreEn = EN_WORD_MORE

    /** Часть — не короче, букв (как в [SpaceFix]). */
    const val MIN_PART = 2
    /** Для замеров: часть не короче, букв. */
    @Volatile var minPart = MIN_PART
    /**
     * Замена, когда части не очень частые (сборка 326): каждая часть — из двухбуквенных ([RuSplit.TWO],
     * [EnSplit.TWO]) или от 3 букв с частотой не ниже этой. Иначе пара — только в подсказках
     * («зумерский» → «зумер кий»: «кий» редкая).
     */
    const val RU_USE_FREQ = 60
    const val EN_USE_FREQ = 60
    /**
     * Спор с делением слитных слов, где сохранены все буквы ([RuSplit], [EnSplit]): оно главнее, если
     * обе его части употребимые; буква вместо пробела побеждает, только если части слитного деления в
     * сумме реже хотя бы на столько («скором буду»: «скоро» 127 против «скором» 111; «будут ждать» — нет).
     * Замер (1500 слитных пар частых слов, SpaceWordsTest.joinedPairsAsIn325): RU 16 — изменилось 15
     * (все — «-ом/-ам/-ям» против формы без «м»: «апрелям» → «апреля»); EN 10…50 — 27…17 изменений вида
     * «backup band» → «backup and», поэтому в английской раскладке слитное деление не перебивается.
     */
    const val RU_SPLIT_LESS = 16
    const val EN_SPLIT_LESS = 100
    /** Для замеров. */
    @Volatile var splitLessRu = RU_SPLIT_LESS
    @Volatile var splitLessEn = EN_SPLIT_LESS
    /** Для замеров и проверки «как в 325»: false — пары не очень частых слов не ставятся. */
    @Volatile var weakOn = true
    /** Для замеров: 0 — любая пара словарных слов. */
    @Volatile var useFreqRu = RU_USE_FREQ
    @Volatile var useFreqEn = EN_USE_FREQ
    /** Замена буквы в части — и у не очень частых частей (сборка 326; false — только у очень частых). */
    @Volatile var subWeak = true

    /** Замена буквы [from] на [to] в позиции [index] набранного; [dp] — касание до [to]. */
    data class Sub(val index: Int, val from: Char, val to: Char, val dp: Int)

    data class Fix(
        val text: String, val index: Int, val letter: Char, val space: Int,
        val first: String, val second: String, val freqFirst: Int, val freqSecond: Int,
        val subs: List<Sub>, val maxDp: Int, val subDp: Int, val farDp: Int,
        /** Обе части очень частые ([RuSplit.strong], [EnSplit.strong]). */
        val strong: Boolean, val strongFreq: Int,
        /** Обе части годятся для замены без очень частых ([RU_USE_FREQ], [EN_USE_FREQ]); [rare] — первая негодная часть. */
        val usable: Boolean, val rare: String?, val useFreq: Int,
        /** Касание в нижней половине буквы над пробелом ([SpaceZone], сборка 331). */
        val zone: Boolean = false,
    ) {
        /** Цена по касаниям: пробел + замены. */
        val cost: Int get() = space + subs.sumOf { it.dp }
        /** Есть замена дальше [subDp] (соседняя клавиша). */
        val far: Boolean get() = subs.any { it.dp > subDp }
        /** Меньшая из частот частей. */
        val freq: Int get() = minOf(freqFirst, freqSecond)
        val label: String get() = "${SpaceFix.MARK} вместо «$letter» ${index + 1}" +
            subs.joinToString("") { ", «${it.from}» → «${it.to}» ${it.index + 1}" }

        /** Как [SpaceFix.Fix] — для общего кода замены пробелом. */
        fun asSpaceFix() = SpaceFix.Fix(text, index, letter, SpaceFix.Kind.REPLACE, cost)

        /** Условия простыми словами. */
        fun lines(): List<String> = buildList {
            add(if (zone) "касание в нижней половине «$letter» ${index + 1} — мог быть пробел ($space dp)"
                else "буква вместо пробела: «$letter» ${index + 1}, $space dp, можно до $maxDp")
            for (s in subs) add(if (s.dp <= subDp) "замена «${s.from}» → «${s.to}» ${s.index + 1}: ${s.dp} dp, можно до $subDp"
                else "замена на соседнюю клавишу «${s.from}» → «${s.to}» ${s.index + 1}: ${s.dp} dp, вся соседняя клавиша ряда, одна на пару" +
                    (if (strong || on328 && usable) "" else " — ставится только у очень частых частей"))
            add(if (strong) "обе части очень частые: «$first» $freqFirst, «$second» $freqSecond"
                else "части есть в словаре: «$first» $freqFirst, «$second» $freqSecond (очень частые — от $strongFreq: нет" +
                    (if (usable) "; обе от $useFreq или короткие из списка)" else "; «$rare» редкая: нужно от 3 букв и част от $useFreq)"))
        }
    }

    /** Русская раскладка. [freq] — частота предлагаемого слова (строчными), −1 — нет. */
    fun ru(typed: String, model: TouchKeys, freq: (String) -> Int): Fix? =
        find(typed, model, model.tuning.ruSpaceWordsMax, model.tuning.spaceSubDp, model.tuning.ruSpaceFarDp, freq, RuSplit.STRONG, useFreqRu,
            { w -> w in RuSplit.TWO }) { w, f -> RuSplit.strong(w, f) }

    /** Английская раскладка. */
    fun en(typed: String, model: TouchKeys, freq: (String) -> Int): Fix? =
        find(typed, model, model.tuning.enSpaceWordsMax, model.tuning.spaceSubDp, model.tuning.enSpaceFarDp, freq, EnSplit.STRONG, useFreqEn,
            { w -> w in EnSplit.TWO }) { w, f -> EnSplit.strong(w, f) }

    private class Part(val word: String, val freq: Int, val sub: Sub?, val strong: Boolean) { val cost get() = sub?.dp ?: 0 }

    private fun find(typed: String, model: TouchKeys, maxDp: Int, subDp: Int, farDp: Int, freq: (String) -> Int, strongFreq: Int, useFreq: Int,
                     two: (String) -> Boolean, strong: (String, Int) -> Boolean): Fix? {
        fun usable(w: String, f: Int) = two(w) || w.length >= 3 && f >= useFreq
        if (!typed.all { it.isLetter() }) return null
        val lower = typed.lowercase()
        val cache = HashMap<String, Int>()
        /** Частота слова словаря от [MIN_PART] букв; null — нет. */
        fun known(w: String): Int? = if (w.length < minPart) null else cache.getOrPut(w) { freq(w) }.takeIf { it >= 0 }
        fun part(from: Int, to: Int): Part? {
            val s = lower.substring(from, to)
            if (s.length < minPart) return null
            val exact = known(s)?.let { Part(s, it, null, strong(s, it)) }
            if (exact != null && exact.strong) return exact
            // Замена соседней буквы: очень частое слово главнее набранного не очень частого.
            var best: Part? = null
            for (j in from until to) for (k in model.lists[j]) {
                if (k.dp > subDp || !k.key.isLetter() || k.key == TouchKeys.base(lower[j])) continue
                val w = s.substring(0, j - from) + k.key + s.substring(j - from + 1)
                val f = known(w) ?: continue
                val p = Part(w, f, Sub(j, lower[j], k.key, k.dp), strong(w, f))
                if (!p.strong && (!subWeak || exact != null)) continue
                if (best == null || p.strong && !best.strong || p.strong == best.strong && (p.cost < best.cost || p.cost == best.cost && p.freq > best.freq)) best = p
            }
            return if (best != null && (best.strong || exact == null)) best else exact
        }
        /** Часть с одной заменой на соседнюю клавишу (дальше [subDp], до [farDp]); набранное очень частое — нет. */
        fun far(from: Int, to: Int): Part? {
            if (!farOn || farDp <= subDp) return null
            val s = lower.substring(from, to)
            if (s.length < minPart) return null
            val exact = known(s)?.let { Part(s, it, null, strong(s, it)) }
            if (exact != null && exact.strong) return null
            var best: Part? = null
            for (j in from until to) for (k in model.lists[j]) {
                if (k.dp <= subDp || k.dp > farDp || !k.key.isLetter() || k.key == TouchKeys.base(lower[j])) continue
                // Только соседняя клавиша того же ряда (сборка 332).
                if (!model.rowNeighbour(lower[j], k.key)) continue
                val w = s.substring(0, j - from) + k.key + s.substring(j - from + 1)
                val f = known(w) ?: continue
                val p = Part(w, f, Sub(j, lower[j], k.key, k.dp), strong(w, f))
                // Набранное — слово словаря: заменяет только очень частое.
                if (exact != null && !p.strong) continue
                if (best == null || p.strong && !best.strong || p.strong == best.strong && (p.cost < best.cost || p.cost == best.cost && p.freq > best.freq)) best = p
            }
            return best
        }
        var best: Fix? = null
        for (i in 1 until typed.length - 1) {
            val d = model.space.getOrNull(i) ?: continue
            if (d > maxDp) continue
            val a0 = part(0, i)
            val b0 = part(i + 1, typed.length)
            val aFar = far(0, i)
            val bFar = far(i + 1, typed.length)
            // Дальняя замена — не больше одной на пару.
            for ((a, b) in listOf(a0 to b0, aFar to b0, a0 to bFar)) {
                if (a == null || b == null) continue
                val text = cased(typed, 0, a.word) + " " + cased(typed, i + 1, b.word)
                val rare = listOf(a, b).firstOrNull { !usable(it.word, it.freq) }?.word
                val fix = Fix(text, i, lower[i], d, a.word, b.word, a.freq, b.freq, listOfNotNull(a.sub, b.sub), maxDp, subDp, farDp,
                    a.strong && b.strong, strongFreq, rare == null, rare, useFreq, model.zone.getOrNull(i) == SpaceZone.Where.LOWER)
                // Пара очень частых слов главнее (её ставит автозамена); дальше — дешевле по касаниям, выше меньшая частота.
                if (best == null || rank(fix) > rank(best) || rank(fix) == rank(best) && (fix.cost < best.cost || fix.cost == best.cost && fix.freq > best.freq)) best = fix
            }
        }
        return best
    }

    /** Пара очень частых главнее годной для замены, та — главнее пары только для подсказок. */
    private fun rank(f: Fix) = if (f.strong) 2 else if (f.usable && (!f.far || on328)) 1 else 0

    /** Слово [w] в регистре набранного с позиции [from]. */
    private fun cased(typed: String, from: Int, w: String): String =
        w.mapIndexed { j, c -> if (typed[from + j].isUpperCase()) c.uppercaseChar() else c }.joinToString("")
}
