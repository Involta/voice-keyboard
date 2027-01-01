package ru.voicelab.variants

import java.util.BitSet

/** Слово в тексте черновика: [start, end). */
data class WordSpan(val start: Int, val end: Int)

/** Слова черновика: буквы и цифры; дефис и точка внутри слова («М.Видео», «кто-то») — часть слова. */
fun findWords(text: CharSequence): List<WordSpan> {
    val out = ArrayList<WordSpan>()
    var i = 0
    val n = text.length
    while (i < n) {
        if (!text[i].isLetterOrDigit()) { i++; continue }
        val start = i
        while (i < n && (text[i].isLetterOrDigit() ||
                    ((text[i] == '-' || text[i] == '.') && i + 1 < n && text[i + 1].isLetter() &&
                            i > start && text[i - 1].isLetter()))) i++
        out.add(WordSpan(start, i))
    }
    return out
}

/** Только явно сохранённые пары. Обучение распознавателя и подсказки живут отдельно. */
class DictationRules(private val store: CorrectionStore, private val isEmoji: (Int) -> Boolean) {
    data class Rule internal constructor(val source: String, val target: String) {
        internal val key = source.lowercase()
    }

    data class Result(val original: String, val text: String, val count: Int)

    private val entries = linkedMapOf<String, Rule>()

    // Поиск по словам. Собираем индекс только при загрузке и изменении списка.
    private class Node {
        val children = mutableMapOf<String, Node>()
        var rule: Rule? = null
    }
    private val root = Node()

    private fun index() {
        root.children.clear()
        for (rule in entries.values) {
            var node = root
            for (word in rule.key.split(' ')) node = node.children.getOrPut(word) { Node() }
            node.rule = rule
        }
    }

    init {
        store.load()?.lineSequence()?.forEach { line ->
            val pair = line.split('\t', limit = 2)
            if (pair.size == 2) rule(pair[0], pair[1])?.let { entries[it.key] = it }
        }
        index()
    }

    val list: List<Rule> get() = entries.values.toList().asReversed()

    fun lookup(source: String): Rule? = entries[clean(source).lowercase()]

    /** В редакторе — обновить пару. В настройках при переименовании сохраняем одно правило. */
    fun save(rule: Rule, previous: Rule? = null) {
        if (previous != null && previous.key != rule.key) entries.remove(previous.key)
        entries.remove(rule.key)
        entries[rule.key] = rule
        persist()
    }

    fun delete(rule: Rule) {
        if (entries[rule.key] != rule) return
        entries.remove(rule.key)
        persist()
    }

    private fun persist() {
        index()
        store.save(entries.values.joinToString("\n") { it.source + "\t" + it.target })
    }

    /** Обрабатываем только речь текущей записи. При совпадении берём самую длинную фразу.
     * Последующие правила не читают уже заменённый текст. */
    internal fun apply(text: String, speech: BitSet): Result {
        val unchanged = Result(text, text, 0)
        if (entries.isEmpty() || speech.isEmpty) return unchanged
        val words = findWords(text)
        val out = StringBuilder(text.length)
        var pos = 0
        var count = 0
        var previousEmoji = false
        var i = 0
        while (i < words.size) {
            val start = words[i].start
            if (!speech[start]) { i++; continue }
            var node = root
            var match: Rule? = null
            var next = i
            for (j in i until words.size) {
                val word = words[j]
                if (speech.nextClearBit(word.start) < word.end) break
                if (j > i) {
                    val gap = words[j - 1].end until word.start
                    if (gap.any { !speech[it] || text[it] !in " \t\u00a0" }) break
                }
                node = node.children[text.substring(word.start, word.end).lowercase()] ?: break
                if (node.rule != null) {
                    match = node.rule
                    next = j + 1
                }
                if (node.children.isEmpty()) break
            }
            if (match == null) { i++; continue }
            val end = words[next - 1].end
            val target = match.target
            if (target != text.substring(start, end)) {
                // Знак примыкает к слову слева. Сохраняем отступ в начале строки.
                val mark = target.singleOrNull()?.takeIf { it in ",.:;!?…" }
                var left = start
                if (mark != null) {
                    while (left > pos && text[left - 1] in " \t\u00a0") left--
                    if (left == 0 || text[left - 1] in "\r\n") left = start
                }
                val emoji = emojiOnly(target)
                if (previousEmoji && emoji) {
                    out.appendEmojiGap(text, pos, start, speech, ',')
                } else {
                    out.append(text, pos, left)
                }
                previousEmoji = emoji
                // Два произнесённых подряд одинаковых знака и знак самой модели не дублируются.
                if (mark == null || out.lastOrNull() != mark) out.append(target)
                pos = end
                if (mark != null && speech[pos] && text.getOrNull(pos) == mark) pos++
                // В «как дела вопросительный знак.» точка от модели лишняя.
                // Сохраняем точки с клавиатуры и многоточия.
                if (mark != null && pos == end && speech[pos] &&
                    text.getOrNull(pos) == '.' && (pos + 1 == text.length || text[pos + 1].isWhitespace())) {
                    pos++
                }
                count++
            }
            i = next
        }
        if (count == 0) return unchanged
        if (previousEmoji) out.appendEmojiGap(text, pos, text.length, speech, '.')
        else out.append(text, pos, text.length)
        return if (text.contentEquals(out)) unchanged else Result(text, out.toString(), count)
    }

    /**
     * Между заменами на эмодзи убираем пробелы и запятую модели, в конце — пробелы и точку.
     * Слова, переносы, многоточия и явные знаки сохраняют фрагмент целиком.
     */
    private fun StringBuilder.appendEmojiGap(
        text: String, from: Int, to: Int, speech: BitSet, optionalMark: Char
    ) {
        var seenMark = false
        for (i in from until to) {
            val c = text[i]
            if (c == ' ' || c == '\t' || c == '\u00a0') continue
            if (c != optionalMark || seenMark || !speech[i]) {
                append(text, from, to)
                return
            }
            seenMark = true
        }
        // Вручную набранные пробелы остаются даже внутри цепочки.
        for (i in from until to) if (!speech[i]) append(text[i])
    }

    /** В Unicode у цифр, # и * тоже есть свойство Emoji, но отдельно это обычный текст. */
    private fun emojiOnly(target: String): Boolean {
        var found = false
        var i = 0
        while (i < target.length) {
            val cp = target.codePointAt(i)
            i += Character.charCount(cp)
            when (cp) {
                0x200D, 0xFE0F, in 0xE0020..0xE007F, 0x20, 0xA0 -> continue
                in 0x30..0x39, 0x23, 0x2A -> {
                    if (target.getOrNull(i) == '\uFE0F') i++
                    if (target.getOrNull(i) != '\u20E3') return false
                    i++
                }
                else -> if (!isEmoji(cp)) return false
            }
            found = true
        }
        return found
    }

    companion object {
        private val spaces = Regex("[ \\t\\u00a0]+")
        private fun clean(s: String) = s.trim().replace(spaces, " ")

        /** Источник — слово либо несколько слов, как в барабане. Регистр результата сохраняется. */
        fun rule(source: String, target: String): Rule? {
            val from = clean(source)
            val to = target.trim()
            if (to.isEmpty() || from == to || to.any { it == '\r' || it == '\n' || it == '\t' }) return null
            val words = findWords(from)
            if (words.isEmpty() || words.joinToString(" ") { from.substring(it.start, it.end) } != from) return null
            return Rule(from, to)
        }
    }
}
