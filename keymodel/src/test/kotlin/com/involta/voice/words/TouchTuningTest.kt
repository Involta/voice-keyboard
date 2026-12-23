package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Два набора порогов касаний ([TouchTuning]): портрет и альбом. Промах по вертикали внутрь соседней
 * клавиши (со стороны нужного ряда) решается в альбомной так же, как в портрете (сборка 267).
 */
class TouchTuningTest {
    /** Экран эмулятора 2400 × 1080 при 420 dpi: портрет и альбом. */
    private val density = 2.625f
    private fun portrait(lang: Lang) = KeyRects.of(1080f / density, true, lang)
    private fun landscape(lang: Lang) = KeyRects.of(2400f / density, true, lang, 1080f / density)

    /**
     * Касание буквы [typed] слова [word] в [d] dp от края клавиши, обращённого к ряду клавиши [want],
     * по горизонтали — посередине общей с [want] части (по горизонтали до [want] — 0).
     */
    private fun touches(k: KeyRects, word: String, i: Int, want: Char, d: Float): List<Touch?> = word.mapIndexed { j, c ->
        if (j != i) touchOn(c, rects = k) else {
            val r = k.of(c)!!; val w = k.of(want)!!
            val x = (maxOf(r.left, w.left) + minOf(r.right, w.right)) / 2f
            val y = if (w.centerY > r.centerY) r.bottom - d else r.top + d
            Touch(0f, 0f, KeyHit(r.left, r.top, r.right, r.bottom, x, y))
        }
    }

    /** Набранное, номер промахнувшейся буквы, нужная буква, ожидаемое слово. */
    private class Case(val typed: String, val i: Int, val want: Char, val word: String)

    private val ru = listOf(
        Case("нк", 1, 'а', "на"), Case("пг", 1, 'о', "по"), Case("мц", 1, 'ы', "мы"), Case("бц", 1, 'ы', "бы"),
        Case("дк", 1, 'а', "да"), Case("зк", 1, 'а', "за"), Case("дг", 1, 'о', "до"), Case("тц", 1, 'ы', "ты"),
    )
    private val en = listOf(Case("ij", 1, 'n', "in"), Case("xo", 0, 'd', "do"), Case("ue", 0, 'h', "he"))

    private fun suggester(lang: Lang, k: KeyRects, cases: List<Case>) =
        Suggester(buildTestDict(cases.associate { it.word to 150 }), keys = { k }, lang = lang)

    /** Автозамена при касании в [d] dp от края: для каждого случая. */
    private fun decide(lang: Lang, k: KeyRects, cases: List<Case>, d: Float): List<String?> {
        val s = suggester(lang, k, cases)
        return cases.map { s.suggest(it.typed, null, touches(k, it.typed, it.i, it.want, d)).autocorrect }
    }

    private fun check(lang: Lang, cases: List<Case>) {
        for (k in listOf(landscape(lang), if (lang == Lang.EN) KeyRects.LAND_EN else KeyRects.LAND)) {
            assertSame(TouchTuning.LANDSCAPE, k.tuning)
            for (d in listOf(0f, 3f, 6f, 9f)) {
                val land = decide(lang, k, cases, d)
                val port = decide(lang, portrait(lang), cases, d)
                assertEquals("$lang $d dp: альбом как портрет", port, land)
                cases.forEachIndexed { n, c ->
                    if (d <= 6f) assertEquals("$lang ${c.typed} $d dp", c.word, land[n])
                    else assertNotEquals("$lang ${c.typed} $d dp", c.word, land[n])
                }
            }
        }
    }

    @Test fun russianVerticalMissLikePortrait() = check(Lang.RU, ru)

    @Test fun englishVerticalMissLikePortrait() = check(Lang.EN, en)

