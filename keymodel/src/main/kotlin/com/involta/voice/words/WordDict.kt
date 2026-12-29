package com.involta.voice.words

import java.nio.ByteBuffer

/**
 * Словарь подсказок в двоичном формате AOSP (версия 2, «v202»): префиксное дерево слов с
 * частотами (0–255, логарифмическая шкала) и списком следующих слов. Читается прямо из
 * [buf] (файл, отображённый в память), ничего не распаковывается: открытие мгновенное.
 *
 * Устройство (по открытому описанию формата):
 * - заголовок: магия 0x9BC13AFE, версия (2 байта), флаги (2 байта), размер заголовка (4 байта),
 *   дальше пары «ключ 0x1F значение 0x1F»;
 * - массив узлов: число узлов (1 байт или 2, если старший бит), затем узлы;
 * - узел: флаги (1 байт); символ (1 байт 0x20–0xFF или 3 байта, если первый < 0x20); при флаге
 *   «несколько символов» — ещё символы до 0x1F; при флаге «слово» — частота (1 байт); адрес
 *   массива детей (0–3 байта, смещение от начала поля вперёд); при флаге «сокращения» — блок
 *   с длиной в первых 2 байтах; при флаге «следующие слова» — записи: флаги (есть ещё, знак
 *   смещения, размер смещения 1–3, частота 4 бита) и смещение до узла слова.
 *
 * Широкие адреса (наше расширение, словарь v21 больше 16 МБ): флаг 0x4000 в поле флагов
 * заголовка — тогда код размера 3 у адреса детей и у смещения следующего слова значит 4 байта.
 */
class WordDict(private val buf: ByteBuffer) {
    /** Узел дерева: [text] — его символы, [freq] — частота, если это конец слова (иначе -1). */
    private class Node(
        val start: Int, val text: String, val freq: Int, val children: Int,
        val bigrams: Int, val notAWord: Boolean, val offensive: Boolean, val shortcuts: Boolean = false,
    ) {
        /** Можно предлагать: конец слова, не служебный и не помеченный как грубый. */
        val suggestable: Boolean get() = freq >= 0 && !notAWord && !offensive
        /**
         * Известно словарю (для [find]): «не слово» без сокращений — редкое имя или топоним
         * (v21), его не исправляют; «не слово» с сокращениями («втечение») — только источник сокращения.
         */
        val known: Boolean get() = freq >= 0 && !(notAWord && shortcuts)
    }

    private val root: Int
    /** Сколько байт значит код размера 3: 3 по AOSP, 4 при флаге широких адресов. */
    private val big: Int

    init {
        require(buf.getInt(0) == MAGIC) { "не словарь AOSP" }
        val version = buf.getShort(4).toInt() and 0xFFFF
        require(version == 202 || version == 2) { "версия словаря $version не поддерживается" }
        root = buf.getInt(8)
        big = if (buf.getShort(6).toInt() and H_WIDE_ADDRESSES != 0) 4 else 3
    }

    private fun u8(p: Int) = buf.get(p).toInt() and 0xFF
    private fun uN(p: Int, n: Int): Int { var v = 0; for (i in 0 until n) v = (v shl 8) or u8(p + i); return v }

    /** Узлы массива по адресу [p]. */
    private fun nodes(p0: Int): List<Node> {
        var p = p0
        var count = u8(p); p++
        if (count and 0x80 != 0) { count = ((count and 0x7F) shl 8) or u8(p); p++ }
        val out = ArrayList<Node>(count)
        val sb = StringBuilder()
        repeat(count) {
            val start = p
            val flags = u8(p); p++
            sb.setLength(0)
            p = readChar(p, sb)
            if (flags and F_MULTIPLE_CHARS != 0) {
                while (u8(p) != CHAR_END) p = readChar(p, sb)
                p++
            }
            var freq = -1
            if (flags and F_TERMINAL != 0) { freq = u8(p); p++ }
            val size = when (flags and F_CHILDREN_MASK) { 0x40 -> 1; 0x80 -> 2; 0xC0 -> big; else -> 0 }
            val children = if (size == 0) -1 else p + uN(p, size)
            p += size
            if (flags and F_SHORTCUTS != 0) p += uN(p, 2)
            var bigrams = -1
            if (flags and F_BIGRAMS != 0) {
                bigrams = p
                while (true) {
                    val bf = u8(p); p++
                    p += bigramSize(bf)
                    if (bf and 0x80 == 0) break
                }
            }
            out.add(Node(start, sb.toString(), freq, children, bigrams, flags and F_NOT_A_WORD != 0, flags and F_OFFENSIVE != 0, flags and F_SHORTCUTS != 0))
        }
        return out
    }

