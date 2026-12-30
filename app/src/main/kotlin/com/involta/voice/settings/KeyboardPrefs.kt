package com.involta.voice.settings

import com.involta.voice.R
import android.content.Context
import android.content.SharedPreferences
import com.involta.voice.keys.Lang
import com.involta.voice.keys.LangCycle

/** Тема клавиатуры. */
enum class ThemeChoice(@androidx.annotation.StringRes val title: Int) {
    // Порядок карточек на экране настроек (272): белая, чёрная, системная; по умолчанию — белая.
    WHITE(R.string.theme_white), BLACK(R.string.theme_black), SYSTEM(R.string.theme_system);

    /**
     * Тёмная ли тема сейчас. Системная — по ночному режиму телефона: из системной конфигурации
     * и из конфигурации окна (окно с белой темой в манифесте на части прошивок получает
     * «дневную» конфигурацию, хотя телефон в тёмном режиме).
     */
    fun isDark(context: Context): Boolean = when (this) {
        BLACK -> true
        WHITE -> false
        SYSTEM -> isNight(android.content.res.Resources.getSystem().configuration) ||
            isNight(context.resources.configuration)
    }

    private fun isNight(c: android.content.res.Configuration) =
        c.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
}

/** Телефон разблокирован после включения (до этого личные данные приложения недоступны). */
fun Context.userUnlocked(): Boolean =
    getSystemService(android.os.UserManager::class.java)?.isUserUnlocked ?: true

/**
 * Настройки клавиатуры (SharedPreferences, только на телефоне). Хранятся в памяти, доступной до
 * разблокировки (клавиатура работает и на экране блокировки после перезагрузки): тут только
 * языки, тема и т. п., личного текста нет.
 */
class KeyboardPrefs(context: Context) {
    private val sp: SharedPreferences = run {
        val app = context.applicationContext
        val de = app.createDeviceProtectedStorageContext()
        // Настройки прошлых версий лежали в обычной памяти — перенести один раз.
        if (app.userUnlocked()) de.moveSharedPreferencesFrom(app, NAME)
        de.getSharedPreferences(NAME, Context.MODE_PRIVATE).also { migrateSuggestions(it) }
    }

    /**
     * Языки — всегда русский и английский (сборка 270: блока «Языки» в настройках нет). Сохранён
     * один язык (выключали раньше) — при чтении включаются оба и это записывается.
     */
    var languages: List<Lang>
        get() {
            val stored = sp.getStringSet(K_LANGS, null)?.mapNotNull { Lang.ofTag(it) }
            val all = LangCycle.always(stored)
            if (stored != null && stored.toSet() != all.toSet()) sp.edit().putStringSet(K_LANGS, all.map { it.tag }.toSet()).apply()
            return all
        }
        set(value) = sp.edit().putStringSet(K_LANGS, LangCycle.always(value).map { it.tag }.toSet()).apply()

    var current: Lang
        get() = LangCycle.valid(Lang.ofTag(sp.getString(K_CURRENT, null)), languages)
        set(value) = sp.edit().putString(K_CURRENT, value.tag).apply()

    var theme: ThemeChoice
        get() = runCatching { ThemeChoice.valueOf(sp.getString(K_THEME, null) ?: "") }.getOrDefault(ThemeChoice.WHITE)
        set(value) = sp.edit().putString(K_THEME, value.name).apply()

    /**
     * Подсказки (слово на пробеле и ✦ в портрете, строка подсказок в альбомной) — всегда: с
     * версии 256 переключателя нет ([migrateSuggestions]).
     */
    val suggestions: Boolean get() = true

    /** Исправлять опечатки при пробеле и знаке; выключена — на пробеле и в строке подсказок слова замены нет. */
    var autocorrect: Boolean
        get() = sp.getBoolean(K_AUTOCORRECT, true)
        set(value) = sp.edit().putBoolean(K_AUTOCORRECT, value).apply()

    /** Экран диктовки: свайп влево — ⌫, вниз — ↵; кнопки ⌫ и ↵ скрыты. */
    var dictationGestures: Boolean
        get() = sp.getBoolean(K_GESTURES, false)
        set(value) = sp.edit().putBoolean(K_GESTURES, value).apply()

    /** «Музыка на паузу»: на время голосового набора — временный аудиофокус. По умолчанию выключено. */
    var musicPause: Boolean
        get() = sp.getBoolean(K_MUSIC_PAUSE, com.involta.voice.audio.MusicPause.DEFAULT)
        set(value) = sp.edit().putBoolean(K_MUSIC_PAUSE, value).apply()