    @Test
    fun landscapeHorizontalUnchanged() {
        // Прежний масштаб по горизонтали: шаг колонок портрета к альбому того же экрана.
        for (lang in Lang.values()) {
            val (a, b) = if (lang == Lang.EN) 'q' to 'w' else 'й' to 'ц'
            val p = portrait(lang); val l = landscape(lang)
            val old = (p.of(b)!!.centerX - p.of(a)!!.centerX) / (l.of(b)!!.centerX - l.of(a)!!.centerX)
            assertTrue("$lang: $old", abs(old - TouchTuning.LANDSCAPE.scaleX) < 0.001f)
            // Расстояние вбок — × scaleX, как раньше.
            val r = l.of(a)!!
            assertEquals(10f * old, l.distance(r, r.right + 10f, r.centerY), 0.01f)
        }
    }

    @Test
    fun landscapeVerticalSplitsGapAndKey() {
        val l = landscape(Lang.RU)
        val k = l.of('к')!!; val a = l.of('а')!!
        val gap = a.top - k.bottom
        // Из «к» в 6 dp от низа до «а»: 6 dp внутри клавиши × 1 и зазор × gapScaleY.
        assertEquals(6f + gap * TouchTuning.LANDSCAPE.gapScaleY, l.distance(a, (a.left + a.right) / 2f, k.bottom - 6f), 0.01f)
        // Из середины «к»: 9 dp у края × 1, глубже × deepScaleY — середина как в портрете.
        val t = TouchTuning.LANDSCAPE
        val half = (k.bottom - k.top) / 2f
        assertEquals(t.inKeyEdgeDp + (half - t.inKeyEdgeDp) * t.deepScaleY + gap * t.gapScaleY, l.distance(a, (a.left + a.right) / 2f, k.centerY), 0.01f)
        val p = portrait(Lang.RU)
        assertEquals(p.distance(p.of('а')!!, p.of('а')!!.centerX, p.of('к')!!.centerY), l.distance(a, (a.left + a.right) / 2f, k.centerY), 1f)
        // Зазор между соседними рядами — весь в зазоре.
        assertEquals(gap * TouchTuning.LANDSCAPE.gapScaleY, l.gap(k, a), 0.01f)
    }

    @Test
    fun portraitUsesOnlyPortraitSet() {
        assertSame(TouchTuning.PORTRAIT, KeyRects.PHONE.tuning)
        assertSame(TouchTuning.PORTRAIT, portrait(Lang.EN).tuning)
        // Портрет — ровно прежние числа.
        val p = TouchTuning.PORTRAIT
        assertEquals(listOf(1f, 1f, 1f), listOf(p.scaleX, p.gapScaleY, p.inKeyScaleY))
        assertEquals(listOf(12, 20, 8, 12, 20, 8, 24, 46, 46, 1, 6, 22, 44, 21, 30, 12, 3, 3, 24),
            listOf(p.ruTwoMax, p.ruTwoMaxRow, p.ruTwoMargin, p.enTwoMax, p.enTwoMaxRow, p.enTwoMargin, p.autoDp, p.autoDpLong,
                p.nearDp, p.completeDp, p.lastNeighbour, p.edit, p.firstEdit, p.swap, p.farExtra, p.double, p.apostrophe, p.digitDp, p.spaceMax))
        assertEquals(listOf(14f, 40f), listOf(p.adjacentDp, p.reachDp))
    }

    @Test
    fun changingLandscapeSetDoesNotTouchPortrait() {
        // Тот же портретный набор клавиш с другим набором порогов — другое решение; портрет — прежнее.
        val phone = KeyRects.PHONE
        val dict = buildTestDict(mapOf("на" to 150))
        val t = touches(phone, "нк", 1, 'а', 3f)
        val before = Suggester(dict, keys = { phone }).suggest("нк", null, t).autocorrect
        assertEquals("на", before)
        val strict = KeyRects(phone.keys, phone.space, Lang.RU, TouchTuning.LANDSCAPE.copy(ruTwoMaxRow = 1, scaleX = 1f, gapScaleY = 1f))
        assertEquals(null, Suggester(dict, keys = { strict }).suggest("нк", null, t).autocorrect)
        assertEquals(before, Suggester(dict, keys = { phone }).suggest("нк", null, t).autocorrect)
        assertSame(TouchTuning.PORTRAIT, phone.tuning)
    }
}
