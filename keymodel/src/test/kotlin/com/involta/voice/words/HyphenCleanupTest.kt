package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Словарь main_ru v24 (сборка 285): удалены 630 записей с дефисом — обрывки разговорных фраз
 * и мусор (tools/dict/main_ru-v24-removed.txt). «приветкак» больше не исправляется на «привет-как»;
 * нужные слова с дефисом («потому-что», «хотя-бы», «все-равно», «кто-то») остались.
 */
class HyphenCleanupTest {
    private val ru: WordDict? by lazy {
        lockedDict("main_ru.dict")?.let { f -> RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) } }
    }

    private fun removed(): List<String> {
        val f = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "tools/dict/main_ru-v24-removed.txt") }.first { it.isFile }
        return f.readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
    }

    @Test
    fun removedEntriesAreGone() {
        val d = ru
        assumeTrue("нет словаря", d != null)
        val list = removed()
        assertEquals(630, list.size)
        for (w in list) assertNull(w, d!!.find(w)?.takeIf { it.word == w })
    }

    @Test
    fun keptHyphenWords() {
        val d = ru
        assumeTrue("нет словаря", d != null)
        for (w in listOf("потому-что", "хотя-бы", "все-равно", "кто-то", "что-то")) assertNotNull(w, d!!.find(w))
    }

    @Test
    fun privetKakNotJoined() {
        val d = ru
        assumeTrue("нет словаря", d != null)
        val s = Suggester(d!!)
        for (w in listOf("приветкак", "привет-как")) {
            // Дефис — не клавиша листа букв: касания нет.
            val r = s.suggest(w, null, w.map { if (it == '-') null else touchOn(it) })
            assertNotEquals(r.toString(), "привет-как", r.autocorrect)
        }
    }
}
