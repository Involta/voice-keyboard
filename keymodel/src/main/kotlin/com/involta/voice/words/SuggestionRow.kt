package com.involta.voice.words

import com.involta.voice.keys.Lang

/** Что показывает строка подсказок. */
object SuggestionRow {
    /** Поле ввода, как его видит строка подсказок. */
    data class Field(
        /** Обычный текст (не адрес, не почта, не «сырое» поле). */
        val plainText: Boolean,
        val password: Boolean,
        /** Поле запретило подсказки (TYPE_TEXT_FLAG_NO_SUGGESTIONS): в обычном тексте подсказки всё равно есть, автозамены нет (285). */
        val noSuggestions: Boolean,
        /** Адресная строка (как в Chrome): подсказки слов есть, автозамены нет. */
        val uri: Boolean = false,
    )

    /**
     * Строка подсказок в этом поле: подсказки включены, русская или английская раскладка, обычное
     * текстовое поле (с 285 — и с запретом подсказок, как личные сообщения Instagram) или адресная
     * строка без запрета (не пароль, не почта). Иначе — пустая.
     */
    fun allowed(suggestionsOn: Boolean, lang: Lang, field: Field): Boolean =
        suggestionsOn && (lang == Lang.RU || lang == Lang.EN) &&
            (field.plainText || (field.uri && !field.noSuggestions)) && !field.password

    /** Слова по умолчанию: курсор в начале предложения (слово не начато); в адресной строке — нет. */
    fun showStart(suggestionsOn: Boolean, lang: Lang, field: Field, before: CharSequence): Boolean =
        allowed(suggestionsOn, lang, field) && !field.uri && SentenceStart.at(before)

    /** Слова, пока слово не начато (следующие, частые): в адресной строке — нет, только при наборе. */
    fun wordsBeforeTyping(field: Field): Boolean = !field.uri

    /** Автозамена в этом поле: в адресной строке и в поле с запретом подсказок — нет (слова только по нажатию). */
    fun autocorrectAllowed(field: Field): Boolean = !field.uri && !field.noSuggestions

    /** Почему в поле нет автозамены (окно отладки, лог); null — есть. */
    fun noAutocorrectReason(field: Field): String? = when {
        field.uri -> "адресная строка"
        field.noSuggestions -> "поле запретило подсказки"
        else -> null
    }

    /** Подсказки для показа в поле: без автозамены там, где её нет (нет плашки и кавычек). */
    fun forField(s: Suggestions, field: Field): Suggestions =
        if (autocorrectAllowed(field)) s else s.copy(autocorrect = null)

    /** Разбор слова там, где автозамены нет: решение — «без автозамены» с причиной [why]. */
    fun withoutAutocorrect(x: Explanation, why: String): Explanation = x.copy(
        decision = Explanation.Decision(null, x.decision.checks + Explanation.Check(false, why)),
        suggestions = x.suggestions.copy(autocorrect = null),
    )

    /** Подсказки слов по умолчанию: лучшее — в середине. */
    fun start(top: List<String>): Suggestions = Suggestions(top.getOrNull(1), top.getOrNull(0), top.getOrNull(2), null)

    /**
     * Подписи ячеек (только для показа): набранное слово, которое пробел заменит автозаменой, и
     * исходное слово, которое можно вернуть после замены, — в кавычках «привеь». Вставляется
     * по-прежнему [cells] — без кавычек.
     */
    fun labels(clip: String?, s: Suggestions?): List<String?> {
        val typed = s?.original ?: s?.takeIf { it.autocorrect != null }?.left
        return cells(clip, s).mapIndexed { i, w ->
            if (w != null && typed != null && w == typed && !(clip != null && i == 0)) "«$w»" else w
        }
    }

    /**
     * Подсказки на листе [sheet]: на буквах — всегда; на листе знаков — пока слово [typed] не закончено:
     * пробел и знак исправляют его и оттуда ([WordsGate]).
     */
    fun onSheet(sheet: com.involta.voice.keys.Sheet, typed: String): Boolean =
        sheet == com.involta.voice.keys.Sheet.LETTERS || typed.isNotEmpty()

    /**
     * Подпись пробела в портрете (строки подсказок там нет): замена, которую сделает пробел;
     * null — обычная подпись языка.
     */
    fun spaceWord(s: Suggestions?): String? = s?.autocorrect

    /**
     * Подсказки для показа: замены пробелом нет, если слово вернули ([typed] == [kept]) или
     * автокоррекция выключена — тогда ни плашки в строке, ни слова на пробеле.
     */
    fun shown(s: Suggestions, typed: String, kept: String?, autocorrectOn: Boolean): Suggestions =
        if (typed == kept || !autocorrectOn) s.copy(autocorrect = null) else s

    /**
     * Переключателя «Подсказки» больше нет (сборка 256): подсказки всегда. Автокоррекция после
     * обновления — кто выключал подсказки ([suggestions] == false), тем включается (по умолчанию она
     * включена, а у них не работала); иначе — сохранённое значение [autocorrect].
     */
    fun autocorrectAfterUpdate(suggestions: Boolean?, autocorrect: Boolean): Boolean =
        if (suggestions == false) true else autocorrect

    /** Средняя ячейка — замена, которую сделает пробел: её показывают на плашке. */
    fun autocorrectInMiddle(s: Suggestions?): Boolean = s?.autocorrect != null && s.middle == s.autocorrect

    /** Три ячейки слева направо: свежий скопированный текст — первым, затем два слова. */
    fun cells(clip: String?, s: Suggestions?): List<String?> {
        val w = s?.takeIf { !it.isEmpty }
        return if (clip != null) listOf(clip, w?.middle, w?.right ?: w?.left) else listOf(w?.left, w?.middle, w?.right)
    }
}

/**
 * Свайп по строке подсказок (как по клавишам: влево — отменить, вправо — вернуть):
 * −1 — влево, +1 — вправо, 0 — не свайп (тап по подсказке работает как раньше). Свайп — сдвиг
 * дальше [threshold] и заметно больше по горизонтали, чем по вертикали.
 */
object RowSwipe {
    fun of(dx: Float, dy: Float, threshold: Float): Int = when {
        kotlin.math.abs(dx) <= threshold || kotlin.math.abs(dx) <= 1.5f * kotlin.math.abs(dy) -> 0
        dx < 0 -> -1
        else -> 1
    }
}
