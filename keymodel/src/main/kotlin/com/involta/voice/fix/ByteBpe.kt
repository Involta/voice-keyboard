package com.involta.voice.fix

/**
 * Токенизатор FRED-T5 (SAGE): byte-level BPE, как у GPT-2. Написан по описанию формата: текст
 * делится на куски (слова с пробелом впереди, числа, знаки, пробелы), байты UTF-8 куска —
 * в печатные символы, затем слияния пар по рангу из merges.txt. [tokens] — строка N — токен с id N,
 * [merges] — строки merges.txt («a b», первая строка — версия).
 */
class ByteBpe(tokens: List<String>, merges: List<String>) {
    private val ids = HashMap<String, Int>(tokens.size * 2).apply { tokens.forEachIndexed { i, t -> put(t, i) } }
    private val strings = tokens
    private val ranks = HashMap<Pair<String, String>, Int>(merges.size * 2).apply {
        var r = 0
        for (line in merges) {
            if (line.startsWith("#version") || line.isBlank()) continue
            val sp = line.indexOf(' ')
            if (sp <= 0) continue
            put(line.substring(0, sp) to line.substring(sp + 1), r++)
        }
    }
    private val cache = object : LinkedHashMap<String, IntArray>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, IntArray>?) = size > 4096
    }

    val size: Int get() = strings.size

    /** Токены текста: [BOS] и куски по BPE (конца </s> модель не ждёт). */
    fun encode(text: String): IntArray {
        val out = ArrayList<Int>()
        out.add(BOS)
        for (m in PIECE.findAll(text)) for (id in piece(m.value)) out.add(id)
        return out.toIntArray()
    }

    /** Число токенов текста (с [BOS]). */
    fun count(text: String): Int = encode(text).size

    /** Текст токенов: служебные пропускаются. */
    fun decode(tokens: IntArray): String {
        val bytes = java.io.ByteArrayOutputStream()
        for (t in tokens) {
            if (t < FIRST_TEXT || t >= FIRST_EXTRA || t >= strings.size) continue
            for (ch in strings[t]) bytes.write(DECODE[ch.code])
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private fun piece(p: String): IntArray = synchronized(cache) { cache[p] } ?: bpe(p).also { synchronized(cache) { cache[p] = it } }

    private fun bpe(p: String): IntArray {
        val symbols = ArrayList<String>()
        for (b in p.toByteArray(Charsets.UTF_8)) symbols.add(ENCODE[b.toInt() and 0xFF].toString())
        while (symbols.size > 1) {
            var best = -1
            var bestRank = Int.MAX_VALUE
            for (i in 0 until symbols.size - 1) {
                val r = ranks[symbols[i] to symbols[i + 1]] ?: continue
                if (r < bestRank) { bestRank = r; best = i }
            }
            if (best < 0) break
            val a = symbols[best]
            val b = symbols[best + 1]
            // Слить все вхождения этой пары слева направо.
            val merged = ArrayList<String>(symbols.size)
            var i = 0
            while (i < symbols.size) {
                if (i < symbols.size - 1 && symbols[i] == a && symbols[i + 1] == b) { merged.add(a + b); i += 2 }
                else { merged.add(symbols[i]); i++ }
            }
            symbols.clear(); symbols.addAll(merged)
        }
        return IntArray(symbols.size) { ids[symbols[it]] ?: UNK }
    }

    companion object {
        const val PAD = 0
        const val EOS = 2
        const val UNK = 3
        /** <LM> — начало входа SAGE (bos токенизатора). */
        const val BOS = 50357
        private const val FIRST_TEXT = 5
        private const val FIRST_EXTRA = 50257

        /** Куски текста, как у GPT-2. */
        private val PIECE = Regex("'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+")

        /** Байт → печатный символ (как у GPT-2) и обратно. */
        private val ENCODE = CharArray(256)
        private val DECODE = IntArray(0x200)
        init {
            val printable = (('!'.code..'~'.code) + ('¡'.code..'¬'.code) + ('®'.code..'ÿ'.code)).toSet()
            var n = 0
            for (b in 0..255) {
                val c = if (b in printable) b else 256 + n++
                ENCODE[b] = c.toChar()
                DECODE[c] = b
            }
        }
    }
}
