package ru.voicelab.variants

/**
 * «Исправил 2 раза → в hotwords». Пара «было → стало» (вариант на барабане или «Заменить»),
 * подтверждённая [threshold] раз, отправляет слово «стало» в личный список hotwords.
 * Отмена исправления (↶) сбрасывает счётчик пары. Список не больше [limit] слов; при
 * переполнении выпадает слово, которое дольше всех не использовалось (не подтверждалось).
 *
 * Слова, добавленные вручную в «Словаре» ([add]), лимитом выученных не вытесняются; их не
 * больше [manualLimit].
 *
 * Хранится в [store] строками: `P\tбыло\tстало\tсчётчик`, `W\tслово\tпоследнее использование`
 * `M\tслово` (добавлено вручную) и `X\tслово` (исключено: встроенное или системное слово,
 * удалённое в «Словаре», больше не используется).
 * «Время» — порядковый номер подтверждения (а не часы), чтобы порядок был однозначным.
 */
class LearnedHotwords(
    private val store: CorrectionStore,
    val threshold: Int = 2,
    val limit: Int = 200,
    val manualLimit: Int = 1000,
) {
    /** Итог добавления слова вручную. */
    enum class Add { OK, EMPTY, NOT_ONE_WORD, EXISTS, FULL }

    /** Добавленные вручную, в порядке добавления. */
    private val manual: MutableList<String> = mutableListOf()
    /** Исключённые слова (нижний регистр): встроенные и системные, удалённые пользователем. */
    private val excluded: MutableSet<String> = linkedSetOf()
    private val pairs: MutableMap<String, Int> = linkedMapOf()
    private val words: MutableMap<String, Long> = linkedMapOf()
    private var clock = 0L

    init {
        store.load()?.lineSequence()?.forEach { line ->
            val p = line.split('\t')
            when {
                p.size == 4 && p[0] == "P" -> pairs[key(p[1], p[2])] = p[3].toIntOrNull() ?: 0
                p.size == 2 && p[0] == "M" && p[1].isNotBlank() -> manual.add(p[1])
                p.size == 2 && p[0] == "X" && p[1].isNotBlank() -> excluded.add(p[1].lowercase())
                p.size == 3 && p[0] == "W" -> {
                    val t = p[2].toLongOrNull() ?: 0L
                    words[p[1]] = t
                    if (t > clock) clock = t
                }
            }
        }
    }

    /** Личный список для hotwords: выученные (давно не использованные — первыми) и добавленные вручную. */
    val list: List<String> @Synchronized get() = merge(words.entries.sortedBy { it.value }.map { it.key }, manual)

    /** Слова «Словаря»: выученные и добавленные вручную, по алфавиту, без дублей. */
    val dictionary: List<String> @Synchronized get() = list.sortedWith(String.CASE_INSENSITIVE_ORDER)

    /**
     * Все слова «Словаря» одним списком: встроенные [builtin], выученные, добавленные вручную и
     * системные [system] — без исключённых и без дублей (регистр не важен). Порядок — как для
     * hotwords; для экрана его сортирует [sortedForScreen].
     */
    @Synchronized fun all(builtin: List<String>, system: List<String>): List<String> {
        // Слово пользователя совпало со встроенным — одно, в написании пользователя (на месте встроенного).
        val mine = list.associateBy { it.trim().lowercase() }
        return merge(merge(builtin.map { mine[it.trim().lowercase()] ?: it }, list), system).filter { it.lowercase() !in excluded }
    }

    /** Исключено ли слово (удалено пользователем из встроенных или системных). */
    @Synchronized fun isExcluded(word: String): Boolean = word.trim().lowercase() in excluded

    /**
     * Добавить одно слово вручную (сразу в hotwords со следующей загрузки модели). [others] —
     * встроенные и системные слова: такое слово «уже есть», а исключённое — возвращается.
     */
    @Synchronized fun add(word: String, others: Collection<String> = emptyList()): Add {
        val w = word.trim()
        if (w.isEmpty()) return Add.EMPTY
        if (w.any { it.isWhitespace() }) return Add.NOT_ONE_WORD
        val key = w.lowercase()
        if (key in excluded) {
            excluded.remove(key)
            if (others.none { it.equals(w, ignoreCase = true) } && list.none { it.equals(w, ignoreCase = true) }) manual.add(w)
            store.save(serialize())
            return Add.OK
        }
        if (list.any { it.equals(w, ignoreCase = true) } || others.any { it.equals(w, ignoreCase = true) }) return Add.EXISTS
        if (manual.size >= manualLimit) return Add.FULL
        manual.add(w)
        store.save(serialize())
        return Add.OK
    }

    /**
     * Удалить слово из «Словаря»: выученное или ручное удаляется, встроенное или системное —
     * исключается (сам системный словарь не меняется). Больше не идёт в hotwords и подсказки.
     */
    @Synchronized fun delete(word: String) {
        val w = word.trim()
        if (w.isEmpty()) return
        remove(w)
        excluded.add(w.lowercase())
        store.save(serialize())
    }

    /** Удалить слово из «Словаря» (выученное или ручное): оно больше не идёт в hotwords. */
    @Synchronized fun remove(word: String): Boolean {
        val w = word.trim()
        val learnedKeys = words.keys.filter { it.equals(w, ignoreCase = true) }
        val removed = learnedKeys.isNotEmpty() || manual.any { it.equals(w, ignoreCase = true) }
        learnedKeys.forEach { words.remove(it) }
        manual.removeAll { it.equals(w, ignoreCase = true) }
        // Счётчики исправлений на это слово тоже сбрасываются — иначе одно исправление вернёт его.
        pairs.keys.removeAll { it.substringAfter('\t').equals(w, ignoreCase = true) }
        if (removed) store.save(serialize())
        return removed
    }

    @Synchronized fun count(original: String, replacement: String): Int = pairs[key(original, replacement)] ?: 0

    /**
     * Исправление подтверждено. true — слово только что попало в список (нужна перезагрузка
     * модели); если слово уже в списке, оно лишь отмечается как недавно использованное.
     */
    @Synchronized fun confirm(original: String, replacement: String): Boolean {
        val to = clean(replacement)
        if (clean(original).isEmpty() || to.isEmpty() || clean(original) == to) return false
        clock++
        val k = key(original, replacement)
        val n = (pairs[k] ?: 0) + 1
        pairs[k] = n
        var added = false
        if (words.containsKey(to) || manual.any { it.equals(to, ignoreCase = true) }) {
            words[to] = clock
        } else if (n >= threshold) {
            words[to] = clock
            added = true
            // Снова выучено — больше не исключено.
            excluded.remove(to.lowercase())
            while (words.size > limit) {
                val oldest = words.entries.minByOrNull { it.value }!!.key
                words.remove(oldest)
            }
        }
        store.save(serialize())
        return added
    }

    /** Исправление отменено (↶): счётчик пары сбрасывается. Слово, уже попавшее в список, остаётся. */
    @Synchronized fun reset(original: String, replacement: String) {
        if (pairs.remove(key(original, replacement)) != null) store.save(serialize())
    }

    private fun serialize(): String = buildString {
        for ((k, n) in pairs) append("P\t").append(k).append('\t').append(n).append('\n')
        for ((w, t) in words) append("W\t").append(w).append('\t').append(t).append('\n')
        for (w in manual) append("M\t").append(w).append('\n')
        for (w in excluded) append("X\t").append(w).append('\n')
    }

    private fun clean(s: String) = s.trim().replace('\t', ' ').replace('\n', ' ')
    private fun key(original: String, replacement: String) = clean(original).lowercase() + "\t" + clean(replacement)

    companion object {
        /** Для экрана: по алфавиту, регистр не важен. */
        fun sortedForScreen(words: List<String>): List<String> = words.sortedWith(String.CASE_INSENSITIVE_ORDER)

        /** Hotwords движка: термины словаря и личный список, без дублей (регистр не важен). */
        fun merge(terms: List<String>, learned: List<String>): List<String> {
            val seen = HashSet<String>()
            val out = ArrayList<String>(terms.size + learned.size)
            for (w in terms + learned) if (seen.add(w.trim().lowercase())) out.add(w.trim())
            return out
        }
    }
}
