package com.involta.voice.ime

import android.content.Context
import com.involta.voice.keys.Lang
import com.involta.voice.settings.userUnlocked
import com.involta.voice.words.StartWords

/**
 * Слова начала предложения по языкам ([StartWords]). Личный счётчик — только сами первые слова,
 * в обычной памяти приложения на телефоне: до разблокировки после перезагрузки он не читается
 * и не пополняется (показывается база).
 */
class StartWordStore(context: Context) {
    private val app = context.applicationContext
    private val sp by lazy { app.getSharedPreferences(NAME, Context.MODE_PRIVATE) }
    private val loaded = HashMap<Lang, StartWords>()

    private fun of(lang: Lang): StartWords {
        if (!app.userUnlocked()) return StartWords(lang)
        return loaded.getOrPut(lang) { StartWords(lang, sp.getString(lang.tag, null)) }
    }

    fun top(lang: Lang): List<String> = of(lang).top()

    fun learn(lang: Lang, word: String) {
        if (!app.userUnlocked()) return
        val w = of(lang)
        w.learn(word)
        sp.edit().putString(lang.tag, w.serialize()).apply()
    }

    private companion object {
        const val NAME = "start_words"
    }
}
