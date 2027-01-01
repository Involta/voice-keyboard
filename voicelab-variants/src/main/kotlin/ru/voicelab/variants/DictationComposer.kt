package ru.voicelab.variants

import java.util.BitSet

/**
 * Текст одной диктовки поверх потоковой гипотезы распознавания.
 *
 * Гипотеза — все слова диктовки с начала записи; она приходит заново на каждом шаге и может
 * меняться. ⌫ и ↵ «замораживают» текущую гипотезу в [committed] и запоминают границу — сколько
 * слов гипотезы уже учтено. Дальше показываются только слова гипотезы после границы, поэтому
 * стёртое слово не возвращается из потока.
 *
 * [prefix] — текст поля перед курсором, куда идёт диктовка: он входит в текст, и ⌫ стирает
 * слова перед курсором и в нём, когда слова диктовки кончились.
 *
 * ↵ и знаки с клавиатуры ([type]) с моментом нажатия (секунды от начала записи) — метки по
 * времени: видны сразу (курсор — после метки, на новой строке для ↵), а слова, сказанные до
 * нажатия, допечатываются перед меткой, даже если распознались позже; сказанные после — за ней.
 * Когда сказанное до нажатия распознано и устоялось ([resolve]), метка закрепляется вместе с
 * текстом перед ней — туда больше ничего не добавляется и модель его не переписывает.
 *
 * После ⌫ первое новое слово получает регистр первой буквы стёртого: стёрли «Привет» — новое с
 * заглавной, стёрли «дела» — со строчной. Слова целиком заглавными (APK, ПК) не меняются.
 */
class DictationComposer(prefix: String = "") {
    /** Текст и подсветка последнего слова [highlightStart, highlightEnd); -1, если подсветки нет. */
    data class View(val text: String, val highlightStart: Int, val highlightEnd: Int)

    private val committed = StringBuilder(prefix)
    // Речь и автоматические пробелы между словами. Префикс, набор и метки остаются вне маски.
    private val speech = BitSet()

    private var boundary = 0
    private var words: List<String> = emptyList()
    /** Начало каждого слова гипотезы по меткам модели, секунды от начала записи; пусто — времени нет. */
    private var starts: List<Double> = emptyList()
    /**
     * Ждущая метка по моменту нажатия: перенос «\n» или набранный текст. [seen] — слова до нажатия
     * на прошлом шаге модели (после нажатия + [RESOLVE_LAG_S]); те же на следующем шаге — устоялись.
     */
    private class Mark(val atS: Double, var text: String) { var seen: List<String>? = null }
    /** Ждущие метки (ещё не вписанные в [committed]), по возрастанию момента. */
    private val pending = mutableListOf<Mark>()

    /** Есть перенос, который ждёт распознавания (кнопка ↵ подсвечена). */
    val breakWaiting: Boolean get() = pending.any { it.text == "\n" }
    /** Регистр первой буквы последнего стёртого слова: true — заглавная; null — не менять. */
    private var caseAfterErase: Boolean? = null
    /** После ⌫ подсвечено слово перед курсором, даже если это не слово диктовки. */
    private var highlightBeforeCursor = false

    /** Новая гипотеза (все слова с начала записи). */
    fun update(hypothesis: List<String>, wordStarts: List<Double> = emptyList()): View {
        words = hypothesis
        starts = if (wordStarts.size == hypothesis.size) wordStarts else emptyList()
        return view()
    }

