package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedTest {
    private val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
    private val dict = buildTestDict(mapOf("пятна" to 114, "пятница" to 93, "и" to 200))
    private val store = Learned()
    private val learner = Learner { store }
    private val s = Suggester(dict, learned = { store })

    private fun auto(typed: String, fix: String) = learner.finished(typed, fix, SuggestLog.How.AUTOCORRECT, Lang.RU, text)
    private fun next() = learner.finished("и", "и", SuggestLog.How.TYPED, Lang.RU, text)
    private fun candidate(typed: String, word: String) = s.explain(typed, null).candidates.first { it.word == word }

    @Test
    fun threeConfirmationsGiveBonus() {
        repeat(2) { auto("пятнца", "пятница"); next() }
        assertEquals(2, store.pair("пятнца", "пятница")!!.count)
        assertEquals(0, candidate("пятнца", "пятница").bonus)
        auto("пятнца", "пятница"); learner.end()
        assertEquals(3, store.pair("пятнца", "пятница")!!.count)
        val c = candidate("пятнца", "пятница")
        assertEquals(6, c.bonus)
        assertTrue(s.explain("пятнца", null).decision.checks.any { it.short == "выучено: пятнца → пятница ×3 (+6)" })
        // Растёт со счётчиком, не больше MAX_BONUS.
        repeat(10) { auto("пятнца", "пятница"); next() }
        assertEquals(Learned.MAX_BONUS, candidate("пятнца", "пятница").bonus)
    }

    @Test
    fun pickedTwiceChangesTheChoice() {
        val l = Learned()
        val s = Suggester(buildTestDict(mapOf("выходе" to 120, "выходные" to 106)), learned = { l })
        val learner = Learner { l }
        assertEquals("выходные", s.suggest("выходые", null).autocorrect)
        learner.finished("выходые", "выходе", SuggestLog.How.PICKED, Lang.RU, text)
        assertEquals(6, s.explain("выходые", null).candidates.first { it.word == "выходе" }.bonus)
        learner.finished("выходые", "выходе", SuggestLog.How.PICKED, Lang.RU, text)
        assertEquals("выходе", s.suggest("выходые", null).autocorrect)
    }

    /** Отмена замены [typed] → [word] сразу после неё (как ⌫ или тап по исходному). */
    private fun undo(typed: String, word: String) { auto(typed, word); learner.undone(typed, word) }

    @Test
    fun undoneReplacementIsNotMadeAgain() {
        undo("пятнца", "пятница")
        undo("пятнца", "пятница")
        assertTrue(store.forbidden("пятнца", "пятница"))
        val x = s.explain("пятнца", null)
        assertNotEquals("пятница", x.decision.autocorrect)
        // Вариант остаётся в подсказках.
        assertTrue(x.candidates.any { it.word == "пятница" })
        assertTrue(x.decision.checks.any { it.short == "запрещено: пятнца → пятница" })
        // Сам выбрал это слово в подсказках — запрет снят.
        learner.finished("пятнца", "пятница", SuggestLog.How.PICKED, Lang.RU, text)
        assertFalse(store.forbidden("пятнца", "пятница"))
    }

    /** Первая отмена: пара не запрещена, слово не «моё», в следующий раз та же опечатка снова исправляется. */
    @Test
    fun firstUndoOnlyCounts() {
        val before = s.suggest("пятнца", null).autocorrect
        assertEquals("пятница", before)
        undo("пятнца", "пятница")
        // Слово, оставленное как набрано, — без очков «моего».
        learner.finished("пятнца", "пятнца", SuggestLog.How.TYPED, Lang.RU, text)
        assertFalse(store.forbidden("пятнца", "пятница"))
        assertNull(store.pair("пятнца", ""))
        assertTrue(store.ownWords().isEmpty())
        assertEquals(1, store.pair("пятнца", "пятница")!!.undos)
        assertEquals("отменено 1 из 2: пятнца → пятница", store.pair("пятнца", "пятница")!!.label)
        assertEquals("пятница", s.suggest("пятнца", null).autocorrect)
    }

    /** Вторая отмена той же пары (в любое время) — запрет и «моё» слово, как раньше после первой. */
    @Test
    fun secondUndoForbidsAndKeepsTyped() {
        undo("пятнца", "пятница"); next()
        repeat(3) { learner.finished("и", "и", SuggestLog.How.TYPED, Lang.RU, text) }
        undo("пятнца", "пятница")
        learner.finished("пятнца", "пятнца", SuggestLog.How.TYPED, Lang.RU, text)
        assertTrue(store.forbidden("пятнца", "пятница"))
        assertEquals(Learned.PICK, store.pair("пятнца", "")!!.count)
        assertEquals(listOf("пятнца"), store.ownWords())
        assertNull(s.suggest("пятнца", null).autocorrect)
    }

    /** Замену приняли между отменами — счёт отмен заново: после следующей отмены пара ещё не запрещена. */
    @Test
    fun keptResetsUndos() {
        undo("пятнца", "пятница"); next()
        auto("пятнца", "пятница"); next()
        assertEquals(0, store.pair("пятнца", "пятница")!!.undos)
        undo("пятнца", "пятница")
        assertFalse(store.forbidden("пятнца", "пятница"))
        assertEquals(1, store.pair("пятнца", "пятница")!!.undos)
        next()
        undo("пятнца", "пятница")
        assertTrue(store.forbidden("пятнца", "пятница"))
    }

    /** Счёт отмен сохраняется; записи прошлых версий (5 полей) читаются как есть, запрет остаётся. */
    @Test
    fun undosSavedAndOldDataKept() {
        undo("пятнца", "пятница")
        val back = Learned(store.serialize())
        assertEquals(1, back.pair("пятнца", "пятница")!!.undos)
        assertTrue(back.undone("пятнца", "пятница"))
        val old = Learned("привкт\tпривет\t0\t1\t5\nкринж\t\t3\t0\t6")
        assertTrue(old.forbidden("привкт", "привет"))
        assertEquals(0, old.pair("привкт", "привет")!!.undos)
        assertEquals(listOf("кринж"), old.ownWords())
        // Строки без отмен пишутся как раньше — пять полей.
        assertEquals("привкт\tпривет\t0\t1\t5\nкринж\t\t3\t0\t6", old.serialize())
        // Запрещённая пара при новой отмене остаётся запрещённой.
        assertTrue(old.undone("привкт", "привет"))
    }

    @Test
    fun oneWeakSignalChangesNothing() {
        val before = s.explain("пятнца", null)
        auto("пятнца", "пятница"); learner.end()
        learner.sent("пятнца", Lang.RU, text)
        val after = s.explain("пятнца", null)
        assertEquals(before.decision.autocorrect, after.decision.autocorrect)
        assertEquals(before.candidates.map { it.word to it.total }, after.candidates.map { it.word to it.total })
    }

    @Test
    fun ownWordAfterThreePointsIsNotCorrected() {
        undo("пятнца", "пятница"); next()
        undo("пятнца", "пятница")
        learner.finished("пятнца", "пятнца", SuggestLog.How.TYPED, Lang.RU, text)
        assertEquals(3, store.pair("пятнца", "")!!.count)
        val x = s.explain("пятнца", null)
        assertNull(x.decision.autocorrect)
        assertEquals("слово из вашего словаря — не трогать", x.decision.rule)
        assertEquals(Suggester.USER_BONUS, x.candidates.first { it.word == "пятнца" }.bonus)
        // Три отправки вводом — тоже «моё».
        val other = Learned()
        repeat(2) { other.sent("кринжово") }
        assertTrue(other.ownWords().isEmpty())
        other.sent("кринжово")
        assertEquals(listOf("кринжово"), other.ownWords())
    }

    @Test
    fun undoThenPickOtherTeachesThePairOnly() {
        undo("пятнца", "пятница"); next()
        undo("пятнца", "пятница")
        learner.finished("пятнца", "пятна", SuggestLog.How.PICKED, Lang.RU, text)
        assertEquals(Learned.PICK, store.pair("пятнца", "пятна")!!.count)
        assertNull(store.pair("пятнца", ""))
        assertTrue(store.ownWords().isEmpty())
    }

    @Test
    fun noLearningInPasswordsAddressesAndEnglish() {
        val password = text.copy(password = true)
        learner.finished("пятнца", "пятна", SuggestLog.How.PICKED, Lang.RU, password)
        auto("пятнца", "пятница"); learner.finished("и", "и", SuggestLog.How.TYPED, Lang.RU, password)
        learner.sent("пятнца", Lang.RU, password)
        assertEquals(0, store.size)
        assertFalse(Learned.allowed(Lang.RU, text.copy(uri = true)))
        assertFalse(Learned.allowed(Lang.RU, text.copy(plainText = false)))
        assertFalse(Learned.allowed(Lang.RU, text.copy(noSuggestions = true)))
        // С 330 учимся и в английской раскладке (EnLearnedTest).
        assertTrue(Learned.allowed(Lang.EN, text))
        assertTrue(Learned.allowed(Lang.RU, text))
    }

    @Test
    fun evictsOldestAndRarestAfterCapacity() {
        val l = Learned()
        l.kept("старое", "слабое")          // 1 очко, самое старое
        l.picked("старое", "сильное")       // 3 очка
        repeat(Learned.CAPACITY - 1) { l.picked("н$it", "в$it") }
        assertEquals(Learned.CAPACITY, l.size)
        assertNull(l.pair("старое", "слабое"))
        assertEquals(3, l.pair("старое", "сильное")!!.count)
        l.picked("ещё", "одно")
        assertEquals(Learned.CAPACITY, l.size)
        // Среди равных по очкам вытеснено самое старое.
        assertNull(l.pair("старое", "сильное"))
        // Сохраняется и читается обратно.
        val back = Learned(l.serialize())
        assertEquals(l.items(), back.items())
    }
}

class LearnedHelpTest {
    @Test
    fun helpTextAsApproved() {
        assertEquals(listOf(
            "Как клавиатура учится",
            "• Отменили одно и то же исправление дважды — клавиатура запомнит ваше слово и больше его не тронет.",
            "• Отменить замену: свайп влево по клавиатуре — до неё или сразу после.",
            "• Выбрали слово в подсказках — клавиатура запомнит, что вы имели в виду, и в следующий раз исправит сама.",
            "• Написали новое слово ${Learned.MIN_COUNT} раза — оно станет вашим.",
            "Пароли и адреса не запоминаются. Свайп влево — удалить.",
        ), LearnedHelp.parts().map { it.text })
        assertTrue(LearnedHelp.parts()[4].text.contains("слово 3 раза"))
    }
}
