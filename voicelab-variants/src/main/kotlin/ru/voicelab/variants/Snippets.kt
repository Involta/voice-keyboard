package ru.voicelab.variants

/** Голосовой сниппет: кодовая фраза [code] заменяется текстом [text] как записан. */
data class Snippet(val code: String, val text: String)

/**
 * Сниппеты в диктовке: кодовая фраза срабатывает, только если сказана отдельно — с паузой
 * до и после (начало и конец записи тоже границы), а не внутри фразы. Слова с кодом ищутся в
 * итоговом тексте по порядку; регистр и ё/е при сравнении не важны, текст сниппета вставляется
 * дословно, с сохранением регистра.
 */
object Snippets {
    /** Пауза между словами, которая делит диктовку на отдельные фразы, секунды. */
    const val PAUSE_S = 0.5

    /** Запасной признак длинной паузы: разрыв между началами слов, секунды. */
    const val GAP_SPLIT_S = 1.5

    /**
     * Разметка итога диктовки: слова модели, их время и середины пауз в секундах от начала записи.
     * [tailClosed] — последняя фраза уже завершена (пауза после неё или конец записи); иначе она
     * ещё говоритcя и сниппет для неё не срабатывает.
     */
    data class Timing(
        val words: List<String>,
        val starts: List<Double> = emptyList(),
        val ends: List<Double> = emptyList(),
        val durationS: Double = 0.0,
        val pauses: List<Double> = emptyList(),
        val tailClosed: Boolean = true,
    )

    /** Замена в исходном тексте: [start, end) и что вставить. */
    data class Replacement(val start: Int, val end: Int, val text: String)

    data class Result(val text: String, val replacements: List<Replacement>)

    /** Фразы: слова, сказанные без паузы между ними; пауза в середине слова не делит. */
    fun segments(t: Timing?): List<List<String>> {
        val words = t?.words.orEmpty()
        if (words.isEmpty()) return emptyList()
        val starts = t!!.starts
        val timed = starts.size == words.size
        val out = ArrayList<List<String>>()
        var from = 0
        for (i in 1 until words.size) {
            val byPause = timed && t.pauses.any { it > starts[i - 1] && it <= starts[i] }
            // Длинная пауза: следующее слово начинается заметно позже, даже если звук не поймал тишину.
            val byGap = timed && starts[i] - starts[i - 1] >= GAP_SPLIT_S
            // GigaAM сам ставит точку/вопрос/восклицание на паузе между фразами.
            if (byPause || byGap || endsSentence(words[i - 1])) {
                out.add(words.subList(from, i))
                from = i
            }
        }
        out.add(words.subList(from, words.size))
        return out
    }

    /** Найти в [text] вхождения фраз [phrases] (по порядку) и заменить совпавшие с кодом сниппетов. */
    fun replacements(
        text: String,
        segments: List<List<String>>,
        snippets: List<Snippet>,
        onlyClosedLast: Boolean = false,
        suppress: List<IntRange> = emptyList(),
    ): List<Replacement> {
        if (text.isEmpty() || segments.isEmpty() || snippets.isEmpty()) return emptyList()
        val compiled = ArrayList<Compiled>()
        for (s in snippets) {
            val codeWords = normalizeWords(s.code)
            if (codeWords.isEmpty() || s.text.isEmpty()) continue
            compiled.add(Compiled(s, codeWords, spellingVariants(codeWords)))
        }
        if (compiled.isEmpty()) return emptyList()
        val toks = WORD_RE.findAll(text).map { it.value to it.range }.toList()
        if (toks.isEmpty()) return emptyList()
        val out = ArrayList<Replacement>()
        var pos = 0
        for ((segIndex, seg) in segments.withIndex()) {
            val sw = normalizeWords(seg.joinToString(" "))
            if (sw.isEmpty()) continue
            // Каждая фраза по порядку занимает своё место в тексте, даже если не совпала с кодом:
            // иначе при повторе того же слова замена может попасть в чужое вхождение.
            var found = -1
            var p = pos
            while (p + sw.size <= toks.size) {
                var ok = true
                for (k in sw.indices) {
                    if (normWord(toks[p + k].first) != sw[k]) { ok = false; break }
                }
                if (ok) { found = p; break }
                p++
            }
            if (found < 0) continue
            pos = found + sw.size
            // Живая запись: последняя фраза ещё не закончена (нет паузы после неё).
            if (onlyClosedLast && segIndex == segments.lastIndex && !endsSentence(seg.lastOrNull().orEmpty())) continue
            val sn = compiled.firstOrNull { matchesSegment(sw, it) } ?: continue
            val start = toks[found].second.first
            val end = toks[found + sw.size - 1].second.last + 1
            // Пользователь отменил сниппет жестом: это вхождение остаётся кодовой фразой.
            if (suppress.any { start <= it.last && end - 1 >= it.first }) continue
            out.add(Replacement(start, end, sn.snippet.text))
        }
        return out
    }

    private class Compiled(
        val snippet: Snippet,
        val words: List<String>,
        val spellingVariants: List<String>,
    )