    /**
     * ⌫: стереть слово прямо перед курсором — подсвеченное или, если подсветки нет, предыдущее
     * (вместе с прилипшей пунктуацией и пробелом перед ним); перед курсором перенос строки —
     * сначала его. Потом подсвечено слово перед курсором. Пустой текст — ничего.
     */
    fun backspace(): View {
        // Метка ещё ждёт — ⌫ отменяет её, как будто ↵ (знак) не нажимали.
        val waiting = pending.lastOrNull()
        if (waiting != null) {
            pending.remove(waiting)
            return view()
        }
        freeze()
        var end = committed.length
        while (end > 0 && committed[end - 1] == ' ') end--
        if (end > 0 && committed[end - 1] == '\n') {
            end--
            caseAfterErase = null
        } else {
            val wordEnd = end
            while (end > 0 && !committed[end - 1].isWhitespace()) end--
            caseAfterErase = caseOf(committed.substring(end, wordEnd))
            while (end > 0 && committed[end - 1] == ' ') end--
        }
        speech.clear(end, committed.length)
        committed.setLength(end)
        highlightBeforeCursor = true
        return view()
    }

    /**
     * ↵: перенос строки; следующее слово — как его выдала модель (без заглавной). [atS] — момент нажатия от начала записи:
     * перенос виден сразу, курсор — на новой строке; слова, начатые до нажатия (их распознавание
     * может отставать), допечатываются над ним, пока [resolve] не закрепит его.
     * Новый ↵, пока ждёт прошлый, встаёт в очередь за ним.
     * Без [atS] — сразу в конец текущего текста.
     */
    fun newline(atS: Double? = null): View {
        caseAfterErase = null
        if (atS != null) return type("\n", atS)
        freeze()
        var end = committed.length
        while (end > 0 && committed[end - 1] == ' ') end--
        speech.clear(end, committed.length)
        committed.setLength(end)
        committed.append('\n')
        highlightBeforeCursor = false
        return view()
    }

    /**
     * Текст с клавиатуры (знак препинания) в конце диктовки в момент [atS]: стоит на месте сразу;
     * слова, сказанные до нажатия, — перед ним, после — за ним. Закрепляется, как перенос.
     */
    fun type(text: String, atS: Double): View {
        if (text.isEmpty()) return view()
        if (text == " " && doubleSpace()) return view()
        pending.add(Mark(atS, text))
        pending.sortBy { it.atS }
        highlightBeforeCursor = false
        return view()
    }

    /**
     * Текст с клавиатуры не в конце, в позиции [pos] показанного текста: остаётся на своём месте.
     * Внутри слов диктовки — всё показанное закрепляется, и вставка идёт в закреплённый текст.
     */
    fun insertAt(pos: Int, text: String): View {
        if (pos > committed.length) freeze()
        val at = pos.coerceIn(0, committed.length)
        manualEdit(at, at, text)
        highlightBeforeCursor = false
        return view()
    }

    /** Текст перед курсором правили иначе (стёрли, заменили): закрепить его как есть. */
    fun replaceText(text: String): View {
        freeze()
        val left = committed.commonPrefixWith(text).length
        val right = minOf(committed.commonSuffixWith(text).length, minOf(committed.length, text.length) - left)
        manualEdit(left, committed.length - right, text.substring(left, text.length - right))
        highlightBeforeCursor = false
        return view()
    }

    private fun manualEdit(start: Int, end: Int, replacement: String) {
        val tail = speech.get(end, committed.length)
        speech.clear(start, committed.length)
        var i = tail.nextSetBit(0)
        while (i >= 0) {
            speech.set(start + replacement.length + i)
            i = tail.nextSetBit(i + 1)
        }
        committed.replace(start, end, replacement)
    }

    /** На паузе или при вставке. В потоке оставляем гипотезу и временные метки без правок. */
    fun finish(rules: DictationRules): DictationRules.Result {
        resolveAll()
        val spoken = speech.clone() as BitSet
        val original = compose(spoken)
        return rules.apply(original, spoken)
    }