    /** Числа, даты и суммы голосом: «двадцать пять» → 25, «пятое мая» → 05.05. По умолчанию выключено. */
    var dictationNumbers: Boolean
        get() = sp.getBoolean(K_DICTATION_NUMBERS, false)
        set(value) = sp.edit().putBoolean(K_DICTATION_NUMBERS, value).apply()

    /** Отправка голосом: кодовое слово + длинная пауза отправляет поле. По умолчанию выключено. */
    var dictationSend: Boolean
        get() = sp.getBoolean(K_DICTATION_SEND, false)
        set(value) = sp.edit().putBoolean(K_DICTATION_SEND, value).apply()

    /** Кодовое слово отправки голосом; пусто — «отправить». Можно «send» или «пиу». */
    var dictationSendWord: String
        get() = sp.getString(K_DICTATION_SEND_WORD, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: ru.voicelab.variants.DictationRewrite.SEND_COMMAND
        set(value) = sp.edit().putString(K_DICTATION_SEND_WORD, value.trim()).apply()

    /** Голосовые сниппеты: кодовая фраза отдельно заменяется сохранённым текстом. По умолчанию выключено. */
    var snippetsEnabled: Boolean
        get() = sp.getBoolean(K_SNIPPETS_ENABLED, false)
        set(value) = sp.edit().putBoolean(K_SNIPPETS_ENABLED, value).apply()

    /** Недавние эмодзи (не секретные данные). */
    var recentEmoji: List<String>
        get() = sp.getString(K_RECENT, null)?.split('\u001E')?.filter { it.isNotEmpty() }.orEmpty()
        set(value) = sp.edit().putString(K_RECENT, value.joinToString("\u001E")).apply()

    /** Мастер настройки пройден («Открыть настройки» на последнем шаге): дальше сразу настройки. */
    var setupDone: Boolean
        get() = sp.getBoolean(K_SETUP_DONE, false)
        set(value) = sp.edit().putBoolean(K_SETUP_DONE, value).apply()

    /** На шаге микрофона нажали «Позже». */
    var micLater: Boolean
        get() = sp.getBoolean(K_MIC_LATER, false)
        set(value) = sp.edit().putBoolean(K_MIC_LATER, value).apply()

    /** Системный запрос микрофона уже показывали (после отказа «больше не спрашивать» — в настройки). */
    var micAsked: Boolean
        get() = sp.getBoolean(K_MIC_ASKED, false)
        set(value) = sp.edit().putBoolean(K_MIC_ASKED, value).apply()

    fun listen(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.registerOnSharedPreferenceChangeListener(l)
    fun unlisten(l: SharedPreferences.OnSharedPreferenceChangeListener) = sp.unregisterOnSharedPreferenceChangeListener(l)

    private companion object {
        /**
         * Переключателя «Подсказки» больше нет: сохранённое значение удаляется. Кто их выключал,
         * у того не работала и автокоррекция — теперь включаются и подсказки, и автокоррекция.
         */
        fun migrateSuggestions(sp: SharedPreferences) {
            if (!sp.contains(K_SUGGESTIONS)) return
            val autocorrect = com.involta.voice.words.SuggestionRow.autocorrectAfterUpdate(
                sp.getBoolean(K_SUGGESTIONS, true), sp.getBoolean(K_AUTOCORRECT, true))
            sp.edit().putBoolean(K_AUTOCORRECT, autocorrect).remove(K_SUGGESTIONS).apply()
        }

        const val NAME = "keyboard"
        const val K_LANGS = "languages"
        const val K_CURRENT = "current_language"
        const val K_THEME = "theme"
        const val K_RECENT = "recent_emoji"
        const val K_GESTURES = "dictation_gestures"
        const val K_SUGGESTIONS = "suggestions"
        const val K_AUTOCORRECT = "autocorrect"
        const val K_MUSIC_PAUSE = "music_pause"
        const val K_DICTATION_NUMBERS = "dictation_numbers"
        const val K_DICTATION_SEND = "dictation_send"
        const val K_DICTATION_SEND_WORD = "dictation_send_word"
        const val K_SNIPPETS_ENABLED = "snippets_enabled"
        const val K_SETUP_DONE = "setup_done"
        const val K_MIC_LATER = "setup_mic_later"
        const val K_MIC_ASKED = "setup_mic_asked"
    }
}
