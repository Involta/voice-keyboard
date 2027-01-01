package ru.voicelab.variants

/** Откуда вариант: личное исправление, термин, другая форма того же слова (словарь форм). */
enum class VariantKind { PERSONAL, TERM, FORM }

/**
 * Вариант замены для слов `words[fromWord..toWord]` (индексы включительно).
 * Фраза из двух слов заменяется целиком: тогда диапазон — два слова.
 */
data class Variant(val text: String, val fromWord: Int, val toWord: Int, val kind: VariantKind)

/** Термин и то, как его обычно слышит модель. */
data class Term(val text: String, val heard: List<String>)

/**
 * Словарь терминов: файл «словарь терминов» (`terms_dictionary-vN.txt`, с 323 — не в APK, его
 * скачивает мастер, см. [TermsFile]). Его же термины — hotwords движка.
 */
class TermDictionary(val terms: List<Term>) {

    val hotwords: List<String> get() = terms.map { it.text }

    private val keys: List<Pair<Term, List<String>>> = terms.map { t ->
        t to (listOf(t.text) + t.heard).map { key(it) }.filter { it.isNotEmpty() }.distinct()
    }

    /**
     * Термины, похожие на фразу (одно или два слова): после транслитерации в латиницу
     * совпадение точное или с отличием в 1–2 буквы. Ближайшие — первыми.
     */
    fun match(phrase: String): List<Term> = matchScored(phrase).map { it.first }

    /** То же, с числом отличающихся букв. */
    fun matchScored(phrase: String): List<Pair<Term, Int>> {
        val k = key(phrase)
        if (k.isEmpty()) return emptyList()
        // Допуск — по длине более короткого ключа пары: до 3 букв — только точно,
        // до 6 — одна буква, длиннее — две. Иначе короткие ключи аббревиатур
        // совпадают почти с любым коротким словом.
        return keys.mapNotNull { (term, termKeys) ->
            val best = termKeys.mapNotNull { tk ->
                val shorter = minOf(k.length, tk.length)
                val allowed = when {
                    shorter <= 3 -> 0
                    shorter <= 6 -> 1
                    else -> 2
                }
                levenshtein(k, tk).takeIf { it <= allowed }
            }.minOrNull()
            if (best != null) term to best else null
        }.sortedBy { it.second }
    }

    companion object {
        /** Формат: `Термин: как слышит, как слышит`; `#` — комментарий. */
        fun parse(text: String): TermDictionary = TermDictionary(
            text.removePrefix("\uFEFF").lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .mapNotNull { line ->
                    val i = line.indexOf(':')
                    if (i <= 0) return@mapNotNull null
                    val term = line.substring(0, i).trim()
                    val heard = line.substring(i + 1).split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    Term(term, heard)
                }.toList()
        )

        /** Пустой словарь: файл терминов ещё не скачан. */
        val EMPTY = TermDictionary(emptyList())

        /** Ключ сравнения: нижний регистр, латиница, только буквы и цифры. */
        fun key(s: String): String {
            val sb = StringBuilder()
            for (c in s.lowercase()) {
                val t = TRANSLIT[c]
                when {
                    t != null -> sb.append(t)
                    c in 'a'..'z' || c in '0'..'9' -> sb.append(c)
                }
            }
            return sb.toString()
        }

        private val TRANSLIT: Map<Char, String> = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "e",
            'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i", 'к' to "k", 'л' to "l", 'м' to "m",
            'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'у' to "u",
            'ф' to "f", 'х' to "h", 'ц' to "c", 'ч' to "ch", 'ш' to "sh", 'щ' to "sch", 'ъ' to "",
            'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya"
        )

        fun levenshtein(a: String, b: String): Int {
            if (a == b) return 0
            var prev = IntArray(b.length + 1) { it }
            var cur = IntArray(b.length + 1)
            for (i in 1..a.length) {
                cur[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                }
                val t = prev; prev = cur; cur = t
            }
            return prev[b.length]
        }
    }
}

