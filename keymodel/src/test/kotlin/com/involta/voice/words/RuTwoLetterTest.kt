package com.involta.voice.words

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

/**
 * Двухбуквенные слова: «нк» → «не» только у края «к», ближнего к «е»; промах в соседний ряд
 * («нк» → «на» низом «к») — свой порог; словарные пары и строчные сокращения («тв», «жк») не трогаются.
 */
class RuTwoLetterTest {
    private val dict = buildTestDict(mapOf(
        "ты" to 131, "та" to 130, "не" to 191, "ну" to 101, "ок" to 136, "мы" to 148,
        "по" to 192, "пр" to 118, "вы" to 133, "твой" to 140, "ТВ" to 0, "ЖК" to 0, "на" to 180, "же" to 176,
    ))
    private val s = Suggester(dict)
    private val keys = KeyRects.PHONE

    /** Касание у клавиши [miss], сдвиг [dx] dp от середины по горизонтали. */
    private fun side(miss: Char, dx: Float) = touchOn(miss, dx = dx)

    /** Буква [i] слова — касание [t], остальные — по серединам. */
    private fun with(word: String, i: Int, t: Touch): List<Touch?> = word.mapIndexed { j, c -> if (j == i) t else touchOn(c) }

    private fun half(c: Char) = keys.of(c)!!.let { (it.right - it.left) / 2f }

    /** Касание клавиши [c] в точке ([x], [y]) dp. */
    private fun at(c: Char, x: Float, y: Float): Touch {
        val r = keys.of(c)!!
        val w = r.right - r.left
        return Touch((x - r.centerX) / w, (y - r.centerY) / w, KeyHit(r.left, r.top, r.right, r.bottom, x, y))
    }

    private fun halfH(c: Char) = keys.of(c)!!.let { (it.bottom - it.top) / 2f }

    /**
     * «тв», «жк» строчными — в словаре только сокращения «ТВ», «ЖК»: это опечатка, правило работает
     * как для несловарной пары. Набранное заглавными («ТВ») или с заглавной («Тв») — не трогаем.
     */
    @Test
    fun abbreviationsTypedInLowercaseAreFixed() {
        assertEquals("ты", s.suggest("тв", null, with("тв", 1, side('в', -half('в')))).autocorrect)
        assertEquals("та", s.suggest("тв", null, with("тв", 1, side('в', half('в')))).autocorrect)
        assertEquals("же", s.suggest("жк", null, with("жк", 1, side('к', half('к')))).autocorrect)
        // Середина «в»: касание не решает — не меняем, «ты» и «та» первыми в подсказках.
        val mid = s.suggest("тв", null, with("тв", 1, touchOn('в')))
        assertNull(mid.autocorrect)
        assertTrue(mid.toString(), listOf(mid.left, mid.middle, mid.right).containsAll(listOf("ты", "та")))
        assertTrue(s.explain("тв", null, with("тв", 1, side('в', -half('в')))).decision.checks.any { it.short == "«ТВ» — сокращение" })
        for (w in listOf("ТВ", "Тв", "ЖК", "Жк")) for (i in 0..1) for (dx in listOf(-1f, 0f, 1f)) for (dy in listOf(-1f, 0f, 1f)) {
            val c = w[i].lowercaseChar()
            val t = with(w, i, touchOn(c, dx = dx * half(c), dy = dy * halfH(c)))
            assertNull("$w $i $dx $dy", s.suggest(w, null, t).autocorrect)
        }
    }

    @Test
    fun nkByTouchSide() {
        val h = half('к')
        assertEquals("не", s.suggest("нк", null, with("нк", 1, side('к', h))).autocorrect)
        assertEquals("ну", s.suggest("нк", null, with("нк", 1, side('к', -h))).autocorrect)
        assertEquals("Не", s.suggest("Нк", null, with("Нк", 1, side('к', h))).autocorrect)
        // Середина «к»: не, ну, на — касание не решает; не меняем, варианты первыми в подсказках.
        val mid = s.suggest("нк", null, with("нк", 1, touchOn('к')))
        assertNull(mid.autocorrect)
        assertTrue(mid.toString(), listOf(mid.left, mid.middle, mid.right).containsAll(listOf("не", "ну")))
        assertNull(s.suggest("нк", null, null).autocorrect)
    }

