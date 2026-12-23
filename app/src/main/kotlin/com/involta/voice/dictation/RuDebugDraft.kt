package com.involta.voice.dictation

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * Только для отладочной сборки: текст, с которым редактор откроется сразу на паузе, без записи.
 * Задаёт его отладочная активность (src/debug); в релизе её нет, и черновик не берётся.
 */
object RuDebugDraft {
    @Volatile private var text: String? = null

    fun set(value: String) { text = value }

    fun take(context: Context): String? {
        val t = text ?: return null
        text = null
        return if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) t else null
    }

    /**
     * Отладочная сборка на x86-эмуляторе: голосовая библиотека только для ARM и роняет процесс
     * при загрузке — модель не прогреваем, чтобы клавиатуру можно было проверить.
     */
    fun noVoice(context: Context): Boolean =
        context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 &&
            android.os.Build.SUPPORTED_ABIS.firstOrNull()?.startsWith("x86") == true
}
