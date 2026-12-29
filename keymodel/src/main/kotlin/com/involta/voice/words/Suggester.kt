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
 * [unknown] — набранное слово не из встроенного словаря и не из «Словаря» пользователя: его
 * можно оставить как набрано и добавить в «Словарь» (плашка «+ слово»).
 */
data class Suggestions(val left: String?, val middle: String?, val right: String?, val autocorrect: String?, val original: String? = null, val bySpace: Boolean = false, val unknown: Boolean = false) {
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
 * собираются из этих списков обходом словаря; частота только уточняет выбор среди близких по
 * касаниям. Связи с предыдущим словом в итоге нет (сборки 314–315). [keys] — клавиши на экране. [learned] — выученное
 * по исправлениям пользователя: бонус парам, запреты замен, «мои» слова (как личные).
 * [lang] — язык словаря: в английском ещё регистр по словарю и сокращения ([EnglishRules]).
 */
class Suggester(
    private val dict: WordDict,
    private val keys: () -> KeyRects = { KeyRects.PHONE },
    private val learned: () -> Learned? = { null },
    private val lang: Lang = Lang.RU,
    /** Деление слитных слов ([RuSplit], [EnSplit]); false — только для сравнения в тестах. */
    internal val splitting: Boolean = true,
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
        // Короткое слово с цифрой — меняется только цифра: русское «5у», «5ет», «н5» ([ShortDigit]),
        // английское «5o», «5he», «no5» ([EnShortDigit]).
        // Две цифры в коротком слове — так же («4о7да» → «когда», «h9us3» → «house»; сборка 318).
        val shortDigit = lang == Lang.RU && (ShortDigit.applies(typed) || ShortDigit.appliesTwo(typed)) ||
            lang == Lang.EN && (EnShortDigit.applies(typed) || EnShortDigit.appliesTwo(typed))
        // Цифра в слове («прив4т», «4акой», «коне1», «с3оль3о») — возможный промах по букве под ней: исправляется.
        if (!typed.all { it.isLetter() || it == '-' || it == '\'' } && !DigitTypo.fixable(typed) && !shortDigit) {
            return Suggestions.None to if (explain) Explanation(typed, letters(typed, touches, model), emptyList(), null,
                Explanation.Decision(null, listOf(Explanation.Check(false, "в слове не только буквы — подсказок нет")), "только подсказки",
                    listOf(if (typed.any { it.isDigit() }) Explanation.Check(false, "цифры подряд или их больше ${DigitTypo.MAX_DIGITS}: это число, не опечатка", name = "Цифра")
                        else Explanation.Check(false, "в слове не только буквы: не менять", name = "Символы"))), Suggestions.None, table = Explanation.Table(emptyList(), Explanation.Option(typed, model.typedCost, 0), false)) else null
        }
        // Кириллица в английской раскладке — не английское слово (смешанный ввод).
        if (lang == Lang.EN && EnglishRules.foreign(typed)) {
            return Suggestions.None to if (explain) Explanation(typed, letters(typed, touches, model), emptyList(), null,
                Explanation.Decision(null, listOf(Explanation.Check(false, "кириллица в английской раскладке — подсказок нет")), "только подсказки",
                    listOf(Explanation.Check(false, "русские буквы в английской раскладке: не менять", name = "Раскладка"))), Suggestions.None, table = Explanation.Table(emptyList(), Explanation.Option(typed, model.typedCost, 0), false)) else null
        }
        val taught = learned()
        val own = taught?.ownWords().orEmpty()
        val user = userWords() + own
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
        // Выученная пара «набранное → слово» — бонус к итогу (виден в столбце бонуса).
        fun learnt(w: String) = taught?.bonus(typed, w) ?: 0
        fun total(cost: Int, freq: Int, w: String, bonus: Int = 0) = -cost + weighted(freq) + bonus + learnt(w)
        val typedCost = model.typedCost
        // Личные слова, начинающиеся так же, — выше словарных. В английской раскладке дополнение
        // личного слова — как частое слово ([USER_PREFIX_EN]), не выше всех: «im» — «I'm», а не «IMDb».
        for (w in user) if (w.length >= typed.length && w.startsWith(typed, ignoreCase = true)) {
            val cost = typedCost + t.completeDp * (w.length - typed.length)
            val bonus = if (lang == Lang.EN && !w.equals(typed, ignoreCase = true)) USER_PREFIX_EN else USER_BONUS
            offer(w, total(cost, 0, w, bonus)) {
                Explanation.Candidate(w, Explanation.Source.USER, if (w in own) "выучено" else "ваше слово", cost, 0, bonus + learnt(w), total(cost, 0, w, bonus))
            }
        }
        val exact = dict.find(typed)
        // Набранное слово из словаря — всегда среди кандидатов (у дополнений его может не быть).
        if (exact != null) offer(exact.word, total(typedCost, exact.freq, exact.word)) {
            Explanation.Candidate(exact.word, Explanation.Source.COMPLETION, "набрано", typedCost, exact.freq, learnt(exact.word), total(typedCost, exact.freq, exact.word))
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
                    if (same) "набрано" else "+" + e.word.substring(typed.length).lowercase(), cost, e.freq, learnt(e.word), total(cost, e.freq, e.word))
            }
        }
        // Слова из списков касаний (и правок) — кандидаты на исправление.
        var near: List<WordDict.Correction> = emptyList()
        fun score(c: WordDict.Correction) = total(c.distance, c.freq, c.word)
        val searched = typed.length >= 2 && !isUser && !shortDigit
        // Короткое слово с цифрой: кандидаты — только замена цифры на букву под ней.
        val digitAll = when {
            !shortDigit || isUser -> emptyList()
            lang == Lang.EN -> listOfNotNull(EnShortDigit.option(typed, model, dict::spellings)).map { ShortDigit.Option(it.word, it.cost, it.freq, it.label) }
            else -> ShortDigit.options(typed, model, dict::spellings)
        }
        val digitOptions = digitAll.filter { taught?.forbidden(typed, it.word) != true }
        val digitFix = ShortDigit.best(digitOptions)?.let { WordDict.Correction(it.word, it.freq, it.cost) }
        for (o in digitOptions) offer(o.word, total(o.cost, o.freq, o.word)) {
            Explanation.Candidate(o.word, Explanation.Source.CORRECTION, o.label, o.cost, o.freq, learnt(o.word), total(o.cost, o.freq, o.word))
        }
        if (searched) {
            near = dict.near(typed, t.nearDp, limit = NEAR_LIMIT, model = model)
                .filter { !it.word.equals(typed, ignoreCase = true) }
                .map { c -> if (lastNeighbour(typed, c.word, model)) c.copy(distance = (c.distance - t.lastNeighbour).coerceAtLeast(0)) else c }
            for (c in near) offer(c.word, score(c)) {
                Explanation.Candidate(c.word, Explanation.Source.CORRECTION,
                    Edits.describe(typed, c.word, model).label + if (lastNeighbour(typed, c.word, model)) " (конец −${t.lastNeighbour})" else "",
                    c.distance, c.freq, learnt(c.word), score(c))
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
        // Набранное — обычное слово буквами, но не из словарей: его можно оставить и добавить в «Словарь».
        val unknownWord = searched && exact == null && plain && typed.all { it.isLetter() }
        val correction = when {
            shortDigit -> if (isUser || userPrefix || exact != null) null else digitFix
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
        // Частота части для деления у пробела: слово «Словаря» пользователя — как очень частое.
        fun spaceFreq(w: String) = if (user.any { it.equals(w, ignoreCase = true) }) Int.MAX_VALUE
            else dict.spellings(w).filter { it.word == w }.maxOfOrNull { it.freq } ?: -1
        val spaceAny = if (!spaceAllowed) null else SpaceFix.find(typed, model, ::known, if (SpaceWords.farOn) ::spaceFreq else null,
            if (lang == Lang.EN) SpaceWords.splitLessEn else SpaceWords.splitLessRu, if (lang == Lang.EN) SpaceWords.useFreqEn else SpaceWords.useFreqRu)
        fun suggestFreq(w: String) = dict.spellings(w).filter { it.word == w && it.freq >= 0 && !it.notAWord && !it.offensive }.maxOfOrNull { it.freq } ?: -1
        val wordsAll = if (!spaceAllowed) null else when (lang) {
            Lang.RU -> SpaceWords.ru(typed, model, ::suggestFreq)
            Lang.EN -> SpaceWords.en(typed, model, ::suggestFreq)
        }
        // Деление у пробела с редкой частью не прячет частую пару (сборка 327): пара очень частых слов,
        // которая побеждает замену одним словом, главнее, если её меньшая частота выше.
        val spaceAnyFreq = spaceAny?.let { SpaceFix.pairFreq(it.text, ::spaceFreq) } ?: -1
        val spaceBeaten = SpaceWords.farOn && spaceAny != null && wordsAll != null && wordsAll.strong && !wordsAll.text.equals(spaceAny.text, ignoreCase = true) &&
            taught?.forbidden(typed, wordsAll.text) != true && wordsAll.freq > spaceAnyFreq &&
            (correction == null || wordsAll.cost < correction.distance || wordsAll.cost == correction.distance && wordsAll.freq > correction.freq)
        val spaceRaw = spaceAny?.takeIf { !spaceBeaten }
        val spaceFound = spaceRaw?.takeIf { taught?.forbidden(typed, it.text) != true }
        // Обычное слово не делится на редкие куски (сборка 328): исправление одним словом намного чаще
        // меньшей из частей деления — побеждает слово («morbing» → «morning», не «mor ing»).
        val wordMore = if (lang == Lang.EN) SpaceWords.wordMoreEn else SpaceWords.wordMoreRu
        val spaceFoundFreq = spaceFound?.let { SpaceFix.pairFreq(it.text, ::spaceFreq) } ?: -1
        // Или часть деления негодная (короткая не из списка, редкая): «ex use» против «excuse».
        fun spaceUsable(w: String): Boolean {
            if (user.any { it.equals(w, ignoreCase = true) }) return true
            val f = suggestFreq(w.lowercase())
            val use = if (lang == Lang.EN) SpaceWords.useFreqEn else SpaceWords.useFreqRu
            return (if (lang == Lang.EN) w.lowercase() in EnSplit.TWO else w.lowercase() in RuSplit.TWO) || w.length >= 3 && f >= use
        }
        val spaceWeakPart = spaceFound?.text?.split(' ')?.firstOrNull { !spaceUsable(it) }
        // Касание в нижней половине буквы над пробелом (сборка 331, [SpaceZone]): пробел там дешёвый, поэтому
        // деление уступает слитному делению без потерь («amountsblocks» → «amounts blocks», не «amounts locks»)
        // и опечатке частого слова в одну букву («morbing» → «morning», «cannit» → «cannot»).
        val zoneSpace = SpaceZone.on && spaceFound != null && model.zone.getOrNull(spaceFound.index) == SpaceZone.Where.LOWER
        val zoneWords = SpaceZone.on && wordsAll?.zone == true
        // «␣ после буквы» — все буквы на месте: слитному делению без потерь не уступает.
        val spaceLoses = zoneSpace && spaceFound!!.kind != SpaceFix.Kind.KEEP
        val zoneUse = if (lang == Lang.EN) SpaceWords.useFreqEn else SpaceWords.useFreqRu
        // Слитное деление без потерь — как в правиле 326: буква вместо пробела побеждает, только если его части
        // в сумме реже хотя бы на [SpaceWords.RU_SPLIT_LESS] / [SpaceWords.EN_SPLIT_LESS] («скором буду» → «скоро буду»).
        fun keptFor(text: String): String? {
            fun usable(w: String, f: Int) = f >= 0 && ((if (lang == Lang.EN) w in EnSplit.TWO else w in RuSplit.TWO) || w.length >= 3 && f >= zoneUse)
            val less = if (lang == Lang.EN) SpaceWords.splitLessEn else SpaceWords.splitLessRu
            val parts = text.lowercase().split(' ')
            val spaceSum = if (parts.size != 2) -1 else parts.sumOf { maxOf(suggestFreq(it), 0) }
            val low = typed.lowercase()
            return (1..low.length - 1).firstNotNullOfOrNull { k ->
                val a = low.substring(0, k); val b = low.substring(k)
                val fa = suggestFreq(a); val fb = suggestFreq(b)
                if (usable(a, fa) && usable(b, fb) && spaceSum - (fa + fb) < less) "$a $b" else null
            }
        }
        val spaceKept = if (spaceLoses) keptFor(spaceFound!!.text) else null
        val wordsKept = if (zoneWords) keptFor(wordsAll!!.text) else null
        val zoneKept = spaceKept ?: wordsKept
        // Опечатка — на соседней клавише («cannit» → «cannot»: «i» рядом с «o»; «т» и «о» далеко).
        val zoneTypo = (zoneSpace || zoneWords) && correction != null && correction.freq >= zoneUse && !correction.word.contains(' ') &&
            SpaceZone.oneEdit(typed.lowercase(), correction.word.lowercase(), keys())
        // Опечатка соседнего ряда («qctor» → «actor», сборка 319) — тоже опечатка в одну букву.
        val zoneRow: String? = if (!(zoneSpace || zoneWords) || zoneTypo || exact != null || isUser || userPrefix || slang || shortDigit) null else when (lang) {
            Lang.RU -> RuRowFix.decide(typed, touches, keys(), dict::spellings)?.takeIf { (it.freq ?: 0) >= zoneUse }?.word
            Lang.EN -> EnRowFix.decide(typed, touches, keys(), dict::spellings)?.takeIf { (it.freq ?: 0) >= zoneUse }?.word
            else -> null
        }
        // В зоне пробел дешёвый, поэтому части деления — только употребимые («vibing» — не «vi ing»).
        val zoneWeak = zoneSpace && spaceWeakPart != null
        // «␣ после буквы» (все буквы на месте, «дом твой») опечатке не уступает — только негодной части («qc tor»).
        val spaceYields = zoneSpace && (spaceKept != null || zoneWeak || spaceLoses && (zoneTypo || zoneRow != null))
        val wordsYields = zoneWords && (wordsKept != null || zoneTypo || zoneRow != null)
        val zoneYields = spaceYields || wordsYields
        val wordOverSpace = SpaceWords.on328 && spaceFound != null && correction != null &&
            (correction.freq - spaceFoundFreq >= wordMore || spaceWeakPart != null)
        val spaceOld = spaceFound?.takeIf { f -> !wordOverSpace && !spaceYields && (correction == null || f.cost < correction.distance) }
        // Буква вместо пробела у очень частых слов (сборка 325): касание дальше от пробела (до
        // середины буквы) или с заменой соседней буквы в части — «уакидела» → «как дела» ([SpaceWords]).
        // Побеждает более дешёвое по касаниям; поровну — деление, если меньшая частота частей выше частоты слова.
        val wordsRaw = if (spaceRaw != null) null else wordsAll
        // Слитное деление без потерь (все буквы на месте, части есть в словаре и употребимые) дешевле
        // дальней замены: пара с заменой на соседнюю клавишу ему уступает («большимиболен» — не «большим более»).
        val keptSplit: String? = if (wordsRaw?.far != true) null else {
            val use = if (lang == Lang.EN) SpaceWords.useFreqEn else SpaceWords.useFreqRu
            fun two(w: String) = if (lang == Lang.EN) w in EnSplit.TWO else w in RuSplit.TWO
            fun usable(w: String, f: Int) = f >= 0 && (two(w) || w.length >= 3 && f >= use)
            val low = typed.lowercase()
            (2..low.length - 2).firstNotNullOfOrNull { k ->
                val a = low.substring(0, k); val b = low.substring(k)
                if (usable(a, suggestFreq(a)) && usable(b, suggestFreq(b))) "$a $b" else null
            }
        }
        val wordsFound = wordsRaw?.takeIf { taught?.forbidden(typed, it.text) != true && !wordsYields }
        // Части очень частые — спорит с заменой одним словом; иначе ставится, только если другой замены нет ([weakWords]).
        // Сборка 332: деление в зоне у пробела (пробел + соседняя буква — две ошибки) побеждает слово, где тоже
        // две ошибки и больше («уакидела» → «как дела», не «увидела»), даже если по касаниям дороже.
        val zoneTwo = wordsFound != null && wordsFound.zone && wordsFound.subs.isNotEmpty() && correction != null &&
            !SpaceZone.oneEdit(typed.lowercase(), correction.word.lowercase())
        val wordsWin = wordsFound != null && wordsFound.strong && keptSplit == null && (correction == null || wordsFound.cost < correction.distance ||
            wordsFound.cost == correction.distance && wordsFound.freq > correction.freq || zoneTwo)
        val spaceWords = wordsFound?.takeIf { wordsWin }
        val space = spaceOld ?: spaceWords?.asSpaceFix()
        // Двухбуквенное слово не из словаря: замена на частое слово только у края клавиши ([RuTwoLetter]).
        val ruAllowed = lang == Lang.RU && (exact == null || RuTwoLetter.abbreviation(typed, exact)) && !isUser && !userPrefix && RuTwoLetter.applies(typed)
        val ruTwo = if (!ruAllowed) null else RuTwoLetter.decide(typed, model, keys(), dict::find)?.let {
            TwoLetter(it.word, it.why == RuTwoLetter.Why.FIX, it.text, it.short, it.hints, t.ruTwoMax, t.ruTwoMaxRow, it.options.map { o -> TwoOption(o.word, o.cost, o.limit, o.row, o.freq, o.word in RuTwoLetter.WORDS) }, it.margin)
        }
        // Английская раскладка: регистр по словарю («i» → «I») и сокращения без апострофа («dont» → «don't»).
        // Начало личного слова им не мешает («im» — начало «IME», всё равно «I'm»).
        val en = lang == Lang.EN && !isUser
        val caseRaw = if (!en || exact == null) null else EnglishRules.caseFix(typed, dict.spellings(typed))
        val caseFix = caseRaw?.takeIf { taught?.forbidden(typed, it) != true }
        val contractions = if (!en) emptyList() else EnglishRules.contractions(typed, dict::find)
        val contractionRaw = EnglishRules.contractionFix(typed, exact != null, contractions)
        val contraction = contractionRaw?.takeIf { taught?.forbidden(typed, it) != true }
        // Английское двухбуквенное ([EnTwoLetter]): сокращения с апострофом главнее («im» → «I'm»);
        // пара, которая в словаре только заглавными («OS», «NY»), набранная строчными, — опечатка.
        // Касание у края главнее регистра по словарю: «ti» у края «i» к «o» — «to», из середины — «Ti».
        // Начало слова из вашего словаря не мешает («ti» — начало «TikTok»), само ваше слово — мешает ([en]).
        val enAllowed = en && !slang && contractions.isEmpty() && EnTwoLetter.applies(typed) &&
            (exact == null || EnTwoLetter.uppercaseOnly(typed, dict.spellings(typed)))
        val enTwo = if (!enAllowed) null else EnTwoLetter.decide(typed, model, keys(), dict::find)?.let {
            TwoLetter(it.word, it.why == EnTwoLetter.Why.FIX, it.text, it.short, it.hints, t.enTwoMax, t.enTwoMaxRow, it.options.map { o -> TwoOption(o.word, o.cost, o.limit, o.row, o.freq, o.word in EnTwoLetter.WORDS) }, it.margin)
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
        val autoOld = enFix ?: caseFix ?: contraction ?: space?.text ?: correction?.let { matchCase(it.word, typed) } ?: two?.let { matchCase(it, typed) }
        // Клавиша соседнего ряда (сборка 319): только когда остальные правила замену не дали.
        val rowAllowed = autoOld == null && exact == null && !isUser && !userPrefix && !slang && !shortDigit
        val row: RowDecision? = when {
            !rowAllowed -> null
            lang == Lang.RU -> RuRowFix.decide(typed, touches, keys(), dict::spellings)?.let { RowDecision(it.word, it.text, it.short, it.kind.name, it.words, it.freq) }
            lang == Lang.EN -> EnRowFix.decide(typed, touches, keys(), dict::spellings)?.let { RowDecision(it.word, it.text, it.short, it.kind.name, it.words, it.freq) }
            else -> null
        }
        val rowWord = row?.word?.takeIf { taught?.forbidden(typed, it) != true }
        val autoKeep = autoOld ?: rowWord?.let { matchCase(it, typed) }
        // Слитно набранные слова (сборка 321): «приветкак» → «привет как» по пробелу.
        val splitName = exact != null && when (lang) {
            Lang.RU -> RuSplit.nameSplits(typed, previous)
            Lang.EN -> EnSplit.nameSplits(typed, previous)
            else -> false
        }
        val splitAllowed = splitting && !isUser && !userPrefix && !slang && plain && (exact == null || splitName)
        val split: SplitDecision? = if (!splitAllowed) null else when (lang) {
            Lang.RU -> (if (splitName) RuSplit.nameSplit(typed) else RuSplit.decide(typed, dict::spellings, dict::next))?.let {
                SplitDecision(it.text, it.first, it.second, it.freqFirst, it.freqSecond, it.one, it.why,
                    it.text != null && (it.one || RuSplit.strong(it.first, it.freqFirst) && RuSplit.strong(it.second, it.freqSecond)), RuSplit.TYPO_FREQ, RuSplit.LESS, it.link, RuSplit.RIVAL_RARE,
                    it.almost?.let { a -> SplitAlmost(a.a, a.b, a.freqA, a.freqB, a.stop) })
            }
            Lang.EN -> (if (splitName) EnSplit.nameSplit(typed) else EnSplit.decide(typed, dict::spellings, dict::next))?.let {
                SplitDecision(it.text, it.first, it.second, it.freqFirst, it.freqSecond, it.one, it.why,
                    it.text != null && (it.one || EnSplit.strong(it.first, it.freqFirst) && EnSplit.strong(it.second, it.freqSecond)), EnSplit.TYPO_FREQ, EnSplit.LESS, it.link, EnSplit.RIVAL_RARE,
                    it.almost?.let { a -> SplitAlmost(a.a, a.b, a.freqA, a.freqB, a.stop) })
            }
            else -> null
        }
        val splitText = split?.text?.takeIf { taught?.forbidden(typed, it) != true }
        // Замена одним словом, с которой деление спорит: прежнее правило или опечатка частого слова (одна ошибка).
        val oneWord: Pair<String, Int>? = when {
            correction != null && autoOld != null && autoOld == matchCase(correction.word, typed) -> correction.word to correction.freq
            autoOld == null && rowWord != null -> rowWord to (row?.freq ?: 0)
            // Опечатка частого слова на одну ошибку (как у прежнего правила); имя с заглавной для строчного набранного — не соперник.
            else -> allowedNear.filter { it.distance <= autoMax && it.freq >= (split?.typoFreq ?: 0) && !it.word.contains(' ') &&
                    !(it.word[0].isUpperCase() && typed[0].isLowerCase()) }
                .maxByOrNull { it.freq }?.let { it.word to it.freq }
        }
        // Буква вместо пробела, регистр, сокращение, двухбуквенное — прежние правила, деление их не трогает.
        val otherRule = space != null || caseFix != null || contraction != null || two != null
        // Одно слово — те же части через дефис («потому-что», «high-school»): делить.
        val hyphen = split != null && oneWord != null && oneWord.first.equals("${split.a}-${split.b}", ignoreCase = true)
        val splitWins = splitText != null && !otherRule && split != null && (split.one || oneWord == null || hyphen ||
            split.strong && oneWord.second < minOf(split.freqA, split.freqB) - split.less && (split.link || oneWord.second < split.rivalRare))
        val auto0 = if (splitWins) splitText else autoKeep
        // Деление у слов словаря, не очень частых (сборка 326): только если другой замены нет.
        // Соперник — деление слитных слов, где сохранены все буквы («будут ждать» из «будутждать»): оно
        // главнее, если обе его части употребимые; буква вместо пробела побеждает, только если части
        // слитного деления в сумме реже хотя бы на [SpaceWords.RU_SPLIT_LESS] («скором буду» → «скоро буду»).
        val splitLess = if (lang == Lang.EN) SpaceWords.splitLessEn else SpaceWords.splitLessRu
        val splitUse = if (lang == Lang.EN) SpaceWords.useFreqEn else SpaceWords.useFreqRu
        fun usablePart(w: String, f: Int) = (if (lang == Lang.EN) w in EnSplit.TWO else w in RuSplit.TWO) || w.length >= 3 && f >= splitUse
        val splitRival = splitWins && autoKeep == null && split != null && !split.one && wordsFound != null &&
            (!usablePart(split.a, split.freqA) || !usablePart(split.b, split.freqB) ||
                (wordsFound.freqFirst - split.freqA) + (wordsFound.freqSecond - split.freqB) >= splitLess)
        val weakWords = wordsFound?.takeIf { SpaceWords.weakOn && !it.strong && it.usable && (!it.far || SpaceWords.on328 && keptSplit == null) && (auto0 == null || splitRival) }
        val autoAny = (if (splitRival && weakWords != null) null else auto0) ?: weakWords?.text
        // Слово заблокировано (дважды отменили его исправление, сборка 329): не исправляется ни на что,
        // варианты — только в подсказках.
        val blockedWord = taught?.blocked(typed) == true
        val auto = if (blockedWord) null else autoAny
        /** Почему деление у частых слов выиграло или проиграло (окно отладки). */
        fun wordsVerdict(w: SpaceWords.Fix): String {
            val c = correction
            val cw = c?.let { "«${matchCase(it.word, typed)}»" }
            val other = auto?.takeIf { !it.equals(w.text, ignoreCase = true) }
            return when {
                wordsFound == null -> "это деление вы отменяли — не ставить"
                !w.strong && weakWords != null && splitRival -> "слитно «${split?.text}» — части реже (${split?.freqA}, ${split?.freqB}): ставим"
                !w.strong && split != null && splitWins && auto?.equals(split.text, ignoreCase = true) == true ->
                    "слитно «${split.text}» — все буквы на месте, части употребимые (${split.freqA}, ${split.freqB}) — оставили в подсказках"
                !w.strong && weakWords != null -> "другого слова нет — ставим"
                !w.strong && w.far && !SpaceWords.on328 -> "замена на соседнюю клавишу, а части не очень частые — только в подсказках"
                !w.strong && !w.usable -> "часть «${w.rare}» редкая — только в подсказках"
                !w.strong && other != null -> "есть «$other» — оставили в подсказках"
                !w.strong -> "не ставим"
                keptSplit != null -> "слитно «$keptSplit» — все буквы на месте, без замены соседней клавиши — оставили в подсказках"
                c == null -> "замены одним словом нет — выиграло"
                w.cost < c.distance -> "$cw одним словом дороже: ${c.distance} dp — выиграло"
                zoneTwo -> "у $cw тоже две ошибки (${c.distance} dp), касание в нижней половине «${w.letter}» — мог быть пробел — выиграло"
                wordsWin -> "по касаниям поровну с $cw (${c.distance} dp), част ${w.freq} > ${c.freq} — выиграло"
                w.cost == c.distance -> "по касаниям поровну с $cw (${c.distance} dp), но част ${w.freq} ≤ ${c.freq} — проиграло, осталось в подсказках"
                else -> "$cw одним словом дешевле: ${c.distance} < ${w.cost} dp — проиграло, осталось в подсказках"
            }
        }
        // Найденное деление пробелом, не ставшее заменой (дороже, отменено), — всегда в подсказках.
        // В зоне у пробела ([SpaceZone]) — и другое прочтение («будут ждать» — заменой, «буду ждать» — в подсказках).
        val spaceHint = listOfNotNull(spaceRaw?.text ?: wordsRaw?.text, spaceRaw?.other?.let { matchCase(it, typed) })
            .firstOrNull { h -> auto == null || !h.equals(auto, ignoreCase = true) }
        val bySpace = !blockedWord && (splitWins || weakWords != null || caseFix == null && contraction == null && space != null)
        // У заблокированного слова несостоявшаяся замена — в подсказках.
        // У заблокированного слова — и отменённые вами замены (их правила уже отбросили).
        val blockedHints = if (!blockedWord) emptyList() else
            (listOfNotNull(autoAny) + taught!!.forbiddenWords(typed).map { matchCase(it, typed) }).distinctBy { it.lowercase() }
        val extra = listOfNotNull(spaceHint) + blockedHints.filter { a -> !a.equals(spaceHint, ignoreCase = true) &&
            !a.equals(typed, ignoreCase = true) && ranked.take(1).none { r -> r.equals(a, ignoreCase = true) } }
        val result = if (auto != null) {
            val rest = ranked.filter { !it.equals(auto, ignoreCase = true) && !it.equals(typed, ignoreCase = true) }
            Suggestions(typed, auto, spaceHint ?: rest.firstOrNull(), auto, bySpace = bySpace, unknown = unknownWord)
        } else arrange(if (extra.isEmpty()) ranked else ranked.take(1) + extra + ranked.drop(1).filter { r -> extra.none { it.equals(r, ignoreCase = true) } }, null)
            .let { if (unknownWord) it.copy(unknown = true) else it }
        if (details == null) return result to null

        // ---- разбор для отладки ----
        val ordered = order.take(Explanation.MAX_CANDIDATES).map { details.getValue(it.key).let { c -> c.copy(word = matchCase(c.word, typed)) } }
        // Деление пробелом — первой строкой: место деления и цена касания до пробела.
        // Деление у частых слов ([SpaceWords]) — всегда, даже проигравшее: касания, част — меньшая из частей, итог.
        val spaceCandidate = when {
            spaceRaw != null -> Explanation.Candidate(spaceRaw.text, Explanation.Source.CORRECTION, spaceRaw.label, spaceRaw.cost, 0, 0, -spaceRaw.cost)
            wordsRaw != null -> Explanation.Candidate(wordsRaw.text, Explanation.Source.CORRECTION, wordsRaw.label, wordsRaw.cost, wordsRaw.freq, 0, total(wordsRaw.cost, wordsRaw.freq, wordsRaw.text))
            else -> null
        }
        val candidates0 = spaceCandidate?.let { c -> (listOf(c) + ordered.filter { !it.word.equals(c.word, ignoreCase = true) }).take(Explanation.MAX_CANDIDATES) } ?: ordered
        // Деление слитных слов — первой строкой: частота — у более редкой части.
        val candidates = if (splitText == null || split == null) candidates0 else {
            val f = if (split.one) split.freqB else minOf(split.freqA, split.freqB)
            (listOf(Explanation.Candidate(splitText, Explanation.Source.CORRECTION, "деление", 0, f, 0, weighted(f))) + candidates0)
                .take(Explanation.MAX_CANDIDATES)
        }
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
            shortDigit -> Explanation.Check(true, "короткое слово с цифрой: меняется только цифра на букву под ней", "цифра → буква")
            letterCount < 3 -> Explanation.Check(false, "букв $letterCount < 3", "3+ буквы")
            !plain -> Explanation.Check(false, "аббревиатура (все буквы заглавные)", "аббревиатура")
            else -> Explanation.Check(true, "букв $letterCount ≥ 3, не аббревиатура", "3+ буквы")
        })
        val rule: String
        if (slang) rule = "слово переписки (lol, omg…) — не трогать"
        else if (isUser || (userPrefix && twoResult == null)) rule = "слово из вашего словаря — не трогать"
        else if (exact != null && exact.notAWord) rule = "имя или название из словаря — не трогать"
        else if (shortDigit) {
            val twoDigits = typed.count { it.isDigit() } == 2
            val pair = typed.filter { it.isDigit() }.map { d ->
                if (lang == Lang.EN) EnShortDigit.BELOW[d]?.toString().orEmpty() else ShortDigit.BELOW[d].orEmpty().toList().joinToString("/")
            }.joinToString(" и ")
            val need = when {
                twoDigits && lang == Lang.EN -> "слово с част ≥ ${EnShortDigit.MIN_FREQ}"
                twoDigits -> "обычного слова (част ≥ ${ShortDigit.MIN_FREQ_THREE})"
                lang == Lang.EN -> "слово из частых двухбуквенных или с част ≥ ${EnShortDigit.MIN_FREQ}"
                else -> "обычного слова (част ≥ ${ShortDigit.MIN_FREQ}, из трёх букв ≥ ${ShortDigit.MIN_FREQ_THREE})"
            }
            when {
                exact != null -> checks.add(Explanation.Check(false, "«$lower» есть в словаре как набрано — не трогать", "в словаре"))
                digitOptions.isEmpty() -> checks.add(Explanation.Check(false,
                    "под ${if (twoDigits) "цифрами" else "цифрой"} $pair: $need не получается", "нет слова"))
                else -> checks.add(Explanation.Check(true, "«${correction?.word}»: касание ${correction?.distance} dp" +
                    if (digitOptions.size > 1) ", из нескольких — ближе по касанию, при разнице ≤ ${ShortDigit.TIE_DP} dp — частее" else "", "буква под цифрой"))
            }
            rule = when {
                auto == null -> "только подсказки"
                twoDigits -> "две цифры вместо букв в коротком слове: только буквы под цифрами ($pair)"
                else -> "цифра вместо буквы в коротком слове: только буква под цифрой ($pair)"
            }
        }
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
            if (spaceBeaten && spaceAny != null) checks.add(Explanation.Check(false,
                "«${spaceAny.text}» у пробела: меньшая частота частей $spaceAnyFreq < ${wordsAll!!.freq} у «${wordsAll.text}» — частая пара главнее",
                "${SpaceFix.MARK} «${spaceAny.text}» реже"))
            else if (wordOverSpace && spaceFound != null && correction != null) checks.add(Explanation.Check(false,
                "«${spaceFound.text}» у пробела: меньшая из частей — част $spaceFoundFreq, а «${matchCase(correction.word, typed)}» одним словом — " +
                    "${correction.freq}" + (if (correction.freq - spaceFoundFreq >= wordMore) ", чаще на ${correction.freq - spaceFoundFreq} ≥ $wordMore" else ", часть «$spaceWeakPart» негодная (нужно от 3 букв и част от 60 или короткое из списка)") +
                    " — ставим слово, не режем на редкие куски",
                "${SpaceFix.MARK} реже «${matchCase(correction.word, typed)}»"))
            else if (spaceYields || wordsYields && spaceRaw == null) {
                val c = (if (spaceYields) spaceFound!!.letter else wordsAll!!.letter)
                checks.add(Explanation.Check(false, "касание в нижней половине «$c» — мог быть пробел, но " +
                    when {
                        zoneTypo -> "«${matchCase(correction!!.word, typed)}» — опечатка в одну букву частого слова — ставим слово"
                        zoneRow != null -> "«${matchCase(zoneRow, typed)}» — опечатка в одну букву (соседний ряд) — ставим слово"
                        zoneKept != null -> "слитно «$zoneKept» — все буквы на месте — не теряем букву"
                        else -> "часть «$spaceWeakPart» негодная (нужно от 3 букв и част от 60 или короткое из списка) — не делим"
                    }, "${SpaceFix.MARK} низ «$c»: не делим"))
            }
            else if (spaceAllowed) SpaceFix.check(typed, model, spaceFound, correction?.let { matchCase(it.word, typed) to it.distance })?.let { checks.add(it) }
            if (!wordsYields) wordsAll?.takeIf { spaceRaw == null }?.let { w -> checks.add(Explanation.Check(spaceWords != null || weakWords != null,
                "${w.lines().joinToString("; ")} → «${w.text}», касания ${w.cost} dp: ${wordsVerdict(w)}",
                "${SpaceFix.MARK} ${if (w.strong) "частые" else "слова"} ${w.cost} dp${if (spaceWords != null || weakWords != null) "" else ": нет"}")) }
            row?.let { r ->
                val forbidden = r.word != null && rowWord == null
                checks.add(if (forbidden) Explanation.Check(false, "соседний ряд: «${r.word}» — замена отменена вами раньше", "соседний ряд: отменено")
                    else Explanation.Check(r.word != null, r.text, r.short))
            }
            rule = when {
                // Сборка 334: в зоне у пробела ([SpaceZone]) — «нижняя половина буквы», замена — «соседняя клавиша».
                weakWords != null -> "буква вместо пробела: ${weakWords.label}, ${spaceWhere(weakWords.zone, "пробел ≤ ${weakWords.maxDp} dp")}" +
                    "${if (weakWords.subs.isNotEmpty()) ", одна буква — соседняя клавиша" else ""}, части в словаре, другой замены нет"
                spaceWords != null -> "буква вместо пробела у частых слов: ${spaceWords.label}, ${spaceWhere(spaceWords.zone, "пробел ≤ ${spaceWords.maxDp} dp")}" +
                    "${if (spaceWords.subs.isNotEmpty()) ", одна буква — соседняя клавиша" else ""}, обе части очень частые"
                space != null -> "буква вместо пробела: ${space.label}, " +
                    "${spaceWhere(model.zone.getOrNull(space.index) == SpaceZone.Where.LOWER, "${space.cost} ≤ ${t.spaceMax} dp до пробела")}, обе части в словаре"
                autoOld == null && rowWord != null -> "клавиша соседнего ряда: одна буква, вариант единственный, част ≥ ${RuRowFix.MIN_FREQ}"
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
        if (blockedWord) checks.add(0, Explanation.Check(false, "вы дважды отменили исправление этого слова — не исправляется" +
            (autoAny?.let { ", «$it» — только в подсказках" } ?: ""), "запрещено вами"))
        val finalRule = when {
            blockedWord && !isUser -> "вы дважды отменили исправление этого слова — только подсказки"
            enFix != null -> rule
            caseFix != null -> "регистр по словарю: «$caseFix»"
            contraction != null -> "сокращение без апострофа: «$contraction»"
            else -> rule
        }
        // ---- таблица и строки причин (сборка 335) — по тем же переменным, что и замена ----
        val from = HashMap<Explanation.Option, From>()
        val options = ArrayList<Explanation.Option>()
        fun put(w: String, touch: Int, freq: Int, kind: From) {
            val o = Explanation.Option(matchCase(w, typed), touch, weighted(maxOf(freq, 0)) + learnt(w))
            if (from.putIfAbsent(o, kind) == null) options.add(o)
        }
        /** Частота части деления для столбца: слово «Словаря» — +[USER_BONUS]. */
        fun partFreq(w: String): Int = if (user.any { it.equals(w, ignoreCase = true) }) (USER_BONUS / FREQ_WEIGHT).toInt()
            else maxOf(spaceFreq(w).takeIf { it >= 0 } ?: dict.find(w)?.freq ?: 0, 0)
        /** Частота деления — у более редкой части; отделена одна буква — у второй. */
        fun textFreq(text: String): Int = text.lowercase().split(' ').let { p -> if (p.size == 2 && p[0].length == 1) partFreq(p[1]) else p.minOf { partFreq(it) } }
        val letterN = typed.count { it.isLetter() }
        val digits = typed.count { it.isDigit() }
        // «тв» при словарном «ТВ» — не слово словаря.
        val typedInDict = exact != null && twoResult == null
        val typedOption = Explanation.Option(typed, typedCost, when { isUser -> USER_BONUS; typedInDict -> weighted(exact!!.freq); else -> 0 })
        // Только то, что мог бы поставить пробел: дополнений нет.
        // Все набранные буквы на месте («given back») — касания 0: цена пробела в зоне — не промах по букве.
        fun spaceTouch(text: String) = if (text.replace(" ", "").equals(typed, ignoreCase = true)) 0 else spaceAny!!.cost
        // «againn»: слово без последней буквы нашлось и как опечатка, решала она — сходство из неё, как в строках.
        if (spaceAny != null && !(space == null && ' ' !in spaceAny.text && near.any { it.word.equals(spaceAny.text, ignoreCase = true) })) put(spaceAny.text, spaceTouch(spaceAny.text), textFreq(spaceAny.text), From.SPACE)
        spaceAny?.other?.let { put(it, spaceTouch(it), textFreq(it), From.OTHER) }
        wordsAll?.let { put(it.text, it.cost, it.freq, From.WORDS) }
        split?.text?.let { put(it, 0, textFreq(it), From.SPLIT) }
        twoResult?.options?.filter { it.cost < TouchKeys.NO }?.forEach { if (it.listed || it === twoResult.options.first()) put(it.word, it.cost, it.freq, From.TWO) }
        contractions.forEach { put(it.word, typedCost + t.apostrophe, it.freq, From.APOSTROPHE) }
        caseRaw?.let { w -> put(w, typedCost, exact?.freq ?: 0, From.CASE) }
        digitAll.forEach { put(it.word, it.cost, it.freq, From.DIGIT) }
        if (!slang && (letterN > 2 || digits > 0)) for (c in near) if (!typedInDict || c.distance <= typedCost || rare && c.distance <= autoMax || 100 + score(c) >= typedOption.total)
            put(c.word, c.distance, c.freq, From.NEAR)
        if (row != null && row.kind != "RIVAL") for (w in row.words) {
            if (near.any { it.word.equals(w, ignoreCase = true) }) continue
            val j = lower.indices.firstOrNull { it < w.length && lower[it] != w[it] } ?: continue
            val own = keys().of(TouchKeys.base(lower[j])) ?: continue
            val hit = touches?.takeIf { it.size == typed.length }?.get(j)?.hit
            put(w, Math.round(keys().distance(keys().of(TouchKeys.base(w[j]))!!, hit?.x ?: own.centerX, hit?.y ?: own.centerY)), dict.spellings(w).maxOfOrNull { it.freq } ?: 0, From.ROW)
        }
        // Замены нет — ещё деление, которое не прошло по частям («до тога»), и похожее слово дальше предела.
        if (auto == null) {
            split?.almost?.let { put("${it.a} ${it.b}", 0, textFreq("${it.a} ${it.b}"), From.ALMOST) }
            if (exact == null && !isUser && !userPrefix && !slang && plain && !blockedWord && typed.all { it.isLetter() })
                similar(typed, touches, options)?.let { put(it.word, it.distance, it.freq, From.SIMILAR) }
        }
        val rows = DebugTable.rows(Explanation.Table(options, typedOption, typedInDict), auto)
        val points = rows.first().rule
        val rivals = rows.drop(1).filter { it.option.total >= rows.first().option.total }.map { it.option }

        val why = ArrayList<Explanation.Check>()
        fun ok(name: String, s: String) { why.add(Explanation.Check(true, s, name = name)) }
        fun note(name: String, s: String) { why.add(Explanation.Check(true, s, rule = true, name = name)) }
        fun no(name: String, s: String) { why.add(Explanation.Check(false, s, name = name)) }
        fun q(w: String) = "«${matchCase(w, typed)}»"
        fun plus(freq: Int) = DebugTable.plus(weighted(maxOf(freq, 0)))
        /** «частота +4, нужно от +5»; округление скрыло бы разницу — с десятыми. */
        fun need(freq: Int, min: Int) = DebugTable.need(freq, min).let { (a, b) -> "частота $a, нужно от $b" }
        /** Слово для короткой причины («почему нет» в экспорте): длинное — с многоточием. */
        fun cut(w: String) = "«${if (w.length > CELL_WORD) w.take(CELL_WORD - 1) + "…" else w}»"
        /** «частота +9 против +2, нужно больше на 6». */
        fun more(a: Int, b: Int, min: Int, whose: String = "") = DebugTable.more(a, b, min).let { (x, y, z) -> "$x против $y$whose, нужно больше на $z" }
        /** Слово [w] в словаре только с заглавной («Шацк»): его написание; иначе null. */
        fun name(w: String): String? = if (spaceFreq(w.lowercase()) >= 0) null else dict.find(w)?.word?.takeIf { it != w.lowercase() }
        /** «частота +4, у «…» +5»: равны после округления — с десятыми; часть — имя — так и сказано. */
        fun than(text: String, pair: Int, best: String, freq: Int, prefix: String = "частота"): String {
            val part = text.split(' ').firstNotNullOfOrNull { name(it) }
            val (a, b) = DebugTable.less(pair, freq)
            return if (pair < 0 && part != null) "«$part» — имя или сокращение, у «$best» частота ${plus(freq)}" else "$prefix $a, у «$best» $b"
        }
        /** Чем часть [w] деления не годится; нужна частота [min]. */
        fun badPart(w: String, min: Int): String {
            val f = suggestFreq(w.lowercase())
            return when {
                w.length <= 2 -> "«$w» нет в списке коротких слов"
                f < 0 -> name(w)?.let { "«$it» — имя или сокращение" } ?: "«$w» нет среди обычных слов словаря"
                else -> "у «$w» " + DebugTable.need(f, min).let { (a, b) -> "$a, нужно от $b" }
            }
        }
        /** То же для столбца: «„тога“ редкое». */
        fun badCell(w: String): String = when {
            w.length <= 2 -> "«$w» не в списке"
            suggestFreq(w.lowercase()) < 0 -> name(w)?.let { "${cut(it)} — имя" } ?: "${cut(w)} не слово"
            else -> "${cut(w)} редкое"
        }
        /** Одна ошибка: «ь» → «о», лишняя «x», пропущена «и», «ер» → «ре». */
        fun typo(w: String): String {
            val b = w.lowercase()
            val i = lower.indices.firstOrNull { it >= b.length || lower[it] != b[it] } ?: return "пропущена «${b.last()}»"
            return when {
                lower.length > b.length -> "лишняя «${lower[i]}»"
                lower.length < b.length -> "пропущена «${b[i]}»"
                i + 1 < b.length && lower[i] == b[i + 1] && lower[i + 1] == b[i] -> "«${lower.substring(i, i + 2)}» → «${b.substring(i, i + 2)}»"
                else -> "«${lower[i]}» → «${b[i]}»"
            }
        }
        val shortSet = if (lang == Lang.EN) EnSplit.TWO else RuSplit.TWO
        val strongFreq = if (lang == Lang.EN) EnSplit.STRONG else RuSplit.STRONG
        val splitThree = if (lang == Lang.EN) EnSplit.FREQ_THREE else RuSplit.FREQ_THREE
        val splitFreq = if (lang == Lang.EN) EnSplit.FREQ else RuSplit.FREQ
        val rowMin = if (lang == Lang.EN) EnRowFix.MIN_FREQ else RuRowFix.MIN_FREQ
        fun splitMin(w: String) = if (w.length == 3) splitThree else splitFreq
        /** Частоты частей, которым она нужна (короткие — по списку): «частота частей +6, нужно от +8». */
        fun pairNeed(parts: List<Pair<String, Int>>, min: Int): String =
            parts.filter { it.first !in shortSet }.minByOrNull { it.second }?.let { DebugTable.need(it.second, min).let { (a, b) -> "частота частей $a, нужно от $b" } } ?: "части короткие"

        // Почему слово таблицы не поставлено: проверка, её строка и коротко — для столбца «почему нет».
        class Lost(val name: String, val short: String, val cell: String)
        fun global(): Lost? = when {
            blockedWord -> Lost("Отмены", "вы дважды отменили замену", "отменено дважды")
            isUser -> Lost("Словарь", "«$typed» есть в «Словаре»", "набрано ваше слово")
            userPrefix && twoResult == null && auto == null -> Lost("Словарь", "«$typed» — начало слова из «Словаря»", "начало вашего слова")
            slang -> Lost("Переписка", "«$typed» — слово переписки", "слово переписки")
            exact != null && exact.notAWord && auto == null -> Lost("Имя", "«$typed» — имя или название", "набрано имя")
            !plain && !shortDigit && letterN > 2 && auto == null -> Lost("Заглавные", "все буквы заглавные, это сокращение", "набрано сокращение")
            else -> null
        }
        fun lost(o: Explanation.Option): Lost? {
            global()?.let { return it }
            val c = correction
            // Набранное слово словаря, которое заменили.
            if (o === typedOption) return when {
                contraction != null -> Lost("Апостроф", "вместо «$contraction» почти всегда пишут без апострофа", "обычно ${cut(contraction)}")
                splitWins -> Lost("Два слова", "обычно это «$splitText»", "обычно ${cut(splitText!!)}")
                knownFix != null -> Lost("Частота", "частота ${q(knownFix.word)} ${more(knownFix.freq, exact!!.freq, MUCH_MORE, " у «$typed»")}", "редкое слово")
                rareFix != null -> Lost("Редкое слово", "частота ${q(rareFix.word)} ${more(rareFix.freq, exact!!.freq, RARE_MORE, " у «$typed»")}", "редкое слово")
                else -> null
            }
            val word = c?.let { matchCase(it.word, typed) }
            val kind = from[o]!!
            val rule = when (kind) {
                From.SPACE, From.OTHER, From.WORDS -> "Пробел"
                From.SPLIT, From.ALMOST -> "Два слова"
                From.TWO -> "Две буквы"
                From.APOSTROPHE -> "Апостроф"
                From.CASE -> "Заглавная"
                From.DIGIT -> "Цифра"
                From.NEAR, From.ROW, From.SIMILAR -> "Сходство"
            }
            fun r(short: String, cell: String, name: String = rule) = Lost(name, short, cell)
            fun kept(w: String, name: String = rule) = r("все буквы есть в «$w»", "есть ${cut(w)}", name)
            fun typoWins(w: String) = r("«$w» — опечатка в одну букву: ${typo(w)}", "опечатка в ${cut(w)}")
            fun apostrophe() = r("не хватает только апострофа: «$contraction»", "это ${cut(contraction!!)}", "Апостроф")
            fun closer(dp: Int, w: String, best: Int, name: String = rule): Lost {
                // Числа — те же, что в столбце «сходство»; где они не из него (пробел стоит рядом с буквой) — в dp.
                fun touch(word: String) = options.firstOrNull { it.word.equals(word, ignoreCase = true) }?.touch
                val same = o.touch == dp && (touch(w) ?: best) == best
                return r(if (same) "сходство ${100 - dp}, у «$w» ${100 - best}" else "$dp dp, у «$w» $best dp", "${cut(w)} ближе", name)
            }
            fun tooFar(dp: Int, max: Int, row: Boolean = false) = r("${100 - dp}, ${if (row) "через ряд " else ""}нужно от ${100 - max}", "сходство ${100 - dp}, нужно от ${100 - max}")
            when (kind) {
                From.SPACE -> {
                    val s = spaceAny!!
                    val pair = SpaceFix.pairFreq(s.text, ::spaceFreq)
                    return when {
                        spaceBeaten -> r(than(s.text, pair, wordsAll!!.text, wordsAll.freq, "частота частей"), "${cut(wordsAll.text)} чаще")
                        // Поставлено одно слово — сначала причины, где побеждает оно.
                        spaceKept != null && (auto == null || auto != word) -> kept(spaceKept)
                        wordOverSpace && c!!.freq - spaceFoundFreq >= wordMore -> r(than(s.text, pair, word!!, c.freq), "${cut(word)} чаще")
                        wordOverSpace || spaceYields && zoneWeak -> r(badPart(spaceWeakPart!!, zoneUse), badCell(spaceWeakPart))
                        spaceYields && zoneTypo -> typoWins(word!!)
                        spaceYields && zoneRow != null -> typoWins(matchCase(zoneRow, typed))
                        spaceKept != null -> kept(spaceKept)
                        contraction != null -> apostrophe()
                        c != null && s.cost >= c.distance -> closer(s.cost, word!!, c.distance)
                        else -> null
                    }
                }
                From.OTHER -> {
                    val s = spaceAny!!
                    val a = SpaceFix.pairFreq(o.word, ::spaceFreq); val b = SpaceFix.pairFreq(s.text, ::spaceFreq)
                    return when {
                        s.kind == SpaceFix.Kind.KEEP && a <= b -> kept(s.text)
                        a < b -> DebugTable.less(a, b).let { (p, n) -> r("частота частей $p, у «${s.text}» $n", "${cut(s.text)} чаще") }
                        s.kind == SpaceFix.Kind.KEEP -> kept(s.text)
                        else -> r("части вместе реже, чем у «${s.text}»", "${cut(s.text)} чаще")
                    }
                }
                From.WORDS -> {
                    val w = wordsAll!!
                    val parts = listOf(w.first to w.freqFirst, w.second to w.freqSecond)
                    if (wordsRaw == null) {
                        val s = spaceRaw!!
                        return when {
                            !w.strong -> r("${pairNeed(parts, strongFreq)}, первым проверяется «${s.text}»", "части редкие")
                            w.freq <= spaceAnyFreq -> r(than(w.text, w.freq, s.text, minOf(spaceAnyFreq, textFreq(s.text)), "частота частей"), "${cut(s.text)} чаще")
                            c != null -> closer(w.cost, word!!, c.distance)
                            else -> null
                        }
                    }
                    return when {
                        wordsKept != null && (auto == null || auto != word) -> kept(wordsKept)
                        wordsYields && zoneTypo -> typoWins(word!!)
                        wordsYields && zoneRow != null -> typoWins(matchCase(zoneRow, typed))
                        wordsKept != null -> kept(wordsKept)
                        !w.strong && !w.usable -> r(badPart(w.rare!!, w.useFreq), badCell(w.rare))
                        keptSplit != null -> kept(keptSplit)
                        !w.strong && splitWins && !splitRival -> kept(split!!.text!!)
                        !w.strong -> r(pairNeed(parts, strongFreq), "части редкие")
                        contraction != null -> apostrophe()
                        c != null && w.cost == c.distance -> r("сходство как у «$word», но оно не реже: ${plus(c.freq)} против ${plus(w.freq)}", "${cut(word!!)} не реже")
                        c != null -> closer(w.cost, word!!, c.distance)
                        else -> null
                    }
                }
                From.SPLIT -> {
                    val s = split!!
                    val low = minOf(s.freqA.takeIf { s.a !in shortSet } ?: Int.MAX_VALUE, s.freqB.takeIf { s.b !in shortSet } ?: Int.MAX_VALUE)
                    return when {
                        space != null -> r("раньше подошло «${space.text}»: «${space.letter}» рядом с пробелом", "есть ${cut(space.text)}")
                        contraction != null -> apostrophe()
                        splitRival && weakWords != null -> r("части реже, чем у «${weakWords.text}»: ${plus(low)} против ${plus(weakWords.freq)}", "${cut(weakWords.text)} чаще")
                        oneWord == null -> null
                        !s.strong -> r(pairNeed(listOf(s.a to s.freqA, s.b to s.freqB), strongFreq), "части редкие")
                        oneWord.second >= minOf(s.freqA, s.freqB) - s.less -> r("частота частей ${more(minOf(s.freqA, s.freqB), oneWord.second, s.less)}, чем у ${q(oneWord.first)}", "есть ${cut(matchCase(oneWord.first, typed))}")
                        else -> r("${q(oneWord.first)} — частое слово: ${plus(oneWord.second)}, делим, если реже ${plus(s.rivalRare)}", "есть ${cut(matchCase(oneWord.first, typed))}")
                    }
                }
                From.ALMOST -> {
                    val a = split!!.almost!!
                    if (a.stop != null) return r("«${a.stop}» — часть сложного слова", "${cut(a.stop)} не отделяем")
                    val bad = listOf(a.a to a.freqA, a.b to a.freqB).firstOrNull { (w, f) -> if (w.length == 2) w !in shortSet else f < splitMin(w) } ?: return null
                    return r(badPart(bad.first, splitMin(bad.first)), badCell(bad.first))
                }
                From.TWO -> {
                    val all = twoResult!!.options
                    val me = all.first { matchCase(it.word, typed) == o.word }
                    val best = all.firstOrNull { it.cost <= it.limit }
                    fun beside(b: TwoOption, gap: Int) = r("рядом ${q(b.word)}: сходство ${100 - b.cost}, разница $gap, нужно от ${twoResult.margin}", "рядом ${q(b.word)}")
                    return when {
                        me.cost > me.limit -> tooFar(me.cost, me.limit, me.row)
                        !me.listed -> r("нет в списке частых слов из двух букв", "не в списке слов")
                        best === me -> all.firstOrNull { it !== me && it.cost <= it.limit }?.let { beside(it, it.cost - me.cost) }
                        me.cost - best!!.cost < twoResult.margin -> beside(best, me.cost - best.cost)
                        else -> closer(me.cost, matchCase(best.word, typed), best.cost)
                    }
                }
                From.APOSTROPHE -> {
                    val first = contractions.first()
                    return if (matchCase(first.word, typed) != o.word) r("${q(first.word)} чаще", "${cut(matchCase(first.word, typed))} чаще")
                        else r("«$typed» — тоже слово, апостроф только в подсказках", "набранное — слово")
                }
                From.CASE -> return if (enFix == null) null else r("палец у края: «$enFix» важнее заглавной буквы", "палец ближе к ${cut(enFix)}")
                From.DIGIT -> {
                    val best = digitFix ?: return null
                    val d = digitAll.first { matchCase(it.word, typed) == o.word }
                    return when {
                        exact != null -> r("«$typed» есть в словаре", "набранное — слово")
                        d.cost - best.distance > ShortDigit.TIE_DP -> r("сходство ${100 - d.cost}, у ${q(best.word)} ${100 - best.distance}, разница больше ${ShortDigit.TIE_DP}", "${cut(matchCase(best.word, typed))} ближе")
                        else -> r("сходство почти поровну, ${100 - d.cost} и ${100 - best.distance}, но ${q(best.word)} чаще", "${cut(matchCase(best.word, typed))} чаще")
                    }
                }
                From.ROW, From.NEAR, From.SIMILAR -> {
                    val n = near.firstOrNull { matchCase(it.word, typed) == o.word } ?: return when {
                        o.touch > autoMax -> tooFar(o.touch, autoMax)
                        // Похожее слово в пределе, но поиск его не видит: буквы берутся только с клавиш рядом с касанием.
                        o.touch >= t.reachDp -> r("буква в ${o.touch} dp, а буквы берутся не дальше ${Math.round(t.reachDp)}", "${o.touch} dp, буква до ${Math.round(t.reachDp)}")
                        else -> r("есть $NEAR_LIMIT слов ближе", "есть $NEAR_LIMIT слов ближе")
                    }
                    val total = r("${100 + score(n)}, нужно от ${100 + scoreMin}", "итог ${100 + score(n)}, нужно от ${100 + scoreMin}", "Итог")
                    fun weakBy(best: WordDict.Correction): Lost {
                        val s = when {
                            n.freq <= RARE_FREQ -> "частота ${plus(n.freq)}"
                            lang == Lang.EN && EnglishRules.proper(n.word, typed) -> "имя с заглавной"
                            lang == Lang.EN && EnglishRules.possessive(n.word) -> "форма с «'s»"
                            else -> "редкая форма слова"
                        }
                        return r("$s, ${q(best.word)} важнее", when {
                            n.freq <= RARE_FREQ -> "редкое слово"
                            lang == Lang.EN && EnglishRules.proper(n.word, typed) -> "имя"
                            else -> "редкая форма"
                        }, "Редкое слово")
                    }
                    fun chosen(best: WordDict.Correction?): Lost? = when {
                        best == null || best.word == n.word -> null
                        weak(n, typed) && !weak(best, typed) && score(n) >= score(best) -> weakBy(best)
                        score(n) == score(best) -> if (best.freq > n.freq) DebugTable.less(n.freq, best.freq).let { (a, b) -> r("поровну с ${q(best.word)}, но то чаще: $b против $a", "${cut(matchCase(best.word, typed))} чаще", "Итог") }
                            else r("поровну с ${q(best.word)}, берём первое по словарю", "итог поровну", "Итог")
                        score(n) < score(best) -> r("${100 + score(n)}, у ${q(best.word)} ${100 + score(best)}", "меньше итог", "Итог")
                        else -> null
                    }
                    if (exact != null) {
                        val asRare = rare && knownFix == null
                        val min = if (asRare) RARE_MORE else MUCH_MORE
                        return when {
                            digits > 0 -> r("«$typed» есть в словаре", "набранное — слово", "Словарь")
                            asRare && n.distance > autoMax -> tooFar(n.distance, autoMax)
                            !asRare && n.distance > typedCost -> r("сходство ${100 - n.distance}, у «$typed» ${100 - typedCost}", "набранное ближе")
                            n.freq - exact.freq < min -> r("частота ${more(n.freq, exact.freq, min)}", "мало чаще набранного", "Частота")
                            asRare && score(n) < scoreMin -> total
                            else -> chosen(if (asRare) rareBest else knownFix) ?: if (contraction != null) apostrophe() else null
                        }
                    }
                    if (n.distance > autoMax) return tooFar(n.distance, autoMax)
                    if (score(n) < scoreMin) return total
                    chosen(unknownBest)?.let { return it }
                    return when {
                        hyphen && splitWins && oneWord!!.first.equals(n.word, ignoreCase = true) -> r("те же слова через дефис, ставим пробел", "нужен пробел", "Два слова")
                        splitWins && !(splitRival && weakWords != null) -> kept(splitText!!, "Два слова")
                        contraction != null -> apostrophe()
                        spaceOld != null -> closer(n.distance, spaceOld.text, spaceOld.cost, "Пробел")
                        zoneTwo -> r("в слове две ошибки, а «${wordsFound!!.letter}» нажата рядом с пробелом", "две ошибки", "Пробел")
                        spaceWords != null && spaceWords.cost < n.distance -> closer(n.distance, spaceWords.text, spaceWords.cost, "Пробел")
                        spaceWords != null -> r("сходство как у «${spaceWords.text}», но то чаще: ${plus(spaceWords.freq)} против ${plus(n.freq)}", "${cut(spaceWords.text)} чаще", "Пробел")
                        else -> null
                    }
                }
            }
        }
        /** Строка о слове [o] — почему его не поставили. */
        fun line(o: Explanation.Option) { val l = lost(o); val s = "«${o.word}»: ${l?.short ?: UNEXPLAINED}"; if (auto == null) no(l?.name ?: "Итог", s) else note(l?.name ?: "Итог", s) }

        /** Строки «Сходство» и «Итог» слова: зелёная или красная — каждая по своему порогу. */
        fun limits(c: WordDict.Correction, without: String = "") {
            why.add(Explanation.Check(c.distance <= autoMax, "${q(c.word)}: ${100 - c.distance}, нужно от ${100 - autoMax}", name = "Сходство"))
            why.add(Explanation.Check(score(c) >= scoreMin, "${q(c.word)}: ${100 + score(c)}$without, нужно от ${100 + scoreMin}", name = "Итог"))
        }
        fun below(d: Char) = (if (lang == Lang.EN) EnShortDigit.BELOW[d]?.toString() else ShortDigit.BELOW[d]).orEmpty().toList().joinToString(" и ") { "«$it»" }
        val digitText = lower.filter { it.isDigit() }.toList().joinToString(", ") { "под $it ${below(it)}" }
        /** «„6“ → „н“, 3 dp» — каждая цифра, которую заменило слово [w]. */
        fun digitLines(w: String) = Edits.aligned(lower, w.lowercase(), model).forEachIndexed { i, to ->
            if (lower.getOrNull(i)?.isDigit() == true) ok("Цифра", if (to == null) "«${lower[i]}» лишняя" else
                "«${lower[i]}» → «$to»" + (model.lists[i].firstOrNull { it.key == to }?.let { ", ${it.dp} dp" } ?: ""))
        }
        /** Чего не хватило слову под цифрой: частоты; или оно — сокращение, имя. */
        fun digitMin(w: String) = if (lang == Lang.EN) EnShortDigit.MIN_FREQ else if (w.length <= 2) ShortDigit.MIN_FREQ else ShortDigit.MIN_FREQ_THREE

        if (auto != null) {
            val without = if (points > 0) " без правила" else ""
            val skip = HashSet<Explanation.Option>()
            fun spaceLine(letter: Char, dp: Int, max: Int, end: Boolean = false) =
                ok("Пробел", "«$letter» ${if (end) "лишняя, рядом пробел" else "вместо пробела"}: $dp dp, можно до $max")
            fun wordsLines(w: SpaceWords.Fix) {
                spaceLine(w.letter, w.space, w.maxDp)
                for (s in w.subs) ok("Буква", "«${s.from}» → «${s.to}»: ${s.dp} dp, " + if (s.dp > w.subDp) "соседняя клавиша" else "между клавишами")
                val parts = listOf(w.first to w.freqFirst, w.second to w.freqSecond).filter { it.first !in shortSet }
                for ((p, _) in listOf(w.first to 0, w.second to 0)) if (p in shortSet) ok("Два слова", "«$p» есть в списке коротких слов")
                val min = if (w.strong) w.strongFreq else w.useFreq
                parts.minByOrNull { it.second }?.let { low -> ok("Два слова", "${parts.joinToString(" и ") { "«${it.first}»" }}: " + DebugTable.need(low.second, min).let { (a, b) -> "частота ${if (parts.size > 1) "от " else ""}$a, нужно от $b" }) }
            }
            when {
                splitWins && !(splitRival && weakWords != null) -> {
                    val s = split!!
                    when {
                        exact != null -> { ok("Два слова", "в списке: «$typed» — обычно «$splitText»"); skip.add(typedOption) }
                        s.one -> ok("Два слова", "«${s.a}» + «${s.b}» есть в списке коротких слов")
                        else -> {
                            for (p in listOf(s.a, s.b)) if (p in shortSet) ok("Два слова", "«$p» есть в списке коротких слов")
                            val parts = listOf(s.a to s.freqA, s.b to s.freqB).filter { it.first !in shortSet }
                            val strong = oneWord != null && !hyphen
                            // Пороги частей разные (три буквы и длиннее): видна часть, у которой запас меньше.
                            parts.minByOrNull { it.second - if (strong) 0 else splitMin(it.first) }?.let { low ->
                                val (a, b) = DebugTable.need(if (strong) parts.minOf { it.second } else low.second, if (strong) strongFreq else splitMin(low.first))
                                if (parts.size > 1 && !strong && splitMin(parts[0].first) != splitMin(parts[1].first))
                                    for ((p, f) in parts) ok("Два слова", "«$p»: ${need(f, splitMin(p))}")
                                else ok("Два слова", "${parts.joinToString(" и ") { "«${it.first}»" }}: частота ${if (parts.size > 1) "от " else ""}$a, нужно от $b")
                            }
                            if (hyphen) note("Два слова", "${q(oneWord!!.first)}: те же слова через дефис, ставим пробел")
                        }
                    }
                }
                enFix != null || two != null && correction == null && space == null && caseFix == null && contraction == null -> {
                    val best = twoResult!!.options.first { it.word == twoResult.word }
                    ok("Две буквы", "${q(best.word)}: сходство ${100 - best.cost}, ${if (best.row) "через ряд " else ""}нужно от ${100 - best.limit}")
                }
                caseFix != null -> ok("Заглавная", "«$caseFix» в словаре с заглавной")
                contraction != null -> ok("Апостроф", "есть «$contraction»: не хватает апострофа")
                weakWords != null -> wordsLines(weakWords)
                spaceWords != null && spaceOld == null -> wordsLines(spaceWords)
                space != null -> {
                    val parts = space.text.lowercase().split(' ')
                    if (space.kind == SpaceFix.Kind.KEEP) ok("Пробел", "рядом с «${space.letter}»: ${space.cost} dp, можно до ${t.spaceMax}")
                    else spaceLine(space.letter, space.cost, t.spaceMax, end = space.kind == SpaceFix.Kind.TRAILING)
                    ok("Два слова", parts.joinToString(" и ") { "«$it»" } + " есть в словаре")
                }
                correction != null && shortDigit -> {
                    digitLines(correction.word)
                    if (lang == Lang.EN && correction.word.length == 2) ok("Частота", "${q(correction.word)} есть в списке коротких слов")
                    else ok("Частота", "${q(correction.word)}: " + DebugTable.need(correction.freq, digitMin(correction.word)).let { (a, b) -> "$a, нужно от $b" })
                }
                correction != null && knownFix != null -> {
                    ok("Частота", "${q(correction.word)} ${more(correction.freq, exact!!.freq, MUCH_MORE, " у «$typed»")}")
                    ok("Сходство", "${q(correction.word)}: ${100 - correction.distance}, у «$typed» ${100 - typedCost}")
                }
                correction != null -> {
                    digitLines(correction.word)
                    limits(correction, without)
                    if (exact != null) { note("Редкое слово", lost(typedOption)!!.short); skip.add(typedOption) }
                }
                rowWord != null && row != null -> note("Соседний ряд", "${typo(rowWord)}, слово одно, ${need(row.freq ?: 0, rowMin)}")
            }
            for (o in rivals) if (o !in skip) line(o)
            if (correction != null && autoAny == matchCase(correction.word, typed) && !shortDigit) {
                val c = correction
                if (lastNeighbour(typed, c.word, model)) note("Поправка", "последняя буква ${typo(c.word)} на соседней клавише: сходство больше на ${t.lastNeighbour}")
                val e = Edits.describe(typed, c.word, model)
                e.steps.firstOrNull { it.contains(FAR_MARK) }?.let { s ->
                    note("Поправка", "лишняя «${s[1]}» далеко от соседних букв: сходство меньше на ${t.farExtra - t.edit}")
                }
            }
            taught?.pair(typed, auto)?.let { p ->
                val b = taught.bonus(typed, auto)
                if (b > 0) note("Исправления", "вы принимали эту замену ${p.count} ${times(p.count)}: +$b к частоте")
                if (p.undos > 0) note("Отмены", "вы отменили эту замену ${p.undos} ${times(p.undos)}: после ${Learned.rules(lang).undosToForbid} отмен слово не меняется")
            }
        } else {
            val limited = LinkedHashSet<String>()
            when {
                blockedWord -> {
                    no("Отмены", "вы дважды отменили замену: не менять")
                    no("Отмены", "вернуть: удалить строку в «Исправлениях»")
                }
                isUser -> {
                    if (userWords().any { it.equals(typed, ignoreCase = true) }) note("Словарь", "слово из «Словаря»: +$USER_BONUS к частоте")
                    else note("Словарь", "вы не раз оставили «$typed» без исправления: +$USER_BONUS к частоте")
                    no("Словарь", "«$typed» есть в «Словаре»: не менять")
                }
                userPrefix && twoResult == null -> no("Словарь", "«$typed» — начало слова «${user.first { it.startsWith(typed, ignoreCase = true) }}» из «Словаря»: не менять")
                slang -> no("Переписка", "«$typed» — слово переписки: не менять")
                exact != null && exact.notAWord -> no("Имя", "«${exact.word}» — имя или название: не менять")
                typedInDict -> {
                    val b = if (rare && plain && searched) rareBest ?: near.maxWithOrNull(better) else null
                    if (b == null) no("Словарь", "«$typed» есть в словаре: это не опечатка")
                    else {
                        limits(b); limited.add(b.word)
                        why.add(Explanation.Check(b.freq - exact!!.freq >= RARE_MORE, "частота ${q(b.word)} ${more(b.freq, exact.freq, RARE_MORE, " у «$typed»")}", name = "Редкое слово"))
                    }
                }
                shortDigit -> {
                    no("Цифра", "$digitText: слова нет")
                    val almost = if (lang == Lang.EN) EnShortDigit.almost(typed, dict::spellings) else ShortDigit.almost(typed, dict::spellings)
                    for (e in almost) {
                        val w = e.word.lowercase()
                        no("Цифра", when {
                            lang == Lang.EN && w.length == 2 -> "«${e.word}»: нет в списке коротких слов"
                            e.notAWord || e.word != w -> "«${e.word}»: имя или сокращение"
                            e.freq < digitMin(w) -> "«$w»: ${need(e.freq, digitMin(w))}"
                            else -> "«$w»: это сокращение"
                        })
                    }
                }
                twoResult != null -> {
                    // Клавиша не рядом с касанием — не вариант.
                    val all = twoResult.options.filter { it.cost < TouchKeys.NO }
                    val inside = all.filter { it.cost <= it.limit }
                    /** Каждое невыполненное условие слова — своей строкой. */
                    fun twoLines(b: TwoOption) {
                        if (b.cost > b.limit) no("Две буквы", "${q(b.word)}: сходство ${100 - b.cost}, ${if (b.row) "через ряд " else ""}нужно от ${100 - b.limit}")
                        if (!b.listed) no("Две буквы", "${q(b.word)}: нет в списке частых слов из двух букв")
                    }
                    // Лучшее по итогу слово таблицы — всегда с причиной.
                    val top = rows.getOrNull(1)?.let { r -> all.firstOrNull { matchCase(it.word, typed) == r.option.word } }
                    when {
                        all.isEmpty() -> no("Две буквы", "на соседних клавишах слов из двух букв нет")
                        inside.isEmpty() -> listOfNotNull(top, all.firstOrNull { it.listed } ?: all.first()).distinct().forEach { twoLines(it) }
                        inside.size > 1 && inside[1].cost - inside[0].cost < twoResult.margin ->
                            no("Две буквы", "сходство ${q(inside[0].word)} ${100 - inside[0].cost} и ${q(inside[1].word)} ${100 - inside[1].cost}: разница ${inside[1].cost - inside[0].cost}, нужно от ${twoResult.margin}")
                        else -> no("Две буквы", "${q(inside[0].word)}: нет в списке частых слов из двух букв")
                    }
                    if (top != null && why.none { it.text.contains(q(top.word)) }) line(rows[1].option)
                }
                !plain -> {
                    if (letterN > 1 && typed.filter { it.isLetter() }.all { it.isUpperCase() }) no("Заглавные", "все буквы заглавные: это сокращение")
                    else no("Длина", "букв $letterN: слова короче 3 букв не меняются")
                }
                else -> {
                    // Деления: почему ни одно не поставлено.
                    for (k in listOf(From.SPLIT, From.ALMOST, From.SPACE, From.WORDS)) for (o in options) if (from[o] == k) line(o)
                    if (spaceAny == null && wordsAll == null) typed.indices.firstOrNull { i -> model.zone.getOrNull(i) == SpaceZone.Where.UPPER && i in 2..typed.length - 3 &&
                            spaceUsable(typed.substring(0, i)) && spaceUsable(typed.substring(i + 1)) }?.let { i ->
                        no("Пробел", "«${typed.substring(0, i)} ${typed.substring(i + 1)}»: «${lower[i]}» нажата в верхней половине, это буква")
                    }
                    val top = near.maxWithOrNull(better)
                    if (top == null) {
                        if (digits > 0) no("Цифра", "$digitText: слова нет")
                        no("Сходство", "слов со сходством от ${100 - t.nearDp} нет")
                    }
                    for (c in listOfNotNull(top, unknownBest).distinctBy { it.word }) { limits(c); limited.add(c.word) }
                    // Оба порога пройдены, но слово редкое и уступило.
                    if (top != null && unknownBest != null && top.word != unknownBest.word && top.distance <= autoMax && score(top) >= scoreMin)
                        options.firstOrNull { it.word == matchCase(top.word, typed) }?.let { line(it) }
                    // Соседний ряд — только если слово там было («через ряд слов нет» к слову не относится).
                    row?.let { r ->
                        when (r.kind) {
                            "MANY" -> no("Соседний ряд", (if (r.words.size == 2) "подходят два слова, " else "подходят несколько слов: ") + r.words.joinToString(if (r.words.size == 2) " и " else ", ") { q(it) })
                            "RIVAL" -> no("Соседний ряд", "рядом в том же ряду есть ${r.words.joinToString(", ") { q(it) }}")
                            "RARE" -> no("Соседний ряд", "${q(r.words.first())}: " + if (r.freq == null) "имя или сокращение" else need(r.freq, rowMin))
                        }
                    }
                }
            }
            for (o in rivals) if (limited.none { matchCase(it, typed) == o.word } && why.none { it.text.startsWith("«${o.word}»") }) line(o)
        }
        // Порядок строк: зелёные, жёлтые, красные.
        why.sortBy { if (!it.ok) 2 else if (it.rule) 1 else 0 }
        // «Почему нет» для экспорта; отброшенные правилами варианты и похожее слово видны, даже если итог низкий.
        val far = options.firstOrNull { from[it] == From.SIMILAR }
        val pinned = options.filter { from[it] in REJECTED && it.word != auto }.sortedByDescending { it.total }.take(if (far == null) 3 else 2) + listOfNotNull(far)
        val table = Explanation.Table(options.map { o -> o.copy(why = if (o.word == auto) DebugTable.PUT else lost(o)?.cell ?: UNEXPLAINED, pinned = o in pinned) },
            typedOption.copy(why = if (auto == null) DebugTable.TYPED else lost(typedOption)?.cell), typedInDict)
        // Замены нет, а итог видимого слова прошёл порог: под таблицей всегда сказано, что его остановило.
        if (auto == null && !typedInDict && global() == null) for (r in DebugTable.rows(table, null).drop(1))
            if (r.option.total >= 100 + scoreMin && why.none { it.text.contains("«${r.option.word}»") }) options.firstOrNull { it.word == r.option.word }?.let { line(it) }
        val explanation = Explanation(typed, letters(typed, touches, model), candidates, exact?.freq, Explanation.Decision(auto, checks, finalRule, why), result, tuning = t.name, table = table)
        return result to explanation
    }

    /**
     * Только для отладки: похожее на [typed] слово, до которого обычный поиск не доходит, — одна буква на далёкой
     * клавише («кажтый» → «каждый»). Расстояние — от касания до нужной клавиши. Слова из [known] не повторяются;
     * редкие, имена и дальше [SIMILAR_DP] — не берутся. null — такого слова нет.
     */
    private fun similar(typed: String, touches: List<Touch?>?, known: List<Explanation.Option>): WordDict.Correction? {
        val lower = typed.lowercase()
        val rects = keys()
        val hits = touches?.takeIf { it.size == typed.length }
        val have = known.map { it.word.lowercase() }.toSet()
        val found = ArrayList<WordDict.Correction>()
        for (i in lower.indices) {
            val own = rects.of(TouchKeys.base(lower[i])) ?: continue
            val hit = hits?.get(i)?.hit
            for ((ch, key) in rects.keys) {
                if (!ch.isLetter() || ch == lower[i]) continue
                val dp = Math.round(rects.distance(key, hit?.x ?: own.centerX, hit?.y ?: own.centerY))
                if (dp > SIMILAR_DP) continue
                val w = lower.replaceRange(i, i + 1, ch.toString())
                if (w in have) continue
                val f = dict.spellings(w).filter { it.word == w && !it.notAWord && !it.offensive }.maxOfOrNull { it.freq } ?: continue
                if (f > RARE_FREQ) found.add(WordDict.Correction(w, f, dp))
            }
        }
        return found.maxWithOrNull(compareBy<WordDict.Correction> { weighted(it.freq) - it.distance }.thenBy { it.freq })
    }

    /** «1 раз», «3 раза», «5 раз». */
    private fun times(n: Int) = when {
        n % 10 in 2..4 && n % 100 !in 12..14 -> "раза"
        else -> "раз"
    }

    /** Списки букв по касаниям (касания — только если известны для всего слова). */
    private fun letters(typed: String, touches: List<Touch?>?, model: TouchKeys): List<Explanation.Letter> {
        val all = touches?.takeIf { it.size == typed.length }
        // Пробел рядом — соседом «␣» с ценой (dp от касания до клавиши пробела), по порядку dp вместе с
        // буквами (сборка 333): «и 0 · ␣ 10 · т 19»; при равной цене буква раньше. Порядок букв — как был.
        return typed.lowercase().mapIndexed { i, c ->
            val s = model.space.getOrNull(i) ?: TouchKeys.NO
            val list = model.lists[i]
            val keys = if (s > model.tuning.reachDp) list else {
                val at = list.indexOfFirst { it.dp > s }.let { if (it < 0) list.size else it }
                list.take(at) + KeyCost(SpaceFix.MARK, s) + list.drop(at)
            }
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
    /** Итог правила «клавиша соседнего ряда» ([RuRowFix], [EnRowFix]) для подсказок и отладки. */
    /** Итог деления слитных слов ([RuSplit], [EnSplit]); [strong] — обе части очень частые или по списку. */
    private class SplitDecision(val text: String?, val a: String, val b: String, val freqA: Int, val freqB: Int, val one: Boolean,
                                val why: String, val strong: Boolean, val typoFreq: Int, val less: Int, val link: Boolean, val rivalRare: Int,
                                val almost: SplitAlmost? = null)

    /** Деление, части которого не прошли условия ([RuSplit.Almost], [EnSplit.Almost]). */
    private class SplitAlmost(val a: String, val b: String, val freqA: Int, val freqB: Int, val stop: String?)

    private class RowDecision(val word: String?, val text: String, val short: String, val kind: String, val words: List<String>, val freq: Int?)

    private class TwoLetter(val word: String?, val fix: Boolean, val text: String, val short: String, val hints: List<String>, val maxDp: Int, val maxDpRow: Int,
                            val options: List<TwoOption>, val margin: Int)

    /** Слово двухбуквенного правила: [cost] — касания, [limit] — порог, [row] — соседний ряд, [listed] — в списке частых. */
    private class TwoOption(val word: String, val cost: Int, val limit: Int, val row: Boolean, val freq: Int, val listed: Boolean)

    /** Каким правилом найдено слово таблицы отладки. */
    private enum class From { SPACE, OTHER, WORDS, SPLIT, TWO, APOSTROPHE, CASE, DIGIT, NEAR, ROW, ALMOST, SIMILAR }

    /** Лучшее — в середине, второе — слева, третье — справа. */
    /** Где касание у пробела для строки «правило»: в зоне — «нижняя половина буквы», иначе [dp]. */
    private fun spaceWhere(zone: Boolean, dp: String): String = if (zone) "нижняя половина буквы" else dp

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
        /** Похожее слово для отладки ([similar]): дальше этого, dp, — уже не похожее (сходство было бы ниже 0). */
        private const val SIMILAR_DP = 99
        /** Слово в короткой причине — не длиннее стольких знаков. */
        private const val CELL_WORD = 10
        /** Варианты, которые отбросило правило: видны в таблице отладки при любом итоге. */
        private val REJECTED = setOf(From.SPACE, From.OTHER, From.WORDS, From.SPLIT, From.ALMOST, From.APOSTROPHE, From.CASE)
        /** Причина не найдена: такой строки быть не должно (проверяет тест). */
        const val UNEXPLAINED = "причина не описана"
        /** Последняя буква — соседняя клавиша нужной: замена дешевле на столько, dp. */
        const val LAST_NEIGHBOUR = 6

        /** Регистр набранного: начато с заглавной — подсказка с заглавной; имена в словаре остаются с заглавной. */
        fun matchCase(word: String, typed: String): String {
            if (typed.isEmpty() || word.isEmpty()) return word
            return if (typed[0].isUpperCase()) word.replaceFirstChar { it.uppercaseChar() } else word
        }
    }
}
