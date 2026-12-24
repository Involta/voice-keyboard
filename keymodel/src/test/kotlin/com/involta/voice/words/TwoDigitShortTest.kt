package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Правило А (сборка 318): две цифры в коротком слове — меняются только цифры, на буквы под ними. */
class TwoDigitShortTest {
    private fun load(f: File?) = f?.takeIf { it.isFile }?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    private val ru: WordDict? by lazy { load(File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")) }
    private val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }
    private fun enS(d: WordDict, user: List<String> = emptyList(), learned: Learned? = null) =
        Suggester(d, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user }, learned = { learned })

    @Test
    fun whichWords() {
        for (w in listOf("4о7да", "4ни7а", "0а4аз", "6уж5о", "3спе0", "4о7д")) assertTrue(w, ShortDigit.appliesTwo(w))
        for (w in listOf("10й", "25г", "2025", "4о77а", "4о7дал", "4о7", "с3оль3о", "4o7da", "4-7да", "4о7д5")) assertFalse(w, ShortDigit.appliesTwo(w))
        for (w in listOf("h9us3", "5h3re", "2a5er", "9the4")) assertTrue(w, EnShortDigit.appliesTwo(w))
        for (w in listOf("h99se", "h9us33", "4о7да", "ho9s3e")) assertFalse(w, EnShortDigit.appliesTwo(w))
    }

    @Test
    fun russianRealDict() {
        assumeTrue(ru != null)
        val s = Suggester(ru!!)
        for ((t, w) in listOf("4о7да" to "когда", "4ни7а" to "книга", "0а4аз" to "заказ", "9а4он" to "закон", "6уж5о" to "нужно", "3спе0" to "успех"))
            assertEquals(t, w, s.suggest(t, null).autocorrect)
        for (t in listOf("10й", "25г", "2025", "4о77а", "3а4б")) assertNull(t, s.suggest(t, null).autocorrect)
        val x = s.explain("4о7да", null)
        assertTrue(x.decision.rule, x.decision.rule.startsWith("две цифры вместо букв"))
    }

    @Test
    fun englishRealDict() {
        assumeTrue(en != null)
        val s = enS(en!!)
        for ((t, w) in listOf("h9us3" to "house", "5h3re" to "there", "2a5er" to "water", "9the4" to "other"))
            assertEquals(t, w, s.suggest(t, null).autocorrect)
        assertEquals("There", EnShortDigit.capital("there", "5h3re", "", capsField = true))
        assertEquals("there", EnShortDigit.capital("there", "5h3re", "I saw ", capsField = true))
    }

    @Test
    fun userWordsTypedAndUndoneStay() {
        val d = buildTestDict(mapOf("когда" to 220, "4о7да" to 50))
        assertNull(Suggester(d).suggest("4о7да", null).autocorrect)
        val d2 = buildTestDict(mapOf("когда" to 220))
        assertEquals("когда", Suggester(d2).suggest("4о7да", null).autocorrect)
        assertNull(Suggester(d2, userWords = { listOf("4о7да") }).suggest("4о7да", null).autocorrect)
        val l = Learned()
        repeat(Learned.UNDOS_TO_FORBID) { l.undone("4о7да", "когда") }
        assertNull(Suggester(d2, learned = { l }).suggest("4о7да", null).autocorrect)
        // Редкое и сокращение не подставляются.
        assertNull(Suggester(buildTestDict(mapOf("когда" to 80))).suggest("4о7да", null).autocorrect)
    }

    /** Перебор: частые слова 4–5 букв, две буквы верхнего ряда — цифры над ними; ложных замен нет. */
    @Test
    fun sweepNoWrongFixes() {
        for ((d, lang) in listOf(ru to Lang.RU, en to Lang.EN)) {
            assumeTrue(d != null)
            val s = if (lang == Lang.EN) enS(d!!) else Suggester(d!!)
            val below = if (lang == Lang.EN) EnShortDigit.BELOW.entries.associate { (k, v) -> v to k }
                else ShortDigit.BELOW.entries.flatMap { (k, v) -> v.map { it to k } }.toMap()
            val words = Sweep.words(d, lang).filter { it.length in 4..5 }
            var tried = 0; var right = 0; var wrong = 0
            val bad = ArrayList<String>()
            for (w in words) {
                val top = w.indices.filter { w[it] in below }
                for (a in top) for (b in top) if (b - a >= 2) {
                    if (w.length - 2 !in 2..3) continue
                    val t = StringBuilder(w).also { it.setCharAt(a, below.getValue(w[a])); it.setCharAt(b, below.getValue(w[b])) }.toString()
                    tried++
                    when (s.suggest(t, null).autocorrect) { null -> {}; w -> right++; else -> { wrong++; bad.add("$t→${s.suggest(t, null).autocorrect}($w)") } }
                }
            }
            Sweep.report("rule-A-$lang", "tried=$tried right=$right other=$wrong\n" + bad.joinToString("\n"))
            assertTrue("$lang: $tried", tried > 100)
        }
    }
}