    private fun bigramSize(bf: Int): Int = ((bf and 0x30) shr 4).let { if (it == 3) big else it }

    private fun readChar(p: Int, sb: StringBuilder): Int {
        val b = u8(p)
        if (b < 0x20) {
            sb.appendCodePoint((b shl 16) or (u8(p + 1) shl 8) or u8(p + 2))
            return p + 3
        }
        sb.append(b.toChar())
        return p + 1
    }

    /** Слово словаря без учёта регистра: написание в словаре и частота (лучшее из совпадений). */
    fun find(word: String): Entry? {
        var best: Entry? = null
        for (e in spellings(word)) if (best == null || e.freq > best.freq) best = e
        return best
    }

    /** Все написания слова [word] в словаре без учёта регистра («i» и «I», «english» и «English»). */
    fun spellings(word: String): List<Entry> {
        if (word.isEmpty()) return emptyList()
        val out = ArrayList<Entry>(2)
        fun walk(p: Int, rest: String, prefix: String) {
            for (n in nodes(p)) {
                if (!rest.regionMatches(0, n.text, 0, n.text.length, ignoreCase = true)) continue
                val left = rest.substring(n.text.length)
                if (left.isEmpty()) {
                    if (n.known) out.add(Entry(prefix + n.text, n.freq, n.start, n.notAWord, n.offensive))
                } else if (n.children >= 0) walk(n.children, left, prefix + n.text)
            }
        }
        walk(root, word, "")
        return out
    }

    /**
     * Слова, начинающиеся с [prefix] (регистр не важен), лучшие по частоте. Обход в ширину:
     * сначала короткие (частые) слова; не больше [budget] узлов.
     */
    fun complete(prefix: String, limit: Int = 8, budget: Int = 30_000): List<Entry> {
        val starts = ArrayList<Pair<Node, String>>()
        fun descend(p: Int, rest: String, acc: String) {
            for (n in nodes(p)) {
                val k = minOf(rest.length, n.text.length)
                if (!rest.regionMatches(0, n.text, 0, k, ignoreCase = true)) continue
                if (rest.length <= n.text.length) starts.add(n to acc + n.text)
                else if (n.children >= 0) descend(n.children, rest.substring(n.text.length), acc + n.text)
            }
        }
        if (prefix.isEmpty()) return emptyList()
        descend(root, prefix, "")
        val found = ArrayList<Entry>()
        val queue = ArrayDeque(starts)
        var visited = 0
        while (queue.isNotEmpty() && visited < budget) {
            val (n, word) = queue.removeFirst()
            visited++
            if (n.suggestable) found.add(Entry(word, n.freq, n.start))
            if (n.children >= 0) for (c in nodes(n.children)) queue.addLast(c to word + c.text)
        }
        return found.sortedByDescending { it.freq }.take(limit)
    }

    /**
     * Слова с ценой не больше [maxCost] dp от [word] (регистр не важен): буквы — только из
     * списков касаний [model] (цена — dp), ветки дерева с другими буквами отсекаются сразу;
     * вставка, пропуск и перестановка соседних букв — [TouchKeys.EDIT] (в начале слова —
     * [TouchKeys.FIRST_EDIT]). [Correction.distance] —
     * цена. Не больше [budget] узлов.
     */
    fun near(word: String, maxCost: Int, limit: Int = 8, budget: Int = 200_000, model: TouchKeys = TouchKeys(word)): List<Correction> {
        val target = word.lowercase()
        val found = ArrayList<Correction>()
        var visited = 0
        val first = IntArray(target.length + 1) { it * model.tuning.firstEdit }
        // Строки таблицы Дамерау—Левенштейна: по одной на каждую букву пути.
        fun walk(p: Int, prefix: String, rows: ArrayList<IntArray>) {
            for (n in nodes(p)) {
                if (visited++ > budget) return
                val added = ArrayList<IntArray>(n.text.length)
                var word2 = prefix
                var alive = true
                for (ch in n.text) {
                    val c = ch.lowercaseChar()
                    val prev = if (added.isEmpty()) rows.last() else added.last()
                    val prevPrev = if (added.size >= 2) added[added.size - 2] else if (added.size == 1) rows.last() else rows.getOrNull(rows.size - 2)
                    val prevChar = if (word2.isEmpty()) null else word2.last().lowercaseChar()
                    val row = IntArray(target.length + 1)
                    row[0] = prev[0] + model.tuning.firstEdit
                    var min = row[0]
                    for (j in 1..target.length) {
                        val cost = model.substitution(j - 1, c)
                        var v = minOf(row[j - 1] + model.extra(j - 1), prev[j] + model.insertion(c, prevChar), prev[j - 1] + cost)
                        if (j > 1 && prevPrev != null && prevChar != null && target[j - 1] == prevChar && target[j - 2] == c) {
                            v = minOf(v, prevPrev[j - 2] + model.tuning.swap)
                        }
                        row[j] = v
                        if (v < min) min = v
                    }
                    added.add(row)
                    word2 += ch
                    if (min > maxCost) { alive = false; break }
                }
                if (!alive) continue
                val last = added.last()
                if (n.suggestable && last[target.length] <= maxCost) {
                    found.add(Correction(word2, n.freq, last[target.length], linked = n.bigrams >= 0))
                }
                if (n.children >= 0) {
                    rows.addAll(added)
                    walk(n.children, word2, rows)
                    repeat(added.size) { rows.removeAt(rows.size - 1) }
                }
            }
        }
        walk(root, "", arrayListOf(first))
        return found.sortedWith(compareBy<Correction> { it.distance }.thenByDescending { it.freq }).take(limit)
    }

