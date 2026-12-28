package com.involta.voice.words

import com.involta.voice.keys.Lang
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Файл «Поделиться» окна отладки и лога: всё об одном слове в JSON — касания, все слова таблицы,
 * решение, раскладка, приложение, телефон и настройки. Числа — те же, что в окне ([DebugTable]) и в
 * строке лога ([SuggestLog.json]). Соседнего текста, других слов и голоса в файле нет.
 */
object DebugExport {
    const val FORMAT = 1

    /**
     * Слово для файла: разбор [explanation] и его строка лога [line]. [finished] — слово закончено
     * (известно, что вставлено); [noAutocorrect] — почему автозамены в этом поле нет вообще (null — есть).
     */
    class Word(val explanation: Explanation, val line: String, val layout: KeyLayout?, val finished: Boolean, val noAutocorrect: String?) {
        val lang: Lang get() = layout?.lang ?: Lang.RU

        companion object {
            /** Слово ещё набирается: что вставлено, как и когда — неизвестно. */
            fun typing(x: Explanation, layout: KeyLayout?, noAutocorrect: String?) =
                Word(x, SuggestLog.json(SuggestLog.Entry(x, "", SuggestLog.How.TYPED, layout = layout)), layout, false, noAutocorrect)

            fun finished(e: SuggestLog.Entry, noAutocorrect: String?) = Word(e.explanation, SuggestLog.json(e), e.layout, true, noAutocorrect)

            fun logged(r: SuggestLogView.Record) = Word(r.explanation, r.line, r.layout, true, null)
        }
    }

    /** Приложение, словарь языка и телефон на момент выгрузки; null — неизвестно. */
    data class Info(
        val appVersion: String?, val appBuild: Int?,
        val dictFile: String?, val dictSha256: String?,
        val phone: String?, val android: String?, val sdk: Int?,
        val widthPx: Int?, val heightPx: Int?, val density: Float?,
    )

    /** Настройки на момент выгрузки. [typedInDictionary], [resultInDictionary] — слово есть в «Словаре»; [learned] — «Исправления». */
    data class Settings(val autocorrect: Boolean?, val typedInDictionary: Boolean?, val resultInDictionary: Boolean?, val learned: Fixes?)

    /** Записи «Исправлений» только о набранном слове; [blocked] — слово не исправляется; у запрещённой пары отмен — порог запрета (счётчик в записи обнулён). */
    data class Fixes(val blocked: Boolean, val items: List<Learned.Item>) {
        companion object {
            fun of(store: Learned, typed: String) = Fixes(store.blocked(typed), store.items().filter { it.typed.equals(typed, ignoreCase = true) }
                .map { if (it.forbidden) it.copy(undos = store.rules.undosToForbid) else it })
        }
    }

    /** Слово есть в «Словаре» [words] (без учёта регистра); [words] == null — неизвестно. */
    fun contains(words: Collection<String>?, word: String): Boolean? = words?.any { it.equals(word, ignoreCase = true) }

    /** «involta-debug-<слово>-<ГГГГ-ММ-ДД-ЧЧММ>.json»; знаки, которых в имени файла быть не может, убраны. */
    fun fileName(word: String, time: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val w = word.filter { it.isLetterOrDigit() || it in "-_'’" }.take(MAX_NAME).ifEmpty { "слово" }
        return "involta-debug-$w-${NAME_TIME.format(Instant.ofEpochMilli(time).atZone(zone))}.json"
    }

