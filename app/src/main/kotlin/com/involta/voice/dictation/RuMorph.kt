package com.involta.voice.dictation

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.involta.voice.morph.Endings
import com.involta.voice.morph.MorphDict
import com.involta.voice.words.WordDict
import java.nio.ByteBuffer

/**
 * Загрузка словаря форм (формы слов в барабане) из dict/morph (загрузка мастера или assets) — words.dawg через mmap,
 * без копии в память — и словаря подсказок для частоты форм. Долго и не на главном потоке.
 */
object RuMorphLoader {
    private const val TAG = "VoiceKbdRu"

    fun load(context: Context): Endings? = try {
        val t0 = SystemClock.elapsedRealtime()
        // Загружено мастером (files/setup) или в APK.
        fun map(path: String): ByteBuffer = com.involta.voice.settings.ModelFiles.map(context, path)
        fun text(path: String) = com.involta.voice.settings.ModelFiles.text(context, path)
        val dict = MorphDict(
            map("dict/morph/words.dawg"),
            ByteBuffer.wrap(com.involta.voice.settings.ModelFiles.open(context, "dict/morph/paradigms.array").use { it.readBytes() }),
            MorphDict.jsonStrings(text("dict/morph/suffixes.json")),
            MorphDict.jsonStrings(text("dict/morph/gramtab-opencorpora-int.json")),
            MorphDict.paradigmPrefixes(text("dict/morph/meta.json")),
        )
        val words = runCatching { WordDict(map("dict/main_ru.dict")) }.getOrNull()
        val e = Endings(dict) { w -> words?.find(w)?.freq ?: 0 }
        // Первый разбор прогревает страницы словаря.
        e.menu("кнопка")
        Log.i(TAG, "morph: dictionary opened in ${SystemClock.elapsedRealtime() - t0} ms")
        e
    } catch (e: Exception) {
        Log.e(TAG, "morph: dictionary open failed", e)
        null
    }
}