    /**
     * Шаг модели: распознано звука до [decodedS] (секунды от начала записи). Первая ждущая
     * метка закрепляется, когда
     * - звук обработан до момента нажатия + [RESOLVE_LAG_S] и слова до нажатия не изменились
     *   с прошлого такого шага (устоялись), или
     * - прошло [RESOLVE_TIMEOUT_S] звука после нажатия (предохранитель).
     * Закреплённая метка замораживает текст перед собой. true — что-то закрепилось.
     */
    fun resolve(decodedS: Double): Boolean {
        var changed = false
        while (pending.isNotEmpty()) {
            val b = pending.first()
            if (decodedS < b.atS + RESOLVE_LAG_S) break
            val before = wordsBefore(b.atS)
            val stable = b.seen == before
            if (!stable && decodedS < b.atS + RESOLVE_TIMEOUT_S) {
                b.seen = before
                break
            }
            commitMark(pending.removeAt(0))
            changed = true
        }
        return changed
    }

    /**
     * Второй пробел подряд — точка: «слово␣» + пробел → «слово.␣» (как на клавиатуре). Первый
     * пробел — метка по моменту нажатия, а слово перед ним часто ещё не распознано, поэтому
     * точка ставится в саму метку (на момент первого пробела), а не по тексту перед курсором.
     * true — пробел стал точкой.
     */
    private fun doubleSpace(): Boolean {
        val last = pending.lastOrNull()
        if (last != null) {
            // После метки уже есть слова — пробел не второй подряд.
            if (last.text != " " || splitAt(last.atS) < words.size) return false
            val before = composeBefore(last)
            if (before.isNotEmpty() && !before.last().isLetterOrDigit() && before.last() != ' ') return false
            last.text = ". "
            return true
        }
        if (hasLive()) return false
        val n = committed.length
        if (n < 2 || committed[n - 1] != ' ' || !committed[n - 2].isLetterOrDigit()) return false
        committed.setLength(n - 1)
        committed.append(". ")
        return true
    }

    /** Показанный текст до метки [m]. */
    private fun composeBefore(m: Mark): String {
        val out = StringBuilder(committed)
        var i = boundary
        var first = true
        for (p in pending) {
            val k = maxOf(splitAt(p.atS), i)
            if (appendWords(out, i, k, first)) first = false
            if (p === m) return out.toString()
            appendMark(out, p.text)
            i = k
        }
        return out.toString()
    }

    /** Конец записи: ждущие метки встают по времени в итоговый текст. */
    fun resolveAll() {
        while (pending.isNotEmpty()) commitMark(pending.removeAt(0))
    }

    /**
     * Индекс первого слова после границы, начатого после момента [atS]; без времени — конец.
     * Слово, начатое до нажатия, остаётся над переносом, даже если договорено после.
     */
    private fun splitAt(atS: Double): Int {
        if (starts.isEmpty()) return words.size
        for (i in boundary until words.size) if (starts[i] > atS + START_LAG_S) return i
        return words.size
    }

    private fun wordsBefore(atS: Double): List<String> = words.subList(boundary.coerceAtMost(words.size), splitAt(atS).coerceAtLeast(boundary.coerceAtMost(words.size)))

    /** Слова до момента метки и сама метка — в [committed]; дальше показываются только слова после. */
    private fun commitMark(m: Mark) {
        val k = maxOf(splitAt(m.atS), boundary)
        val text = StringBuilder(committed)
        appendWords(text, boundary, k, track = speech)
        committed.setLength(0)
        committed.append(text)
        if (words.subList(boundary.coerceAtMost(k), k).any { it.isNotBlank() }) caseAfterErase = null
        boundary = maxOf(boundary, k)
        appendMark(committed, m.text)
        if (m.text == "\n") caseAfterErase = null
        highlightBeforeCursor = false
    }

    fun view(): View {
        val text = compose()
        var end = text.length
        if (end == 0 || text[end - 1].isWhitespace()) return View(text, -1, -1)
        // Слово поля до начала диктовки не подсвечивается, пока его не коснулся ⌫.
        if (!hasLive() && !highlightBeforeCursor) return View(text, -1, -1)
        var start = end
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        return View(text, start, end)
    }

    private fun hasLive(): Boolean = words.drop(boundary).any { it.isNotBlank() }

