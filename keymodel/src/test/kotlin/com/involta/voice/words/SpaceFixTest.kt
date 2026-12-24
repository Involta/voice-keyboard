package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Буква вместо пробела: «приветмкак» → «привет как», «приветм» → «привет», «домтвой» → «дом твой». */
class SpaceFixTest {
    private val dict = buildTestDict(mapOf(
        "привет" to 200, "как" to 220, "дом" to 160, "твой" to 140, "до" to 200, "приветик" to 40,
        "сом" to 30, "кот" to 120, "и" to 250, "мама" to 150,
    ))
    private val s = Suggester(dict)

    /** Касания по серединам клавиш; у буквы [i] — у нижнего края (dy dp от середины). */
    private fun taps(word: String, i: Int, dy: Float = LOW): List<Touch?> =
        word.mapIndexed { j, c -> if (j == i) touchOn(c, dy = dy) else touchOn(c) }

    private fun auto(word: String, i: Int, dy: Float = LOW) = s.suggest(word, null, taps(word, i, dy))

    @Test
    fun spaceDistanceFromLetterEdgeAndMiddle() {
        // «м» над пробелом (сборка 331): нижняя половина от середины до края — одна цена [SpaceZone.RU_DP],
        // верхняя половина — буква, не пробел.
        val low = TouchKeys("м", listOf(touchOn('м', dy = LOW))).space[0]
        val mid = TouchKeys("м", listOf(touchOn('м'))).space[0]
        val up = TouchKeys("м", listOf(touchOn('м', dy = -5f))).space[0]
        assertEquals(SpaceZone.RU_DP, low)
        assertEquals("середина $mid", SpaceZone.RU_DP, mid)
        assertEquals(TouchKeys.NO, up)
        // Без точки касания пробела нет; буквы верхних рядов от пробела далеко.
        assertEquals(TouchKeys.NO, TouchKeys("м").space[0])
        assertTrue(TouchKeys("п", listOf(touchOn('п', dy = LOW))).space[0] > SpaceFix.MAX_DP)
    }

    @Test
    fun letterInsteadOfSpaceSplits() {
        val r = auto("приветмкак", 6)
        assertEquals("привет как", r.autocorrect)
        assertTrue(r.bySpace)
        assertEquals("Привет как", auto("Приветмкак", 6).autocorrect)
    }

    @Test
    fun trailingLetterNearSpaceDropped() {
        assertEquals("привет", auto("приветм", 6).autocorrect)
    }

    @Test
    fun missedSpaceKeepsLetter() {
        // «м» нужна («дом»), пробел задет вместе с ней.
        assertEquals("дом твой", auto("домтвой", 2).autocorrect)
    }

    @Test
    fun touchInMiddleOfLetterDoesNotSplit() {
        // Из середины «м» прежнее правило (до 24 dp) не делит; части не очень частые — и новое тоже.
        assertNull(auto("приветмсом", 6, dy = 0f).autocorrect)
        // Сборка 325: обе части очень частые — делится и из середины буквы ([SpaceWords]).
        assertEquals("привет как", auto("приветмкак", 6, dy = 0f).autocorrect)
        assertNull(s.suggest("приветмкак", null, null).autocorrect)
        // «приветм» из середины «м» — не деление пробелом (обычная автозамена — как раньше).
        assertFalse(auto("приветм", 6, dy = 0f).bySpace)
    }

    @Test
    fun notTouched() {
        // Слова словаря, короткие части, цифры — не трогаем.
        assertNull(auto("приветик", 6).autocorrect)
        assertNull(auto("сом", 2).autocorrect)
        assertNull(auto("котми", 3).autocorrect)
        assertNull(s.suggest("и", "кот", listOf(touchOn('и', dy = LOW))).autocorrect)
        assertNull(s.suggest("привет5как", null, null).autocorrect)
    }

