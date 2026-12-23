package com.involta.voice.fix

import com.involta.voice.words.AutoCorrection
import com.involta.voice.words.CorrectionUndo
import com.involta.voice.words.SuggestionRow
import com.involta.voice.words.SuggestLog
import com.involta.voice.words.SuggestLogView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Пробел и ✦ с ответом нейросети: свежий ответ, устаревший ответ, отмена ⌫. */
class NeuralPickTest {
    private val base = 40
    private val text = "Я пришол"
    private val cursor = base + text.length
    private val run = FixText.Input(base, text)
    private val fixes = WordAlign.fixes(text, "Я пришёл", base) { false }

    @Test
    fun spaceTakesNeuralFixOfTypedWord() {
        val fix = NeuralPick.forSpace(run, fixes, text, cursor)!!
        assertEquals("пришол", fix.from)
        assertEquals("пришёл", fix.to)
        assertEquals(cursor, fix.end)
        // То же исправление — в ячейке ✦.
        assertEquals(fix, NeuralPick.shown(fixes, text, cursor))
    }

    @Test
    fun staleAnswerSpaceWorksAsUsual() {
        // Дописали букву — ответ был на другой текст.
        assertNull(NeuralPick.forSpace(run, fixes, "Я пришолл", cursor + 1))
        // Стёрли и набрали другое слово той же длины.
        assertNull(NeuralPick.forSpace(run, fixes, "Я пришёл", cursor))
        // Поменяли начало предложения — ответ устарел, хотя слово то же.
        assertNull(NeuralPick.forSpace(run, fixes, "Мы пришол", cursor + 1))
        // Ответа ещё нет.
        assertNull(NeuralPick.forSpace(null, fixes, text, cursor))
        // Модель ничего не нашла.
        assertNull(NeuralPick.forSpace(run, emptyList(), text, cursor))
    }

    @Test
    fun answerForEndOfLongSentenceIsFresh() {
        // Вход модели обрезан по токенам — конец предложения на том же месте: ответ свежий.
        val long = "Вчера вечером Я пришол"
        val start = base - "Вчера вечером ".length
        val now = FixText.sentence(long, start + long.length)
        assertTrue(NeuralPick.fresh(run, now))
        assertFalse(NeuralPick.fresh(run, FixText.Input(start + 1, long)))
    }

    @Test
    fun fixOfEarlierWordIsShownButNotTakenBySpace() {
        val t = "Я пришол дом"
        val f = WordAlign.fixes(t, "Я пришёл дом", base) { false }
        val c = base + t.length
        assertNull(NeuralPick.forSpace(FixText.Input(base, t), f, t, c))
        assertEquals("пришол", NeuralPick.shown(f, t, c)!!.from)
    }

    @Test
    fun afterBackspaceSameMistakeIsOfferedAgain() {
        // «Пришол» снова набрано (или стёрто до него): проверка повторяется, ✦ снова предлагает замену.
        val again = FixText.Input(base, text)
        val fixesAgain = WordAlign.fixes(text, "Я пришёл", base) { false }
        val fix = NeuralPick.forSpace(again, fixesAgain, text, cursor)!!
        assertEquals("пришёл", fix.to)
        assertEquals(fix, NeuralPick.shown(fixesAgain, text, cursor))
        // Слово уже позади (после пробела) — ✦ всё равно показывает его исправление.
        assertEquals("пришол", NeuralPick.shown(fixesAgain, "$text ", cursor + 1)!!.from)
    }

    /** ⌫ как в клавиатуре: сразу после замены пробелом — только разделитель (исходное — в подсказках), иначе один знак. */
    private fun erase(text: String, last: AutoCorrection?): Pair<String, AutoCorrection?> {
        val n = last?.let { CorrectionUndo.eraseSeparator(it, text) }
        return if (n != null) text.dropLast(n) to last else text.dropLast(1) to null
    }

    @Test
    fun tapOnFixThenBackspaceErasesSpace() {
        // Тап по ✦ «Набирай» при набранном «Набирац»: слово выбрал пользователь.
        val last = AutoCorrection.undoable("Набирац", "Набирай", " ", AutoCorrection.By.TAP)
        assertNull(last)
        var (t, l) = erase("Набирай ", last)
        assertEquals("Набирай", t)
        t = erase(t, l).first
        assertEquals("Набира", t)
    }