    /** Следующие слова после [word] (по данным словаря, лучшие первыми). */
    fun next(word: String): List<String> {
        val e = find(word) ?: return emptyList()
        val node = nodeAt(e.address) ?: return emptyList()
        if (node.bigrams < 0) return emptyList()
        val out = ArrayList<String>()
        var p = node.bigrams
        while (true) {
            val bf = u8(p); p++
            val size = bigramSize(bf)
            val offset = uN(p, size)
            val target = if (bf and 0x40 != 0) p - offset else p + offset
            p += size
            if (nodeAt(target)?.suggestable == true) wordAt(target)?.let { out.add(it) }
            if (bf and 0x80 == 0) break
        }
        return out
    }

    private fun nodeAt(address: Int): Node? {
        var p = root
        while (true) {
            val ns = nodes(p)
            ns.firstOrNull { it.start == address }?.let { return it }
            p = ns.filter { it.children in 0..address }.maxByOrNull { it.children }?.children ?: return null
        }
    }

    /**
     * Слово по адресу узла: массивы детей лежат подряд в порядке обхода, поэтому узел — в
     * поддереве того узла уровня, чей массив детей начинается ближе всего перед ним.
     */
    private fun wordAt(address: Int): String? {
        var p = root
        val sb = StringBuilder()
        while (true) {
            val ns = nodes(p)
            ns.firstOrNull { it.start == address }?.let { return sb.append(it.text).toString() }
            val n = ns.filter { it.children in 0..address }.maxByOrNull { it.children } ?: return null
            sb.append(n.text)
            p = n.children
        }
    }

    /** Узел дерева для обхода свайп-вводом ([SwipeDecoder]): буквы, частота конца слова, дети. */
    class TrieNode internal constructor(
        val text: String, val freq: Int, val suggestable: Boolean,
        /** Адрес массива детей; −1 — детей нет. */
        val children: Int, private val dict: WordDict,
    ) {
        /** Дети узла (продолжения слова). */
        val next: List<TrieNode> get() = dict.refsAt(children)
    }

    /** Корневые узлы дерева — первые буквы слов. */
    internal fun rootNodes(): List<TrieNode> = refsAt(root)

    internal fun refsAt(p: Int): List<TrieNode> =
        if (p < 0) emptyList() else nodes(p).map { TrieNode(it.text, it.freq, it.suggestable, it.children, this) }

    /** Слово словаря: написание, частота 0–255, адрес узла. */
    /** [notAWord] — запись «не слово» (редкое имя, фамилия, топоним v21): известна, но не предлагается. */
    data class Entry(val word: String, val freq: Int, val address: Int, val notAWord: Boolean = false, val offensive: Boolean = false)
    /** Близкое слово: написание, частота, расстояние правки. */
    /**
     * Исправление: [distance] — цена по касаниям, dp; [linked] — у слова есть связи со следующими
     * словами (слово из частотного словаря v20; формы, добавленные из OpenCorpora, связей не имеют).
     */
    data class Correction(val word: String, val freq: Int, val distance: Int, val linked: Boolean = true)

    private companion object {
        const val MAGIC = 0x9BC13AFE.toInt()
        const val CHAR_END = 0x1F
        const val F_CHILDREN_MASK = 0xC0
        const val F_MULTIPLE_CHARS = 0x20
        const val F_TERMINAL = 0x10
        const val F_SHORTCUTS = 0x08
        const val F_BIGRAMS = 0x04
        const val F_NOT_A_WORD = 0x02
        const val F_OFFENSIVE = 0x01
        const val H_WIDE_ADDRESSES = 0x4000
    }
}
