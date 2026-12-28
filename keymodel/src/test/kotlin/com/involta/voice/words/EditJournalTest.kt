package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сборка 337: отмена свайпом влево и возврат вправо — журнал, поле и обучение вместе. */
class EditJournalTest {
    private val fixes = mapOf("прмвет" to "привет", "teh" to "the")
    private val plain = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)

    /** Поле и клавиатура в том же порядке вызовов, что VoiceIme. */
    private inner class Phone(var text: String = "", val lang: Lang = Lang.RU, val store: Learned = Learned(lang = lang), limit: Int = EditJournal.LIMIT) {
        val j = EditJournal(limit)
        val learner = Learner { store }
        var cur = text.length
        var now = 0L

        init { j.place(cur) }

        private fun before() = text.substring(0, cur)
        private fun put(erase: Int, insert: String) {
            text = text.substring(0, cur - erase) + insert + text.substring(cur)
            cur += insert.length - erase
        }
        private fun finish(typed: String, inserted: String, how: SuggestLog.How) {
            if (typed.isNotEmpty()) learner.finished(typed, inserted, how, lang, plain)
        }

        fun type(s: String) = apply { for (c in s) key(c.toString()) }

        private fun key(k: String) {
            now += 100
            if (k[0].isLetterOrDigit()) {
                learner.unkeep()
                j.kept = null
                j.typed(k, "", now); put(0, k)
                return
            }
            val word = WordContext.of(before()).typed
            val keep = j.kept
            j.kept = null
            val fix = fixes[word]?.takeIf { word != keep && !store.blocked(word) }
            if (fix != null) {
                j.corrected(AutoCorrection(word, fix, k), now)
                put(word.length, fix + k)
                finish(word, fix, SuggestLog.How.AUTOCORRECT)
            } else {
                finish(word, word, SuggestLog.How.TYPED)
                j.typed(k, "", now); put(0, k)
            }
        }

        fun erase(n: Int = 1) = apply {
            repeat(n) {
                now += 100
                learner.unkeep()
                j.erased(before().takeLast(1), before(), now); put(1, "")
            }
        }

        fun replace(removed: String, s: String) = apply { j.replaced(removed, s, now); put(removed.length, s) }
        fun insert(s: String) = apply { j.inserted(s, "", now); put(0, s) }
        fun tap(at: Int) = apply { now += 5000; cur = at; j.selection(at, at, now) }

        private fun run(c: EditJournal.Change): Boolean {
            val from = cur
            cur = c.at
            if (!c.fits(before().takeLast(c.expected.length + 1))) { cur = from; j.clear(); return false }
            put(c.erase, c.insert)
            j.applied(c, now)
            return true
        }
        private fun after() { j.keptPair.let { if (it != null) learner.keep(it.first, it.second, lang, plain) else learner.unkeep() } }
        private fun window() = EditJournal.Window(text, 0, cur)

        fun left(): Boolean {
            when (val a = j.left(window()) { fixes[it.typed]?.takeIf { _ -> !store.blocked(it.typed) } } ?: return false) {
                is EditJournal.Left.Keep -> {}
                is EditJournal.Left.Undo -> {
                    if (!run(a.change)) return false
                    a.change.step.correction?.let { learner.undone(it.original, it.corrected, it.separator != " ") }
                }
            }
            after()
            return true
        }
        fun right(): Boolean {
            if (!run(j.right(window()) ?: return false)) return false
            after()
            return true
        }

        /** Поле с курсором: «|». */
        val shown get() = before() + "|" + text.substring(cur)
        val undos get() = store.items().firstOrNull { it.word.isNotEmpty() && !it.forbidden }?.undos ?: 0
        fun lefts(vararg want: String) = want.forEach { assertTrue(it, left()); assertEquals(it, shown) }
        fun rights(vararg want: String) = want.forEach { assertTrue(it, right()); assertEquals(it, shown) }
    }

    // ---- шаги ----

    @Test
    fun wordByWordAndBack() {
        val p = Phone().type("как дела, друг")
        p.lefts("как дела, |", "как |", "|")
        assertFalse(p.left())
        p.rights("как |", "как дела, |", "как дела, друг|")
        assertFalse(p.right())
    }

    @Test
    fun newInputClearsRedo() {
        val p = Phone().type("как дела")
        p.lefts("как |")
        assertTrue(p.j.canRedo)
        p.type("т")
        assertFalse(p.j.canRedo)
        assertFalse(p.right())
        assertEquals("как т|", p.shown)
        p.lefts("как |", "|")
    }

    @Test
    fun autocorrectionIsItsOwnStep() {
        val p = Phone().type("прмвет ")
        assertEquals("привет |", p.shown)
        p.lefts("прмвет|", "|")
        p.rights("прмвет|", "привет |")
        // Знак и перенос остаются после слова.
        for (sep in listOf(",", "\n")) {
            val q = Phone("ну ").type("прмвет$sep")
            assertEquals("ну привет$sep|", q.shown)
            q.lefts("ну прмвет$sep|", "ну |")
            q.rights("ну прмвет$sep|", "ну привет$sep|")
        }
    }

    @Test
    fun keepBeforeSpaceIsStep() {
        val p = Phone().type("прмвет")
        p.lefts("прмвет|")
        assertEquals("прмвет", p.j.kept)
        p.lefts("|")
        assertNull(p.j.kept)
        // Вправо: слово оставленным, затем — снова исправляемым.
        p.rights("прмвет|")
        assertEquals("прмвет", p.j.kept)
        p.rights("прмвет|")
        assertNull(p.j.kept)
        assertFalse(p.right())
        p.type(" ")
        assertEquals("привет |", p.shown)
    }

    @Test
    fun untouchedWordGoesAtOnce() {
        Phone("да ").type("дом").lefts("да |")
    }

    @Test
    fun erasesInRowAreOneStep() {
        val p = Phone().type("как дела").erase(6)
        assertEquals("ка|", p.shown)
        p.type("ша")
        p.lefts("ка|", "как дела|", "как |")
        p.rights("как дела|", "ка|", "каша|")
        // Стёртое до начала набора в журнале — тоже возвращается.
        Phone("давно было").erase(4).lefts("давно было|")
    }

    @Test
    fun wholeInsertsAreSingleSteps() {
        val p = Phone().type("при").replace("при", "привет ").insert("😀").insert("вся диктовка. Целиком")
        p.lefts("привет 😀|", "привет |", "при|", "|")
        p.rights("при|", "привет |", "привет 😀|", "привет 😀вся диктовка. Целиком|")
        // Точка двойным пробелом.
        val q = Phone().type("дом ").replace(" ", ". ")
        q.lefts("дом |", "|")
        q.rights("дом |", "дом. |")
    }

    @Test
    fun replacedSelectionComesBack() {
        val p = Phone("один два три")
        // Выделено «два», набрано «пять».
        p.j.selection(5, 8, 0)
        p.j.typed("п", "два", 0)
        p.text = "один п три"; p.cur = 6
        p.type("ять")
        p.lefts("один два| три")
        p.rights("один пять| три")
        // ⌫ по выделенному.
        p.j.selection(0, 4, 0)
        p.j.erasedSelection("один", 0)
        p.text = " пять три"; p.cur = 0
        p.lefts("один| пять три")
    }

    // ---- курсор ----

    @Test
    fun undoGoesBackToTheEdit() {
        val p = Phone("начало ").type("слово ")
        p.tap(2)
        p.lefts("начало |")
        p.tap(0)
        p.rights("начало слово |")
        // Курсор ушёл к слову, которое пробел заменил бы, — отменяется правка, а не это слово.
        val q = Phone("прмвет ").type("дом").tap(6)
        q.lefts("прмвет |")
    }

    @Test
    fun editAfterCursorMoveIsNewStep() {
        val p = Phone().type("дом").tap(1).tap(3).type("ик")
        p.lefts("дом|", "|")
        val q = Phone().type("дом").tap(0).type("а ")
        q.lefts("|дом", "|")
        q.rights("дом|", "а |дом")
    }

    /** Быстрый набор: поле сообщает о курсоре с опозданием — слово остаётся одним шагом. */
    @Test
    fun lateCursorReportsDoNotSplitWord() {
        val p = Phone().type("пр")
        p.j.selection(1, 1, p.now)
        p.type("ив")
        p.j.selection(2, 2, p.now)
        p.j.selection(4, 4, p.now)
        p.type("ет")
        p.lefts("|")
    }

    // ---- защита ----

    @Test
    fun changedTextClearsHistory() {
        // Сообщение отправлено, поле очистилось.
        val p = Phone().type("как дела")
        p.text = ""; p.cur = 0
        assertFalse(p.left())
        assertEquals("|", p.shown)
        assertFalse(p.j.canUndo)
        // Приложение поменяло текст: курсор и поле — как были.
        val q = Phone().type("как дела")
        q.text = "Как Дела"; q.tap(3)
        assertFalse(q.left())
        assertEquals("Как| Дела", q.shown)
        // То же для возврата.
        val r = Phone().type("как дела")
        r.lefts("как |")
        r.text = "так "
        assertFalse(r.right())
        assertEquals("так |", r.shown)
        assertFalse(r.j.canRedo)
        // Поле вставило не то (ограничение длины).
        val s = Phone().type("дома")
        s.text = "дом"; s.cur = 3
        assertFalse(s.left())
        assertEquals("дом|", s.shown)
    }

    /** Поле не послушалось и курсор не переставило: перед курсором не тот текст — правки нет. */
    @Test
    fun changeChecksTextInPlace() {
        val p = Phone("аб ").type("дом").tap(0)
        val c = (p.j.left(EditJournal.Window(p.text, 0, 0)) { null } as EditJournal.Left.Undo).change
        assertFalse(c.fits(""))
        assertFalse(c.fits("б домик"))
        assertTrue(c.fits("аб дом"))
        assertTrue(EditJournal.same("дом\u00A0", "дом "))
        // Место — самое начало поля: перед ним ничего быть не должно.
        val q = Phone().type("а").erase()
        val e = (q.j.left(EditJournal.Window("", 0, 0)) { null } as EditJournal.Left.Undo).change
        assertTrue(e.fits(""))
        assertFalse(e.fits("я"))
    }

    @Test
    fun otherFieldForgetsAndLimitHolds() {
        val p = Phone().type("дом ")
        p.j.reset()
        assertFalse(p.j.canUndo)
        assertEquals(-1, p.j.caret)
        val q = Phone(limit = 3).type("а б в г д")
        q.lefts("а б в г |", "а б в |", "а б |")
        assertFalse(q.left())
    }

    // ---- обучение ----

    @Test
    fun undoAfterCorrectionCountsOnce() {
        for ((typed, lang) in listOf("прмвет" to Lang.RU, "teh" to Lang.EN)) {
            val p = Phone(lang = lang).type("$typed ")
            assertTrue(p.left())
            assertEquals(1, p.undos)
            // Влево-вправо-влево — всё ещё один раз.
            assertTrue(p.right()); assertEquals(1, p.undos)
            assertTrue(p.left()); assertEquals(1, p.undos)
            // Пробел после отмены второго раза не даёт.
            p.type(" ")
            p.learner.end()
            assertEquals("$typed |", p.shown)
            assertEquals(1, p.undos)
        }
    }

    @Test
    fun redoIsNotAgreement() {
        val p = Phone().type("прмвет ")
        p.left(); p.right()
        p.type("дом ")
        p.learner.end()
        val pair = p.store.pair("прмвет", "привет")!!
        assertEquals(1, pair.undos)
        assertEquals(0, pair.count)
    }

    @Test
    fun keptWordCountsWhenFinished() {
        for ((typed, lang) in listOf("прмвет" to Lang.RU, "teh" to Lang.EN)) for (sep in listOf(" ", ",", "\n")) {
            val p = Phone(lang = lang).type(typed)
            p.left()
            assertEquals(0, p.undos)
            p.type(sep)
            assertEquals("$typed$sep|", p.shown)
            assertEquals(1, p.undos)
            p.learner.end()
            assertEquals(1, p.undos)
        }
        // Ушли из поля без пробела.
        val p = Phone().type("прмвет")
        p.left(); p.learner.end(); p.learner.end()
        assertEquals(1, p.undos)
    }

    @Test
    fun keptWordDoesNotCountIfChanged() {
        fun undosAfter(then: Phone.() -> Unit): Int {
            val p = Phone().type("прмвет")
            p.left()
            p.then()
            p.learner.end()
            return p.undos
        }
        assertEquals(0, undosAfter { left(); type("да ") })          // убрали слово
        assertEquals(0, undosAfter { left() })
        assertEquals(0, undosAfter { right() })                      // сняли отметку
        assertEquals(0, undosAfter { type("ы ") })                   // дописали
        assertEquals(0, undosAfter { erase(); type(" ") })           // стёрли букву
        assertEquals(1, undosAfter { right(); left(); type(" ") })   // влево-вправо-влево
        assertEquals(1, undosAfter { left(); right(); type(" ") })   // слово вернули оставленным
    }

    @Test
    fun oneBeforeAndOneAfterForbid() {
        for (keepFirst in listOf(true, false)) {
            val store = Learned()
            val before = { Phone(store = store).type("прмвет").also { it.left() }.type(" ").learner.end() }
            val after = { Phone(store = store).type("прмвет ").also { it.left() }.type(" ").learner.end() }
            if (keepFirst) { before(); after() } else { after(); before() }
            assertTrue(store.forbidden("прмвет", "привет"))
            assertEquals(Learned.PICK, store.pair("прмвет", "")!!.count)
            assertEquals("прмвет |", Phone(store = store).type("прмвет ").shown)
        }
    }

    @Test
    fun keepIsNotLearnedInForbiddenFields() {
        val store = Learned()
        val learner = Learner { store }
        learner.keep("прмвет", "привет", Lang.RU, plain.copy(noSuggestions = true))
        learner.end()
        assertEquals(0, store.size)
    }

    /** Отметка для лога — у шага автозамены. */
    @Test
    fun logNumberStaysWithCorrection() {
        val p = Phone().type("прмвет ")
        p.j.mark(7)
        p.type("дом")
        p.j.mark(8)
        p.left()
        val c = (p.j.left(EditJournal.Window(p.text, 0, p.cur)) { null } as EditJournal.Left.Undo).change
        assertEquals(7, c.step.logSeq)
    }

    /** Редактор сам поменял текст (диктовка, барабан, «Вставить»). */
    private fun Phone.changed(to: String, at: Int = to.length) = apply { now += 5000; j.changed(text, to, at, now); text = to; cur = at }

    /** Редактор голосового ввода: диктовка, набор и замена слова отменяются по порядку и возвращаются. */
    @Test
    fun draftOneHistory() {
        val p = Phone().changed("Купи хлеб").type(" и сыр").changed("Купи молоко и сыр", 11)
        p.lefts("Купи хлеб| и сыр", "Купи хлеб и |", "Купи хлеб |", "Купи хлеб|", "|")
        p.rights("Купи хлеб|", "Купи хлеб |", "Купи хлеб и |", "Купи хлеб и сыр|", "Купи молоко| и сыр")
    }

    /** Диктовка в середину и поле, полученное клавиатурой заново: шаги живут. */
    @Test
    fun draftKeepsStepsWhenFieldRestarts() {
        val p = Phone().changed("раз три").changed("раз два три", 8)
        p.j.lost()
        p.lefts("раз |три", "|")
        p.rights("раз три|", "раз два |три")
    }

    @Test
    fun draftSameTextIsNotAStep() {
        assertEquals(false, Phone("раз").changed("раз").j.canUndo)
    }
}