    private fun matchesSegment(sw: List<String>, c: Compiled): Boolean {
        if (sw == c.words) return true
        // Одно слово с опечаткой распознавания: «паспорта» вместо «паспорт».
        if (c.words.size == 1 && sw.size == 1) {
            val a = c.words[0]
            val b = sw[0]
            if (a.length >= 4 && b.length >= 3 && editDistance(a, b) <= 1) return true
            // «паспорт» услышан как «паспортные/паспорта» (окончание до 3 букв).
            if (a.length >= 5 && b.length > a.length && b.startsWith(a) && b.length - a.length <= 3) return true
        }
        // Многословный код: по одной опечатке в длинных словах.
        if (c.words.size > 1 && sw.size == c.words.size) {
            var all = true
            for (i in c.words.indices) {
                val a = c.words[i]
                val b = sw[i]
                if (a == b) continue
                if (a.length >= 4 && editDistance(a, b) > 1) { all = false; break }
                if (a.length < 4) { all = false; break }
            }
            if (all) return true
        }
        // Сокращение по буквам: «ИНН» — это «и эн эн», «иэнэн», «инэнэн», «инн».
        if (c.spellingVariants.isNotEmpty()) {
            val joined = sw.joinToString("")
            if (joined == c.words.joinToString("")) return true
            if (c.spellingVariants.any { kotlin.math.abs(it.length - joined.length) <= 1 && editDistance(it, joined) <= 1 }) return true
        }
        return false
    }

    /** Варианты произнесения кода по буквам: «инн» -> инн, иэнн, инэн, иэнэн. */
    private fun spellingVariants(codeWords: List<String>): List<String> {
        if (codeWords.size != 1) return emptyList()
        val code = codeWords[0]
        if (code.length !in 2..6 || !code.all { it.isLetter() }) return emptyList()
        var variants = listOf("")
        for (ch in code) {
            val alts = letterNames(ch)
            variants = variants.flatMap { p -> alts.map { p + it } }.take(128)
        }
        return variants.distinct()
    }

    private fun letterNames(ch: Char): List<String> {
        val c = ch.lowercaseChar()
        val cyr = when (c) {
            'б' -> "бэ"; 'в' -> "вэ"; 'г' -> "гэ"; 'д' -> "дэ"; 'ж' -> "жэ"; 'з' -> "зэ"
            'к' -> "ка"; 'л' -> "эл"; 'м' -> "эм"; 'н' -> "эн"; 'п' -> "пэ"; 'р' -> "эр"
            'с' -> "эс"; 'т' -> "тэ"; 'ф' -> "эф"; 'х' -> "ха"; 'ц' -> "цэ"; 'ч' -> "че"
            'ш' -> "ша"; 'щ' -> "ща"; 'й' -> "ий"
            else -> null
        }
        if (cyr != null) return listOf(c.toString(), cyr)
        val lat = when (c) {
            'a' -> "эй"; 'b' -> "би"; 'c' -> "си"; 'd' -> "ди"; 'e' -> "и"; 'f' -> "эф"
            'g' -> "джи"; 'h' -> "эйч"; 'i' -> "ай"; 'j' -> "джей"; 'k' -> "кей"; 'l' -> "эл"
            'm' -> "эм"; 'n' -> "эн"; 'o' -> "оу"; 'p' -> "пи"; 'q' -> "кью"; 'r' -> "ар"
            's' -> "эс"; 't' -> "ти"; 'u' -> "ю"; 'v' -> "ви"; 'w' -> "даблю"; 'x' -> "икс"
            'y' -> "уай"; 'z' -> "зет"
            else -> null
        }
        if (lat != null) return listOf(c.toString(), lat)
        return listOf(c.toString())
    }

    /** Слово с точкой/вопросом/восклицанием на конце — фраза GigaAM уже завершена. */
    fun endsSentence(w: String): Boolean {
        val t = w.trimEnd()
        return t.endsWith('.') || t.endsWith('!') || t.endsWith('?')
    }

    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev; prev = cur; cur = tmp
        }
        return prev[b.length]
    }

    /** Применить замены к тексту; возвращает новый текст и список замен в координатах исходного. */
    fun apply(text: String, segments: List<List<String>>, snippets: List<Snippet>): Result {
        val reps = replacements(text, segments, snippets)
        if (reps.isEmpty()) return Result(text, emptyList())
        val sb = StringBuilder()
        var at = 0
        for (r in reps) {
            sb.append(text, at, r.start).append(r.text)
            at = r.end
        }
        sb.append(text, at, text.length)
        return Result(sb.toString(), reps)
    }

    private val WORD_RE = Regex("[\\p{L}\\p{N}]+")

    private fun normWord(w: String): String =
        w.trim { !it.isLetterOrDigit() }.lowercase().replace('ё', 'е')

    private fun normalizeWords(s: String): List<String> =
        WORD_RE.findAll(s).map { normWord(it.value) }.filter { it.isNotEmpty() }.toList()
}
