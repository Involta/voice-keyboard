package com.involta.voice.words

import com.involta.voice.keys.Lang

/**
 * Выученное клавиатурой по исправлениям пользователя (один язык): пары «набрал → итог» и «мои»
 * слова со счётчиками, запрещённые пары. Не больше [capacity] записей: лишние вытесняются —
 * сначала самые редкие, среди них самые старые. Потокобезопасно (подсказки считаются в фоне).
 */
class Learned(text: String? = null, private val capacity: Int = CAPACITY) {
    /**
     * Пара [typed] → [word]; «моё» слово — [word] пустое. Слова — строчными. [undos] — отмены
     * замены подряд (без принятия между ними): на [UNDOS_TO_FORBID]-й пара запрещается.
     */
    data class Item(val typed: String, val word: String, val count: Int, val forbidden: Boolean, val time: Long, val undos: Int = 0) {
        val own: Boolean get() = word.isEmpty()
        /** Строка для экрана и отладки. */
        val label: String get() = when {
            own -> "моё: $typed ×$count"
            forbidden -> "запрещено: $typed → $word"
            undos > 0 -> "отменено $undos из $UNDOS_TO_FORBID: $typed → $word"
            else -> "выучено: $typed → $word ×$count (+${bonusFor(count)})"
        }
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
            // Шестое поле — отмены; у записей прошлых версий его нет (0).
            if (p.size == 5 || p.size == 6) {
                val count = p[2].toIntOrNull() ?: return@forEach
                val time = p[4].toLongOrNull() ?: return@forEach
                val undos = if (p.size == 6) p[5].toIntOrNull() ?: 0 else 0
                items[key(p[0], p[1])] = Item(p[0], p[1], count, p[3] == "1", time, undos)
                if (time > clock) clock = time
            }
        }
    }

    @Synchronized
    fun serialize(): String = items.values.joinToString("\n") {
        // Отмены — шестым полем и только когда они есть: остальные строки — как в прошлых версиях.
        "${it.typed}\t${it.word}\t${it.count}\t${if (it.forbidden) 1 else 0}\t${it.time}" + if (it.undos > 0) "\t${it.undos}" else ""
    }

    @Synchronized
    fun items(): List<Item> = items.values.sortedWith(compareByDescending<Item> { it.time })

    val size: Int @Synchronized get() = items.size

    // ---- события ----

    /** Выбрал [word] в подсказках вместо набранного [typed]: +[PICK]; запрет пары снимается. */
    @Synchronized
    fun picked(typed: String, word: String) = add(typed, word, PICK, forbidden = false)

    /** Автозамена [typed] → [word] прошла, и её не тронули: +[WEAK]; счётчик отмен — заново. */
    @Synchronized
    fun kept(typed: String, word: String) {
        if (pair(typed, word)?.forbidden == true) return
        add(typed, word, WEAK, forbidden = false)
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
        val undos = if (old?.forbidden == true) UNDOS_TO_FORBID else (old?.undos ?: 0) + 1
        val forbidden = undos >= UNDOS_TO_FORBID
        items[k] = Item(typed.lowercase(), word.lowercase(), 0, forbidden, ++clock, if (forbidden) 0 else undos)
        changes++
        evict()
        return forbidden
    }

    /** Отменил автозамену и оставил набранное [word]: +[PICK] «моему» слову. */
    @Synchronized
    fun keptTyped(word: String) = add(word, "", PICK, forbidden = false)

    /** Отправил вводом слово [word] не из словаря, автозамена его не трогала: +[WEAK]. */
    @Synchronized
    fun sent(word: String) = add(word, "", WEAK, forbidden = false)

    @Synchronized
    fun remove(item: Item) { if (items.remove(key(item.typed, item.word)) != null) changes++ }

    @Synchronized
    fun clear() { items.clear(); changes++ }

    // ---- влияние на выбор ----

    @Synchronized
    fun pair(typed: String, word: String): Item? = items[key(typed, word)]

    /** Бонус кандидату [word] при наборе [typed], dp: от [MIN_COUNT] подтверждений, до [MAX_BONUS]. */
    fun bonus(typed: String, word: String): Int = pair(typed, word)?.takeIf { !it.forbidden }?.let { bonusFor(it.count) } ?: 0

    /** Замена [typed] → [word] запрещена (пробел её не делает, вариант — только в подсказках). */
    fun forbidden(typed: String, word: String): Boolean = pair(typed, word)?.forbidden == true

    /** «Мои» слова, набравшие [MIN_COUNT]: как слова личного словаря. */
    @Synchronized
    fun ownWords(): List<String> = items.values.filter { it.own && it.count >= MIN_COUNT }.map { it.typed }

    private fun add(typed: String, word: String, n: Int, forbidden: Boolean) {
        val k = key(typed, word)
        val old = items.remove(k)
        items[k] = Item(typed.lowercase(), word.lowercase(), (old?.takeIf { !it.forbidden }?.count ?: 0) + n, forbidden, ++clock)
        changes++
        evict()
    }

    /** Лишние — вон: сначала самые редкие (запрет — как [MIN_COUNT]), среди них самые старые. */
    private fun evict() {
        while (items.size > capacity) {
            val victim = items.entries.minWithOrNull(compareBy<Map.Entry<String, Item>> { weight(it.value) }.thenBy { it.value.time }) ?: return
            items.remove(victim.key)
        }
    }

    private fun weight(i: Item) = if (i.forbidden) MIN_COUNT else i.count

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

        /** Где учимся: русская раскладка, обычное поле с подсказками и автозаменой (не пароль, не адрес, не почта). */
        fun allowed(lang: Lang, field: SuggestionRow.Field): Boolean =
            lang == Lang.RU && SuggestionRow.allowed(true, lang, field) && SuggestionRow.autocorrectAllowed(field) && !field.password
    }
}

/**
 * События ввода → [Learned]. Автозамена подтверждается, когда пользователь пошёл дальше
 * (следующее слово, ввод, ушёл из поля); отменённая — запрещается, и тогда следующее
 * решение по тому же слову — «оставил набранное» или «выбрал другое».
 */
class Learner(private val store: () -> Learned?) {
    /** Автозамена, которую ещё могут отменить. */
    private var pending: Pair<String, String>? = null
    /** Набранное, возвращённое отменой: ждёт, что с ним сделают. */
    private var restored: String? = null

    /** Слово закончено ([how]) в поле [field] на раскладке [lang]. */
    fun finished(typed: String, inserted: String, how: SuggestLog.How, lang: Lang, field: SuggestionRow.Field) {
        if (typed.isEmpty() || !Learned.allowed(lang, field)) { pending = null; restored = null; return }
        confirm()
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

    /** Стал править заменённое слово — замена не подтверждена, но и не отменена. */
    fun edited() { pending = null }

    /** Ввод, отправка, ушёл из поля: последняя автозамена подтверждена. */
    fun end() { confirm(); restored = null }

    /** Отправил вводом [word] не из словаря, автозамена его не трогала. */
    fun sent(word: String, lang: Lang, field: SuggestionRow.Field) {
        if (word.length >= 2 && Learned.allowed(lang, field)) store()?.sent(word)
    }

    private fun confirm() {
        pending?.let { (t, w) -> store()?.kept(t, w) }
        pending = null
    }
}
