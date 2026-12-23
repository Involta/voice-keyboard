package com.involta.voice.morph

import com.involta.voice.words.WordDict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

class EndingsTest {
    @Test
    fun commonPrefixAndCase() {
        assertEquals("кноп", Endings.commonPrefix(listOf("кнопка", "кнопок", "кнопки")))
        assertEquals("", Endings.commonPrefix(listOf("шёл", "идти")))
        assertEquals("Кнопкой", Endings.matchCase("кнопкой", "Кнопка"))
        assertEquals("API", Endings.matchCase("api", "APP"))
        assertEquals("кнопкой", Endings.matchCase("кнопкой", "кнопка"))
    }

    @Test
    fun tagParse() {
        val t = MorphDict.Tag.parse("NOUN,inan,femn sing,ablt")
        assertEquals("NOUN", t.pos)
        assertEquals("ablt", t.case)
        assertEquals("sing", t.number)
        assertEquals("femn", t.gender)
    }

    @Test
    fun jsonStrings() {
        assertEquals(listOf("", "-а", "ой\"", "ё"), MorphDict.jsonStrings("""[ "", "-а", "ой\"", "\u0451" ]"""))
        assertEquals(listOf("", "по", "наи"), MorphDict.paradigmPrefixes("""[["x",{"paradigm_prefixes": ["", "по", "наи"]}]]"""))
    }

    // ---- настоящий словарь форм (если есть на машине) ----

    private val endings: Endings? by lazy {
        val d = RealMorph.dict ?: return@lazy null
        val f = File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")
        val wd = if (f.isFile) RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) } else null
        Endings(d) { wd?.find(it)?.freq ?: 0 }
    }

    @Test
    fun knopkaMenu() {
        val e = endings ?: return
        val m = e.menu("кнопка")!!
        val labels = m.options.map { it.label }
        assertTrue(labels.toString(), labels.containsAll(listOf("-ки", "-ку", "-кой", "-ок", "-ке", "-ками", "-ках", "-кам")))
        assertEquals("каждая форма один раз", labels.size, labels.toSet().size)
        assertTrue("без «кнопка» и «кнопкою»", m.options.none { it.word == "кнопка" || it.word == "кнопкою" })
        assertEquals(5, m.top.size)
    }

    @Test
    fun otobrazhenieMenu() {
        val e = endings ?: return
        val words = e.menu("отображение")!!.options.map { it.word }
        assertTrue(words.toString(), words.containsAll(listOf("отображения", "отображению", "отображением", "отображении", "отображений")))
        assertTrue("без «отображенье»", words.none { it.contains("нь") })
    }

    @Test
    fun prepositionComesFirst() {
        val e = endings ?: return
        assertEquals("кнопкой", e.menu("кнопка", previous = "с")!!.options[0].word)
        assertEquals("доме", e.menu("дом", previous = "в")!!.options[0].word)
        assertEquals("кнопке", e.menu("кнопка", previous = "к")!!.options[0].word)
        assertEquals("кнопок", e.menu("кнопки", previous = "без")!!.options.let { o -> o.first { it.word == "кнопок" || it.word == "кнопки" }.word })
    }

    @Test
    fun adjectiveAgreesWithNoun() {
        val e = endings ?: return
        assertEquals("новой", e.menu("новый", next = "кнопкой")!!.options[0].word)
        assertEquals("новую", e.menu("новый", next = "кнопку")!!.options[0].word)
        // «новой» — род., дат., твор. или предл. ед. ж. р.: первой идёт одна из этих форм.
        assertTrue(e.menu("кнопка", previous = "новой")!!.options[0].word in setOf("кнопки", "кнопке", "кнопкой"))
    }

    @Test
    fun differentStemsShowWholeWords() {
        val e = endings ?: return
        val m = e.menu("шёл")!!
        assertTrue(m.options.all { it.label == it.word })
        assertTrue(m.options.any { it.word == "шла" })
    }

    @Test
    fun unknownWordHasNoMenuAndCaseIsKept() {
        val e = endings ?: return
        assertNull(e.menu("абырвалгх"))
        assertNull("у «ещё» одна форма", e.menu("еще"))
        assertTrue(e.menu("Кнопка")!!.options.all { it.word.first().isUpperCase() })
    }
}
