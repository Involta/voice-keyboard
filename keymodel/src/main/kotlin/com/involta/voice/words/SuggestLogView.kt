package com.involta.voice.words

/**
 * Экран «Лог подсказок»: строки лога ([SuggestLog]) — в записи для списка и подробного разбора.
 * Новые сверху; поиск по набранному и вставленному слову.
 */
object SuggestLogView {
    /** Чем кончилось слово. */
    enum class Outcome(val label: String) {
        AUTOCORRECT("автозамена"),
        UNDONE("автозамена отменена"),
        NEURAL("нейросеть"),
        NEURAL_UNDONE("нейросеть отменена"),
        PICKED("выбрано из подсказок"),
        NONE("без автозамены"),
    }

    data class Record(
        /** Время, мс с 1970; старые строки — null. */
        val time: Long?,
        val typed: String,
        val inserted: String,
        val outcome: Outcome,
        val explanation: Explanation,
        /** Строка лога: по ней запись удаляется. */
        val line: String = "",
        /** Раскладка набора; null — запись до сборки 208. */
        val layout: KeyLayout? = null,
    ) {
        /** Есть точки касаний (координаты в dp пишутся с 204). */
        val hasTouches: Boolean get() = explanation.letters.any { it.touch?.hit != null }

        /** Раскладка для картинки: сохранённая, иначе обычная русская (записи 204–207). */
        val pictureLayout: KeyLayout get() = layout ?: KeyLayout(case = KeyLayout.caseOf(typed))

        /** «набрано → вставлено»; слово не менялось или автозамену отменили — одно набранное слово. */
        val title: String get() =
            if (inserted.isEmpty() || inserted == typed || outcome == Outcome.UNDONE || outcome == Outcome.NEURAL_UNDONE) typed else "$typed → $inserted"

        /** Выделять цветом: автозамена, замена нейросети или их отмена. */
        val highlighted: Boolean get() = outcome == Outcome.AUTOCORRECT || outcome == Outcome.UNDONE ||
            outcome == Outcome.NEURAL || outcome == Outcome.NEURAL_UNDONE
    }

    /** Записи из строк файла: новые сверху; битые строки пропускаются; [query] — по слову. */
    fun records(lines: List<String>, query: String = ""): List<Record> {
        val q = query.trim()
        return lines.asReversed().mapNotNull { parse(it) }
            // Только автозамены (старые записи без неё не показываются).
            .filter { it.highlighted }
            .filter { q.isEmpty() || it.typed.contains(q, ignoreCase = true) || it.inserted.contains(q, ignoreCase = true) }
    }

