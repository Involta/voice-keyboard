package com.involta.voice.keys

/** Включённые языки: хотя бы один; глобус перебирает их по кругу. */
object LangCycle {
    /**
     * Лист после смены языка глобусом (сборка 286): с символов и эмодзи — на буквы нового языка;
     * в поле для цифр, телефона или даты ([startSheet] не буквы) лист остаётся прежним.
     */
    fun sheetAfterGlobe(sheet: Sheet, startSheet: Sheet): Sheet = if (startSheet != Sheet.LETTERS) sheet else Sheet.LETTERS

    /**
     * Языки клавиатуры с сборки 270 — всегда все ([Lang]: русский и английский), что бы ни было
     * сохранено раньше ([stored]; null — ничего не сохранено).
     */
    @Suppress("UNUSED_PARAMETER")
    fun always(stored: Collection<Lang>?): List<Lang> = Lang.entries.toList()

    /** Порядок как в [Lang]; пустой набор — все языки. */
    fun sanitize(enabled: Collection<Lang>): List<Lang> =
        Lang.entries.filter { it in enabled }.ifEmpty { Lang.entries.toList() }

    fun next(current: Lang, enabled: Collection<Lang>): Lang {
        val list = sanitize(enabled)
        val i = list.indexOf(current)
        return if (i < 0) list.first() else list[(i + 1) % list.size]
    }

    /** Текущий язык, если он выключен, — первый включённый. */
    fun valid(current: Lang?, enabled: Collection<Lang>): Lang {
        val list = sanitize(enabled)
        return if (current != null && current in list) current else list.first()
    }

    /** Можно ли выключить язык: последний включённый — нельзя. */
    fun canDisable(lang: Lang, enabled: Collection<Lang>): Boolean {
        val list = sanitize(enabled)
        return lang !in list || list.size > 1
    }

    /** Глобус нужен, только если языков больше одного. */
    fun showGlobe(enabled: Collection<Lang>): Boolean = sanitize(enabled).size > 1
}