    @Test
    fun tapOnSuggestionOrPlateThenBackspaceErasesSpace() {
        // Подсказка, плашка, ✦ для слова раньше, вставка из буфера — всё тапом: отката нет.
        for (word in listOf("пришёл", "привет")) {
            val last = AutoCorrection.undoable("пришол", word, " ", AutoCorrection.By.TAP)
            assertNull(last)
            assertEquals("Я $word", erase("Я $word ", last).first)
        }
    }

    @Test
    fun spaceReplacementThenBackspaceOffersOriginal() {
        // Нейросеть заменила по пробелу: первый ⌫ стирает пробел, «пришол» — слева в кавычках.
        val fix = NeuralPick.forSpace(run, fixes, text, cursor)!!
        val last = AutoCorrection.undoable(fix.from, fix.to, " ", AutoCorrection.By.SEPARATOR)!!
        val (t, offer) = erase("Я пришёл ", last)
        assertEquals("Я пришёл", t)
        assertTrue(CorrectionUndo.offered(offer!!, t))
        assertEquals("«пришол»", SuggestionRow.labels(null, CorrectionUndo.row(offer))[0])
        // Тап по нему — исходное вернулось, без пробела.
        assertEquals("Я пришол", t.dropLast(CorrectionUndo.restoreLength(offer)) + offer.original)
        // Вместо тапа ⌫ ещё раз — стёрта буква, исходное больше не предлагается.
        val (t2, _) = erase(t, null)
        assertEquals("Я пришё", t2)
        assertFalse(CorrectionUndo.offered(offer, t2))
        // Знак препинания — так же.
        val comma = AutoCorrection.undoable("пришол", "пришёл", ",", AutoCorrection.By.SEPARATOR)!!
        assertEquals("Я пришёл", erase("Я пришёл,", comma).first)
    }

    @Test
    fun neuralReplacementIsLoggedAsItsOwnRecord() {
        val x = com.involta.voice.words.Explanation("пришол", emptyList(), emptyList(), null,
            com.involta.voice.words.Explanation.Decision(null, emptyList()), com.involta.voice.words.Suggestions.None)
        val log = SuggestLog()
        log.finish(SuggestLog.Entry(x, "пришёл", SuggestLog.How.NEURAL, time = 1))
        log.undone()
        val line = log.flush()!!
        assertTrue(line.contains("\"how\":\"neural\""))
        val r = SuggestLogView.records(listOf(line)).single()
        assertEquals(SuggestLogView.Outcome.NEURAL_UNDONE, r.outcome)
        assertEquals("пришол", r.title)
        log.finish(SuggestLog.Entry(x, "пришёл", SuggestLog.How.NEURAL, time = 2))
        val ok = SuggestLogView.records(listOf(log.flush()!!)).single()
        assertEquals(SuggestLogView.Outcome.NEURAL, ok.outcome)
        assertEquals("нейросеть", ok.outcome.label)
        assertEquals("пришол → пришёл", ok.title)
    }

    @Test
    fun sageDoesNotReplaceWithoutTap() {
        // Свежий ответ с исправлением набираемого слова есть — но пробел и знак его не ставят.
        assertEquals("пришёл", NeuralPick.forSpace(run, fixes, text, cursor)!!.to)
        assertNull(NeuralUse.onSeparator(run, fixes, text, cursor))
        assertNull(NeuralUse.onSeparator(run, fixes, "$text,", cursor + 1))
    }

    @Test
    fun sageReplacesOnTap() {
        // Показан ✦ «пришёл» — нажатие ставит именно его.
        val shown = NeuralPick.shown(fixes, text, cursor)
        val tap = NeuralUse.onTap(shown, text, cursor)!!
        assertEquals("пришол", tap.from)
        assertEquals("пришёл", tap.to)
        val edit = FixApply.plan(text, cursor, tap)!!
        val after = text.substring(0, edit.start - base) + edit.text + text.substring(edit.end - base)
        assertEquals("Я пришёл", after)
        // Слово уже другое — нажатие ничего не меняет.
        assertNull(NeuralUse.onTap(shown, "Я пришёл", cursor))
        assertNull(NeuralUse.onTap(null, text, cursor))
    }
}
