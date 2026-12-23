package com.involta.voice.fix

/** Исправление слова нейросетью: в тексте на [start, end) стоит [from], модель предлагает [to]. */
data class Fix(val start: Int, val end: Int, val from: String, val to: String)

/**
 * Сравнение входа и выхода нейросети по словам. Слова выравниваются (как правка строк, только
 * единица — слово); кандидат — замена одного слова похожим. Пунктуация и регистр, которые меняет
 * модель, не учитываются; вставленные и удалённые слова не предлагаются.
 */
object WordAlign {
    /** Слово в тексте: буквы и цифры, внутри — дефис или апостроф. */
    data class Span(val text: String, val start: Int) { val end get() = start + text.length }

    /** Меньше стольких букв в исходном слове — нейросеть его не исправляет. */
    const val MIN_LETTERS = 3

    private val WORD = Regex("[\\p{L}\\p{N}]+(?:[-'’][\\p{L}\\p{N}]+)*")

    fun words(text: CharSequence): List<Span> = WORD.findAll(text).map { Span(it.value, it.range.first) }.toList()

    /**
     * Замены слов из [input] на слова [output]. [offset] — где [input] начинается в поле (позиции
     * [Fix] — в поле). [skip] — слова, которые не исправлять (личный словарь).
     */
    fun fixes(input: String, output: String, offset: Int = 0, skip: (String) -> Boolean = { false }): List<Fix> {
        val a = words(input)
        val b = words(output)
        val an = a.map { it.text.lowercase() }
        val bn = b.map { it.text.lowercase() }
        // d[i][j] — цена выравнивания первых i слов входа с первыми j выхода (в полуединицах).
        val d = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in 0..a.size) d[i][0] = 2 * i
        for (j in 0..b.size) d[0][j] = 2 * j
        for (i in 1..a.size) for (j in 1..b.size) {
            d[i][j] = minOf(d[i - 1][j] + 2, d[i][j - 1] + 2, d[i - 1][j - 1] + sub(an[i - 1], bn[j - 1]))
        }
        // Шаги выравнивания с конца: 0 — то же слово, 1 — замена (индексы), 2 — вставка или удаление.
        val ops = ArrayList<Triple<Int, Int, Int>>()
        var i = a.size
        var j = b.size
        while (i > 0 || j > 0) {
            val s = if (i > 0 && j > 0) sub(an[i - 1], bn[j - 1]) else -1
            when {
                s >= 0 && d[i][j] == d[i - 1][j - 1] + s -> { ops += Triple(if (s == 0) 0 else 1, i - 1, j - 1); i--; j-- }
                i > 0 && d[i][j] == d[i - 1][j] + 2 -> { ops += Triple(2, i - 1, -1); i-- }
                else -> { ops += Triple(2, -1, j - 1); j-- }
            }
        }
        ops.reverse()
        val out = ArrayList<Fix>()
        for ((k, op) in ops.withIndex()) {
            if (op.first != 1) continue
            // Рядом вставлено или удалено слово — слово разбили или слили («незнаю» → «не знаю»): не предлагать.
            if (ops.getOrNull(k - 1)?.first == 2 || ops.getOrNull(k + 1)?.first == 2) continue
            candidate(a[op.second], b[op.third].text, offset, skip)?.let(out::add)
        }
        return out
    }

    /** Цена замены слова: то же — 0, похожее — 1, непохожее — дороже вставки и удаления. */
    private fun sub(x: String, y: String): Int = when {
        x == y -> 0
        similar(x, y) -> 1
        else -> 5
    }

    /** Похожие слова: расстояние правки небольшое для такой длины. */
    fun similar(x: String, y: String): Boolean {
        val n = minOf(x.length, y.length)
        val max = when {
            n <= 3 -> 1
            n <= 6 -> 2
            else -> 3
        }
        return kotlin.math.abs(x.length - y.length) <= max && distance(x, y) <= max
    }

    private fun candidate(span: Span, to: String, offset: Int, skip: (String) -> Boolean): Fix? {
        val from = span.text
        if (from.any { it.isDigit() } || to.any { it.isDigit() }) return null
        if (from.any { it in 'a'..'z' || it in 'A'..'Z' } || to.any { it in 'a'..'z' || it in 'A'..'Z' }) return null
        if (skip(from)) return null
        // Слова из 1–2 букв («У», «на») не исправлять никогда: модель путает их с соседними словами.
        if (from.count { it.isLetter() } < MIN_LETTERS) return null
        val cased = withCase(from, to)
        if (cased == from) return null
        return Fix(offset + span.start, offset + span.end, from, cased)
    }

    /** Регистр — как у набранного слова: модель регистр не исправляет. */
    fun withCase(from: String, to: String): String = when {
        from.length > 1 && from.all { !it.isLetter() || it.isUpperCase() } -> to.uppercase()
        from.first().isUpperCase() -> to.lowercase().replaceFirstChar { it.uppercaseChar() }
        else -> to.lowercase()
    }

    /** Расстояние Дамерау — Левенштейна (с перестановкой соседних букв). */
    fun distance(x: String, y: String): Int {
        val d = Array(x.length + 1) { IntArray(y.length + 1) }
        for (i in 0..x.length) d[i][0] = i
        for (j in 0..y.length) d[0][j] = j
        for (i in 1..x.length) for (j in 1..y.length) {
            val c = if (x[i - 1] == y[j - 1]) 0 else 1
            var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + c)
            if (i > 1 && j > 1 && x[i - 1] == y[j - 2] && x[i - 2] == y[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
            d[i][j] = v
        }
        return d[x.length][y.length]
    }
}
