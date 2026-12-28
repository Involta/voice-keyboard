package com.involta.voice.words

import com.involta.voice.keys.Lang

/**
 * Выученное клавиатурой по исправлениям пользователя (один язык): пары «набрал → итог» и «мои»
 * слова со счётчиками, запрещённые пары. Не больше [capacity] записей: лишние вытесняются —
 * сначала самые редкие, среди них самые старые. Потокобезопасно (подсказки считаются в фоне).
 */
class Learned(
    text: String? = null,
    private val capacity: Int = CAPACITY,
    /** Язык хранилища (сборка 330): RU и EN — раздельные записи и правила ([rules]). */
    val lang: Lang = Lang.RU,
    /** Часы для времени записей (мс): общий список RU и EN по одному времени. null — счётчик событий (тесты). */
    private val now: (() -> Long)? = null,
) {
    /** Правила языка: отмен до запрета, подтверждений, очки сигналов, бонус. */
    val rules: Rules = rules(lang)
    /**
     * Пара [typed] → [word]; «моё» слово — [word] пустое. Слова — строчными. [undos] — отмены
     * замены подряд (без принятия между ними): на [UNDOS_TO_FORBID]-й пара запрещается.
     */
    data class Item(val typed: String, val word: String, val count: Int, val forbidden: Boolean, val time: Long, val undos: Int = 0,
                    /** Как показать на экране (регистр набранного и итога, EN: «I'm», имена); пусто — как [typed] / [word]. */
                    val shownTyped: String = "", val shownWord: String = "") {
        val own: Boolean get() = word.isEmpty()
        /** Набранное для экрана — в своём регистре. */
        val typedText: String get() = shownTyped.ifEmpty { typed }
        /** Итог для экрана — в своём регистре. */
        val wordText: String get() = shownWord.ifEmpty { word }
        /** Строка для экрана и отладки. */
        val label: String get() = when {
            own -> "моё: $typed ×$count"
            forbidden -> "запрещено: $typed → $word"
            undos > 0 -> "отменено $undos из $UNDOS_TO_FORBID: $typed → $word"
            else -> "выучено: $typed → $word ×$count (+${bonusFor(count)})"
        }
    }

    /**
     * Строка экрана «Исправления» (сборка 329). [blocked] — набранное [item].typed заблокировано: есть
     * запрещённая пара с ним; запрещённые пары и «моё» с тем же словом — одна строка, время — самой новой записи.
     */
    data class Row(val item: Item, val blocked: Boolean, val lang: Lang = Lang.RU) {
        val typed: String get() = item.typed
        val time: Long get() = item.time
    }

    private val items = LinkedHashMap<String, Item>()
    /** Растёт при каждом изменении: сохранять, только если изменилось. */
    @Volatile var changes = 0
        private set
    /** Время для «старше»: монотонный счётчик событий, если часы не переданы. */
    private var clock = 0L

    init {
        text?.lineSequence()?.forEach { line ->
            val p = line.split('\t')
            // Шестое поле — отмены; у записей прошлых версий его нет (0). Седьмое и восьмое (сборка 330) —
            // набранное и итог в своём регистре для экрана; у прежних записей их нет.
            if (p.size == 5 || p.size == 6 || p.size == 8) {
                val count = p[2].toIntOrNull() ?: return@forEach
                val time = p[4].toLongOrNull() ?: return@forEach
                val undos = if (p.size >= 6) p[5].toIntOrNull() ?: 0 else 0
                val shownTyped = if (p.size == 8) p[6] else ""
                val shownWord = if (p.size == 8) p[7] else ""
                items[key(p[0], p[1])] = Item(p[0], p[1], count, p[3] == "1", time, undos, shownTyped, shownWord)
                if (time > clock) clock = time
            }
        }
    }

    @Synchronized
    fun serialize(): String = items.values.joinToString("\n") {
        // Отмены — шестым полем и только когда они есть: остальные строки — как в прошлых версиях.
        "${it.typed}\t${it.word}\t${it.count}\t${if (it.forbidden) 1 else 0}\t${it.time}" + when {
            it.shownTyped.isNotEmpty() || it.shownWord.isNotEmpty() -> "\t${it.undos}\t${it.shownTyped}\t${it.shownWord}"
            it.undos > 0 -> "\t${it.undos}"
            else -> ""
        }
    }

    @Synchronized
    fun items(): List<Item> = items.values.sortedWith(compareByDescending<Item> { it.time })

    val size: Int @Synchronized get() = items.size

    /** Строки экрана, новые сверху: заблокированное слово — одной строкой ([Row]). */
    @Synchronized
    fun rows(): List<Row> {
        val blockedWords = items.values.filter { it.forbidden }.map { it.typed }.toSet()
        val out = ArrayList<Row>()
        for (w in blockedWords) {
            val all = items.values.filter { it.typed == w }
            val newest = all.maxBy { it.time }
            out.add(Row(Item(w, "", 0, true, newest.time, shownTyped = newest.shownTyped), true, lang))
        }
        // Сборка 331: все прочие записи заблокированного слова («уакидела → увидела») — скрыты в его строке.
        for (i in items.values) if (i.typed !in blockedWords) out.add(Row(i, false, lang))
        return out.sortedByDescending { it.time }
    }

    /** Удалить строку: у заблокированного слова — все его запрещённые пары и «моё» (запрет снят). */
    @Synchronized
    fun remove(row: Row) { if (row.blocked) unblock(row.typed, all = true) else remove(row.item) }

    /**
     * Снять запрет со слова [typed]: убрать его запрещённые пары и запись «моё»; [all] — и прочие пары
     * этого слова, скрытые в строке запрета (удаление строки, сборка 331).
     */
    @Synchronized
    fun unblock(typed: String, all: Boolean = false) {
        val t = typed.lowercase()
        if (items.entries.removeIf { it.value.typed == t && (all || it.value.forbidden || it.value.own) }) changes++
    }

    // ---- события ----

    /**
     * Выбрал [word] в подсказках вместо набранного [typed]: +[PICK]. У заблокированного слова запрет
     * снимается полностью (сборка 329): его запрещённые пары и «моё» убираются.
     */
    @Synchronized
    fun picked(typed: String, word: String) {
        if (blocked(typed)) unblock(typed)
        add(typed, word, rules.pick, forbidden = false)
    }

    /** Автозамена [typed] → [word] прошла, и её не тронули: +[WEAK]; счётчик отмен — заново. */
    @Synchronized
    fun kept(typed: String, word: String) {
        if (pair(typed, word)?.forbidden == true) return
        add(typed, word, rules.weak, forbidden = false)
    }

    /**
     * Отменил автозамену [typed] → [word]. Первая отмена — только счёт (пара не запрещена, очки
     * пары — заново); [UNDOS_TO_FORBID]-я подряд (без принятия замены между ними) — пара
     * запрещена. true — пара запрещена (теперь или раньше).
     */
    @Synchronized
    fun undone(typed: String, word: String): Boolean {
        val k = key(typed, word)
        val old = items.remove(k)
        val undos = if (old?.forbidden == true) rules.undosToForbid else (old?.undos ?: 0) + 1
        val forbidden = undos >= rules.undosToForbid
        items[k] = Item(typed.lowercase(), word.lowercase(), 0, forbidden, tick(), if (forbidden) 0 else undos, shown(typed), shown(word))
        changes++
        evict()
        return forbidden
    }

    /** Отменил автозамену и оставил набранное [word]: +[PICK] «моему» слову. */
    @Synchronized
    fun keptTyped(word: String) = add(word, "", rules.pick, forbidden = false)

    /** Отправил вводом слово [word] не из словаря, автозамена его не трогала: +[WEAK]. */
    @Synchronized
    fun sent(word: String) = add(word, "", rules.weak, forbidden = false)

    @Synchronized
    fun remove(item: Item) { if (items.remove(key(item.typed, item.word)) != null) changes++ }

    @Synchronized
    fun clear() { items.clear(); changes++ }

    // ---- влияние на выбор ----

    @Synchronized
    fun pair(typed: String, word: String): Item? = items[key(typed, word)]

    /** Бонус кандидату [word] при наборе [typed], dp: от [MIN_COUNT] подтверждений, до [MAX_BONUS]. */
    fun bonus(typed: String, word: String): Int = pair(typed, word)?.takeIf { !it.forbidden }?.let { rules.bonus(it.count) } ?: 0

    /** Замена [typed] → [word] запрещена (пробел её не делает, вариант — только в подсказках). */
    fun forbidden(typed: String, word: String): Boolean = pair(typed, word)?.forbidden == true

    /**
     * Набранное [typed] заблокировано (сборка 329): у него есть запрещённая пара — оно не исправляется
     * ни на что (варианты — только в подсказках), даже если записи «моё» нет.
     */
    @Synchronized
    fun blocked(typed: String): Boolean {
        val t = typed.lowercase()
        return items.values.any { it.forbidden && it.typed == t }
    }

    /** Запрещённые замены набранного [typed] (в своём регистре), новые первыми: у заблокированного слова — в подсказках. */
    @Synchronized
    fun forbiddenWords(typed: String): List<String> {
        val t = typed.lowercase()
        return items.values.filter { it.forbidden && it.typed == t }.sortedByDescending { it.time }.map { it.wordText }
    }

    /** «Мои» слова, набравшие [MIN_COUNT]: как слова личного словаря. */
    @Synchronized
    fun ownWords(): List<String> = items.values.filter { it.own && it.count >= rules.minCount }.map { it.typed }

    private fun add(typed: String, word: String, n: Int, forbidden: Boolean) {
        val k = key(typed, word)
        val old = items.remove(k)
        items[k] = Item(typed.lowercase(), word.lowercase(), (old?.takeIf { !it.forbidden }?.count ?: 0) + n, forbidden, tick(),
            shownTyped = shown(typed), shownWord = shown(word))
        changes++
        evict()
    }

    /**
     * Время новой записи: часы [now], но не меньше прошлой записи + 1 (записи прежних версий хранили
     * счётчик событий — они старше любой новой, порядок между ними сохраняется).
     */
    private fun tick(): Long { clock = maxOf(clock + 1, now?.invoke() ?: 0L); return clock }

    /** Регистр для экрана: в английском — как набрано / вставлено («I'm», «John»), в русском — не храним (как до 330). */
    private fun shown(w: String): String = if (lang == Lang.EN && w != w.lowercase()) w else ""

    /** Лишние — вон: сначала самые редкие (запрет — как [MIN_COUNT]), среди них самые старые. */
    private fun evict() {
        while (items.size > capacity) {
            val victim = items.entries.minWithOrNull(compareBy<Map.Entry<String, Item>> { weight(it.value) }.thenBy { it.value.time }) ?: return
            items.remove(victim.key)
        }
    }

    private fun weight(i: Item) = if (i.forbidden) rules.minCount else i.count

    private fun key(typed: String, word: String) = typed.lowercase() + "\t" + word.lowercase()

    companion object {
        /** Записей на язык. */
        const val CAPACITY = 2000
        /** Выбор в подсказках, отмена с оставленным словом — сильный сигнал. */
        const val PICK = 3
        /** Автозамена не тронута, слово отправлено вводом — слабый сигнал. */
        const val WEAK = 1
        /** Отмен одной и той же замены подряд, после которых пара запрещена. */
        const val UNDOS_TO_FORBID = 2
        /** Подтверждений, с которых выученное влияет на выбор. */
        const val MIN_COUNT = 3
        /** Бонус выученной пары: 2 dp за подтверждение, не больше. */
        const val MAX_BONUS = 10
        fun bonusFor(count: Int): Int = if (count < MIN_COUNT) 0 else minOf(MAX_BONUS, 2 * count)

        /**
         * Общий список экрана из хранилищ разных языков, новые сверху (сборка 330). Время — часы (мс);
         * записи до 330 хранили счётчик событий (малые числа) — они ниже новых, между собой — по порядку.
         */
        fun merged(stores: List<Learned>): List<Row> = stores.flatMap { it.rows() }.sortedByDescending { it.time }

        /** Английская раскладка (сборка 330): те же числа, свои константы. */
        const val EN_UNDOS_TO_FORBID = 2
        const val EN_MIN_COUNT = 3
        const val EN_PICK = 3
        const val EN_WEAK = 1
        const val EN_MAX_BONUS = 10

        val RU_RULES = Rules(UNDOS_TO_FORBID, MIN_COUNT, PICK, WEAK, MAX_BONUS)
        val EN_RULES = Rules(EN_UNDOS_TO_FORBID, EN_MIN_COUNT, EN_PICK, EN_WEAK, EN_MAX_BONUS)
        fun rules(lang: Lang): Rules = if (lang == Lang.EN) EN_RULES else RU_RULES

        /** Где учимся: раскладка с обучением, обычное поле с подсказками и автозаменой (не пароль, не адрес, не почта). */
        fun allowed(lang: Lang, field: SuggestionRow.Field): Boolean = when (lang) {
            Lang.RU -> allowedRu(field)
            Lang.EN -> allowedEn(field)
        }

        /** Русская раскладка. */
        fun allowedRu(field: SuggestionRow.Field): Boolean =
            SuggestionRow.allowed(true, Lang.RU, field) && SuggestionRow.autocorrectAllowed(field) && !field.password

        /** Английская раскладка (сборка 330): те же условия поля. */
        fun allowedEn(field: SuggestionRow.Field): Boolean =
            SuggestionRow.allowed(true, Lang.EN, field) && SuggestionRow.autocorrectAllowed(field) && !field.password
    }

    /** Числа обучения одного языка. */
    data class Rules(val undosToForbid: Int, val minCount: Int, val pick: Int, val weak: Int, val maxBonus: Int) {
        fun bonus(count: Int): Int = if (count < minCount) 0 else minOf(maxBonus, 2 * count)
    }
}

