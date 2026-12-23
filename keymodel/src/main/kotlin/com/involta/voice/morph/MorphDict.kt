package com.involta.voice.morph

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Словарь форм слов (OpenCorpora в скомпилированном виде pymorphy, формат 2.4).
 *
 * - words.dawg — DAWG ключей «словоформа \x01 base64(парадигма uint16 BE, номер формы uint16 BE) \n»;
 * - paradigms.array — uint16 LE: число парадигм, затем у каждой длина и 3·n чисел: n номеров
 *   окончаний, n номеров граммем, n номеров приставок (форма = приставка + основа + окончание);
 * - suffixes.json, gramtab-opencorpora-int.json — массивы строк (окончания и наборы граммем);
 * - приставки парадигм — из meta.json (compile_options.paradigm_prefixes).
 */
class MorphDict(
    words: ByteBuffer,
    paradigmsFile: ByteBuffer,
    private val suffixes: List<String>,
    tagStrings: List<String>,
    private val prefixes: List<String>,
) {
    private val dawg = Dawg(words)
    private val paradigms: Array<IntArray>
    private val tags: List<Tag> = tagStrings.map(Tag::parse)

    init {
        val b = paradigmsFile.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        b.position(0)
        val count = b.short.toInt() and 0xFFFF
        paradigms = Array(count) {
            val len = b.short.toInt() and 0xFFFF
            IntArray(len) { b.short.toInt() and 0xFFFF }
        }
    }

    /** Граммемы формы: часть речи и набор (падеж, число, род…). */
    data class Tag(val pos: String, val grammemes: Set<String>) {
        fun has(g: String) = g in grammemes
        val case: String? get() = CASES.firstOrNull { it in grammemes }
        val number: String? get() = if ("plur" in grammemes) "plur" else if ("sing" in grammemes) "sing" else null
        val gender: String? get() = GENDERS.firstOrNull { it in grammemes }

        companion object {
            val CASES = listOf("nomn", "gent", "datv", "accs", "ablt", "loct", "voct", "gen2", "acc2", "loc2")
            private val GENDERS = listOf("masc", "femn", "neut")

            fun parse(s: String): Tag {
                val parts = s.split(',', ' ').filter { it.isNotEmpty() }
                val pos = parts.firstOrNull { it.isNotEmpty() && it.all { c -> c.isUpperCase() || c.isDigit() } } ?: ""
                return Tag(pos, parts.toSet())
            }
        }
    }

    /** Разбор: слово в словаре как [word] (может быть с «ё»), его парадигма и номер формы в ней. */
    data class Parse(val word: String, val paradigm: Int, val index: Int)

    /** Форма слова и её граммемы. */
    data class Form(val word: String, val tag: Tag)

    /** Все разборы слова (нижний регистр; «е» в слове может быть «ё» в словаре). */
    fun parse(word: String): List<Parse> {
        val w = word.lowercase()
        if (w.isEmpty()) return emptyList()
        val out = ArrayList<Parse>()
        walk(w, 0, Dawg.ROOT, StringBuilder(), out)
        return out
    }

    private fun walk(w: String, i: Int, node: Int, spelled: StringBuilder, out: MutableList<Parse>) {
        if (i == w.length) {
            val sep = dawg.follow(node, SEPARATOR)
            if (sep >= 0) values(sep, StringBuilder(), spelled.toString(), out)
            return
        }
        val c = w[i]
        for (v in if (c == 'е') charArrayOf('е', 'ё') else charArrayOf(c)) {
            val next = dawg.follow(node, v.toString().toByteArray(Charsets.UTF_8))
            if (next < 0) continue
            spelled.append(v)
            walk(w, i + 1, next, spelled, out)
            spelled.setLength(spelled.length - 1)
        }
    }

    private fun values(node: Int, b64: StringBuilder, word: String, out: MutableList<Parse>) {
        if (b64.length == VALUE_LENGTH) {
            // base64 записан с переводом строки в конце.
            val end = dawg.follow(node, '\n'.code)
            if (end < 0 || !dawg.hasLeaf(end)) return
            val bytes = java.util.Base64.getDecoder().decode(b64.toString())
            if (bytes.size != 4) return
            val paradigm = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
            val index = ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
            if (paradigm < paradigms.size && index < paradigms[paradigm].size / 3) out.add(Parse(word, paradigm, index))
            return
        }
        for (c in BASE64) {
            val next = dawg.follow(node, c.code)
            if (next < 0) continue
            b64.append(c)
            values(next, b64, word, out)
            b64.setLength(b64.length - 1)
        }
    }

    /** Граммемы разбора. */
    fun tag(p: Parse): Tag {
        val para = paradigms[p.paradigm]
        val n = para.size / 3
        return tags[para[n + p.index]]
    }

    /** Все формы слова из разбора [p] по порядку парадигмы (первая — начальная форма). */
    fun forms(p: Parse): List<Form> {
        val para = paradigms[p.paradigm]
        val n = para.size / 3
        val prefix = prefixes[para[2 * n + p.index]]
        val suffix = suffixes[para[p.index]]
        if (!p.word.startsWith(prefix) || !p.word.endsWith(suffix) || p.word.length < prefix.length + suffix.length) return emptyList()
        val stem = p.word.substring(prefix.length, p.word.length - suffix.length)
        return (0 until n).map { i -> Form(prefixes[para[2 * n + i]] + stem + suffixes[para[i]], tags[para[n + i]]) }
    }

    companion object {
        private const val SEPARATOR = 1
        /** base64 от 4 байт значения: 6 знаков и «==». */
        private const val VALUE_LENGTH = 8
        private const val BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/="

        /** Массив строк JSON (как в suffixes.json и gramtab): только строки, экранирование по JSON. */
        fun jsonStrings(json: String): List<String> {
            val out = ArrayList<String>()
            var i = json.indexOf('[')
            require(i >= 0) { "JSON: нет массива" }
            i++
            val sb = StringBuilder()
            while (i < json.length) {
                val c = json[i]
                when {
                    c == '"' -> {
                        sb.setLength(0)
                        i++
                        while (json[i] != '"') {
                            if (json[i] == '\\') {
                                i++
                                when (val e = json[i]) {
                                    'u' -> { sb.append(json.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }
                                    'n' -> sb.append('\n')
                                    't' -> sb.append('\t')
                                    'r' -> sb.append('\r')
                                    'b' -> sb.append('\b')
                                    'f' -> sb.append('\u000C')
                                    else -> sb.append(e)
                                }
                            } else sb.append(json[i])
                            i++
                        }
                        out.add(sb.toString())
                    }
                    c == ']' -> return out
                }
                i++
            }
            return out
        }

        /** Приставки парадигм из meta.json: массив после ключа "paradigm_prefixes". */
        fun paradigmPrefixes(metaJson: String): List<String> {
            val k = metaJson.indexOf("\"paradigm_prefixes\"")
            require(k >= 0) { "meta.json: нет paradigm_prefixes" }
            return jsonStrings(metaJson.substring(k + "\"paradigm_prefixes\"".length))
        }
    }
}
