package ru.voicelab.variants

/**
 * Итоговая правка надиктованного текста перед показом/вставкой: сниппеты, адрес поля
 * (почта/ссылка), числа и даты. Текст поля до диктовки и текст после курсора сюда не попадают.
 */
object DictationRewrite {
    data class Options(
        val address: AddressKind? = null,
        val snippetsEnabled: Boolean = false,
        val snippets: List<Snippet> = emptyList(),
        val numbers: Boolean = false,
        /** Вхождения сниппетов, отменённые пользователем (диапазоны в исходном тексте, включительно). */
        val suppressed: List<IntRange> = emptyList(),
    )

    /** Где в итоговом тексте оказалась подставленная фраза сниппета. */
    data class Applied(val sourceStart: Int, val sourceEnd: Int, val outStart: Int, val outEnd: Int)

    data class Result(val text: String, val applied: List<Applied>)

    fun rewrite(text: String, timing: Snippets.Timing?, options: Options): String =
        rewriteDetailed(text, timing, options).text

    fun rewriteDetailed(text: String, timing: Snippets.Timing?, options: Options): Result {
        if (text.isBlank()) return Result(text, emptyList())
        val lead = text.takeWhile { it.isWhitespace() }
        val trail = text.takeLastWhile { it.isWhitespace() }
        val core = text.trim()
        if (core.isEmpty()) return Result(text, emptyList())

        var reps = emptyList<Snippets.Replacement>()
        if (options.snippetsEnabled && options.snippets.isNotEmpty()) {
            val segs = if (timing != null && timing.words.isNotEmpty()) Snippets.segments(timing) else fallbackSegments(core)
            val skip = options.suppressed.mapNotNull { r ->
                val s = maxOf(0, r.first - lead.length)
                val e = minOf(core.length, r.last + 1 - lead.length)
                if (s < e) s..(e - 1) else null
            }
            reps = Snippets.replacements(core, segs, options.snippets,
                onlyClosedLast = timing != null && !timing.tailClosed, suppress = skip)
        }

        // Адрес почты/ссылки: сниппет, если сработал, вставляется как есть; иначе разбираем адрес.
        if (options.address != null) {
            if (reps.isNotEmpty()) {
                val (out, applied) = applyCore(core, reps) { it }
                return finish(lead, out, trail, applied)
            }
            val out = SpokenAddress.convert(core, options.address)
            return Result(lead + out + trail, emptyList())
        }

        val gap: (String) -> String = if (options.numbers) ({ RussianNumbers.rewrite(it) }) else ({ it })
        if (reps.isEmpty()) {
            val out = if (options.numbers) RussianNumbers.rewrite(core) else core
            return Result(lead + out + trail, emptyList())
        }
        val (out, applied) = applyCore(core, reps, gap)
        return finish(lead, out, trail, applied)
    }

    private class CoreApplied(val start: Int, val end: Int, val outStart: Int, val outEnd: Int)

    /** Замены сниппетов; куски между ними проходят через [gap]. */
    private fun applyCore(
        text: String,
        reps: List<Snippets.Replacement>,
        gap: (String) -> String,
    ): Pair<String, List<CoreApplied>> {
        val sb = StringBuilder()
        val applied = ArrayList<CoreApplied>(reps.size)
        var at = 0
        for (r in reps) {
            if (r.start > at) sb.append(gap(text.substring(at, r.start)))
            val outStart = sb.length
            sb.append(r.text)
            applied.add(CoreApplied(r.start, r.end, outStart, sb.length))
            at = r.end
        }
        if (at < text.length) sb.append(gap(text.substring(at)))
        return sb.toString() to applied
    }

    private fun finish(lead: String, out: String, trail: String, applied: List<CoreApplied>): Result {
        val leadLen = lead.length
        return Result(lead + out + trail, applied.map {
            Applied(it.start + leadLen, it.end + leadLen, it.outStart + leadLen, it.outEnd + leadLen)
        })
    }

    /** Нет разметки по времени: вся диктовка — одна фраза. */
    private fun fallbackSegments(text: String): List<List<String>> =
        listOf(Regex("[\\p{L}\\p{N}]+").findAll(text).map { it.value }.toList())

    private val SEND_WORD_RE = Regex("[\\p{L}\\p{N}]+")

    /** Слова команды отправки (одно или несколько), в нижнем регистре, ё → е. */
    fun commandWords(command: String = SEND_COMMAND): List<String> {
        val words = SEND_WORD_RE.findAll(command.lowercase().replace('ё', 'е')).map { it.value }.toList()
        return words.ifEmpty { listOf(SEND_COMMAND) }
    }

    /** Команда отправки — последнее слово (или несколько слов) текста; пробелы и знаки по краям не важны. */
    fun isSendCommand(word: String, command: String = SEND_COMMAND): Boolean =
        commandWords(command).let { cw -> cw.size == 1 && normalizeWord(word) == cw[0] }

    /**
     * Сколько последних слов [words] образуют команду [command], или 0.
     * Нужно, чтобы выкинуть команду и из слов итога диктовки, а не только из текста.
     */
    fun matchesCommandSuffix(words: List<String>, command: String = SEND_COMMAND): Int {
        val cw = commandWords(command)
        if (words.size < cw.size) return 0
        for (i in cw.indices) {
            if (normalizeWord(words[words.size - cw.size + i]) != cw[i]) return 0
        }
        return cw.size
    }

    /**
     * Убрать команду [command] (по умолчанию «отправить») в самом конце текста. null — в конце не команда.
     * Пробелы и знаки перед командой и после неё убираются; остальной текст не меняется.
     */
    fun stripTrailingCommand(text: String, command: String = SEND_COMMAND): String? {
        val end = text.trimEnd().length
        if (end == 0) return null
        val cw = commandWords(command)
        val matches = SEND_WORD_RE.findAll(text.substring(0, end)).toList()
        if (matches.size < cw.size) return null
        val tail = matches.subList(matches.size - cw.size, matches.size)
        for (i in cw.indices) {
            if (normalizeWord(tail[i].value) != cw[i]) return null
        }
        var cut = tail.first().range.first
        // «привет, отправить» → «привет»: знак перед командой тоже лишний.
        while (cut > 0 && (text[cut - 1].isWhitespace() || text[cut - 1] in ",;:-")) cut--
        return text.substring(0, cut).trimEnd()
    }

    private fun normalizeWord(w: String): String =
        SEND_WORD_RE.findAll(w.lowercase().replace('ё', 'е')).joinToString("") { it.value }

    const val SEND_COMMAND = "отправить"
}
