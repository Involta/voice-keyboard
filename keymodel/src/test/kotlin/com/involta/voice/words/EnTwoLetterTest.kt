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
import kotlin.math.abs

/** Английские двухбуквенные слова ([EnTwoLetter]): «os» → «is» у края «o», ближнего к «i». */
class EnTwoLetterTest {
    private val keys = KeyRects.PHONE_EN

    private val real: WordDict? by lazy {
        val f = lockedDict("main_en_us.dict")
        if (f == null) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    private fun en(d: WordDict, learned: Learned? = null) = Suggester(d, keys = { keys }, learned = { learned }, lang = Lang.EN)

    /**
     * Касание клавиши [miss] на линии к середине клавиши [want]: [k] — доля пути от середины до
     * края (0 — центр, 1 — край, ближний к [want]).
     */
    private fun toward(miss: Char, want: Char, k: Float): Touch {
        val m = keys.of(miss)!!; val w = keys.of(want)!!
        val dx = w.centerX - m.centerX; val dy = w.centerY - m.centerY
        val edge = minOf(if (dx != 0f) (m.right - m.left) / 2 / abs(dx) else 9f, if (dy != 0f) (m.bottom - m.top) / 2 / abs(dy) else 9f)
        val x = m.centerX + dx * edge * k; val y = m.centerY + dy * edge * k
        return Touch((x - m.centerX) / (m.right - m.left), (y - m.centerY) / (m.right - m.left), KeyHit(m.left, m.top, m.right, m.bottom, x, y))
    }

    /** Набрано [typed]: буква [i] — промах по клавише нужной буквы [want] с долей пути [k], другая — по центру. */
    private fun taps(typed: String, i: Int, want: Char, k: Float = 1f): List<Touch?> =
        typed.mapIndexed { j, c -> if (j == i) toward(c.lowercaseChar(), want, k) else touchOn(c.lowercaseChar(), rects = keys) }

    private fun centre(typed: String): List<Touch?> = typed.map { touchOn(it.lowercaseChar(), rects = keys) }

    // ---- маленький словарь: само правило ----

    private val small = buildTestDict(mapOf(
        "in" to 210, "to" to 215, "is" to 200, "it" to 184, "on" to 195, "of" to 214, "OS" to 109, "my" to 160,
        "ok" to 0, "OK" to 150, "I'm" to 116, "I" to 196,
    ))

    @Test
    fun edgeFixesCentreDoesNot() {
        val s = en(small)
        // «ib»: «b» у края к «n» — «in»; «ti»: «i» у края к «o» — «to».
        assertEquals("in", s.suggest("ib", null, taps("ib", 1, 'n')).autocorrect)
        assertEquals("to", s.suggest("ti", null, taps("ti", 1, 'o')).autocorrect)
        // «os» — в словаре только «OS»: набранное строчными — опечатка «is».
        assertEquals("is", s.suggest("os", null, taps("os", 0, 'i')).autocorrect)
        // Середина клавиши: не меняем.
        for (w in listOf("ib", "ti", "os")) assertNull(w, s.suggest(w, null, centre(w)).autocorrect)
        assertNull(s.suggest("ib", null, null).autocorrect)
    }

    @Test
    fun debuggerAndHints() {
        val s = en(small)
        val fix = s.explain("ib", null, taps("ib", 1, 'n'))
        assertTrue(fix.decision.checks.any { it.ok && it.short.startsWith("«in» ") && it.short.contains("≤ ${EnTwoLetter.MAX_DP} dp") })
        assertTrue(fix.decision.rule.startsWith("двухбуквенное"))
        // «it»/«is» из середины «t»… — у «ti» другие соседи; середина «b» — «касание в середине».
        assertTrue(s.explain("ib", null, centre("ib")).decision.checks.any { it.short.startsWith("касание в середине") })
        val os = s.explain("os", null, taps("os", 0, 'i'))
        assertTrue(os.decision.checks.any { it.short == "«OS» — сокращение" })
        // Словарная пара — «словарное».
        assertTrue(s.explain("of", null, centre("of")).decision.checks.any { it.short == "словарное" })
    }

    @Test
    fun undoForbids() {
        val learned = Learned()
        learned.undone("ib", "in")
        learned.undone("ib", "in")  // запрет — со второй отмены
        assertNull(en(small, learned).suggest("ib", null, taps("ib", 1, 'n')).autocorrect)
    }

    @Test
    fun notTouchedSmall() {
        val s = en(small)
        // Заглавные и с заглавной первой, «ok», апостроф главнее («im» → «I'm»).
        for (w in listOf("IB", "Ib", "OS", "Os", "ok")) {
            assertFalse(w, EnTwoLetter.applies(w))
            assertNull(w, s.suggest(w, null, taps(w, 1, if (w.lowercase()[1] == 'b') 'n' else if (w.lowercase()[1] == 's') 'a' else 'l')).autocorrect)
        }
        assertEquals("I'm", s.suggest("im", null, taps("im", 1, 'n')).autocorrect)
    }

    // ---- полный английский словарь ----

    @Test
    fun userWordPrefixDoesNotBlock() {
        // «ti», «wr» — начала терминов диктовки «TikTok», «Wrike»: у края всё равно «to», «we».
        val d = buildTestDict(mapOf("to" to 215, "we" to 180, "time" to 170, "wrote" to 150))
        val s = Suggester(d, keys = { keys }, lang = Lang.EN, userWords = { listOf("TikTok", "Wrike") })
        assertEquals("to", s.suggest("ti", null, taps("ti", 1, 'o')).autocorrect)
        assertEquals("we", s.suggest("wr", null, taps("wr", 1, 'e')).autocorrect)
        assertTrue(s.explain("ti", null, taps("ti", 1, 'o')).decision.rule.startsWith("двухбуквенное"))
        // По центру клавиш — как набрано.
        for (w in listOf("ti", "wr")) assertNull(w, s.suggest(w, null, centre(w)).autocorrect)
        // Само слово из вашего словаря не трогается.
        val own = Suggester(d, keys = { keys }, lang = Lang.EN, userWords = { listOf("TikTok", "ti") })
        assertNull(own.suggest("ti", null, taps("ti", 1, 'o')).autocorrect)
    }

    @Test
    fun realJunkRemoved() {
        val d = real
        assumeTrue("нет словаря", d != null)
        val s = en(d!!)
        // «yrs», «yds» удалены (v4): «yes» и у края, и по центру клавиш.
        assertEquals("yes", s.suggest("yrs", null, taps("yrs", 1, 'e')).autocorrect)
        assertEquals("yes", s.suggest("yrs", null, centre("yrs")).autocorrect)
        // «hed» — сокращение без апострофа «he'd» (главнее соседа «her»).
        assertEquals("he'd", s.suggest("hed", null, taps("hed", 2, 'r')).autocorrect)
        // Заглавные написания мусора удалены (v5): по центру клавиш регистр по словарю их не ставит
        // («tao» не «Tao»; обычная правка слова не из словаря остаётся: «tao» → «tap»), у края — частое слово.
        for (w in listOf("tao", "cor", "gen", "las", "twp", "ain", "kain", "bern", "mir")) {
            val e = s.explain(w, null, centre(w))
            assertFalse(w, e.decision.rule.startsWith("регистр"))
            assertTrue("$w → ${e.decision.autocorrect}", e.decision.autocorrect != w.replaceFirstChar { it.uppercaseChar() })
        }
        assertEquals("two", s.suggest("tao", null, taps("tao", 1, 'w')).autocorrect)
        assertEquals("for", s.suggest("cor", null, taps("cor", 0, 'f')).autocorrect)
        assertEquals("ten", s.suggest("gen", null, taps("gen", 0, 't')).autocorrect)
        assertEquals("main", s.suggest("kain", null, taps("kain", 0, 'm')).autocorrect)
        assertEquals("been", s.suggest("bern", null, taps("bern", 2, 'e')).autocorrect)
        assertEquals("mid", s.suggest("mir", null, taps("mir", 2, 'd')).autocorrect)
        // «amd»: строчное удалено, но в словаре «AMD» — набранное считается словарным, «and» только в подсказках.
        val amd = s.suggest("amd", null, taps("amd", 1, 'n'))
        assertNull(amd.autocorrect)
        assertTrue(listOf(amd.left, amd.middle, amd.right).contains("and"))
    }

    @Test
    fun realEdges() {
        val d = real
        assumeTrue("нет словаря", d != null)
        val s = en(d!!)
        // Свой ряд.
        assertEquals("is", s.suggest("os", null, taps("os", 0, 'i')).autocorrect)
        assertEquals("my", s.suggest("ny", null, taps("ny", 0, 'm')).autocorrect)
        assertEquals("we", s.suggest("wr", null, taps("wr", 1, 'e')).autocorrect)
        // «ib», «ti» — строчных в словаре v2 нет (удалены): у края — «in», «to».
        assertEquals("in", s.suggest("ib", null, taps("ib", 1, 'n')).autocorrect)
        assertEquals("to", s.suggest("ti", null, taps("ti", 1, 'o')).autocorrect)
        // «Ti», «St», «Co»… удалены из словаря (v3): из середины эти пары остаются как набраны.
        for (w in listOf("ti", "st", "ms", "si", "jo", "mo", "mt", "di", "co", "al", "ho"))
            assertNull(w, s.suggest(w, null, centre(w)).autocorrect)
        // Регистр по словарю и апостроф работают как раньше.
        assertEquals("Mr", s.suggest("mr", null, centre("mr")).autocorrect)
        assertEquals("I'm", s.suggest("im", null, centre("im")).autocorrect)
        // Соседний ряд (вверх и вниз).
        assertEquals("in", s.suggest("ij", null, taps("ij", 1, 'n')).autocorrect)
        assertEquals("be", s.suggest("bs", null, taps("bs", 1, 'e')).autocorrect)
        assertEquals("do", s.suggest("xo", null, taps("xo", 0, 'd')).autocorrect)
        assertEquals("he", s.suggest("ue", null, taps("ue", 0, 'h')).autocorrect)
        // Из середины — нет.
        for (w in listOf("os", "ny", "wr", "ib", "ij", "bs", "xo", "ue")) assertNull(w, s.suggest(w, null, centre(w)).autocorrect)
    }

    @Test
    fun realNotTouched() {
        val d = real
        assumeTrue("нет словаря", d != null)
        val s = en(d!!)
        // Заглавные и с заглавной первой.
        for (w in listOf("OK", "US", "TV", "Ny", "Os", "Ib")) for (i in 0..1) for (n in keys.letters) {
            val c = w[i].lowercaseChar()
            if (n == c || keys.of(c)!!.gap(keys.of(n)!!) > TouchKeys.ADJACENT_DP) continue
            val a = s.suggest(w, null, taps(w, i, n)).autocorrect
            assertTrue("$w → $a", a == null || a.equals(w, ignoreCase = true))
        }
        // Сленг, «ok», словарные пары.
        for (w in listOf("ok", "jk", "rn", "of", "id", "us", "it", "go", "be")) for (i in 0..1) for (n in keys.letters) {
            val c = w[i]
            if (n == c || keys.of(c)!!.gap(keys.of(n)!!) > TouchKeys.ADJACENT_DP) continue
            assertNull("$w у края к «$n»", s.suggest(w, null, taps(w, i, n)).autocorrect)
        }
        // Апостроф главнее: «im» → «I'm», и у края к «n».
        assertEquals("I'm", s.suggest("im", null, taps("im", 1, 'n')).autocorrect)
        assertEquals("I'm", s.suggest("im", null, centre("im")).autocorrect)
    }
}