    /** Показанный текст: [committed], слова гипотезы после границы и ждущие метки между ними по времени. */
    private fun compose(track: BitSet? = null): String {
        val out = StringBuilder(committed)
        var i = boundary
        var first = true
        for (m in pending) {
            val k = maxOf(splitAt(m.atS), i)
            if (appendWords(out, i, k, first, track)) first = false
            appendMark(out, m.text)
            i = k
        }
        appendWords(out, i, words.size, first, track)
        return out.toString()
    }

    /** Слова гипотезы [from, until) через пробел; [first] — первое слово диктовки (регистр после ⌫). true — что-то добавлено. */
    private fun appendWords(out: StringBuilder, from: Int, until: Int, first: Boolean = true, track: BitSet? = null): Boolean {
        var isFirst = first
        var added = false
        for (i in from until until) {
            val w = words[i]
            if (w.isBlank()) continue
            val start = out.length
            if (out.isNotEmpty() && !out.last().isWhitespace() && out.last() !in NO_SPACE_AFTER) out.append(' ')
            out.append(if (isFirst) applyCase(w, caseAfterErase) else w)
            track?.set(start, out.length)
            isFirst = false
            added = true
        }
        return added
    }

    /** Метка: перенос — без пробелов перед ним; знак — как набран, вплотную к слову. */
    private fun appendMark(out: StringBuilder, text: String) {
        if (text.startsWith('\n')) {
            var end = out.length
            while (end > 0 && out[end - 1] == ' ') end--
            out.setLength(end)
        }
        out.append(text)
    }

    /** Всё показанное (с ждущими метками) — в [committed]. */
    private fun freeze() {
        val text = compose(speech)
        committed.setLength(0)
        committed.append(text)
        if (words.drop(boundary).any { it.isNotBlank() }) caseAfterErase = null
        boundary = maxOf(boundary, words.size)
        pending.clear()
    }

    companion object {
        /**
         * Запаздывание метки начала слова у модели относительно звука (GigaAM v4 RNNT stream,
         * замер на тестовых записях: медиана 0,22 с, p10–p90 0,1–0,3 с): слово с меткой начала не
         * позже нажатия + этого запаса начато до нажатия.
         */
        const val START_LAG_S = 0.2

        /** После этих знаков слово идёт без пробела. */
        private const val NO_SPACE_AFTER = "([«„"

        /** Сколько звука после нажатия ↵ нужно распознать, чтобы слова до нажатия устоялись. */
        const val RESOLVE_LAG_S = 0.3

        /** Дольше (секунды звука после нажатия) перенос не ждёт, даже если слова ещё меняются. */
        const val RESOLVE_TIMEOUT_S = 1.5

        /** Слова гипотезы из строки. */
        fun split(text: String): List<String> = text.split(' ', '\n', '\t').filter { it.isNotEmpty() }

        /** Регистр первой буквы слова; слово целиком заглавными (APK) или без букв — null. */
        private fun caseOf(word: String): Boolean? {
            val letters = word.filter { it.isLetter() }
            if (letters.isEmpty() || isAllCaps(letters)) return null
            return letters.first().isUpperCase()
        }

        private fun isAllCaps(letters: String) = letters.length > 1 && letters.all { it.isUpperCase() }

        private fun applyCase(w: String, upper: Boolean?): String {
            if (upper == null) return w
            val letters = w.filter { it.isLetter() }
            if (letters.isEmpty() || isAllCaps(letters)) return w
            if (upper) return capitalize(w)
            val i = w.indexOfFirst { it.isLetter() }
            return w.substring(0, i) + w[i].lowercaseChar() + w.substring(i + 1)
        }

        private fun capitalize(s: String): String {
            val i = s.indexOfFirst { it.isLetter() }
            if (i < 0 || s[i].isUpperCase()) return s
            return s.substring(0, i) + s[i].uppercaseChar() + s.substring(i + 1)
        }
    }
}
