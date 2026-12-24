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

/** Цифра вместо буквы в коротком русском слове (сборка 314): меняется только цифра. */
class ShortDigitTest {
    private val real: WordDict? by lazy {
        val f = File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")
        if (!f.isFile) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    private val small = buildTestDict(mapOf(
        "ну" to 101, "но" to 178, "на" to 180, "не" to 191, "нет" to 150, "как" to 186, "уже" to 165, "ту" to 130,
        "тут" to 132, "ум" to 131, "км" to 174, "ее" to 187, "ух" to 100, "кек" to 70, "ул" to 140, "2й" to 120,
    ))

    @Test
    fun whichWordsAreShort() {
        for (w in listOf("5у", "5ет", "н5", "к4к", "3же", "Н5", "т2")) assertTrue(w, ShortDigit.applies(w))
        for (w in listOf("5", "10й", "2025г", "3-х", "5-й", "5G", "4акой", "коне1", "55", "5кгг")) assertFalse(w, ShortDigit.applies(w))
    }

    @Test
    fun onlyTheDigitChanges() {
        val s = Suggester(small)
        for ((typed, want) in listOf("5у" to "ну", "5о" to "но", "5а" to "на", "5е" to "не", "5ет" to "нет", "4ак" to "как",
                "3же" to "уже", "н5" to "не", "т2" to "ту", "т3т" to "тут", "н4т" to "нет"))
            assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        // Никаких других правок: «5г» не станет «ну», «5кг» — ничем.
        for (w in listOf("5г", "5кг", "4к", "3д")) {
            assertNull(w, s.suggest(w, null).autocorrect)
            assertTrue(w, s.suggest(w, null).let { listOfNotNull(it.left, it.middle, it.right) }.none { it == "ну" })
        }
    }

    @Test
    fun abbreviationsRareAndTypedWordsStay() {
        val s = Suggester(small, userWords = { listOf("5кс") })
        // «3м»: под 3 — у/к; «км» — сокращение, остаётся «ум».
        assertEquals("ум", s.suggest("3м", null).autocorrect)
        // «к4к» → «кек» — редкое (70 < 100): не подставляется.
        assertNull(s.suggest("к4к", null).autocorrect)
        // «3л» → «ул» — сокращение.
        assertNull(s.suggest("3л", null).autocorrect)
        // Слово есть в словаре как набрано, слово из «Словаря».
        assertNull(s.suggest("2й", null).autocorrect)
        assertNull(s.suggest("5кс", null).autocorrect)
        // Цифры подряд и дефис — как раньше.
        for (w in listOf("10й", "2025г", "3-х", "5-й")) assertNull(w, s.suggest(w, null).autocorrect)
    }

    @Test
    fun nearerKeyWinsUnlessAlmostEqual() {
        // Касание в центре «5»: «е» и «н» почти одинаково близко.
        val m = TouchKeys("5е")
        val e = m.substitution(0, 'е'); val n = m.substitution(0, 'н')
        assertTrue(e < TouchKeys.NO && n < TouchKeys.NO)
        val opts = ShortDigit.options("5е", m, small::spellings)
        assertEquals(setOf("ее", "не"), opts.map { it.word }.toSet())
        // Почти равно — частее: «не» (191) против «ее» (187).
        assertEquals("не", ShortDigit.best(opts)!!.word)
        // Далеко — ближе по касанию, даже если реже.
        val far = listOf(ShortDigit.Option("ее", 3, 187, "5→е"), ShortDigit.Option("не", 3 + ShortDigit.TIE_DP + 1, 191, "5→н"))
        assertEquals("ее", ShortDigit.best(far)!!.word)
    }

    @Test
    fun forbiddenByUserStays() {
        val learned = Learned()
        repeat(Learned.UNDOS_TO_FORBID) { learned.undone("5у", "ну") }
        assertTrue(learned.forbidden("5у", "ну"))
        val s = Suggester(small, learned = { learned })
        assertNull(s.suggest("5у", null).autocorrect)
    }

    @Test
    fun englishHasItsOwnRule() {
        // В английской раскладке — своё правило ([EnShortDigit]): под 5 — t, не е/н.
        val s = Suggester(buildTestDict(mapOf("no" to 200, "go" to 180)), keys = { KeyRects.PHONE_EN }, lang = Lang.EN)
        assertEquals("to", s.suggest("5o", null).autocorrect)
        assertFalse(ShortDigit.applies("5o"))
    }

    @Test
    fun debugShowsTheRule() {
        val x = Suggester(small).explain("5у", null)
        assertEquals("ну", x.decision.autocorrect)
        assertTrue(x.decision.rule, x.decision.rule.startsWith("цифра вместо буквы в коротком слове"))
        assertTrue(x.decision.checks.none { it.short == "3+ буквы" })
        assertEquals("5→н", x.candidates.first { it.word == "ну" }.edits)
    }

    /** Имя с заглавной чаще строчного слова («Кит» и «кит»): берётся строчное написание и его частота. */
    @Test
    fun lowercaseSpellingWins() {
        val d = buildTestDict(mapOf("Кит" to 150, "кит" to 105, "Ну" to 200, "ну" to 101))
        val s = Suggester(d)
        assertEquals("кит", s.suggest("3ит", null).autocorrect)
        assertEquals("ну", s.suggest("5у", null).autocorrect)
        assertEquals(101, s.explain("5у", null).candidates.first { it.word == "ну" }.freq)
    }

    /** Трёхбуквенные — порог частоты 90 (сборка 315), двухбуквенные — 75 (сборка 316). */
    @Test
    fun threeLettersFromNinety() {
        val d = buildTestDict(mapOf("зря" to 98, "увы" to 95, "ах" to 70, "кот" to 89))
        val s = Suggester(d)
        assertEquals("зря", s.suggest("9ря", null).autocorrect)
        assertEquals("увы", s.suggest("2вы", null).autocorrect)
        assertNull(s.suggest("а0", null).autocorrect)
        assertNull(s.suggest("4от", null).autocorrect)
    }

    /** Сборка 316: двухбуквенные от частоты 75; «гл», «ед» — сокращения, не подставляются. */
    @Test
    fun twoLettersFromSeventyFiveRealDict() {
        assumeTrue(real != null)
        val s = Suggester(real!!)
        val fixed = mapOf(
            "4л" to "ел", "5л" to "ел", "7о" to "го", "4м" to "ем", "5м" to "ем", "3а" to "ка", "4а" to "ка",
            "м2" to "му", "м3" to "му", "6м" to "гм", "7м" to "гм", "6ю" to "ню", "а2" to "ау", "а3" to "ау",
            "я3" to "як", "я4" to "як", "б4" to "бе", "б5" to "бе", "с4" to "се", "с5" to "се", "а1" to "ай",
            "о1" to "ой", "а0" to "ах", "0о" to "хо", "ч4" to "че", "ч5" to "че",
            // Два кандидата: ближе по касанию, при разнице ≤ 6 dp — частее.
            "6о" to "но", "0а" to "за", "5ю" to "ею",
        )
        for ((typed, want) in fixed) assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        for (w in listOf("6л", "7л", "4д", "5д", "5г", "4к")) assertNull(w, s.suggest(w, null).autocorrect)
        assertTrue("гл" in ShortDigit.ABBREVIATIONS && "ед" in ShortDigit.ABBREVIATIONS)
    }

    /** Реальный словарь: 2- и 3-буквенные, цифра в начале, середине и конце. */
    @Test
    fun realDictionary() {
        assumeTrue(real != null)
        val s = Suggester(real!!)
        val fixed = listOf(
            "5у" to "ну", "5о" to "но", "5а" to "на", "5е" to "не", "н5" to "не", "т2" to "ту", "3м" to "ум", "2х" to "ух",
            "о5" to "он", "6и" to "ни", "ж4" to "же", "4ё" to "её",
            "5ет" to "нет", "4ак" to "как", "3же" to "уже", "н4т" to "нет", "т3т" to "тут", "6од" to "год", "о5а" to "она",
            "та3" to "так", "гд4" to "где", "вс4" to "все", "ещ4" to "еще", "ем2" to "ему", "9ря" to "зря", "2вы" to "увы",
        )
        for ((typed, want) in fixed) assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        val kept = listOf("5г", "4к", "3д", "2й", "5кг", "4г", "3л", "к4к", "10й", "2025г", "3-х", "5-й", "мп3", "3в", "м6", "вп5", "6пт")
        for (w in kept) assertNull(w, s.suggest(w, null).autocorrect)
    }
}
