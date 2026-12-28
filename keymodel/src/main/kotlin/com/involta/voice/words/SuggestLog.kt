package com.involta.voice.words

import com.involta.voice.keys.Lang
import java.util.Locale

/**
 * Лог подсказок: одна строка JSON на каждое слово, которое исправила автозамена или нейросеть (касания,
 * вероятности, кандидаты, решение, что вставлено, отменили ли её). Слова без автозамены и
 * выбранные из подсказок не пишутся. Кольцо на [capacity] слов.
 * Последнее слово ждёт: его автозамену ещё могут отменить (свайп влево).
 * Пишется всегда, но только там, где есть строка подсказок (не пароль, не адрес и не почта,
 * поле не запретило подсказки).
 */
class SuggestLog(val capacity: Int = CAPACITY) {
    /** Законченное слово: как вставлено и почему. */
    data class Entry(
        val explanation: Explanation,
        val inserted: String,
        val how: How,
        var undone: Boolean = false,
        /** Когда слово закончено, мс с 1970. */
        val time: Long = 0,
        /** Раскладка, на которой набиралось слово (для картинки клавиатуры в логе). */
        val layout: KeyLayout? = null,
    )

    /** NEURAL — слово заменила нейросеть (пробелом или тапом по ✦). */
    enum class How {
        TYPED, AUTOCORRECT, PICKED, NEURAL;

        /** Пишется в лог: автозамена и замена нейросети. */
        val logged: Boolean get() = this == AUTOCORRECT || this == NEURAL
    }

    private val ring = ArrayDeque<String>()
    private var pending: Entry? = null

    /**
     * Слово закончено: предыдущее ждущее уходит в кольцо (возвращается его строка, или null).
     * Ждёт и пишется только автозамена; другие слова лишь закрывают предыдущее.
     */
    fun finish(entry: Entry): String? {
        val out = flush()
        if (entry.how.logged) pending = entry
        return out
    }

    /** Замену последнего слова отменили (вернули исходное). */
    fun undone() { pending?.let { if (it.how.logged) it.undone = true } }

    /** Ждущее слово — в кольцо; его строка (или null). */
    fun flush(): String? {
        val e = pending ?: return null
        pending = null
        val line = json(e)
        add(line)
        return line
    }

    /**
     * Строка из файла или законченное слово — в кольцо; старые вытесняются. Строки без
     * автозамены (из прежних версий) не берутся: false.
     */
    fun add(line: String): Boolean {
        if (!isAutocorrect(line)) return false
        ring.addLast(line)
        while (ring.size > capacity) ring.removeFirst()
        return true
    }

    fun lines(): List<String> = ring.toList()

    val size: Int get() = ring.size

    fun clear() { ring.clear(); pending = null }

    /** Удалить одну запись — строку [line] (последнее такое вхождение); true — была. */
    fun remove(line: String): Boolean {
        val i = ring.lastIndexOf(line)
        if (i < 0) return false
        ring.removeAt(i)
        return true
    }

