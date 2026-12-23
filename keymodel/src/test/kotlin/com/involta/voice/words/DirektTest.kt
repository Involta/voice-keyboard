package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Словарь main_ru v24 (сборка 285): «директ» во всех падежах (tools/dict/main_ru-v24-add.tsv).
 * Набранное «директ» не исправляется; «директор» и «директива» и их опечатки — как раньше.
 */
class DirektTest {
    private val ru: WordDict? by lazy {
        lockedDict("main_ru.dict")?.let { f -> RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) } }
    }

    private fun fix(s: Suggester, w: String) = s.suggest(w, null, centreTouches(w)).autocorrect

    @Test
    fun direktKept() {
        val d = ru
        assumeTrue("нет словаря", d != null)
        val s = Suggester(d!!)
        for (w in listOf("директ", "директа", "директу", "директом", "директе", "директы", "директов", "директам", "директами", "директах")) {
            assertNotNull(w, d.find(w))
            assertNull(w, fix(s, w))
        }
    }

    @Test
    fun direktorNotBroken() {
        val d = ru
        assumeTrue("нет словаря", d != null)
        val s = Suggester(d!!)
        for (w in listOf("директор", "директора", "директором", "директоров", "директива", "директиву", "директивы")) assertNull(w, fix(s, w))
        assertEquals("директор", fix(s, "директрр"))
        assertEquals("директора", fix(s, "дирекора"))
        assertEquals("директива", fix(s, "директва"))
        assertEquals("директиву", fix(s, "директиу"))
    }
}
