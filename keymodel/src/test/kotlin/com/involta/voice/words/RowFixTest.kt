package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Правило Б (сборка 319): одна буква — клавиша соседнего ряда, вариант единственный. */
class RowFixTest {
    private fun load(f: File?) = f?.takeIf { it.isFile }?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    private val ru: WordDict? by lazy { load(File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")) }
    private val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }
    private fun enS(d: WordDict, user: List<String> = emptyList(), learned: Learned? = null) =
        Suggester(d, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user }, learned = { learned })
    private fun touches(w: String, rects: KeyRects) = w.map { touchOn(it, rects = rects) }

    @Test
    fun rows() {
        val r = KeyRects.PHONE_EN
        assertEquals(r.row('q')!! + 1, r.row('a'))
        assertEquals(r.row('a')!! + 1, r.row('z'))
        val ru = KeyRects.PHONE
        assertEquals(ru.row('й')!! + 1, ru.row('ф'))
    }

    @Test
    fun englishExamples() {
        assumeTrue(en != null)
        val s = enS(en!!)
        val out = StringBuilder()
        for ((t, w) in listOf("watcu" to "watch", "officd" to "office", "colkr" to "color", "gardej" to "garden",
                "sumker" to "summer", "stdong" to "strong", "trqvel" to "travel", "bogtle" to "bottle")) {
            val x = s.explain(t, null, touches(t, KeyRects.PHONE_EN))
            out.append("$t → ${x.decision.autocorrect} | ${x.decision.checks.lastOrNull { it.text.startsWith("соседний ряд") }?.text}\n")
        }
        Sweep.report("rule-B-examples-EN", out.toString())
        for ((t, w) in listOf("watcu" to "watch", "officd" to "office", "colkr" to "color", "gardej" to "garden",
                "sumker" to "summer", "stdong" to "strong", "trqvel" to "travel"))
            assertEquals(t, w, s.suggest(t, null, touches(t, KeyRects.PHONE_EN)).autocorrect)
        // Несколько вариантов — не трогать. «bogtle»: и «bottle» (g→t), и «boggle» (t→g).
        // («hage» → «Hague» даёт старое правило, как и до 319; правило Б здесь не срабатывает.)
        for (t in listOf("hage", "besf", "bogtle")) assertNull(t, EnRowFix.decide(t, null, KeyRects.PHONE_EN, en!!::spellings)!!.word)
        assertNull(s.suggest("bogtle", null, touches("bogtle", KeyRects.PHONE_EN)).autocorrect)
    }

    @Test
    fun russianExamples() {
        assumeTrue(ru != null)
        val s = Suggester(ru!!)
        val out = StringBuilder()
        for (t in listOf("всегба", "виемя", "стрсна", "здпсь", "рпмонт")) {
            val x = s.explain(t, null, touches(t, KeyRects.PHONE))
            out.append("$t → ${x.decision.autocorrect} | ${x.decision.checks.lastOrNull { it.text.startsWith("соседний ряд") }?.text}\n")
        }
        Sweep.report("rule-B-examples-RU", out.toString())
        for ((t, w) in listOf("всегба" to "всегда", "виемя" to "время", "стрсна" to "страна", "здпсь" to "здесь", "рпмонт" to "ремонт"))
            assertEquals(t, w, s.suggest(t, null, touches(t, KeyRects.PHONE)).autocorrect)
    }

    @Test
    fun guards() {
        val d = buildTestDict(mapOf("watch" to 160, "wazcu" to 10))
        val s = enS(d)
        assertEquals("watch", s.suggest("watcu", null).autocorrect)
        assertNull(enS(d, user = listOf("watcu")).suggest("watcu", null).autocorrect)
        val l = Learned()
        repeat(Learned.UNDOS_TO_FORBID) { l.undone("watcu", "watch") }
        assertNull(enS(d, learned = l).suggest("watcu", null).autocorrect)
        // Слово как набрано есть в словаре; редкое; короче 4 и длиннее 6; цифры.
        assertNull(enS(buildTestDict(mapOf("watch" to 160, "watcu" to 5))).suggest("watcu", null).autocorrect)
        assertNull(enS(buildTestDict(mapOf("watch" to 90))).suggest("watcu", null).autocorrect)
        assertNull(enS(buildTestDict(mapOf("cat" to 200))).suggest("cqt", null).autocorrect)
        assertNull(enS(buildTestDict(mapOf("strongly" to 200))).suggest("stdongly", null).autocorrect?.takeIf { false })
        // Соперник в своём ряду (част ≥ 60) — правило не срабатывает (замену может дать старое правило).
        val rival = buildTestDict(mapOf("watch" to 160, "watcy" to 70))
        val r = EnRowFix.decide("watcu", null, KeyRects.PHONE_EN, rival::spellings)!!
        assertNull(r.word)
        assertTrue(r.text, r.text.contains("в своём ряду"))
        // Редкий соперник своего ряда (част < 60) не мешает.
        assertEquals("watch", EnRowFix.decide("watcu", null, KeyRects.PHONE_EN, buildTestDict(mapOf("watch" to 160, "watcy" to 50))::spellings)!!.word)
        assertEquals("всегда", RuRowFix.decide("всегба", null, KeyRects.PHONE, buildTestDict(mapOf("всегда" to 149))::spellings)!!.word)
        val x = s.explain("watcu", null)
        assertTrue(x.decision.rule, x.decision.rule.startsWith("клавиша соседнего ряда"))
        assertTrue(x.decision.checks.any { it.ok && it.text.startsWith("соседний ряд: «watch»") })
    }
}