/**
 * События ввода → [Learned]. Автозамена подтверждается, когда пользователь пошёл дальше
 * (следующее слово, ввод, ушёл из поля); отменённая — запрещается, и тогда следующее
 * решение по тому же слову — «оставил набранное» или «выбрал другое».
 */
class Learner private constructor(private val single: (() -> Learned?)?, private val byLang: ((Lang) -> Learned?)?) {
    /** Одно хранилище на все раскладки (тесты). */
    constructor(store: () -> Learned?) : this(store, null)

    companion object {
        /** Своё хранилище у каждой раскладки (сборка 330): RU и EN не влияют друг на друга. */
        fun byLang(store: (Lang) -> Learned?) = Learner(null, store)
    }

    /** Автозамена, которую ещё могут отменить. */
    private var pending: Pair<String, String>? = null
    /** Набранное, возвращённое отменой: ждёт, что с ним сделают. */
    private var restored: String? = null
    /** Слово, оставленное свайпом влево до пробела: отмена засчитается, когда его закончат как есть. */
    private data class Left(val typed: String, val word: String, val lang: Lang)
    private var left: Left? = null
    /** Раскладка последнего события: отмена и подтверждение идут в её хранилище (сборка 330). */
    private var lang: Lang = Lang.RU

    private fun store(): Learned? = byLang?.invoke(lang) ?: single?.invoke()

