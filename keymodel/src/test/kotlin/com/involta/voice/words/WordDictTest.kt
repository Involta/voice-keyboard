package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

class WordDictTest {
    private fun build(words: Map<String, Int>): WordDict = buildTestDict(words)

    private val small = build(mapOf("кнопка" to 150, "кнопки" to 140, "кнопкой" to 120, "кот" to 200, "код" to 180, "Москва" to 160))

    @Test
    fun findIgnoresCase() {
        assertEquals(WordDict.Entry("Москва", 160, small.find("москва")!!.address), small.find("москва"))
        assertEquals(150, small.find("Кнопка")!!.freq)
        assertNull(small.find("кноп"))
    }

    /** Флаг широких адресов (словарь v21): тот же словарь с 4-байтными адресами читается так же. */
    @Test
    fun wideAddressesReadTheSame() {
        val words = mapOf("кнопка" to 150, "кнопки" to 140, "кнопкой" to 120, "кот" to 200, "код" to 180, "Москва" to 160)
        val wide = buildTestDict(words, wide = true)
        for (w in words.keys + listOf("москва", "кноп", "ко")) assertEquals(w, small.find(w)?.let { it.word to it.freq }, wide.find(w)?.let { it.word to it.freq })
        assertEquals(small.complete("к").map { it.word }, wide.complete("к").map { it.word })
        assertEquals(small.near("кнлпка", Suggester.AUTO_DP).map { it.word }, wide.near("кнлпка", Suggester.AUTO_DP).map { it.word })
        assertEquals("кнопка", wide.near("кнлпка", Suggester.AUTO_DP).first().word)
    }

    @Test
    fun completesByFrequency() {
        assertEquals(listOf("кнопка", "кнопки", "кнопкой"), small.complete("кноп").map { it.word })
        assertEquals(listOf("кот", "код", "кнопка", "кнопки", "кнопкой"), small.complete("к").map { it.word })
    }

    @Test
    fun nearFindsTypos() {
        val max = Suggester.AUTO_DP
        assertEquals("кнопка", small.near("кнлпка", max).first().word)       // замена на соседнюю клавишу
        assertEquals("кнопка", small.near("кнпока", max).first().word)       // перестановка
        assertEquals("кнопка", small.near("кнопкаа", max).first().word)      // лишняя буква
        assertTrue(small.near("собака", max).isEmpty())
        assertTrue("далёкая клавиша — не опечатка", small.near("кнзпка", max).isEmpty())
    }

    @Test
    fun nearSwapsAcrossCompressedNodesAfterPruningSibling() {
        // Сжатое дерево ca → {nons, ts}. Первая ветка отсекается внутри узла.
        // Для «ctas» → «cats» нужны строки до и после «a» из общего префикса.
        val bytes = ByteArrayOutputStream().apply {
            write(ByteBuffer.allocate(12).putInt(0x9BC13AFE.toInt()).putShort(202).putShort(0).putInt(12).array())
            write(1)
            write(0x60) // несколько букв, однобайтный адрес детей
            write("ca".toByteArray())
            write(0x1F)
            write(1)
            write(2)
            for (suffix in listOf("nons", "ts")) {
                write(0x30) // несколько букв, конец слова
                write(suffix.toByteArray())
                write(0x1F)
                write(100)
            }
        }
        val dict = WordDict(ByteBuffer.wrap(bytes.toByteArray()))
        val model = TouchKeys("ctas", rects = KeyRects.PHONE_EN)
        assertEquals(listOf(WordDict.Correction("cats", 100, TouchKeys.SWAP, linked = false)),
            dict.near("ctas", Suggester.NEAR_DP, model = model))
    }

    @Test
    fun nearKeepsDoubleLetterCostsAndStableTies() {
        val dict = build(mapOf("told" to 200, "toll" to 100, "tool" to 100))
        val model = TouchKeys("tol", rects = KeyRects.PHONE_EN)
        assertEquals(listOf(
            WordDict.Correction("toll", 100, TouchKeys.DOUBLE, linked = false),
            WordDict.Correction("tool", 100, TouchKeys.DOUBLE, linked = false),
            WordDict.Correction("told", 200, TouchKeys.EDIT, linked = false),
        ), dict.near("tol", Suggester.NEAR_DP, model = model))
    }

    @Test
    fun suggesterCorrectsTypoAndKeepsCase() {
        val s = Suggester(small)
        val r = s.suggest("Кнлпка", null)
        assertEquals("Кнопка", r.autocorrect)
        assertEquals("Кнопка", r.middle)
        assertEquals("Кнлпка", r.left)
        // Слово из словаря — без автокоррекции; лучшее дополнение в середине.
        val k = s.suggest("кноп", null)
        assertNull(k.autocorrect)
        assertEquals("кнопка", k.middle)
        assertEquals("кнопки", k.left)
        assertEquals("кнопкой", k.right)
    }