/** Где хранятся личные исправления (на телефоне — SharedPreferences). */
interface CorrectionStore {
    fun load(): String?
    fun save(data: String)
}

class MemoryCorrectionStore(private var data: String? = null) : CorrectionStore {
    override fun load(): String? = data
    override fun save(data: String) { this.data = data }
}

/** Личные исправления «было → стало»; чаще выбранное — первым. */
class PersonalCorrections(private val store: CorrectionStore) {

    // было (нижний регистр) → (стало → сколько раз выбрано)
    private val map: MutableMap<String, MutableMap<String, Int>> = linkedMapOf()

    init {
        store.load()?.lineSequence()?.forEach { line ->
            val p = line.split('\t')
            if (p.size == 3) {
                map.getOrPut(p[0]) { linkedMapOf() }[p[1]] = p[2].toIntOrNull() ?: 1
            }
        }
    }

    val size: Int get() = map.values.sumOf { it.size }

    fun lookup(original: String): List<String> =
        map[norm(original)]?.entries?.sortedByDescending { it.value }?.map { it.key } ?: emptyList()

    fun remember(original: String, replacement: String) {
        val from = norm(original)
        val to = replacement.trim()
        if (from.isEmpty() || to.isEmpty() || from == to.lowercase() && to == original.trim()) return
        val m = map.getOrPut(from) { linkedMapOf() }
        m[to] = (m[to] ?: 0) + 1
        store.save(serialize())
    }

    /** Отменённый выбор не должен поднимать подсказку выше прежних исправлений. */
    fun undoChoice(original: String, replacement: String) {
        val from = norm(original)
        val values = map[from] ?: return
        val to = replacement.trim()
        val count = values[to] ?: return
        if (count > 1) values[to] = count - 1 else values.remove(to)
        if (values.isEmpty()) map.remove(from)
        store.save(serialize())
    }

    private fun serialize(): String = buildString {
        for ((from, m) in map) for ((to, n) in m) {
            append(from).append('\t').append(to.replace('\t', ' ').replace('\n', ' ')).append('\t').append(n).append('\n')
        }
    }

    private fun norm(s: String) = s.trim().lowercase().replace('\t', ' ').replace('\n', ' ')
}

/**
 * Варианты для слова `words[index]`: не больше [max], порядок — личные исправления,
 * термины. Учитываются и фразы из двух слов (с соседом слева или справа).
 */
class VariantEngine(
    /** Словарь терминов на момент вызова: файл может появиться после старта ([TermsFile]). */
    private val termsOf: () -> TermDictionary,
    val personal: PersonalCorrections
) {
    constructor(terms: TermDictionary, personal: PersonalCorrections) : this({ terms }, personal)

    val terms: TermDictionary get() = termsOf()

    fun variants(words: List<String>, index: Int, max: Int = 5): List<Variant> {
        if (index !in words.indices) return emptyList()
        val ranges = buildList {
            add(index to index)
            if (index + 1 < words.size) add(index to index + 1)
            if (index > 0) add(index - 1 to index)
        }
        fun textOf(r: Pair<Int, Int>) = words.subList(r.first, r.second + 1).joinToString(" ")

        val out = ArrayList<Variant>()
        fun add(v: Variant) {
            if (out.size >= max) return
            if (v.text == textOf(v.fromWord to v.toWord)) return
            if (out.any { it.text == v.text && it.fromWord == v.fromWord && it.toWord == v.toWord }) return
            out.add(v)
        }

        for (r in ranges) for (t in personal.lookup(textOf(r))) {
            add(Variant(t, r.first, r.second, VariantKind.PERSONAL))
        }
        // Термины: ближайшие первыми; при равенстве — фраза из двух слов (она точнее).
        val terms = terms
        ranges.flatMap { r -> terms.matchScored(textOf(r)).map { Triple(r, it.first, it.second) } }
            .sortedWith(compareBy({ it.third }, { -(it.first.second - it.first.first) }))
            .forEach { (r, t, _) -> add(Variant(t.text, r.first, r.second, VariantKind.TERM)) }
        return out
    }
}

