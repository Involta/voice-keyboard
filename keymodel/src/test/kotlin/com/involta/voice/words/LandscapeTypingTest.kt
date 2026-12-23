package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Альбомная клавиатура: пороги промаха (края клавиш, ряды, [RuTwoLetter], [EnTwoLetter]) считаются по
 * её клавишам ([KeyRects.LAND], [KeyRects.LAND_EN]), а не по портретным.
 */
class LandscapeTypingTest {
    private val ru = KeyRects.LAND
    private val en = KeyRects.LAND_EN

    private fun half(k: KeyRects, c: Char) = k.of(c)!!.let { (it.right - it.left) / 2f }
    private fun halfH(k: KeyRects, c: Char) = k.of(c)!!.let { (it.bottom - it.top) / 2f }

    /** Буква [i] слова — касание со сдвигом ([dx], [dy]) dp от середины, остальные — по серединам. */
    private fun with(k: KeyRects, word: String, i: Int, dx: Float, dy: Float = 0f): List<Touch?> =
        word.mapIndexed { j, c -> if (j == i) touchOn(c, dx, dy, k) else touchOn(c, rects = k) }

    private fun centre(k: KeyRects, word: String): List<Touch?> = word.map { touchOn(it, rects = k) }

    @Test
    fun landscapeKeysAreWider() {
        // Клавиши шире портретных, а ниже: касание у края в альбомной — дальше от середины в dp.
        assertTrue(half(ru, 'к') > 2 * half(KeyRects.PHONE, 'к'))
        assertTrue(halfH(ru, 'к') < halfH(KeyRects.PHONE, 'к'))
        assertEquals(KeyRects.PHONE.letters.toSet(), ru.letters.toSet())
        assertEquals(KeyRects.PHONE_EN.letters.toSet(), en.letters.toSet())
    }

    @Test
    fun russianTwoLetterByLandscapeEdges() {
        val dict = buildTestDict(mapOf("не" to 191, "ну" to 101, "на" to 180, "ты" to 131, "та" to 130, "ТВ" to 0))
        val s = Suggester(dict, keys = { ru })
        // «нк»: у правого края «к» (к «е») — «не», у левого (к «у») — «ну»; середина — нет.
        assertEquals("не", s.suggest("нк", null, with(ru, "нк", 1, half(ru, 'к'))).autocorrect)
        assertEquals("ну", s.suggest("нк", null, with(ru, "нк", 1, -half(ru, 'к'))).autocorrect)
        assertNull(s.suggest("нк", null, centre(ru, "нк")).autocorrect)
        // Ближе к середине, чем к краю (0,4 пути) — не меняем, как в портрете. Половина пути — граница:
        // с 267 масштаб по горизонтали — константа альбома (0,539, экран 2400 × 1080), у Xiaomi 17 был 0,55.
        assertNull(s.suggest("нк", null, with(ru, "нк", 1, half(ru, 'к') * 0.4f)).autocorrect)
        // «тв»: «ТВ» — сокращение, строчное у края «в» — «ты» / «та».
        assertEquals("ты", s.suggest("тв", null, with(ru, "тв", 1, -half(ru, 'в'))).autocorrect)
        assertEquals("та", s.suggest("тв", null, with(ru, "тв", 1, half(ru, 'в'))).autocorrect)
    }

    @Test
    fun englishTwoLetterByLandscapeEdges() {
        val dict = buildTestDict(mapOf("is" to 200, "in" to 210, "to" to 215, "it" to 184, "on" to 195, "of" to 214, "OS" to 109))
        val s = Suggester(dict, keys = { en }, lang = Lang.EN)
        // «os» — в словаре только «OS»: у левого края «o» (к «i») — «is».
        assertEquals("is", s.suggest("os", null, with(en, "os", 0, -half(en, 'o'))).autocorrect)
        assertEquals("in", s.suggest("ib", null, with(en, "ib", 1, half(en, 'b'))).autocorrect)
        assertEquals("to", s.suggest("ti", null, with(en, "ti", 1, half(en, 'i'))).autocorrect)
        for (w in listOf("os", "ib", "ti")) assertNull(w, s.suggest(w, null, centre(en, w)).autocorrect)
    }

    @Test
    fun ordinaryTypoOnLandscape() {
        val dict = buildTestDict(mapOf("привет" to 150, "пока" to 140))
        val s = Suggester(dict, keys = { ru })
        // «приыет»: «ы» у края к «в» — «привет».
        assertEquals("привет", s.suggest("приыет", null, with(ru, "приыет", 3, half(ru, 'ы'))).autocorrect)
    }
}