    fun json(w: Word, info: Info, settings: Settings, exported: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val x = w.explanation
        @Suppress("UNCHECKED_CAST")
        val log = LinkedHashMap(MiniJson.parse(w.line) as Map<String, Any?>)
        // Слово не закончено: заглушек вместо неизвестного не писать.
        if (!w.finished) for (k in listOf("time", "inserted", "how", "undone")) log[k] = null
        fun time(ms: Long?) = ms?.takeIf { it > 0 }?.let { DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(it).atZone(zone).withNano(0)) }
        val here = w.noAutocorrect == null
        val verdict = DebugTable.verdict(x, w.noAutocorrect)
        val out = linkedMapOf(
            "format" to FORMAT,
            "exported" to time(exported),
            "typed" to x.typed,
            "inserted" to log["inserted"],
            "how" to log["how"],
            "undone" to log["undone"],
            "time" to time((log["time"] as? Double)?.toLong()),
            "autocorrect" to linkedMapOf(
                "yes" to verdict.yes,
                "word" to if (here) x.decision.autocorrect else null,
                "reasons" to verdict.items.map { c ->
                    linkedMapOf("check" to c.name.ifEmpty { null }, "ok" to c.ok, "color" to if (!c.ok) "red" else if (c.rule) "yellow" else "green", "text" to c.text)
                },
            ),
            "candidates" to candidates(x, here),
            "touches" to touches(x, here),
            "layout" to log["layout"],
            "app" to linkedMapOf("version" to info.appVersion, "build" to info.appBuild),
            "dictionary" to linkedMapOf("lang" to w.lang.tag, "file" to info.dictFile, "sha256" to info.dictSha256),
            "device" to linkedMapOf("model" to info.phone, "android" to info.android, "sdk" to info.sdk,
                "widthPx" to info.widthPx, "heightPx" to info.heightPx, "density" to info.density),
            "settings" to linkedMapOf(
                "autocorrect" to settings.autocorrect,
                "typedInDictionary" to settings.typedInDictionary,
                "resultInDictionary" to settings.resultInDictionary,
                "corrections" to settings.learned?.let { l ->
                    linkedMapOf("blocked" to l.blocked, "records" to l.items.map {
                        linkedMapOf("typed" to it.typedText, "word" to it.wordText.ifEmpty { null }, "count" to it.count, "undos" to it.undos, "forbidden" to it.forbidden)
                    })
                },
            ),
            // Строка лога как есть: сырые смещения, правки кандидатов, условия — для повтора расчёта.
            "log" to log,
        )
        return StringBuilder().also { write(it, out, 0) }.append('\n').toString()
    }

    /** Все слова таблицы (в окне — только верхние); первое — то, что ставит пробел. */
    private fun candidates(x: Explanation, here: Boolean): List<Map<String, Any?>> {
        fun row(word: String, similarity: Int?, freq: Int?, rule: Int?, total: Int?, first: Boolean, why: String) =
            linkedMapOf("word" to word, "similarity" to similarity, "frequency" to freq, "rule" to rule, "total" to total, "first" to first, "why" to why.takeIf { it != DebugTable.NONE })
        val t = x.table
        val auto = if (here) x.decision.autocorrect else null
        if (t != null) return DebugTable.rows(t, auto, all = true)
            .map { row(it.option.word, it.option.accuracy, it.option.freq, it.rule, it.total, it.winner, DebugTable.why(it, auto)) }
        // Запись до 335: строки окна; чисел нет («—») — null.
        fun n(s: String) = s.removePrefix("+").replace('−', '-').toIntOrNull()
        return DebugTable.candidates(x, here).map { row(it.word, n(it.accuracy), n(it.freq), if (it.rule.isEmpty()) 0 else n(it.rule), n(it.total), it.winner, it.why) }
    }

    private fun touches(x: Explanation, here: Boolean): List<Map<String, Any?>> {
        val rows = DebugTable.touches(x, here)
        return x.letters.mapIndexed { i, l ->
            val h = l.touch?.hit
            val r = rows[i]
            linkedMapOf(
                "n" to r.n,
                "letter" to r.pressed,
                "chosen" to r.chosen.takeIf { it != "−" },
                "changed" to r.changed,
                "point" to h?.let { linkedMapOf("x" to it.x, "y" to it.y) },
                "key" to h?.let { linkedMapOf("left" to it.left, "top" to it.top, "right" to it.right, "bottom" to it.bottom) },
                "outside" to h?.let { DebugTable.outside(it) },
                // Записи до 204: расстояний нет.
                "distances" to l.keys.takeIf { it.isNotEmpty() }?.map { linkedMapOf("letter" to it.key.toString(), "dp" to it.dp) },
            )
        }
    }

    // ---- запись с отступами ----

    private fun write(sb: StringBuilder, v: Any?, depth: Int) {
        when (v) {
            is Map<*, *> -> block(sb, '{', '}', v.entries, v.values.all(::scalar), depth) { (k, e) -> sb.append(SuggestLog.str(k as String)).append(": "); write(sb, e, depth + 1) }
            is List<*> -> block(sb, '[', ']', v, v.all(::scalar), depth) { write(sb, it, depth + 1) }
            is String -> sb.append(SuggestLog.str(v))
            is Float -> sb.append(number(v.toDouble()))
            is Double -> sb.append(number(v))
            else -> sb.append(v)
        }
    }

    private fun scalar(v: Any?) = v !is Map<*, *> && v !is List<*>

    /** Простые значения — в одну строку, если их немного; иначе каждое — со своей. */
    private fun <T> block(sb: StringBuilder, open: Char, close: Char, items: Collection<T>, flat: Boolean, depth: Int, item: (T) -> Unit) {
        val oneLine = flat && items.size <= ONE_LINE
        sb.append(open)
        items.forEachIndexed { i, e ->
            if (i > 0) sb.append(if (oneLine) ", " else ",")
            if (!oneLine) sb.append('\n').append("  ".repeat(depth + 1))
            item(e)
        }
        if (!oneLine && items.isNotEmpty()) sb.append('\n').append("  ".repeat(depth))
        sb.append(close)
    }

    private fun number(v: Double): String = when {
        v.isNaN() || v.isInfinite() -> "null"
        v == Math.rint(v) && Math.abs(v) < 1e15 -> v.toLong().toString()
        else -> String.format(Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.')
    }

    private val NAME_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)
    private const val MAX_NAME = 40
    private const val ONE_LINE = 8
}
