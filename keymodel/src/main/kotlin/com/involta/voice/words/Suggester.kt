package com.involta.voice.words

import com.involta.voice.keys.Lang

/**
 * Подсказки над клавиатурой: три слова, [middle] — лучшее (жирным), и замена для автокоррекции.
 * [autocorrect] — на что заменить набранное слово при пробеле или знаке, null — не заменять.
 */
/**
 * Строка подсказок. [original] — исходное слово, которое заменила автозамена (после ⌫ по
 * разделителю): оно слева в кавычках, тап возвращает его. [bySpace] — замена «буква вместо
 * пробела» ([SpaceFix]): её делает только пробел, запятая, точка и другие знаки — нет.
 */
data class Suggestions(val left: String?, val middle: String?, val right: String?, val autocorrect: String?, val original: String? = null, val bySpace: Boolean = false) {
    val isEmpty: Boolean get() = left == null && middle == null && right == null

    companion object {
        val None = Suggestions(null, null, null, null)
    }
}

/**
 * Подбор подсказок: дополнения набранного начала слова и исправления опечаток по [dict], слова
 * после [previous] (данные словаря о следующем слове) и личные слова пользователя
 * ([userWords] — «Словарь», они не исправляются и подсказываются первыми).
 *
 * Главное — касания: каждое касание даёт список букв с ценой в dp ([TouchKeys]), слова
 * собираются из этих списков обходом словаря; частота и связь с предыдущим словом только
 * уточняют выбор среди близких по касаниям. [keys] — клавиши на экране. [learned] — выученное
 * по исправлениям пользователя: бонус парам, запреты замен, «мои» слова (как личные).
 * [lang] — язык словаря: в английском ещё регистр по словарю и сокращения ([EnglishRules]).
 */