    /** Слово закончено ([how]) в поле [field] на раскладке [lang]. */
    fun finished(typed: String, inserted: String, how: SuggestLog.How, lang: Lang, field: SuggestionRow.Field) {
        val kept = left
        left = null
        if (typed.isEmpty() || !Learned.allowed(lang, field)) { pending = null; restored = null; return }
        confirm()
        if (lang != this.lang) restored = null
        this.lang = lang
        if (kept != null && how == SuggestLog.How.TYPED && kept.lang == lang && kept.typed == typed && inserted == typed) {
            restored = null
            count(kept)
            return
        }
        val l = store()
        val same = inserted.equals(typed, ignoreCase = true)
        when (how) {
            SuggestLog.How.AUTOCORRECT -> if (!same) pending = typed to inserted
            SuggestLog.How.PICKED -> if (!same) l?.picked(typed, inserted) else if (restored.equals(typed, ignoreCase = true)) l?.keptTyped(typed)
            SuggestLog.How.TYPED -> if (restored.equals(typed, ignoreCase = true)) l?.keptTyped(typed)
            SuggestLog.How.NEURAL -> {}
        }
        restored = null
    }

    /**
     * Отменил замену [typed] → [word] (вернул набранное). Первая отмена пары — только счёт
     * ([Learned.undone]): набранное «моим» не становится. Вторая — пара запрещена, набранное —
     * «моё» (как раньше после первой).
     */
    fun undone(typed: String, word: String, separatorKept: Boolean = false) {
        val p = pending
        pending = null
        if (p == null || !p.first.equals(typed, ignoreCase = true) || !p.second.equals(word, ignoreCase = true)) return
        val forbidden = store()?.undone(typed, word) ?: return
        if (!forbidden) { restored = null; return }
        // Свайп влево: разделитель остался, слово уже закончено — сразу «оставил набранное».
        if (separatorKept) { store()?.keptTyped(typed); restored = null } else restored = typed
    }

