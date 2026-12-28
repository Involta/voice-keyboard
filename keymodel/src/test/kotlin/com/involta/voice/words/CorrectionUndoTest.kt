package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Сборка 325: ⌫ только стирает (по символу), автозамену отменяет свайп влево — до замены
 * (набранное остаётся) и после неё (вернуть исходное).
 */
class CorrectionUndoTest {
    private val ru = AutoCorrection("Прмвет", "Привет", " ")
    private val en = AutoCorrection("teh", "the", " ")

    /** ⌫ как в клавиатуре: один символ; замену помнит, только если стёрт лишь разделитель. */
    private fun erase(text: String, last: AutoCorrection?): Pair<String, AutoCorrection?> =
        text.dropLast(1) to last?.let { CorrectionUndo.afterErase(it, text, 1) }

    /** Свайп влево: текст после отмены (или null — отменять нечего). */
    private fun swipe(text: String, last: AutoCorrection?, kept: String? = null, replaces: (WordContext) -> Boolean = { false }): String? =
        when (val a = SwipeUndo.of(last, text, kept, replaces)) {
            is SwipeUndo.Revert -> text.dropLast(a.erase) + a.insert
            is SwipeUndo.Keep -> text
            null -> null
        }

    // ---- 1. ⌫ только стирает ----

    @Test
    fun backspaceErasesOneCharAndNeverReverts() {
        for ((c, t) in listOf(ru to "Ну Привет ", en to "I said the ")) {
            val (t1, l1) = erase(t, c)
            assertEquals(t.dropLast(1), t1)
            val (t2, l2) = erase(t1, l1)
            assertEquals(t.dropLast(2), t2)
            assertNull(l2)
        }
        // Знак и перенос — тоже один символ.
        assertEquals("Ну Привет", erase("Ну Привет,", ru.copy(separator = ",")).first)
        assertEquals("Ну Привет", erase("Ну Привет\n", ru.copy(separator = "\n")).first)
    }

    @Test
    fun splitDigitsAndNeuralAreNotRevertedByBackspace() {
        val split = AutoCorrection("приветмкак", "привет как", " ")
        assertEquals("Скажи привет как", erase("Скажи привет как ", split).first)
        val digit = AutoCorrection("5he", "The", " ")
        assertEquals("The", erase("The ", digit).first)
        val neural = AutoCorrection("пришол", "пришёл", " ")
        assertEquals("Я пришёл", erase("Я пришёл ", neural).first)
    }

    @Test
    fun separatorErasedUndoStillPossible() {
        val (t, l) = erase("Ну Привет ", ru)
        assertSame(ru, l)
        assertEquals("Ну Прмвет", swipe(t, l))
        val (te, le) = erase("I said the ", en)
        assertEquals("I said teh", swipe(te, le))
        // Знак стёрт — исходное без него.
        val comma = ru.copy(separator = ",")
        val (tc, lc) = erase("Ну Привет,", comma)
        assertEquals("Ну Прмвет", swipe(tc, lc))
    }

    @Test
    fun letterErasedOrTypedOnNothingToUndo() {
        val (t, l) = erase("Ну Привет ", ru)
        // Стёрта буква заменённого слова — правка: отменять нечего.
        assertTrue(CorrectionUndo.edits(l!!, t))
        val (t2, l2) = erase(t, l)
        assertNull(l2)
        assertNull(swipe(t2, l2))
        // Набрали дальше — замены перед курсором уже нет.
        assertNull(swipe("Ну Привет д", ru))
        assertNull(swipe("I said the d", en))
        assertNull(CorrectionUndo.afterErase(ru, "Ну Привет д", 1))
        // Стёрли сразу больше разделителя (эмодзи и т. п.) — тоже забыто.
        assertNull(CorrectionUndo.afterErase(ru, "Ну Привет ", 2))
        // Слово — лишь конец другого.
        assertFalse(CorrectionUndo.offered(ru, "Ну ПереПривет"))
    }

    @Test
    fun editingReplacedWordIsNotUndo() {
        val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
        val store = Learned()
        val learner = Learner { store }
        learner.finished("Прмвет", "Привет", SuggestLog.How.AUTOCORRECT, Lang.RU, text)
        // ⌫ по букве заменённого слова — edited: не подтверждена и не отменена.
        learner.edited()
        learner.finished("Приве", "Приве", SuggestLog.How.TYPED, Lang.RU, text)
        learner.end()
        assertNull(store.pair("прмвет", "привет"))
        assertNull(store.pair("прмвет", ""))
        assertEquals(0, store.size)
    }

    // ---- 2б. свайп влево после замены ----

