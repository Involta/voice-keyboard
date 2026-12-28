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

/** Последняя автокоррекция: [original] заменено на [corrected], за ним [separator]. Свайп влево сразу после — откат. */
data class AutoCorrection(val original: String, val corrected: String, val separator: String) {
    /** Текст перед курсором ещё кончается заменой — её можно откатить. */
    fun canRevert(before: CharSequence): Boolean = before.endsWith(corrected + separator)

    /** Как слово попало в текст. */
    enum class By {
        /** Пробелом или знаком: замену сделала клавиатура (автозамена или нейросеть) — свайп влево её откатывает. */
        SEPARATOR,
        /** Тапом по подсказке, ✦ или плашке: слово выбрал пользователь — отката нет. */
        TAP,
    }

    companion object {
        /** Что запомнить для отката свайпом после вставки [corrected] вместо [original]: только замену пробелом или знаком. */
        fun undoable(original: String, corrected: String, separator: String, by: By): AutoCorrection? =
            if (by == By.SEPARATOR && original != corrected) AutoCorrection(original, corrected, separator) else null
    }
}

/**
 * Отмена замены свайпом влево по клавишам (сборка 325): «Привет » → «Прмвет», курсор в конце
 * слова; пробел или знак после этого его не заменяют. ⌫ только стирает — по символу, ничего не
 * откатывает.
 */
object CorrectionUndo {
    /**
     * Заменённое слово ещё перед курсором (⌫ стёр разделитель): перед курсором — ровно оно.
     * Деление пробелом («привет как») — два слова: перед ними не буква слова.
     */
    fun offered(c: AutoCorrection, before: CharSequence): Boolean {
        if (!before.endsWith(c.corrected)) return false
        if (WordContext.of(before).typed == c.corrected) return true
        if (!c.corrected.contains(' ')) return false
        val at = before.length - c.corrected.length
        return at == 0 || before[at - 1].let { !(it.isLetterOrDigit() || it == '-' || it == '\'') }
    }

    /**
     * Свайп влево: вернуть исходное одним движением. Замена с разделителем перед курсором —
     * стереть «замена+разделитель», вставить «исходное+разделитель» (знак и перенос остаются,
     * пробел удаляется: курсор сразу после слова); ⌫ уже стёр разделитель — вернуть исходное на
     * место заменённого. Итог — (сколько стереть, что вставить) или null.
     */
    fun swipeBack(c: AutoCorrection, before: CharSequence): Pair<Int, String>? = when {
        c.separator == " " && c.canRevert(before) -> (c.corrected.length + 1) to c.original
        c.separator.isNotEmpty() && c.canRevert(before) -> (c.corrected.length + c.separator.length) to (c.original + c.separator)
        offered(c, before) -> c.corrected.length to c.original
        else -> null
    }

    /**
     * ⌫ после замены [c] стёр [erased] символов ([before] — текст перед курсором до стирания).
     * Стёрт только разделитель, заменённое слово цело — замену ещё можно отменить свайпом ([c]);
     * стёрли больше или замены перед курсором нет — null.
     */
    fun afterErase(c: AutoCorrection, before: CharSequence, erased: Int): AutoCorrection? =
        c.takeIf { it.separator.isNotEmpty() && erased == it.separator.length && it.canRevert(before) }

    /**
     * ⌫ после замены [c] стирает букву заменённого слова (разделитель уже стёрт): правка — замена
     * не подтверждена, но и не отменена.
     */
    fun edits(c: AutoCorrection, before: CharSequence): Boolean = offered(c, before)
}

/** Свайп влево по клавишам: что отменить — сделанную замену или ту, что сделал бы разделитель. */
object SwipeUndo {
    sealed class Action

    /**
     * До замены: набранное [word] оставить как есть — пробел, знак и ввод его не заменят (пока не
     * дописали буквы). Текст не меняется; в обучение — когда слово закончат ([Learner.keep]).
     */
    data class Keep(val word: String) : Action()

    /** После замены [correction]: стереть [erase] символов перед курсором, вставить [insert]. */
    data class Revert(val correction: AutoCorrection, val erase: Int, val insert: String) : Action() {
        /** Знак или перенос остались после слова (слово уже закончено). */
        val separatorKept: Boolean get() = insert.length > correction.original.length
    }

    /**
     * [last] — последняя замена разделителем, которую ещё можно отменить; [before] — текст перед
     * курсором; [kept] — слово, которое уже оставили; [replaces] — заменил бы разделитель
     * набираемое слово. Сначала — сделанная замена, затем — будущая; отменять нечего — null.
     */
    fun of(last: AutoCorrection?, before: CharSequence, kept: String?, replaces: (WordContext) -> Boolean): Action? {
        if (last != null) CorrectionUndo.swipeBack(last, before)?.let { (n, text) -> return Revert(last, n, text) }
        val ctx = WordContext.of(before)
        if (ctx.typed.isEmpty() || ctx.typed == kept || !replaces(ctx)) return null
        return Keep(ctx.typed)
    }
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
