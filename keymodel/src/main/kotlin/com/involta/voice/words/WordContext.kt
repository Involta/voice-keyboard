package com.involta.voice.words

/**
 * Набранная часть слова перед курсором и слово перед ней (для подсказок). Цифра — часть слова
 * («3дшка», «covid19»): такое слово не подсказывается и не исправляется, а следующим словам
 * предыдущим не служит.
 */
data class WordContext(val typed: String, val previous: String?) {
    companion object {
        private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '-' || c == '\''

        /**
         * Из текста перед курсором. Слово перед набираемым берётся, только если между ними
         * пробелы (после точки, запятой, переноса строки — без «следующего слова»).
         */
        fun of(before: CharSequence): WordContext {
            var i = before.length
            while (i > 0 && isWordChar(before[i - 1])) i--
            val typed = before.substring(i).trimStart('-', '\'')
            var j = i
            while (j > 0 && before[j - 1] == ' ') j--
            if (j == i || j == 0 || !isWordChar(before[j - 1])) return WordContext(typed, null)
            var k = j
            while (k > 0 && isWordChar(before[k - 1])) k--
            val previous = before.substring(k, j).trim('-', '\'')
            return WordContext(typed, previous.takeIf { p -> p.isNotEmpty() && p.none { it.isDigit() } })
        }
    }
}

/** Последняя автокоррекция: [original] заменено на [corrected], за ним [separator]. ⌫ сразу после — откат. */
data class AutoCorrection(val original: String, val corrected: String, val separator: String) {
    /** Текст перед курсором ещё кончается заменой — её можно откатить. */
    fun canRevert(before: CharSequence): Boolean = before.endsWith(corrected + separator)

    /** Как слово попало в текст. */
    enum class By {
        /** Пробелом или знаком: замену сделала клавиатура (автозамена или нейросеть) — ⌫ её откатывает. */
        SEPARATOR,
        /** Тапом по подсказке, ✦ или плашке: слово выбрал пользователь — ⌫ стирает как обычно. */
        TAP,
    }

    companion object {
        /** Что запомнить для отката ⌫ после вставки [corrected] вместо [original]: только замену пробелом или знаком. */
        fun undoable(original: String, corrected: String, separator: String, by: By): AutoCorrection? =
            if (by == By.SEPARATOR && original != corrected) AutoCorrection(original, corrected, separator) else null
    }
}

/**
 * Отмена замены, как у iPhone: ⌫ сразу после замены пробелом или знаком стирает только
 * разделитель, курсор — в конце заменённого слова, слева в подсказках — исходное в кавычках.
 * Тап по нему возвращает исходное (без пробела); пробел или знак после этого его не заменяют.
 */
object CorrectionUndo {
    /** ⌫ сразу после замены [c]: стереть только разделитель (его длина) — или null, если замены перед курсором уже нет. */
    fun eraseSeparator(c: AutoCorrection, before: CharSequence): Int? =
        c.separator.length.takeIf { it > 0 && c.canRevert(before) }

    /**
     * Исходное ещё можно вернуть: перед курсором — ровно заменённое слово. Деление пробелом
     * («привет как») — два слова: перед ними не буква слова.
     */
    fun offered(c: AutoCorrection, before: CharSequence): Boolean {
        if (!before.endsWith(c.corrected)) return false
        if (WordContext.of(before).typed == c.corrected) return true
        if (!c.corrected.contains(' ')) return false
        val at = before.length - c.corrected.length
        return at == 0 || before[at - 1].let { !(it.isLetterOrDigit() || it == '-' || it == '\'') }
    }

    /** Строка подсказок: исходное — слева в кавычках, заменённое — в середине; без плашки. */
    fun row(c: AutoCorrection): Suggestions = Suggestions(c.original, c.corrected, null, null, original = c.original)

    /**
     * Свайп влево: вернуть исходное одним движением. Замена с разделителем перед курсором —
     * стереть «замена+разделитель», вставить «исходное+разделитель» (знак и перенос остаются,
     * пробел удаляется: курсор сразу после слова); ⌫ уже стёр разделитель — как тап по исходному.
     * Итог — (сколько стереть, что вставить) или null.
     */
    fun swipeBack(c: AutoCorrection, before: CharSequence): Pair<Int, String>? = when {
        c.separator == " " && c.canRevert(before) -> (c.corrected.length + 1) to c.original
        c.separator.isNotEmpty() && c.canRevert(before) -> (c.corrected.length + c.separator.length) to (c.original + c.separator)
        offered(c, before) -> c.corrected.length to c.original
        else -> null
    }

    /**
     * Портрет (строки подсказок нет): ⌫ сразу после замены [c] возвращает исходное одним нажатием —
     * стереть «замена+разделитель», вставить исходное без разделителя («Привет » → «привкт»,
     * «Привет,» → «привкт»). Итог — (сколько стереть, что вставить) или null, если перед курсором
     * замены с разделителем уже нет.
     */
    fun eraseBack(c: AutoCorrection, before: CharSequence): Pair<Int, String>? =
        if (c.separator.isNotEmpty() && c.canRevert(before)) (c.corrected.length + c.separator.length) to c.original else null

    /** Тап по исходному: заменённое слово перед курсором (его длина) меняется на [AutoCorrection.original]. */
    fun restoreLength(c: AutoCorrection): Int = c.corrected.length
}

/**
 * Автозамена при пробеле, знаке или переносе строки: ровно решение плашки — подсказки, посчитанные для слова
 * перед курсором с касаниями его букв. Касания берутся до сброса (пробел и знак их сбрасывают).
 * Нет плашки — слово не меняется.
 */
object SeparatorFix {
    /**
     * [plate] — подсказки для слова и его касаний (готовый итог строки или расчёт на месте);
     * вызывать до [WordTouches.clear]. Итог — замена или null.
     */
    fun decide(ctx: WordContext, touches: WordTouches, plate: (WordContext, List<Touch?>?) -> Suggestions?): AutoCorrection? =
        decide(ctx, touches.forWord(ctx.typed), plate)

    /** Только пробел, знак и перенос строки; при отправке (действие Enter) слово не исправляется. */
    fun decide(ctx: WordContext, wordTouches: List<Touch?>?, plate: (WordContext, List<Touch?>?) -> Suggestions?): AutoCorrection? =
        decide(ctx, wordTouches, " ", plate)

    /**
     * То же для слова, законченного [separator] (пробел, знак, перенос): «буква вместо пробела»
     * ([Suggestions.bySpace]) делает только пробел.
     */
    fun decide(ctx: WordContext, wordTouches: List<Touch?>?, separator: String, plate: (WordContext, List<Touch?>?) -> Suggestions?): AutoCorrection? {
        if (ctx.typed.isEmpty()) return null
        val s = plate(ctx, wordTouches) ?: return null
        if (s.bySpace && separator != " ") return null
        val fix = s.autocorrect ?: return null
        if (fix == ctx.typed) return null
        return AutoCorrection(ctx.typed, fix, "")
    }
}