    @Test
    fun swipeAfterReplacement() {
        // Пробел удаляется, курсор сразу после слова.
        assertEquals("Ну Прмвет", swipe("Ну Привет ", ru))
        assertEquals("I said teh", swipe("I said the ", en))
        // Знак и перенос остаются.
        assertEquals("Ну Прмвет,", swipe("Ну Привет,", ru.copy(separator = ",")))
        assertEquals("Ну Прмвет\n", swipe("Ну Привет\n", ru.copy(separator = "\n")))
        assertEquals("I said teh.", swipe("I said the.", en.copy(separator = ".")))
        // Деление пробелом и цифра.
        assertEquals("Скажи приветмкак", swipe("Скажи привет как ", AutoCorrection("приветмкак", "привет как", " ")))
        assertEquals("5he", swipe("The ", AutoCorrection("5he", "The", " ")))
        // Знак остался — слово закончено.
        val a = SwipeUndo.of(ru.copy(separator = ","), "Ну Привет,", null) { false } as SwipeUndo.Revert
        assertTrue(a.separatorKept)
        assertFalse((SwipeUndo.of(ru, "Ну Привет ", null) { false } as SwipeUndo.Revert).separatorKept)
    }

    @Test
    fun swipeAfterReplacementLearnsLikeBackspaceDid() {
        val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
        val store = Learned()
        val learner = Learner { store }
        // Первая отмена — только счёт.
        learner.finished("Прмвет", "Привет", SuggestLog.How.AUTOCORRECT, Lang.RU, text)
        learner.undone("Прмвет", "Привет")
        assertFalse(store.forbidden("прмвет", "привет"))
        assertEquals(1, store.pair("прмвет", "привет")!!.undos)
        assertNull(store.pair("прмвет", ""))
        // Пробел после возвращённого слова — без «моего» слова (первая отмена).
        learner.finished("Прмвет", "Прмвет", SuggestLog.How.TYPED, Lang.RU, text)
        assertNull(store.pair("прмвет", ""))
        // Вторая — запрет пары; оставленное слово — «моё».
        learner.finished("Прмвет", "Привет", SuggestLog.How.AUTOCORRECT, Lang.RU, text)
        learner.undone("Прмвет", "Привет")
        assertTrue(store.forbidden("прмвет", "привет"))
        learner.finished("Прмвет", "Прмвет", SuggestLog.How.TYPED, Lang.RU, text)
        assertEquals(Learned.PICK, store.pair("прмвет", "")!!.count)
    }

    // ---- 2а. свайп влево до замены ----

    @Test
    fun swipeBeforeReplacementKeepsTyped() {
        val wouldFix = { c: WordContext -> c.typed == "Прмвет" || c.typed == "teh" || c.typed == "приветмкак" }
        for (t in listOf("Ну Прмвет", "I said teh", "Скажи приветмкак")) {
            val a = SwipeUndo.of(null, t, null, wouldFix)
            assertEquals(t, WordContext.of(t).typed, (a as SwipeUndo.Keep).word)
            // Текст не меняется.
            assertEquals(t, swipe(t, null, replaces = wouldFix))
            // Уже оставлено — отменять нечего (без вибрации).
            assertNull(SwipeUndo.of(null, t, a.word, wouldFix))
        }
        // Дописали буквы — слово другое: оставленное к нему не относится.
        assertEquals("Прмветы", (SwipeUndo.of(null, "Ну Прмветы", "Прмвет") { true } as SwipeUndo.Keep).word)
    }

    @Test
    fun swipeBeforeReplacementCountsWhenWordIsFinished() {
        val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
        val store = Learned()
        val learner = Learner { store }
        // Сборка 337: свайп до замены — отмена той же пары, но только когда слово закончено как есть.
        learner.keep("Прмвет", "Привет", Lang.RU, text)
        assertEquals(0, store.size)
        learner.finished("Прмвет", "Прмвет", SuggestLog.How.TYPED, Lang.RU, text)
        learner.end()
        assertEquals(1, store.pair("прмвет", "привет")!!.undos)
        assertNull(store.pair("прмвет", ""))
        // После прошлой отмены той же пары (запрет) — оставленное свайпом до замены «моим» не становится.
        learner.finished("Прмвет", "Привет", SuggestLog.How.AUTOCORRECT, Lang.RU, text)
        learner.undone("Прмвет", "Привет")
        learner.finished("Прмвет", "Привет", SuggestLog.How.AUTOCORRECT, Lang.RU, text)
        learner.undone("Прмвет", "Привет", separatorKept = true)
        val own = store.pair("прмвет", "")!!.count
        learner.finished("Прмвет", "Прмвет", SuggestLog.How.TYPED, Lang.RU, text)
        learner.end()
        assertEquals(own, store.pair("прмвет", "")!!.count)
    }

    // ---- 2в. отменять нечего ----

    @Test
    fun nothingToUndo() {
        assertNull(swipe("", null) { true })
        assertNull(swipe("Ну ", null) { true })
        assertNull(swipe("Ну Привет", null) { false })
        assertNull(swipe("I said hello", null) { false })
    }

    /** Сделанная замена важнее будущей: после ⌫ по разделителю — вернуть исходное. */
    @Test
    fun revertBeforeKeep() {
        val a = SwipeUndo.of(ru, "Ну Привет", null) { true }
        assertTrue(a is SwipeUndo.Revert)
    }
}
