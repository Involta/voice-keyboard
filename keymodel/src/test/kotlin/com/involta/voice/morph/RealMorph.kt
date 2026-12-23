package com.involta.voice.morph

import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipFile

/** Настоящий словарь форм из каталога словарей (если он есть на машине): читается прямо из .whl. */
object RealMorph {
    val dict: MorphDict? by lazy {
        val dir = System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries"
        val whl = File(dir, "pymorphy3").listFiles { f -> f.name.endsWith(".whl") }?.firstOrNull() ?: return@lazy null
        ZipFile(whl).use { z ->
            fun bytes(name: String) = z.getInputStream(z.getEntry("pymorphy3_dicts_ru/data/$name")).readBytes()
            MorphDict(
                ByteBuffer.wrap(bytes("words.dawg")),
                ByteBuffer.wrap(bytes("paradigms.array")),
                MorphDict.jsonStrings(String(bytes("suffixes.json"), Charsets.UTF_8)),
                MorphDict.jsonStrings(String(bytes("gramtab-opencorpora-int.json"), Charsets.UTF_8)),
                MorphDict.paradigmPrefixes(String(bytes("meta.json"), Charsets.UTF_8)),
            )
        }
    }
}