class Suggester(
    private val dict: WordDict,
    private val keys: () -> KeyRects = { KeyRects.PHONE },
    private val learned: () -> Learned? = { null },
    private val lang: Lang = Lang.RU,
    private val userWords: () -> Collection<String> = { emptyList() },
) {

    /**
     * [typed] — набранная часть слова перед курсором (может быть пустой), [previous] — слово перед
     * ним, [touches] — касания каждого набранного символа (если известны для всего слова).
     */
    fun suggest(typed: String, previous: String?, touches: List<Touch?>? = null): Suggestions =
        analyze(typed, previous, touches, explain = false).first

    /** То же, что [suggest], и разбор: кандидаты с числами, буквы по касаниям, правило автозамены. */
    fun explain(typed: String, previous: String?, touches: List<Touch?>? = null): Explanation =
        analyze(typed, previous, touches, explain = true).second!!

    private fun analyze(typed: String, previous: String?, touches: List<Touch?>?, explain: Boolean): Pair<Suggestions, Explanation?> {
        if (typed.isEmpty()) {
            // Слово не начато: продолжения предыдущего слова; не хватает (слова нет в словаре,
            // у него нет продолжений, перед курсором знак) — частые слова, строка не пустая.
            val next = if (previous.isNullOrEmpty()) emptyList() else dict.next(previous).distinct()
            val r = arrange(fill(next, fallbackWords(lang)), null)
            return r to if (explain) Explanation(typed, emptyList(), emptyList(), null,
                Explanation.Decision(null, listOf(Explanation.Check(false, "слово не начато")), "слово не начато"), r) else null
        }
        val model = TouchKeys(typed, touches, keys())
        // Пороги касаний клавиатуры: портрет или альбом ([TouchTuning]).
        val t = model.tuning
        // Цифра в слове («прив4т», «4акой», «коне1», «с3оль3о») — возможный промах по букве под ней: исправляется.
        if (!typed.all { it.isLetter() || it == '-' || it == '\'' } && !DigitTypo.fixable(typed)) {
            return Suggestions.None to if (explain) Explanation(typed, letters(typed, touches, model), emptyList(), null,
                Explanation.Decision(null, listOf(Explanation.Check(false, "в слове не только буквы — подсказок нет")), "только подсказки"), Suggestions.None) else null
        }
        // Кириллица в английской раскладке — не английское слово (смешанный ввод).
        if (lang == Lang.EN && EnglishRules.foreign(typed)) {
            return Suggestions.None to if (explain) Explanation(typed, letters(typed, touches, model), emptyList(), null,
                Explanation.Decision(null, listOf(Explanation.Check(false, "кириллица в английской раскладке — подсказок нет")), "только подсказки"), Suggestions.None) else null
        }
        val taught = learned()
        val own = taught?.ownWords().orEmpty()
        val user = userWords() + own
        val nextWords = if (previous.isNullOrEmpty()) emptySet() else dict.next(previous).map { it.lowercase() }.toSet()
        val scored = HashMap<String, Int>()
        val details = if (explain) HashMap<String, Explanation.Candidate>() else null
        fun offer(word: String, score: Int, detail: () -> Explanation.Candidate) {
            val key = word.lowercase()
            val old = scored.entries.firstOrNull { it.key.lowercase() == key }
            if (old == null) { scored[word] = score; details?.put(word, detail()) }
            else if (score > old.value) {
                scored.remove(old.key); details?.remove(old.key)
                scored[word] = score; details?.put(word, detail())
            }
        }
        fun link(w: String) = if (w.lowercase() in nextWords) LINK else 0
        // Выученная пара «набранное → слово» — бонус к итогу (виден в столбце бонуса).
        fun learnt(w: String) = taught?.bonus(typed, w) ?: 0
        fun total(cost: Int, freq: Int, w: String, bonus: Int = 0) = -cost + weighted(freq) + link(w) + bonus + learnt(w)
        val typedCost = model.typedCost
        // Личные слова, начинающиеся так же, — выше словарных. В английской раскладке дополнение
        // личного слова — как частое слово ([USER_PREFIX_EN]), не выше всех: «im» — «I'm», а не «IMDb».
        for (w in user) if (w.length >= typed.length && w.startsWith(typed, ignoreCase = true)) {
            val cost = typedCost + t.completeDp * (w.length - typed.length)
            val bonus = if (lang == Lang.EN && !w.equals(typed, ignoreCase = true)) USER_PREFIX_EN else USER_BONUS
            offer(w, total(cost, 0, w, bonus)) {
                Explanation.Candidate(w, Explanation.Source.USER, if (w in own) "выучено" else "ваше слово", cost, 0, link(w), bonus + learnt(w), total(cost, 0, w, bonus))
            }
        }
        val exact = dict.find(typed)
        // Набранное слово из словаря — всегда среди кандидатов (у дополнений его может не быть).
        if (exact != null) offer(exact.word, total(typedCost, exact.freq, exact.word)) {
            Explanation.Candidate(exact.word, Explanation.Source.COMPLETION, "набрано", typedCost, exact.freq, link(exact.word), learnt(exact.word), total(typedCost, exact.freq, exact.word))
        }
        val isUser = user.any { it.equals(typed, ignoreCase = true) }
        // Начало личного слова — не опечатка. В английской раскладке — только если набранного нет в
        // словаре: «monday» (начало «Monday.com») и «whats» («WhatsApp») — слова, их правила работают.
        val userPrefix = user.any { it.startsWith(typed, ignoreCase = true) } && !(lang == Lang.EN && exact != null)
        for (e in dict.complete(typed)) {
            val same = e.word.equals(typed, ignoreCase = true)
            val cost = typedCost + t.completeDp * (e.word.length - typed.length)
            offer(e.word, total(cost, e.freq, e.word)) {
                Explanation.Candidate(e.word, Explanation.Source.COMPLETION,
                    if (same) "набрано" else "+" + e.word.substring(typed.length).lowercase(), cost, e.freq, link(e.word), learnt(e.word), total(cost, e.freq, e.word))
            }
        }
        // Слова из списков касаний (и правок) — кандидаты на исправление.
        var near: List<WordDict.Correction> = emptyList()
        fun score(c: WordDict.Correction) = total(c.distance, c.freq, c.word)
        val searched = typed.length >= 2 && !isUser
        if (searched) {
            near = dict.near(typed, t.nearDp, limit = NEAR_LIMIT, model = model)
                .filter { !it.word.equals(typed, ignoreCase = true) }
                .map { c -> if (lastNeighbour(typed, c.word, model)) c.copy(distance = (c.distance - t.lastNeighbour).coerceAtLeast(0)) else c }
            for (c in near) offer(c.word, score(c)) {
                Explanation.Candidate(c.word, Explanation.Source.CORRECTION,
                    Edits.describe(typed, c.word, model).label + if (lastNeighbour(typed, c.word, model)) " (конец −${t.lastNeighbour})" else "",
                    c.distance, c.freq, link(c.word), learnt(c.word), score(c))
            }
        }
        // Запрещённые пользователем замены (отменил автозамену) пробел не делает — только подсказки.
        val allowedNear = near.filter { taught?.forbidden(typed, it.word) != true }
        val long = typed.length >= LONG_WORD
        val autoMax = if (long) t.autoDpLong else t.autoDp
        val scoreMin = -(if (long) AUTO_SCORE_LONG else AUTO_SCORE)
        val plain = isPlainWord(typed)
        val better = compareBy<WordDict.Correction>(::score).thenBy { it.freq }
        // Правило 1: набранного нет в словарях — лучший по итогу среди близких по касаниям,
        // и итог не хуже порога (редкое слово через правку не ставится).
        val unknownBest = pick(allowedNear.filter { it.distance <= autoMax }, better, typed, t.edit)
        val unknownFix = unknownBest?.takeIf { score(it) >= scoreMin }
        // Правило 2: набранное есть в словаре — замена не дороже по касаниям и намного употребимее.
        val knownFix = exact?.let { ex ->
            allowedNear.filter { it.distance <= typedCost && it.freq - ex.freq >= MUCH_MORE }.maxWithOrNull(better)
        }
        // Правило 3: набранное есть в словаре, но редкое (част ≤ [RARE_FREQ], не имя и не топоним) —
        // как правило 1, но кандидат употребимее набранного хотя бы на [RARE_MORE]: «лажно» → «ладно».
        val rare = exact != null && !exact.notAWord && exact.freq <= RARE_FREQ
        val rareBest = if (!rare) null else pick(allowedNear.filter { it.distance <= autoMax && it.freq - exact!!.freq >= RARE_MORE }, better, typed, t.edit)
        val rareFix = rareBest?.takeIf { score(it) >= scoreMin }
        // Слово переписки, которого нет в английском словаре («lol»), — как своё: не исправляется.
        val slang = lang == Lang.EN && EnglishRules.slang(typed)
        val correction = when {
            isUser || userPrefix || !plain || !searched || slang -> null
            exact == null -> unknownFix
            // Имя, фамилия, топоним («не слово» словаря) — не исправляются никогда.
            exact.notAWord -> null
            // Слово с цифрой есть в словаре как есть («3ds», «mp3») — не опечатка.
            typed.any { it.isDigit() } -> null
            else -> knownFix ?: rareFix
        }
        // Буква вместо пробела: набранного нет в словарях, а исправление одним словом либо не
        // нашлось, либо дороже по касаниям, чем промах по пробелу («домтвой»: «домовой» 33 dp,
        // «дом твой» 15 dp). Слово делится у буквы, нажатой рядом с пробелом.
        val spaceAllowed = exact == null && !isUser && !userPrefix && !slang && plain && searched && typed.all { it.isLetter() }
        fun known(w: String) = dict.find(w) != null || user.any { it.equals(w, ignoreCase = true) }
        val spaceFound = if (!spaceAllowed) null else SpaceFix.find(typed, model, ::known)
            ?.takeIf { taught?.forbidden(typed, it.text) != true }
        val space = spaceFound?.takeIf { f -> correction == null || f.cost < correction.distance }
        // Двухбуквенное слово не из словаря: замена на частое слово только у края клавиши ([RuTwoLetter]).
        val ruAllowed = lang == Lang.RU && (exact == null || RuTwoLetter.abbreviation(typed, exact)) && !isUser && !userPrefix && RuTwoLetter.applies(typed)
        val ruTwo = if (!ruAllowed) null else RuTwoLetter.decide(typed, model, keys(), dict::find)?.let {
            TwoLetter(it.word, it.why == RuTwoLetter.Why.FIX, it.text, it.short, it.hints, t.ruTwoMax, t.ruTwoMaxRow)
        }
        // Английская раскладка: регистр по словарю («i» → «I») и сокращения без апострофа («dont» → «don't»).
        // Начало личного слова им не мешает («im» — начало «IME», всё равно «I'm»).
        val en = lang == Lang.EN && !isUser
        val caseFix = if (!en || exact == null) null else EnglishRules.caseFix(typed, dict.spellings(typed))
            ?.takeIf { taught?.forbidden(typed, it) != true }
        val contractions = if (!en) emptyList() else EnglishRules.contractions(typed, dict::find)
        val contraction = EnglishRules.contractionFix(typed, exact != null, contractions)
            ?.takeIf { taught?.forbidden(typed, it) != true }
        // Английское двухбуквенное ([EnTwoLetter]): сокращения с апострофом главнее («im» → «I'm»);
        // пара, которая в словаре только заглавными («OS», «NY»), набранная строчными, — опечатка.
        // Касание у края главнее регистра по словарю: «ti» у края «i» к «o» — «to», из середины — «Ti».
        // Начало слова из вашего словаря не мешает («ti» — начало «TikTok»), само ваше слово — мешает ([en]).
        val enAllowed = en && !slang && contractions.isEmpty() && EnTwoLetter.applies(typed) &&
            (exact == null || EnTwoLetter.uppercaseOnly(typed, dict.spellings(typed)))
        val enTwo = if (!enAllowed) null else EnTwoLetter.decide(typed, model, keys(), dict::find)?.let {
            TwoLetter(it.word, it.why == EnTwoLetter.Why.FIX, it.text, it.short, it.hints, t.enTwoMax, t.enTwoMaxRow)
        }
        val twoResult = ruTwo ?: enTwo
        val two = twoResult?.word?.takeIf { taught?.forbidden(typed, it) != true }
        val enFix = if (enTwo != null) two else null
        val order = scored.entries.sortedByDescending { it.value }
        val scoredRanked = order.map { matchCase(it.key, typed) }
        // Двухбуквенное, касание не выбрало («тв» из середины «в»): «ты» и «та» — первыми в подсказках.
        val hints = twoResult?.hints.orEmpty().map { matchCase(it, typed) }
        val withHints = hints + scoredRanked.filter { r -> hints.none { it.equals(r, ignoreCase = true) } }
        // Сокращение без замены («its» → «it's») — второй подсказкой, рядом с набранным.
        val hint = contractions.firstOrNull()?.let { matchCase(it.word, typed) }
            ?.takeIf { h -> contraction == null && withHints.take(2).none { it.equals(h, ignoreCase = true) } }
        val ranked = if (hint == null) withHints
            else withHints.filter { !it.equals(hint, ignoreCase = true) }.let { r -> r.take(1) + hint + r.drop(1) }
        val auto = enFix ?: caseFix ?: contraction ?: space?.text ?: correction?.let { matchCase(it.word, typed) } ?: two?.let { matchCase(it, typed) }
        val bySpace = caseFix == null && contraction == null && space != null
        val result = if (auto != null) {
            val rest = ranked.filter { !it.equals(auto, ignoreCase = true) && !it.equals(typed, ignoreCase = true) }
            Suggestions(typed, auto, rest.firstOrNull(), auto, bySpace = bySpace)
        } else arrange(ranked, null)
        if (details == null) return result to null

        // ---- разбор для отладки ----
        val ordered = order.take(Explanation.MAX_CANDIDATES).map { details.getValue(it.key).let { c -> c.copy(word = matchCase(c.word, typed)) } }
        // Деление пробелом — первой строкой: место деления и цена касания до пробела.
        val candidates = space?.let { f -> listOf(Explanation.Candidate(f.text, Explanation.Source.CORRECTION, f.label, f.cost, 0, 0, 0, -f.cost)) + ordered }
            ?.take(Explanation.MAX_CANDIDATES) ?: ordered
        val checks = ArrayList<Explanation.Check>()
        val lower = typed.lowercase()
        checks.add(when {
            isUser -> Explanation.Check(false, "«$lower» есть в вашем словаре — не трогать", "ваше слово")
            userPrefix && twoResult != null -> Explanation.Check(true, "«$lower» — начало слова из вашего словаря, двухбуквенному не мешает", "начало вашего слова")
            userPrefix -> Explanation.Check(false, "«$lower» — начало слова из вашего словаря", "начало вашего слова")
            exact != null && exact.notAWord -> Explanation.Check(false, "«$lower» — имя или название из словаря, не исправляется", "имя или название")
            rare -> Explanation.Check(true, "«$lower» есть во встроенном словаре, но редкое (частота ${exact!!.freq} ≤ $RARE_FREQ)", "редкое, част ${exact.freq} ≤ $RARE_FREQ")
            exact != null -> Explanation.Check(true, "«$lower» есть во встроенном словаре (частота ${exact.freq})", "в словаре, част ${exact.freq}")
            else -> Explanation.Check(true, "набранного слова нет ни во встроенном словаре, ни в вашем словаре", "нет в словарях")
        })
        val letterCount = typed.count { it.isLetter() }
        checks.add(when {
            letterCount < 3 -> Explanation.Check(false, "букв $letterCount < 3", "3+ буквы")
            !plain -> Explanation.Check(false, "аббревиатура (все буквы заглавные)", "аббревиатура")
            else -> Explanation.Check(true, "букв $letterCount ≥ 3, не аббревиатура", "3+ буквы")
        })
        val rule: String
        if (slang) rule = "слово переписки (lol, omg…) — не трогать"
        else if (isUser || (userPrefix && twoResult == null)) rule = "слово из вашего словаря — не трогать"
        else if (exact != null && exact.notAWord) rule = "имя или название из словаря — не трогать"
        else if (!searched) { rule = "только подсказки"; checks.add(Explanation.Check(false, "исправления не ищутся (меньше 2 букв)", "исправления не ищутся")) }
        else if (twoResult != null) {
            val forbidden = twoResult.word != null && two == null
            if (exact != null) checks.add(Explanation.Check(true, "«${exact.word}» в словаре — сокращение заглавными, строчное «$lower» — не оно", "«${exact.word}» — сокращение"))
            checks.add(if (forbidden) Explanation.Check(false, "«${twoResult.word}»: замена отменена вами раньше", "отменено")
                else Explanation.Check(twoResult.fix, twoResult.text, twoResult.short))
            rule = if (two != null) "двухбуквенное: частое слово, соседняя клавиша, касание у края (≤ ${twoResult.maxDp} dp в своём ряду, ≤ ${twoResult.maxDpRow} dp в соседнем), вариант один"
                else "двухбуквенное — только подсказки"
        } else if (exact == null) {
            val best = unknownBest ?: near.minByOrNull { it.distance }
            yielded(near.filter { it.distance <= autoMax }.maxWithOrNull(better), unknownBest, t.edit)?.let { checks.add(it) }
            if (best == null) checks.add(Explanation.Check(false, "нет слова по касаниям с ценой ≤ ${t.nearDp} dp", "нет слов ≤ ${t.nearDp} dp"))
            else {
                val ok = best.distance <= autoMax
                checks.add(Explanation.Check(ok, "«${matchCase(best.word, typed)}»: касания ${best.distance} ${if (ok) "≤" else ">"} $autoMax dp",
                    "касания ${best.distance} ${if (ok) "≤" else ">"} $autoMax dp"))
                if (ok) {
                    val sc = score(best)
                    checks.add(Explanation.Check(sc >= scoreMin, "итог $sc ${if (sc >= scoreMin) "≥" else "<"} $scoreMin", "итог $sc ${if (sc >= scoreMin) "≥" else "<"} $scoreMin"))
                }
            }
            if (spaceAllowed) SpaceFix.check(typed, model, spaceFound, correction?.let { matchCase(it.word, typed) to it.distance })?.let { checks.add(it) }
            rule = when {
                space != null -> "буква вместо пробела: ${space.label}, ${space.cost} ≤ ${t.spaceMax} dp до пробела, обе части в словаре"
                auto != null -> "нет в словаре, касания ≤ $autoMax dp, итог ≥ $scoreMin"
                else -> "только подсказки"
            }
        } else {
            val best = knownFix ?: near.filter { it.distance <= typedCost }.maxByOrNull { it.freq }
            if (best == null) checks.add(Explanation.Check(false, "нет слова не дороже набранного по касаниям ($typedCost dp)", "нет слова ≤ $typedCost dp"))
            else {
                val more = best.freq - exact.freq
                checks.add(Explanation.Check(true, "«${matchCase(best.word, typed)}»: касания ${best.distance} ≤ $typedCost dp (как набранное)", "касания ${best.distance} ≤ $typedCost dp"))
                checks.add(Explanation.Check(more >= MUCH_MORE, "частота ${best.freq} − ${exact.freq} = $more ${if (more >= MUCH_MORE) "≥" else "<"} $MUCH_MORE",
                    "част +$more ${if (more >= MUCH_MORE) "≥" else "<"} $MUCH_MORE"))
            }
            rule = when {
                auto != null && knownFix != null -> "в словаре, но замена не дороже и намного употребимее"
                auto != null -> "набрано редкое слово (част ${exact.freq}): касания ≤ $autoMax dp, итог ≥ $scoreMin, част +$RARE_MORE"
                rare -> "набрано редкое слово (част ${exact.freq}) — только подсказки"
                else -> "в словаре — только подсказки"
            }
            if (lang == Lang.RU && RuTwoLetter.applies(typed) || lang == Lang.EN && EnTwoLetter.applies(typed))
                checks.add(Explanation.Check(false, "двухбуквенное словарное — не трогать", "словарное"))
            if (rare && knownFix == null) {
                val b = rareBest ?: near.filter { it.distance <= autoMax }.maxWithOrNull(better)
                if (b != null) {
                    val more = b.freq - exact.freq
                    val sc = score(b)
                    checks.add(Explanation.Check(more >= RARE_MORE, "редкое набранное: «${matchCase(b.word, typed)}» част +$more ${if (more >= RARE_MORE) "≥" else "<"} $RARE_MORE",
                        "част +$more ${if (more >= RARE_MORE) "≥" else "<"} $RARE_MORE"))
                    checks.add(Explanation.Check(sc >= scoreMin, "касания ${b.distance} ≤ $autoMax dp, итог $sc ${if (sc >= scoreMin) "≥" else "<"} $scoreMin",
                        "итог $sc ${if (sc >= scoreMin) "≥" else "<"} $scoreMin"))
                }
            }
        }
        // Мелкие правила (их нет в справке) — видны в условиях у конкретного слова.
        for (c in candidates) if (c.edits.contains(FAR_MARK)) checks.add(Explanation.Check(false,
            "«${c.word}»: ${c.edits.split(", ").first { it.contains(FAR_MARK) }} dp — лишняя буква на далёкой клавише дороже", "«${c.word}» далёкая лишняя +${t.farExtra - t.edit}"))
        correction?.let { c ->
            if (lastNeighbour(typed, c.word, model)) checks.add(Explanation.Check(true,
                "«${matchCase(c.word, typed)}»: последняя буква — соседняя клавиша, цена на ${t.lastNeighbour} dp меньше", "конец −${t.lastNeighbour}"))
        }
        // Выученное: пары кандидатов, запреты, «моё» набранное слово.
        if (taught != null) {
            val shown = HashSet<String>()
            for (w in listOf(lower) + candidates.map { it.word.lowercase() } + near.map { it.word.lowercase() }) {
                if (!shown.add(w)) continue
                val item = if (w == lower) taught.pair(lower, "")?.takeIf { it.count > 0 } else taught.pair(lower, w)
                if (item != null) checks.add(Explanation.Check(!item.forbidden, item.label, item.label))
            }
        }
        // Английские правила — поверх общих.
        if (caseFix != null) checks.add(Explanation.Check(enFix == null, "в словаре «$caseFix» с заглавной, строчное ≤ ${EnglishRules.CASE_LOW_MAX}, разница ≥ ${EnglishRules.CASE_MORE}" +
            (if (enFix != null) " — но касание у края выбрало «$enFix»" else ""), "регистр по словарю"))
        contractions.firstOrNull()?.let { c ->
            val w = matchCase(c.word, typed)
            checks.add(if (contraction != null) Explanation.Check(true, "«$w»: сокращение без апострофа, набранного нет в словаре", "сокращение")
                else Explanation.Check(false, "«$w»: набранное — тоже слово, сокращение только в подсказках", "сокращение — подсказка"))
        }
        val finalRule = when {
            enFix != null -> rule
            caseFix != null -> "регистр по словарю: «$caseFix»"
            contraction != null -> "сокращение без апострофа: «$contraction»"
            else -> rule
        }
        val explanation = Explanation(typed, letters(typed, touches, model), candidates, exact?.freq, Explanation.Decision(auto, checks, finalRule), result, tuning = t.name)
        return result to explanation
    }

    /** Списки букв по касаниям (касания — только если известны для всего слова). */
    private fun letters(typed: String, touches: List<Touch?>?, model: TouchKeys): List<Explanation.Letter> {
        val all = touches?.takeIf { it.size == typed.length }
        // Пробел рядом — соседом «␣» с ценой (dp от касания до клавиши пробела).
        return typed.lowercase().mapIndexed { i, c ->
            val s = model.space.getOrNull(i) ?: TouchKeys.NO
            val keys = if (s <= model.tuning.reachDp) model.lists[i] + KeyCost(SpaceFix.MARK, s) else model.lists[i]
            Explanation.Letter(c, all?.getOrNull(i), keys, model.miss[i])
        }
    }

    /**
     * Лучший по итогу из [list]; но редкое слово (част ≤ [RARE_FREQ] или форма без связей — из
     * OpenCorpora) не побеждает обычное, если то дороже по касаниям меньше чем на правку:
     * «првет» → «привет» (вставка), а не «повет» (соседняя клавиша).
     */
    private fun pick(list: List<WordDict.Correction>, better: Comparator<WordDict.Correction>, typed: String, edit: Int): WordDict.Correction? {
        val best = list.maxWithOrNull(better) ?: return null
        if (!weak(best, typed)) return best
        return list.filter { !weak(it, typed) && it.distance < best.distance + edit }.maxWithOrNull(better) ?: best
    }

    /**
     * Слабый кандидат: редкий, без связей; в английском ещё имя с заглавной для набранного
     * строчными («alo» — «also», не «Ali») и притяжательное («bads» — не «bad's»).
     */
    private fun weak(c: WordDict.Correction, typed: String) = c.freq <= RARE_FREQ || !c.linked ||
        lang == Lang.EN && (EnglishRules.proper(c.word, typed) || EnglishRules.possessive(c.word))

    /** Строка отладки: редкое [raw] уступило обычному [chosen] (или null — не уступало). */
    private fun yielded(raw: WordDict.Correction?, chosen: WordDict.Correction?, edit: Int): Explanation.Check? {
        if (raw == null || chosen == null || raw.word == chosen.word) return null
        val why = if (raw.freq <= RARE_FREQ) "част ${raw.freq}" else if (!raw.linked) "форма без связей" else "имя или притяжательное"
        return Explanation.Check(true, "«${raw.word}» — редкое ($why): уступило частому «${chosen.word}», оно дороже по касаниям меньше чем на $edit dp",
            "редкое «${raw.word}» уступило")
    }

    /**
     * Кандидат отличается от набранного [typed] только последней буквой, и она — соседняя клавиша
     * последнего касания: «работаб» → «работаю». Такая замена дешевле на [LAST_NEIGHBOUR] dp, чем
     * обычная, — побеждает удаление последней буквы («работа») и вставку перед ней.
     */
    private fun lastNeighbour(typed: String, word: String, model: TouchKeys): Boolean {
        val t = typed.lowercase(); val w = word.lowercase()
        if (t.length != w.length || t.length < 2 || t.last() == w.last()) return false
        if (t.substring(0, t.length - 1) != w.substring(0, w.length - 1)) return false
        return model.substitution(t.length - 1, w.last()) < TouchKeys.NO
    }

    /**
     * Итог двухбуквенного правила языка ([RuTwoLetter] или [EnTwoLetter]) для подсказок и отладки:
     * [word] — замена, [fix] — правило сработало, [hints] — варианты первыми в подсказках.
     */
    private class TwoLetter(val word: String?, val fix: Boolean, val text: String, val short: String, val hints: List<String>, val maxDp: Int, val maxDpRow: Int)

    /** Лучшее — в середине, второе — слева, третье — справа. */
    private fun arrange(words: List<String>, auto: String?): Suggestions =
        Suggestions(words.getOrNull(1), words.getOrNull(0), words.getOrNull(2), auto)

    private fun isPlainWord(w: String): Boolean {
        val letters = w.filter { it.isLetter() }
        // Слова короче трёх букв и аббревиатуры (APK, ПК) не исправляются.
        return letters.length >= 3 && !letters.all { it.isUpperCase() }
    }

    companion object {
        /**
         * Частые слова, когда продолжений нет. По частотам словаря: «не» (191) и «что» (188) —
         * самые частые из обычных в переписке (выше только «по», «года», «из» — из новостей);
         * «и» — самое частое слово языка (у однобуквенных частоты в словаре нет).
         */
        val FALLBACK = listOf("и", "не", "что")

        /** Частые английские слова, когда продолжений нет. */
        val FALLBACK_EN = listOf("the", "I", "to")

        /** Частые слова языка [lang]. */
        fun fallbackWords(lang: Lang): List<String> = if (lang == Lang.EN) FALLBACK_EN else FALLBACK

        /** Только частые слова (лучшее — в середине). */
        fun fallback(lang: Lang = Lang.RU): Suggestions = fallbackWords(lang).let { Suggestions(it[1], it[0], it[2], null) }

        /** [words] до трёх: недостающие — из [fallback] (без повторов). */
        fun fill(words: List<String>, fallback: List<String>): List<String> =
            (words + fallback.filter { f -> words.none { it.equals(f, ignoreCase = true) } }).take(3)

        /** Добавка за частоту (0–255) в dp: частота уточняет выбор только среди близких по касаниям. */
        const val FREQ_WEIGHT = 0.06f
        fun weighted(freq: Int): Int = Math.round(freq * FREQ_WEIGHT)
        /** Слово часто идёт после предыдущего (данные словаря о следующем слове), dp. */
        const val LINK = 5
        /** Слово из «Словаря» — выше любого словарного, dp. */
        const val USER_BONUS = 30
        /** Английская раскладка: дополнение личного слова — как слово частоты 100, dp. */
        const val USER_PREFIX_EN = 6
        /** Недописанная буква дополнения, dp. */
        const val COMPLETE_DP = 1

        /** Кандидаты из словаря: не дороже этого по касаниям, не больше [NEAR_LIMIT]. */
        const val NEAR_DP = 46
        const val NEAR_LIMIT = 10
        /**
         * Автозамена незнакомого слова: касания лучшего кандидата не дороже [AUTO_DP] (соседняя
         * клавиша даже из середины нажатой, 20 dp, — да; соседний ряд, 33 dp, — нет) и его итог
         * не ниже −[AUTO_SCORE] (одна правка в редкое слово — «превет» → «ревет» — нет).
         */
        const val AUTO_DP = 24
        const val AUTO_SCORE = 18
        /** Слово от [LONG_WORD] букв — ещё одна правка. */
        const val LONG_WORD = 7
        const val AUTO_DP_LONG = AUTO_DP + TouchKeys.EDIT
        const val AUTO_SCORE_LONG = AUTO_SCORE + TouchKeys.EDIT
        /** Знакомое слово меняется, только если замена употребимее на столько (частота 0–255). */
        const val MUCH_MORE = 100
        /** Набранное слово словаря с частотой не выше этой — редкое: не мешает автозамене (правило 3). */
        const val RARE_FREQ = 10
        /** Правило 3: кандидат употребимее редкого набранного хотя бы на столько. */
        const val RARE_MORE = 50
        /** Пометка правки «лишняя буква на далёкой клавише» в разборе. */
        const val FAR_MARK = "далёкая лишняя"
        /** Последняя буква — соседняя клавиша нужной: замена дешевле на столько, dp. */
        const val LAST_NEIGHBOUR = 6

        /** Регистр набранного: начато с заглавной — подсказка с заглавной; имена в словаре остаются с заглавной. */
        fun matchCase(word: String, typed: String): String {
            if (typed.isEmpty() || word.isEmpty()) return word
            return if (typed[0].isUpperCase()) word.replaceFirstChar { it.uppercaseChar() } else word
        }
    }
}
