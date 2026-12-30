package ru.voicelab.variants

/**
 * Числа, даты и суммы, сказанные словами: «двадцать пять» → 25,
 * «пятнадцатое декабря две тысячи двадцать шестого» → 15.12.2026,
 * «пять тысяч рублей» → 5 000 рублей. Чистый Kotlin, без Android.
 */
object RussianNumbers {
    data class Match(val value: Long, val count: Int, val ordinal: Boolean)
    data class DateMatch(val text: String, val count: Int)

    private data class NumWord(val value: Long, val ordinal: Boolean = false, val scale: Boolean = false)

    private val CARDINAL: Map<String, NumWord> = HashMap<String, NumWord>().apply {
        fun add(value: Long, vararg forms: String) = forms.forEach { put(norm(it), NumWord(value)) }
        fun scale(value: Long, vararg forms: String) = forms.forEach { put(norm(it), NumWord(value, scale = true)) }

        add(0, "ноль", "нуля", "нулю", "нолем", "нуле")
        add(1, "один", "одна", "одно", "одного", "одной", "одному", "одну", "одним", "одном", "одни", "одних", "одними")
        add(2, "два", "две", "двух", "двум", "двумя")
        add(3, "три", "трех", "трем", "тремя")
        add(4, "четыре", "четырех", "четырем", "четырьмя")
        add(5, "пять", "пяти", "пятью")
        add(6, "шесть", "шести", "шестью")
        add(7, "семь", "семи", "семью")
        add(8, "восемь", "восьми", "восемью")
        add(9, "девять", "девяти", "девятью")
        add(10, "десять", "десяти", "десятью")
        add(11, "одиннадцать", "одиннадцати", "одиннадцатью")
        add(12, "двенадцать", "двенадцати", "двенадцатью")
        add(13, "тринадцать", "тринадцати", "тринадцатью")
        add(14, "четырнадцать", "четырнадцати", "четырнадцатью")
        add(15, "пятнадцать", "пятнадцати", "пятнадцатью")
        add(16, "шестнадцать", "шестнадцати", "шестнадцатью")
        add(17, "семнадцать", "семнадцати", "семнадцатью")
        add(18, "восемнадцать", "восемнадцати", "восемнадцатью")
        add(19, "девятнадцать", "девятнадцати", "девятнадцатью")
        add(20, "двадцать", "двадцати", "двадцатью")
        add(30, "тридцать", "тридцати", "тридцатью")
        add(40, "сорок", "сорока")
        add(50, "пятьдесят", "пятидесяти", "пятьюдесятью")
        add(60, "шестьдесят", "шестидесяти", "шестьюдесятью")
        add(70, "семьдесят", "семидесяти", "семьюдесятью")
        add(80, "восемьдесят", "восьмидесяти", "восемьюдесятью")
        add(90, "девяносто", "девяноста")
        add(100, "сто", "ста")
        add(200, "двести", "двухсот", "двумстам", "двумястами")
        add(300, "триста", "трехсот", "тремстам", "тремястами")
        add(400, "четыреста", "четырехсот", "четыремстам", "четырьмястами")
        add(500, "пятьсот", "пятисот", "пятистам", "пятьюстами")
        add(600, "шестьсот", "шестисот", "шестистам", "шестьюстами")
        add(700, "семьсот", "семисот", "семистам", "семьюстами")
        add(800, "восемьсот", "восьмисот", "восьмистам", "восемьюстами")
        add(900, "девятьсот", "девятисот", "девятистам", "девятьюстами")
        scale(1_000, "тысяча", "тысячи", "тысяч", "тысячу", "тысячей", "тысячам", "тысячами", "тысячах")
        scale(1_000_000, "миллион", "миллиона", "миллионов", "миллиону", "миллионом", "миллионам", "миллионами", "миллионах")
        scale(1_000_000_000, "миллиард", "миллиарда", "миллиардов", "миллиарду", "миллиардом", "миллиардам", "миллиардами", "миллиардах")
    }

