package com.involta.voice.fix

/** Что проверяет нейросеть: текущее предложение до курсора, вместе с набираемым словом. */
object FixText {
    /** Сколько текста перед курсором читать из поля. */
    const val READ = 400

    /** Вход модели: [text] начинается в поле на [start]. */
    data class Input(val start: Int, val text: String)

    /**
     * Текущее предложение до курсора. [before] — текст перед курсором, [cursor] — позиция курсора
     * в поле. Набираемое слово у курсора проверяется тоже (исправление готово к пробелу); если
     * курсор внутри слова ([wordContinues] — после курсора буква), это слово не берётся.
     * null — проверять нечего.
     */
    fun sentence(before: CharSequence, cursor: Int, wordContinues: Boolean = false): Input? {
        if (cursor < before.length) return null
        var end = before.length
        if (wordContinues) while (end > 0 && isWordChar(before[end - 1])) end--
        var start = 0
        for (i in end - 1 downTo 0) {
            val c = before[i]
            if (c == '\n' || (c in ".!?…" && i + 1 < end && before[i + 1].isWhitespace())) { start = i + 1; break }
        }
        // Текст обрезан по READ: первое слово могло попасть не целиком.
        if (start == 0 && before.length >= READ) while (start < end && isWordChar(before[start])) start++
        while (start < end && before[start].isWhitespace()) start++
        val text = before.substring(start, end).trimEnd()
        if (WordAlign.words(text).isEmpty()) return null
        return Input(cursor - before.length + start, text)
    }

    /**
     * Ограничить вход [max] токенами: лишние слова отбрасываются с начала. [count] — число токенов
     * текста.
     */
    fun clip(input: Input, max: Int, count: (String) -> Int): Input {
        if (count(input.text) <= max) return input
        for (w in WordAlign.words(input.text).drop(1)) {
            val rest = input.text.substring(w.start)
            if (count(rest) <= max) return Input(input.start + w.start, rest)
        }
        val last = WordAlign.words(input.text).last()
        return Input(input.start + last.start, input.text.substring(last.start))
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '-' || c == '\'' || c == '’'
}

/**
 * Применить исправление по тапу: заменить именно то слово (по позиции), если текст там не
 * изменился. Курсор остаётся на месте (сдвигается на разницу длин, если слово перед ним).
 */
object FixApply {
    data class Edit(val start: Int, val end: Int, val text: String, val cursor: Int)

    /** [before] — текст перед курсором, [cursor] — позиция курсора в поле. null — текст изменился. */
    fun plan(before: CharSequence, cursor: Int, fix: Fix): Edit? {
        val base = cursor - before.length
        val i = fix.start - base
        val j = fix.end - base
        if (i < 0 || j > before.length || j - i != fix.from.length) return null
        if (before.subSequence(i, j).toString() != fix.from) return null
        if (i > 0 && before[i - 1].isLetterOrDigit()) return null
        if (j < before.length && before[j].isLetterOrDigit()) return null
        return Edit(fix.start, fix.end, fix.to, cursor + fix.to.length - fix.from.length)
    }

    /** Исправление ещё стоит в тексте (его не поправили сами). */
    fun stillThere(before: CharSequence, cursor: Int, fix: Fix): Boolean = plan(before, cursor, fix) != null

    /** Какое исправление показывать: ближайшее к курсору (последнее перед ним). */
    fun nearest(fixes: List<Fix>): Fix? = fixes.maxByOrNull { it.end }
}

/**
 * Что делать с ответом нейросети: какое исправление показать в ячейке ✦ и какое поставит пробел.
 * Ответ свежий, только если проверенный текст — всё ещё конец текущего предложения на том же месте.
 */
object NeuralPick {
    /** Ответ на [run] относится к тексту [now] (текущее предложение): текст с тех пор не менялся. */
    fun fresh(run: FixText.Input, now: FixText.Input?): Boolean =
        now != null && now.text.endsWith(run.text) && now.start + now.text.length - run.text.length == run.start

    /**
     * Исправление набираемого слова (кончается у курсора), если ответ свежий и слово на месте —
     * его ставит пробел и тап по ✦. Иначе null: пробел работает как обычно.
     */
    fun forSpace(run: FixText.Input?, fixes: List<Fix>, before: CharSequence, cursor: Int): Fix? {
        if (run == null || !fresh(run, FixText.sentence(before, cursor))) return null
        return fixes.firstOrNull { it.end == cursor && FixApply.stillThere(before, cursor, it) }
    }

    /** Что показать в ✦: исправление набираемого слова, иначе ближайшее к курсору из тех, что на месте. */
    fun shown(fixes: List<Fix>, before: CharSequence, cursor: Int): Fix? {
        val there = fixes.filter { FixApply.stillThere(before, cursor, it) }
        return there.firstOrNull { it.end == cursor } ?: FixApply.nearest(there)
    }
}

/**
 * Когда вариант нейросети меняет текст: только по нажатию на её подсказку ✦. Пробел, знак и
 * ответ модели в фоне текст не меняют — на пробеле работает только автозамена по касаниям.
 */
object NeuralUse {
    /** Пробел или знак после слова: вариант нейросети не ставится никогда (остаётся подсказкой). */
    @Suppress("UNUSED_PARAMETER")
    fun onSeparator(run: FixText.Input?, fixes: List<Fix>, before: CharSequence, cursor: Int): Fix? = null

    /** Нажали ✦ у набираемого слова: показанный вариант [shown], если слово ещё на месте. */
    fun onTap(shown: Fix?, before: CharSequence, cursor: Int): Fix? =
        shown?.takeIf { it.end == cursor && FixApply.stillThere(before, cursor, it) }
}

/** Строки блока «Нейросеть» окна отладки: вход, выход, найденные замены, время. */
object FixDebug {
    fun lines(input: String, output: String, fixes: List<Fix>, ms: Long): List<String> =
        listOf("Вход: $input", "Выход: $output") +
            (if (fixes.isEmpty()) listOf("Замен слов нет") else fixes.map { "✦ ${it.from} → ${it.to}" }) +
            "Время: $ms мс"
}