    @Test
    fun userWordsAreNotCorrectedAndComeFirst() {
        val s = Suggester(small) { listOf("Кнопкин") }
        assertNull(s.suggest("Кнопкин", null).autocorrect)
        val r = s.suggest("кнопк", null)
        assertEquals("Кнопкин", r.middle)
        assertNull(r.autocorrect)
        // Аббревиатуры не трогаются.
        assertNull(Suggester(small).suggest("КОЖ", null).autocorrect)
    }

    // ---- Настоящий словарь (если есть на этой машине) ----

    private fun real(): WordDict? {
        val dir = System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries"
        val f = File(dir, "aosp/main_ru.dict")
        if (!f.isFile) return null
        RandomAccessFile(f, "r").use { raf -> return WordDict(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
    }

    @Test
    fun realDictionary() {
        val t0 = System.nanoTime()
        val d = real()
        assumeTrue("нет словаря на этой машине", d != null)
        d!!
        val open = (System.nanoTime() - t0) / 1_000_000
        assertEquals("привет", d.find("Привет")!!.word)
        assertEquals(listOf("всем", "вашему", "передавайте"), d.next("привет"))
        val s = Suggester(d)
        val t1 = System.nanoTime()
        val typo = s.suggest("ппивет", null)
        val tTypo = (System.nanoTime() - t1) / 1_000_000
        assertEquals("привет", typo.autocorrect)
        val t2 = System.nanoTime()
        val comp = s.suggest("кноп", null)
        val tComp = (System.nanoTime() - t2) / 1_000_000
        assertTrue(comp.middle, comp.middle!!.startsWith("кноп"))
        assertNull(s.suggest("хорошо", null).autocorrect)
        assertEquals("всем", s.suggest("", "привет").middle)
        val t3 = System.nanoTime()
        s.suggest("п", null)
        val tShort = (System.nanoTime() - t3) / 1_000_000
        println("dict: open $open ms, typo $tTypo ms, complete $tComp ms, one letter $tShort ms; кноп → $comp")
    }

    /** Словарь версии 19 (сборка 202): удалены редкие слова-ловушки и мусор, добавлен сленг. */
    @Test
    fun cleanedDictionary() {
        val d = real()
        assumeTrue("нет словаря на этой машине", d != null)
        d!!
        val s = Suggester(d)
        // «КПК» удалён — «кпк» исправляется на «как».
        assertNull(d.find("КПК"))
        assertEquals("как", s.suggest("кпк", null).autocorrect)
        assertEquals("так", s.suggest("тпк", null).autocorrect)
        // Сленг есть в словаре и не исправляется.
        for (w in listOf("впн", "вайфай", "кринж", "нейросеть", "сторис", "щас", "спс")) {
            assertEquals(w, d.find(w)?.word)
            assertNull(w, s.suggest(w, null).autocorrect)
        }
        // Удалённых слов нет ни в словаре, ни в подсказках.
        for (w in listOf("МПО", "ПТО", "РНЕ", "ТПК", "отл", "зач", "Итакой")) {
            assertNull(w, d.find(w))
            val r = s.suggest(w.lowercase().dropLast(1), null)
            assertTrue("$w в подсказках: $r", listOfNotNull(r.left, r.middle, r.right).none { it.equals(w, ignoreCase = true) })
        }
        // Обычные слова — как раньше.
        assertEquals(listOf("всем", "вашему", "передавайте"), d.next("привет"))
        assertEquals("привет", s.suggest("ппивет", null).autocorrect)
        for (w in listOf("как", "так", "что", "хорошо", "сейчас", "спасибо", "привет", "по", "на")) assertNull(w, s.suggest(w, null).autocorrect)
        assertEquals("сейчас", s.suggest("сецчас", null).autocorrect)
        assertEquals("спасибо", s.suggest("спасибл", null).autocorrect)
    }

    /** Словарь версии 20: «ладн» и «ваще» — слова, не исправляются на «Лад» и «Ваше». */
    @Test
    fun colloquialWords() {
        val d = real()
        assumeTrue("нет словаря на этой машине", d != null)
        d!!
        val s = Suggester(d)
        for (w in listOf("ладн", "ваще")) {
            assertEquals(w, d.find(w)?.word)
            assertNull(w, s.suggest(w, null).autocorrect)
        }
        // «ваше» и «лад» работают как раньше.
        for (w in listOf("ваше", "лад", "ладно", "вообще")) {
            assertEquals(w, d.find(w)?.word)
            assertNull(w, s.suggest(w, null).autocorrect)
        }
        // Опечатки «ваше» и «ладно» не уходят на новые слова.
        for (t in listOf("вашн", "вшае", "вашее", "лажно", "лдано")) {
            val a = s.suggest(t, null).autocorrect
            assertTrue("$t → $a", a != "ваще" && a != "ладн")
        }
        assertEquals("ваше", s.suggest("вшае", null).autocorrect)
        assertEquals("ладно", s.suggest("лдано", null).autocorrect)
    }

    /**
     * Словарь версии 21: добавлены словоформы OpenCorpora (широкие адреса, файл ~28 МБ).
     * Редкие правильные формы находятся и не исправляются, промах в окончании исправляется на них.
     */
    @Test
    fun openCorporaForms() {
        val d = real()
        assumeTrue("нет словаря на этой машине", d != null)
        d!!
        val s = Suggester(d)
        for (w in listOf("апрелях", "человеками", "развитиями", "деятельностям", "участиями", "названьем", "тыщу")) {
            assertEquals(w, d.find(w)?.word)
            assertNull(w, s.suggest(w, null).autocorrect)
        }
        assertEquals("апрелях", s.suggest("апрелчх", null).autocorrect)
        assertEquals("человеками", s.suggest("человекамт", null).autocorrect)
        assertEquals("развитиями", s.suggest("развитиямт", null).autocorrect)
        assertEquals("деятельностям", s.suggest("деятельностчм", null).autocorrect)
        assertEquals("участиями", s.suggest("участиямм", null).autocorrect)
        // Прежние примеры — как в v20.
        for ((t, a) in listOf("кпк" to "как", "тпк" to "так", "набирац" to "набирай", "прив4т" to "привет", "ппивет" to "привет",
                "сецчас" to "сейчас", "спасибл" to "спасибо", "сдклал" to "сделал", "пожалуйсиа" to "пожалуйста")) {
            assertEquals(t, a, s.suggest(t, null).autocorrect)
        }
        for (w in listOf("впн", "кринж", "вайфай", "ладн", "ваще", "хорошо", "привет")) assertNull(w, s.suggest(w, null).autocorrect)
        // Аббревиатуры и удалённые в v19 слова не вернулись.
        for (w in listOf("кпк", "тпк", "мпо", "пто", "рне")) assertNull(w, d.find(w))
        assertEquals(listOf("всем", "вашему", "передавайте"), d.next("привет"))
    }

    /**
     * v21: редкие имена и фамилии OpenCorpora помечены «не слово» — набранные не исправляются,
     * но не предлагаются и не ставятся автозаменой. Служебные «не слова» с сокращениями — как раньше.
     */
    @Test
    fun rareNamesAreKnownButNotOffered() {
        val d = real()
        assumeTrue("нет словаря на этой машине", d != null)
        d!!
        val s = Suggester(d)
        for (w in listOf("Ващекин", "Вашнев", "Ващекину", "Вашневым", "Москва")) {
            assertEquals(w, d.find(w)?.word)
            assertNull(w, s.suggest(w, null).autocorrect)
        }
        for ((t, a) in listOf("ваще" to "ваше", "вашн" to "ваше")) {
            val r = s.suggest(t, null)
            val shown = listOfNotNull(r.left, r.middle, r.right)
            assertTrue("$t: $shown", a in shown)
            assertTrue("$t: $shown", shown.none { it.startsWith("Ващекин") || it.startsWith("Вашнев") })
        }
        assertTrue(d.complete("ващек").none { it.word.startsWith("Ващекин") })
        assertTrue(d.near("Ващекн", Suggester.AUTO_DP_LONG).none { it.word.startsWith("Ващекин") })
        // «впросак», «втечение» — записи-сокращения, словом не считаются: как на v20.
        for ((t, a) in listOf("впросак" to "вопроса", "втечение" to "течение")) {
            assertNull(t, d.find(t))
            assertEquals(t, a, s.suggest(t, null).autocorrect)
        }
    }

    /** Словарь версии 22: «вайбкодер» во всех формах, опечатки исправляются в него. */
    @Test
    fun vibecoder() {
        val d = real()
        assumeTrue("нет словаря на этой машине", d != null)
        d!!
        val s = Suggester(d)
        for (w in listOf("вайбкодер", "вайбкодера", "вайбкодеру", "вайбкодером", "вайбкодере",
                "вайбкодеры", "вайбкодеров", "вайбкодерам", "вайбкодерами", "вайбкодерах")) {
            assertEquals(w, d.find(w)?.word)
            assertTrue(w, d.find(w)!!.freq >= 70)
            assertNull(w, s.suggest(w, null).autocorrect)
        }
        assertEquals("вайбкодер", s.suggest("вайбкодкр", null).autocorrect)
        assertEquals("вайбкодеры", s.suggest("вайбклдеры", null).autocorrect)
        assertEquals("вайбкодер", s.suggest("вайбк", null).middle)
    }
}
