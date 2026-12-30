package com.involta.voice.settings

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import ru.voicelab.variants.Snippet

/**
 * Голосовые сниппеты: личный текст (может быть секретным), поэтому только в обычной памяти
 * приложения, не в device-protected: до разблокировки после перезагрузки не читается и не пишется.
 */
object SnippetStore {
    private const val NAME = "snippets"
    private const val KEY = "list"

    fun all(context: Context): List<Snippet> {
        val app = context.applicationContext
        if (!app.userUnlocked()) return emptyList()
        val raw = app.getSharedPreferences(NAME, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = ArrayList<Snippet>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val code = o.optString("code", "")
                val text = o.optString("text", "")
                if (code.isNotBlank() && text.isNotBlank()) out.add(Snippet(code, text))
            }
            out
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, items: List<Snippet>) {
        val app = context.applicationContext
        if (!app.userUnlocked()) return
        val arr = JSONArray()
        for (s in items) arr.put(JSONObject().put("code", s.code).put("text", s.text))
        app.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    /** Ключ для сравнения кодовых фраз: регистр, ё/е и лишние пробелы не важны. */
    fun codeKey(code: String): String =
        code.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .joinToString(" ") { it.lowercase().replace('ё', 'е') }
}
