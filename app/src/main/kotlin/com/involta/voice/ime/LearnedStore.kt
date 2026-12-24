package com.involta.voice.ime

import android.content.Context
import com.involta.voice.keys.Lang
import com.involta.voice.settings.userUnlocked
import com.involta.voice.words.Learned

/**
 * Выученное клавиатурой ([Learned]) по языкам — только на телефоне, в памяти приложения.
 * До разблокировки после перезагрузки не читается и не пишется. В системный словарь Android
 * ничего не попадает. Одно на процесс: клавиатура и экран настроек видят одно и то же.
 */
object LearnedStore {
    private const val NAME = "learned"
    /** Языки с обучением (сборка 330: и английский); записи — раздельно, по [Lang.tag]. */
    val LANGS = listOf(Lang.RU, Lang.EN)
    private val loaded = HashMap<Lang, Learned>()

    @Synchronized
    fun of(context: Context, lang: Lang): Learned? {
        val app = context.applicationContext
        if (!app.userUnlocked()) return null
        return loaded.getOrPut(lang) { Learned(prefs(app).getString(lang.tag, null), lang = lang, now = System::currentTimeMillis) }
    }

    /** Сохранить после изменения. */
    fun save(context: Context, lang: Lang) {
        val app = context.applicationContext
        if (!app.userUnlocked()) return
        val l = synchronized(this) { loaded[lang] } ?: return
        prefs(app).edit().putString(lang.tag, l.serialize()).apply()
    }

    private fun prefs(app: Context) = app.getSharedPreferences(NAME, Context.MODE_PRIVATE)
}