    /**
     * Свайп влево до пробела: [typed] оставлено, пробел поставил бы [word]. Считается отменой пары, когда
     * слово закончат ровно таким ([finished], [end]); дописали, стёрли или сняли отметку — [unkeep].
     */
    fun keep(typed: String, word: String, lang: Lang, field: SuggestionRow.Field) {
        left = if (Learned.allowed(lang, field)) Left(typed, word, lang) else null
    }

    fun unkeep() { left = null }

    /** Оставленное слово закончено: +1 отмена; запретили пару — слово «моё», как после второй отмены. */
    private fun count(k: Left) {
        lang = k.lang
        if (store()?.undone(k.typed, k.word) == true) store()?.keptTyped(k.typed)
    }

    /** Стал править заменённое слово — замена не подтверждена, но и не отменена. */
    fun edited() { pending = null }

    /** Ввод, отправка, ушёл из поля: последняя автозамена подтверждена. */
    fun end() {
        confirm()
        restored = null
        left?.let { count(it) }
        left = null
    }

    /** Отправил вводом [word] не из словаря, автозамена его не трогала. */
    fun sent(word: String, lang: Lang, field: SuggestionRow.Field) {
        if (word.length >= 2 && Learned.allowed(lang, field)) { if (lang != this.lang) { confirm(); this.lang = lang }; store()?.sent(word) }
    }

    private fun confirm() {
        pending?.let { (t, w) -> store()?.kept(t, w) }
        pending = null
    }
}