    @Test
    fun onlySpaceKeyApplies() {
        val ctx = WordContext("приветмкак", null)
        val t = taps("приветмкак", 6)
        val plate = { c: WordContext, tt: List<Touch?>? -> s.suggest(c.typed, c.previous, tt) }
        assertEquals("привет как", SeparatorFix.decide(ctx, t, " ", plate)?.corrected)
        // Запятая, точка и перенос строки ведут себя как раньше: не делят.
        for (sep in listOf(",", ".", "\n")) assertNull(sep, SeparatorFix.decide(ctx, t, sep, plate))
    }

    @Test
    fun swipeUndoesSplit() {
        val c = AutoCorrection.undoable("приветмкак", "привет как", " ", AutoCorrection.By.SEPARATOR)!!
        val after = "Скажи привет как "
        // ⌫ стирает только пробел (без отката); свайп влево после него вернёт исходное.
        assertEquals(c, CorrectionUndo.afterErase(c, after, 1))
        val erased = after.dropLast(1)
        assertTrue(CorrectionUndo.offered(c, erased))
        assertEquals("привет как".length to "приветмкак", CorrectionUndo.swipeBack(c, erased))
        // Перед заменой другое слово вплотную — уже не она.
        assertFalse(CorrectionUndo.offered(c, "мой" + "привет как"))
        assertEquals(("привет как".length + 1) to "приветмкак", CorrectionUndo.swipeBack(c, after))
    }

    @Test
    fun forbiddenAfterUndo() {
        val learned = Learned()
        learned.undone("приветмкак", "привет как")
        learned.undone("приветмкак", "привет как")  // запрет — со второй отмены
        val t = Suggester(dict, learned = { learned })
        assertNull(t.suggest("приветмкак", null, taps("приветмкак", 6)).autocorrect)
    }

    @Test
    fun debuggerShowsSpaceNeighbourSplitAndCost() {
        val x = s.explain("приветмкак", null, taps("приветмкак", 6))
        val m = x.letters[6].keys.first { it.key == SpaceFix.MARK }
        assertTrue(m.dp <= SpaceFix.MAX_DP)
        val top = x.candidates.first()
        assertEquals("привет как", top.word)
        assertTrue(top.edits, top.edits.contains("␣ вместо «м» 7"))
        assertEquals(m.dp, top.cost)
        assertTrue(x.decision.checks.any { it.ok && it.short.contains("␣ вместо «м»") })
        // Нет деления (касание в верхней половине «м», сборка 331) — видно почему.
        val no = s.explain("добрыймкак", null, taps("добрыймкак", 6, dy = -5f))
        assertTrue(no.decision.checks.joinToString("\n") { it.text }, no.decision.checks.any { !it.ok && it.text.contains("касание в верхней половине «м» 7 — это буква") })
    }

    private val real: WordDict? by lazy {
        val f = File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")
        if (!f.isFile) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    @Test
    fun realDictionary() {
        val d = real
        assumeTrue("нет словаря", d != null)
        val r = Suggester(d!!)
        fun a(w: String, i: Int, dy: Float = LOW) = r.suggest(w, null, taps(w, i, dy)).autocorrect
        assertEquals("привет как", a("приветмкак", 6))
        assertEquals("привет", a("приветм", 6))
        assertEquals("дом твой", a("домтвой", 2))
        assertNull(a("приветик", 6))
        assertNull(a("сом", 2))
        // «котми» на «кот и» не делится (часть «и» короче двух букв); обычная автозамена — как раньше.
        assertFalse(r.suggest("котми", null, taps("котми", 3)).bySpace)
        // Сборка 326: из середины «м» — «привет как» (части есть в словаре, другой замены нет).
        assertEquals("привет как", a("приветмкак", 6, dy = 0f))
    }

    private companion object {
        /** У нижнего края клавиши нижнего ряда (половина высоты ~21,7 dp на телефоне). */
        const val LOW = 18f
    }
}