    companion object {
        const val CAPACITY = 1000

        /** Строка лога — слово с автозаменой или заменой нейросети (в том числе отменённой). */
        fun isAutocorrect(line: String): Boolean =
            line.contains("\"how\":\"autocorrect\"") || line.contains("\"how\":\"neural\"")

        /** Писать ли лог в этом поле: строка подсказок здесь есть. */
        fun allowed(lang: Lang, field: SuggestionRow.Field): Boolean =
            SuggestionRow.allowed(true, lang, field) && !field.noSuggestions

        /**
         * Строка JSON. Касание: dx, dy — в ширинах клавиши от её центра; hit — клавиша и точка в dp;
         * keys — список букв касания [буква, dp]; miss — мимо клавиш.
         */
        fun json(e: Entry): String {
            val x = e.explanation
            val sb = StringBuilder("{")
            sb.append("\"time\":").append(e.time)
            sb.append(",\"typed\":").append(str(x.typed))
            sb.append(",\"inserted\":").append(str(e.inserted))
            sb.append(",\"how\":").append(str(e.how.name.lowercase()))
            sb.append(",\"undone\":").append(e.undone)
            e.layout?.let { k ->
                sb.append(",\"layout\":{\"lang\":").append(str(k.lang.tag)).append(",\"sheet\":").append(str(k.sheet.name.lowercase()))
                    .append(",\"case\":").append(str(k.case.name.lowercase())).append(",\"digits\":").append(k.digitsRow)
                    .append(",\"width\":").append(num(k.widthDp.toDouble()))
                k.shortSideDp?.let { sb.append(",\"short\":").append(num(it.toDouble())) }
                sb.append('}')
            }
            sb.append(",\"touches\":[")
            x.letters.forEachIndexed { i, l ->
                if (i > 0) sb.append(',')
                sb.append("{\"c\":").append(str(l.letter.toString()))
                l.touch?.let { t ->
                    sb.append(",\"dx\":").append(num(t.dx.toDouble())).append(",\"dy\":").append(num(t.dy.toDouble()))
                    t.hit?.let { h -> sb.append(",\"hit\":[").append(listOf(h.left, h.top, h.right, h.bottom, h.x, h.y).joinToString(",") { num(it.toDouble()) }).append(']') }
                }
                if (l.miss) sb.append(",\"miss\":true")
                sb.append(",\"keys\":[")
                l.keys.forEachIndexed { k, o -> if (k > 0) sb.append(','); sb.append('[').append(str(o.key.toString())).append(',').append(o.dp).append(']') }
                sb.append("]}")
            }
            sb.append("],\"candidates\":[")
            x.candidates.forEachIndexed { i, c ->
                if (i > 0) sb.append(',')
                sb.append("{\"w\":").append(str(c.word))
                sb.append(",\"src\":").append(str(c.source.name.lowercase()))
                sb.append(",\"edits\":").append(str(c.edits))
                sb.append(",\"cost\":").append(c.cost)
                sb.append(",\"freq\":").append(c.freq)
                sb.append(",\"bonus\":").append(c.bonus)
                sb.append(",\"total\":").append(c.total).append('}')
            }
            sb.append("],\"typedFreq\":").append(x.typedFreq?.toString() ?: "null")
            sb.append(",\"auto\":").append(x.decision.autocorrect?.let(::str) ?: "null")
            sb.append(",\"rule\":").append(str(x.decision.rule))
            sb.append(",\"tuning\":").append(str(x.tuning))
            sb.append(",\"checks\":[")
            x.decision.checks.forEachIndexed { i, c ->
                if (i > 0) sb.append(',')
                sb.append("{\"ok\":").append(c.ok).append(",\"text\":").append(str(c.text))
                if (c.short != c.text) sb.append(",\"short\":").append(str(c.short))
                sb.append('}')
            }
            sb.append(']')
            // Таблица и строки причин окна отладки (сборка 335): касания, частота; вид строки — ok, rule, no.
            x.table?.let { t ->
                fun option(o: Explanation.Option) = "[${str(o.word)},${o.touch},${o.freq}${o.why?.let { "," + str(it) + if (o.pinned) ",true" else "" } ?: ""}]"
                sb.append(",\"table\":{\"typed\":").append(option(t.typed)).append(",\"known\":").append(t.typedKnown)
                    .append(",\"words\":").append(t.options.joinToString(",", "[", "]") { option(it) }).append('}')
            }
            if (x.decision.why.isNotEmpty()) sb.append(",\"why\":").append(x.decision.why.joinToString(",", "[", "]") { c ->
                "[${str(if (!c.ok) "no" else if (c.rule) "rule" else "ok")},${str(c.text)}${if (c.name.isEmpty()) "" else "," + str(c.name)}]"
            })
            sb.append('}')
            return sb.toString()
        }

        private fun num(v: Double) = String.format(Locale.ROOT, "%.3f", v)

        internal fun str(s: String): String {
            val sb = StringBuilder("\"")
            for (ch in s) when {
                ch == '"' -> sb.append("\\\"")
                ch == '\\' -> sb.append("\\\\")
                ch < ' ' -> sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                else -> sb.append(ch)
            }
            return sb.append('"').toString()
        }
    }
}