    private val ORDINAL: Map<String, NumWord> = HashMap<String, NumWord>().apply {
        fun add(value: Long, vararg stems: String) {
            for (stem in stems) for (form in ordinalForms(stem)) put(norm(form), NumWord(value, ordinal = true))
        }
        fun add3(value: Long, stem: String) {
            for (form in ordinalForms3(stem)) put(norm(form), NumWord(value, ordinal = true))
        }

        add(1, "перв")
        add(2, "втор")
        add3(3, "трет")
        add(4, "четверт")
        add(5, "пят")
        add(6, "шест")
        add(7, "седьм")
        add(8, "восьм")
        add(9, "девят")
        add(10, "десят")
        add(11, "одиннадцат")
        add(12, "двенадцат")
        add(13, "тринадцат")
        add(14, "четырнадцат")
        add(15, "пятнадцат")
        add(16, "шестнадцат")
        add(17, "семнадцат")
        add(18, "восемнадцат")
        add(19, "девятнадцат")
        add(20, "двадцат")
        add(30, "тридцат")
        add(40, "сороков")
        add(50, "пятидесят")
        add(60, "шестидесят")
        add(70, "семидесят")
        add(80, "восьмидесят")
        add(90, "девяност")
        add(100, "сот")
        add(200, "двухсот")
        add(300, "трехсот")
        add(400, "четырехсот")
        add(500, "пятисот")
        add(600, "шестисот")
        add(700, "семисот")
        add(800, "восьмисот")
        add(900, "девятисот")
        add(1000, "тысячн")
    }

    private val MONTHS: Map<String, Int> = HashMap<String, Int>().apply {
        fun add(n: Int, vararg forms: String) = forms.forEach { put(norm(it), n) }
        add(1, "январь", "января")
        add(2, "февраль", "февраля")
        add(3, "март", "марта")
        add(4, "апрель", "апреля")
        add(5, "май", "мая")
        add(6, "июнь", "июня")
        add(7, "июль", "июля")
        add(8, "август", "августа")
        add(9, "сентябрь", "сентября")
        add(10, "октябрь", "октября")
        add(11, "ноябрь", "ноября")
        add(12, "декабрь", "декабря")
    }

    private val CURRENCY = setOf(
        "рублей", "рубль", "рубля", "рублю", "рублем", "руб", "р",
        "долларов", "доллар", "доллара", "доллары", "долл", "usd", "баксов", "бакс", "бакса",
        "евро", "eur",
    )

    private val WORD_RE = Regex("[\\p{L}\\p{N}]+")

    /** Число словами с позиции [start]: значение, сколько слов заняло, порядковое ли. */
    fun parseAt(tokens: List<String>, start: Int): Match? {
        var i = start
        var total = 0L
        var group = 0L
        var count = 0
        var lastOrdinal = false
        while (i < tokens.size) {
            val w = norm(tokens[i])
            val c = CARDINAL[w]
            val nw = c ?: ORDINAL[w] ?: break
            if (nw.scale) {
                val g = if (group == 0L) 1L else group
                total += g * nw.value
                group = 0L
                lastOrdinal = false
            } else {
                group += nw.value
                lastOrdinal = nw.ordinal
            }
            count++
            i++
        }
        if (count == 0) return null
        return Match(total + group, count, lastOrdinal)
    }

    /** Дата с позиции [start]: день + месяц (+ год, + «года»). null — не дата. */
    fun parseDateAt(tokens: List<String>, start: Int): DateMatch? {
        val day = numberOrDigits(tokens, start)?.takeIf { it.value in 1..31 && it.count <= 3 } ?: return null
        val mi = start + day.count
        if (mi >= tokens.size) return null
        val month = MONTHS[norm(tokens[mi])] ?: return null
        var consumed = day.count + 1
        var year: Int? = null
        val yi = mi + 1
        if (yi < tokens.size) {
            val y = numberOrDigits(tokens, yi)
            if (y != null && y.value in 1..9999) {
                val v = y.value.toInt().let { if (it < 100) 2000 + it else it }
                year = v
                consumed += y.count
                val gi = yi + y.count
                if (gi < tokens.size && norm(tokens[gi]) in setOf("года", "год", "г")) consumed++
            }
        }
        val text = if (year != null) "%02d.%02d.%04d".format(day.value, month, year)
        else "%02d.%02d".format(day.value, month)
        return DateMatch(text, consumed)
    }