    /** Промах в соседний ряд: касание у края, ближнего к нужному ряду. */
    @Test
    fun verticalMisses() {
        val r = real
        assumeTrue("нет словаря", r != null)
        val v = Suggester(r!!)
        fun low(w: String, i: Int) = v.suggest(w, null, with(w, i, touchOn(w[i], dy = halfH(w[i])))).autocorrect
        fun high(w: String, i: Int) = v.suggest(w, null, with(w, i, touchOn(w[i], dy = -halfH(w[i])))).autocorrect
        assertEquals("на", low("нк", 1))
        assertEquals("по", low("пг", 1))
        assertEquals("мы", low("мц", 1))
        assertEquals("бы", low("бц", 1))
        // «тц», «вц» — в словаре только «ТЦ», «ВЦ»: строчные исправляются как остальные.
        assertEquals("ты", low("тц", 1))
        assertEquals("вы", low("вц", 1))
        assertEquals("на", high("нс", 1))
        assertEquals("ты", high("тя", 1))
        // Из середины — нет.
        for ((w, i) in listOf("нк" to 1, "пг" to 1, "мц" to 1, "бц" to 1, "нс" to 1, "тя" to 1))
            assertNull(w, v.suggest(w, null, with(w, i, touchOn(w[i]))).autocorrect)
    }

    /**
     * Граница соседнего ряда: «тя» → «ты», касание в «я» ровно в [RuTwoLetter.MAX_DP_ROW] dp от
     * «ы» — да, на 1 dp дальше — нет (в словаре без соперников).
     */
    @Test
    fun rowThresholdBoundary() {
        val y = keys.of('ы')!!
        val x = keys.of('я')!!.centerX
        val near = with("тя", 1, at('я', x, y.bottom + RuTwoLetter.MAX_DP_ROW))
        val far = with("тя", 1, at('я', x, y.bottom + RuTwoLetter.MAX_DP_ROW + 1))
        assertEquals("ты", s.suggest("тя", null, near).autocorrect)
        assertNull(s.suggest("тя", null, far).autocorrect)
        assertTrue(s.explain("тя", null, far).decision.checks.any { it.short.startsWith("касание в середине") })
        // В полном словаре у «тя» есть «ия» («т» из середины — 20 dp до «и»), но это дальше порога
        // своего ряда (12 dp) — не соперник: в 20 dp от «ы» — «ты».
        real?.let { d ->
            val v = Suggester(d)
            assertEquals("ты", v.suggest("тя", null, near).autocorrect)
            assertNull(v.suggest("тя", null, far).autocorrect)
        }
        // В своём ряду порог строже: «нк», «к» в 12 dp от «е» — да, в 14 — нет.
        val e = keys.of('е')!!
        val ky = keys.of('к')!!.centerY
        assertEquals("не", s.suggest("нк", null, with("нк", 1, at('к', e.left - RuTwoLetter.MAX_DP, ky))).autocorrect)
        assertNull(s.suggest("нк", null, with("нк", 1, at('к', e.left - RuTwoLetter.MAX_DP - 2, ky))).autocorrect)
    }

    /**
     * Соперник вне порога своего ряда не мешает: «нк», касание в «к» в 6 dp от нижнего края —
     * «на» (~17 dp, порог 20), «не» и «ну» (~20 dp, порог 12) — не соперники.
     */
    @Test
    fun rivalOutsideItsThresholdDoesNotBlock() {
        val k = keys.of('к')!!
        for (d in listOf(dict, real)) {
            if (d == null) continue
            val v = Suggester(d)
            for (depth in listOf(0f, 3f, 6f, 9f)) {
                val t = with("нк", 1, at('к', k.centerX, k.bottom - depth))
                assertEquals("глубина $depth", "на", v.suggest("нк", null, t).autocorrect)
            }
            // Из середины «к» — нет.
            assertNull(v.suggest("нк", null, with("нк", 1, touchOn('к'))).autocorrect)
        }
    }

    /** Угол «к» между «е» (справа) и «а» (снизу): оба в пределах своих порогов — спорно, не меняем. */
    @Test
    fun ambiguousCorner() {
        val k = keys.of('к')!!
        val t = with("нк", 1, at('к', k.right, k.bottom))
        assertNull(s.suggest("нк", null, t).autocorrect)
        assertTrue(s.explain("нк", null, t).decision.checks.any { it.short.startsWith("спорно") })
    }

    @Test
    fun debuggerReasons() {
        val h = half('к')
        fun short(w: String, t: List<Touch?>?, d: WordDict = dict) = Suggester(d).explain(w, null, t).decision.checks.map { it.short }
        assertTrue(short("нк", with("нк", 1, side('к', h))).any { it.startsWith("«не» ") && it.contains("≤ ${RuTwoLetter.MAX_DP} dp") })
        assertTrue(short("нк", with("нк", 1, touchOn('к'))).any { it.startsWith("касание в середине") })
        assertTrue(short("ок", with("ок", 1, side('к', half('к')))).contains("словарное"))
        // «оу», «у» у края к «к»: ближе всего «ок» — словарное, но не из списка частых.
        assertTrue(short("оу", with("оу", 1, side('у', half('у')))).any { it.startsWith("вне списка «ок»") })
        assertNull(s.suggest("оу", null, with("оу", 1, side('у', half('у')))).autocorrect)
        // «пн» в зазоре к «о»: «по» и «пр» одинаково близко — спорно.
        val gap = toward('н', 'о', GAP)
        assertTrue(short("пн", with("пн", 1, gap)).any { it.startsWith("спорно") })
        assertNull(s.suggest("пн", null, with("пн", 1, gap)).autocorrect)
    }