    @Suppress("UNCHECKED_CAST")
    fun parse(line: String): Record? = runCatching {
        val o = MiniJson.parse(line) as Map<String, Any?>
        fun str(k: String) = o[k] as? String
        fun int(m: Map<String, Any?>, k: String) = (m[k] as? Double)?.toInt() ?: 0
        val typed = str("typed") ?: return null
        val inserted = str("inserted").orEmpty()
        val how = str("how")
        val undone = o["undone"] == true
        val outcome = when {
            how == "autocorrect" && undone -> Outcome.UNDONE
            how == "autocorrect" -> Outcome.AUTOCORRECT
            how == "neural" && undone -> Outcome.NEURAL_UNDONE
            how == "neural" -> Outcome.NEURAL
            how == "picked" -> Outcome.PICKED
            else -> Outcome.NONE
        }
        val letters = (o["touches"] as? List<Any?>).orEmpty().mapNotNull { t ->
            val m = t as? Map<String, Any?> ?: return@mapNotNull null
            val c = (m["c"] as? String)?.firstOrNull() ?: return@mapNotNull null
            val dx = m["dx"] as? Double
            val dy = m["dy"] as? Double
            val hit = (m["hit"] as? List<Any?>)?.mapNotNull { (it as? Double)?.toFloat() }?.takeIf { it.size == 6 }
                ?.let { h -> KeyHit(h[0], h[1], h[2], h[3], h[4], h[5]) }
            val touch = if (dx != null && dy != null) Touch(dx.toFloat(), dy.toFloat(), hit) else null
            // Старые записи (до сборки 204): «top» — вероятности, dp нет.
            val keys = (m["keys"] as? List<Any?>).orEmpty().mapNotNull { p ->
                val a = p as? List<Any?> ?: return@mapNotNull null
                val k = (a.getOrNull(0) as? String)?.firstOrNull() ?: return@mapNotNull null
                KeyCost(k, (a.getOrNull(1) as? Double)?.toInt() ?: 0)
            }
            Explanation.Letter(c, touch, keys, m["miss"] == true)
        }
        val candidates = (o["candidates"] as? List<Any?>).orEmpty().mapNotNull { c ->
            val m = c as? Map<String, Any?> ?: return@mapNotNull null
            val source = runCatching { Explanation.Source.valueOf((m["src"] as? String).orEmpty().uppercase()) }
                .getOrDefault(Explanation.Source.CORRECTION)
            Explanation.Candidate((m["w"] as? String).orEmpty(), source, (m["edits"] as? String).orEmpty(),
                int(m, "cost"), int(m, "freq"), int(m, "bonus"), int(m, "total"))
        }
        val checks = (o["checks"] as? List<Any?>).orEmpty().mapNotNull { c ->
            val m = c as? Map<String, Any?> ?: return@mapNotNull null
            (m["text"] as? String).orEmpty().let { t -> Explanation.Check(m["ok"] == true, t, m["short"] as? String ?: t) }
        }
        // Сборка 335: таблица и строки причин; в записях до неё их нет.
        fun option(v: Any?): Explanation.Option? = (v as? List<Any?>)?.let { a ->
            Explanation.Option(a.getOrNull(0) as? String ?: return@let null, (a.getOrNull(1) as? Double)?.toInt() ?: return@let null, (a.getOrNull(2) as? Double)?.toInt() ?: return@let null,
                a.getOrNull(3) as? String, a.getOrNull(4) == true)
        }
        val table = (o["table"] as? Map<String, Any?>)?.let { t ->
            option(t["typed"])?.let { Explanation.Table((t["words"] as? List<Any?>).orEmpty().mapNotNull(::option), it, t["known"] == true) }
        }
        val why = (o["why"] as? List<Any?>).orEmpty().mapNotNull { v ->
            val a = v as? List<Any?> ?: return@mapNotNull null
            (a.getOrNull(1) as? String)?.let { Explanation.Check(a[0] != "no", it, rule = a[0] == "rule", name = a.getOrNull(2) as? String ?: "") }
        }
        val auto = str("auto")
        val x = Explanation(typed, letters, candidates, (o["typedFreq"] as? Double)?.toInt(),
            Explanation.Decision(auto, checks, (o["rule"] as? String).orEmpty(), why), Suggestions.None,
            tuning = (o["tuning"] as? String) ?: TouchTuning.PORTRAIT.name, table = table)
        val layout = (o["layout"] as? Map<String, Any?>)?.let { k ->
            KeyLayout(
                lang = com.involta.voice.keys.Lang.entries.firstOrNull { it.tag == k["lang"] } ?: com.involta.voice.keys.Lang.RU,
                sheet = runCatching { com.involta.voice.keys.Sheet.valueOf((k["sheet"] as String).uppercase()) }.getOrDefault(com.involta.voice.keys.Sheet.LETTERS),
                case = runCatching { com.involta.voice.keys.LetterCase.valueOf((k["case"] as String).uppercase()) }.getOrDefault(com.involta.voice.keys.LetterCase.LOWER),
                digitsRow = k["digits"] != false,
                widthDp = (k["width"] as? Double)?.toFloat() ?: KeyRects.PHONE_WIDTH_DP,
                shortSideDp = (k["short"] as? Double)?.toFloat(),
            )
        }
        Record((o["time"] as? Double)?.toLong(), typed, inserted, outcome, x, line, layout)
    }.getOrNull()
}