    /** Заменить в тексте числа, даты и суммы (по словам); остальное не трогается. */
    fun rewrite(text: String): String {
        if (text.isEmpty()) return text
        val toks = WORD_RE.findAll(text).map { it.value to it.range }.toList()
        if (toks.isEmpty()) return text
        val lower = toks.map { normWord(it.first) }
        val out = StringBuilder()
        var last = 0
        var i = 0
        while (i < toks.size) {
            val date = parseDateAt(lower, i)
            if (date != null) {
                val start = toks[i].second.first
                var end = toks[i + date.count - 1].second.last + 1
                // Точка от модели сразу после даты в конце («15 декабря 2026.») — не часть даты.
                val rest = text.substring(end)
                val dot = rest.indexOf('.')
                if (dot >= 0 && rest.substring(0, dot).isBlank() && rest.substring(dot + 1).isBlank()) end += dot + 1
                out.append(text, last, start).append(date.text)
                last = end
                i += date.count
                continue
            }
            // Уже цифры перед денежным словом: «5000 рублей» → «5 000 рублей».
            if (lower[i].all { it.isDigit() }) {
                val v = lower[i].toLongOrNull()
                val next = lower.getOrNull(i + 1)
                if (v != null && v >= 1000 && next != null && next in CURRENCY) {
                    val start = toks[i].second.first
                    val end = toks[i].second.last + 1
                    out.append(text, last, start).append(groupThousands(v))
                    last = end
                    i++
                    continue
                }
            }
            val num = parseAt(lower, i)
            if (num != null) {
                // Порядковое вне даты («первый раз», «двадцать пятого») не превращаем в цифры.
                if (num.ordinal) {
                    i += num.count
                    continue
                }
                val start = toks[i].second.first
                val end = toks[i + num.count - 1].second.last + 1
                val next = lower.getOrNull(i + num.count)
                val money = next != null && next in CURRENCY
                val value = if (money && num.value >= 1000) groupThousands(num.value) else num.value.toString()
                out.append(text, last, start).append(value)
                last = end
                i += num.count
                continue
            }
            i++
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    /** Число словами или уже цифрами (модель пишет числа цифрами). */
    private fun numberOrDigits(tokens: List<String>, start: Int): Match? {
        val t = norm(tokens[start])
        if (t.isNotEmpty() && t.all { it.isDigit() }) {
            val v = t.toLongOrNull() ?: return null
            return Match(v, 1, false)
        }
        return parseAt(tokens, start)
    }

    private fun groupThousands(v: Long): String {
        val s = v.toString()
        val sb = StringBuilder()
        for ((idx, ch) in s.withIndex()) {
            if (idx > 0 && (s.length - idx) % 3 == 0) sb.append(' ')
            sb.append(ch)
        }
        return sb.toString()
    }

    private fun ordinalForms(stem: String): List<String> =
        listOf("ый", "ой", "ая", "ое", "ые", "ого", "ой", "ому", "ым", "ую", "ых", "ыми", "ом").map { stem + it }

    private fun ordinalForms3(stem: String): List<String> =
        listOf("ий", "ья", "ье", "ьи", "ьего", "ьей", "ьему", "ьим", "ью", "ьих", "ьими").map { stem + it }

    private fun norm(s: String): String = s.lowercase().replace('ё', 'е')
    private fun normWord(w: String): String = norm(w.trim { !it.isLetterOrDigit() })
}