    @Test
    fun notTouched() {
        // Аббревиатуры заглавными, сленг и словарные пары, однобуквенные, цифры, латиница.
        val h = half('в')
        assertNull(s.suggest("ТВ", null, with("ТВ", 1, side('в', -h))).autocorrect)
        assertNull(s.suggest("ПК", null, with("ПК", 1, side('к', half('к')))).autocorrect)
        assertNull(s.suggest("ок", null, with("ок", 1, side('к', half('к')))).autocorrect)
        for (c in "иваксоуяж") for (dx in listOf(-half(c), half(c))) assertNull("$c", s.suggest("$c", null, listOf(side(c, dx))).autocorrect)
        for (w in listOf("т1", "1т", "2й")) assertNull(w, s.suggest(w, null, null).autocorrect)
        for (w in listOf("ok", "hi", "go", "OK")) {
            assertFalse(w, RuTwoLetter.applies(w))
            assertNull(w, s.suggest(w, null, null).autocorrect)
        }
    }

    @Test
    fun separatorsAndUndo() {
        val t = with("нк", 1, side('к', half('к')))
        val plate = { c: WordContext, tt: List<Touch?>? -> s.suggest(c.typed, c.previous, tt) }
        for (sep in listOf(" ", ",", ".")) assertEquals(sep, "не", SeparatorFix.decide(WordContext("нк", null), t, sep, plate)?.corrected)
        val c = AutoCorrection.undoable("нк", "не", " ", AutoCorrection.By.SEPARATOR)!!
        val after = "я не "
        // ⌫ стирает только пробел (без отката); свайп влево — до ⌫ и после — возвращает «нк».
        assertEquals(c, CorrectionUndo.afterErase(c, after, 1))
        assertTrue(CorrectionUndo.offered(c, after.dropLast(1)))
        assertEquals("не".length to "нк", CorrectionUndo.swipeBack(c, after.dropLast(1)))
        assertEquals(("не".length + 1) to "нк", CorrectionUndo.swipeBack(c, after))
        // Отменил — пара запрещена: больше не меняется.
        val learned = Learned()
        learned.undone("нк", "не")
        learned.undone("нк", "не")  // запрет — со второй отмены
        assertNull(Suggester(dict, learned = { learned }).suggest("нк", null, t).autocorrect)
    }

    // ---- полный словарь ----

    private val real: WordDict? by lazy {
        val f = File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")
        if (!f.isFile) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    @Test
    fun realDictionary() {
        val d = real
        assumeTrue("нет словаря", d != null)
        val r = Suggester(d!!)
        val h = half('к')
        assertEquals("не", r.suggest("нк", null, with("нк", 1, side('к', h))).autocorrect)
        assertEquals("ну", r.suggest("нк", null, with("нк", 1, side('к', -h))).autocorrect)
        assertNull(r.suggest("нк", null, with("нк", 1, touchOn('к'))).autocorrect)
        assertEquals("ты", r.suggest("тв", null, with("тв", 1, side('в', -half('в')))).autocorrect)
        assertEquals("та", r.suggest("тв", null, with("тв", 1, side('в', half('в')))).autocorrect)
        assertEquals("же", r.suggest("жк", null, with("жк", 1, side('к', half('к')))).autocorrect)
        for (w in listOf("ТВ", "Тв", "ЖК", "Жк", "РФ", "ТЦ", "ПК", "ок", "ее", "мм", "пж", "ok", "hi", "go")) for (i in w.indices) for (c in listOf(-1f, 0f, 1f)) {
            val t = w.mapIndexed { j, ch -> if (j == i && keys.of(ch) != null) side(ch, c * half(ch)) else if (keys.of(ch) != null) touchOn(ch) else null }
            assertNull(w, r.suggest(w, null, t).autocorrect)
        }
    }

    /**
     * Касание клавиши [miss] на линии к середине клавиши [want]: [k] — доля пути от середины до
     * края (0 — центр, 1 — ближний край, −1 — дальний), [GAP] — середина зазора.
     */
    private fun toward(miss: Char, want: Char, k: Float): Touch {
        val m = keys.of(miss)!!; val w = keys.of(want)!!
        val dx = w.centerX - m.centerX; val dy = w.centerY - m.centerY
        val edge = minOf(if (dx != 0f) (m.right - m.left) / 2 / abs(dx) else 9f, if (dy != 0f) (m.bottom - m.top) / 2 / abs(dy) else 9f)
        val t = if (k == GAP) 0.5f else edge * k
        val x = m.centerX + dx * t; val y = m.centerY + dy * t
        val width = m.right - m.left
        return Touch((x - m.centerX) / width, (y - m.centerY) / width, KeyHit(m.left, m.top, m.right, m.bottom, x, y))
    }

    private companion object {
        const val GAP = 99f
    }
}
