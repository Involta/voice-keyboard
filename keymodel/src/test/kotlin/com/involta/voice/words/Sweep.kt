package com.involta.voice.words

import com.involta.voice.keys.Lang
import java.io.File

/** Перебор для тестов: частые строчные слова словаря и запись итогов в build/sweep. */
internal object Sweep {
    fun words(d: WordDict, lang: Lang, minFreq: Int = 100): List<String> {
        val abc = if (lang == Lang.EN) "abcdefghijklmnopqrstuvwxyz" else "абвгдежзийклмнопрстуфхцчшщъыьэюя"
        val out = LinkedHashSet<String>()
        for (a in abc) for (b in abc) for (e in d.complete("$a$b", limit = 400, budget = 400_000))
            if (e.freq >= minFreq && e.word.all { it in abc }) out.add(e.word)
        return out.toList()
    }

    fun report(name: String, text: String) {
        val dir = File("build/sweep").apply { mkdirs() }
        File(dir, "$name.txt").writeText(text)
    }
}
