package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сборка 329: заблокированное слово — одна строка со знаком «запрещено», полный запрет, снятие. */
class BlockedWordTest {
    private val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
    private val dict = buildTestDict(mapOf("пятна" to 114, "пятница" to 93, "и" to 200))
    private val store = Learned()
    private val learner = Learner { store }
    private val s = Suggester(dict, learned = { store })

    private fun auto(typed: String, fix: String) = learner.finished(typed, fix, SuggestLog.How.AUTOCORRECT, Lang.RU, text)
    private fun next() = learner.finished("и", "и", SuggestLog.How.TYPED, Lang.RU, text)
    private fun undo(typed: String, word: String) { auto(typed, word); learner.undone(typed, word) }
    private fun block() { undo("пятнца", "пятница"); next(); undo("пятнца", "пятница") }
    private fun shown(r: Suggestions) = listOf(r.left, r.middle, r.right)

    /** П. 3: запрет полный, даже без записи «моё» (слово стёрли после второй отмены); варианты — в подсказках. */
    @Test
    fun blockedWordIsNotCorrectedAtAll() {
        assertEquals("пятница", s.suggest("пятнца", null).autocorrect)
        block()
        // Слово стёрли — «моё» не записано.
        assertNull(store.pair("пятнца", ""))
        assertTrue(store.blocked("пятнца"))
        assertTrue(store.blocked("Пятнца"))
        val r = s.suggest("пятнца", null)
        assertNull(r.autocorrect)
        assertFalse(r.bySpace)
        assertTrue("$r", shown(r).contains("пятница"))
        val x = s.explain("пятнца", null)
        assertNull(x.decision.autocorrect)
        assertTrue(x.candidates.any { it.word == "пятница" })
        assertTrue(x.decision.checks.first().text.contains("вы дважды отменили исправление этого слова"))
        assertTrue(x.decision.why.any { !it.ok && it.text.contains("вы дважды отменили исправление этого слова") })
    }

    /** П. 2: запрещённые пары и «моё» с тем же словом — одна строка; число строк — для «Очистить исправления?». */
    @Test
    fun oneRowPerBlockedWord() {
        block()
        learner.finished("пятнца", "пятнца", SuggestLog.How.TYPED, Lang.RU, text)
        store.undone("пятнца", "пятна"); store.undone("пятнца", "пятна")
        store.picked("пятнй", "пятна")
        val rows = store.rows()
        val blocked = rows.filter { it.blocked }
        assertEquals(1, blocked.size)
        assertEquals("пятнца", blocked[0].typed)
        assertTrue(rows.none { !it.blocked && it.typed == "пятнца" && (it.item.own || it.item.forbidden) })
        assertEquals(2, rows.size)
        // Место — по самой новой записи слова.
        val newest = store.items().filter { it.typed == "пятнца" }.maxOf { it.time }
        assertEquals(newest, blocked[0].time)
        assertEquals(rows.sortedByDescending { it.time }, rows)
        // Заголовок строки и окна — только слово, текст окна — про запрет.
        assertEquals("пятнца", LearnedExplain.title(blocked[0]))
        assertEquals(LearnedExplain.Kind.BLOCKED, LearnedExplain.kind(blocked[0]))
        assertEquals("Вы дважды отменили исправление слова «пятнца». Клавиатура его больше не исправляет. " +
            "Чтобы снова исправляла, удалите строку свайпом влево.", LearnedExplain.text(blocked[0]))
        // Выученная без отмен пара — как раньше.
        assertEquals("пятнй → пятна", LearnedExplain.title(rows.first { !it.blocked }))
    }

    /** После первой отмены — строка со стрелкой, как раньше. */
    @Test
    fun firstUndoKeepsArrowRow() {
        undo("пятнца", "пятница")
        val rows = store.rows()
        assertEquals(1, rows.size)
        assertFalse(rows[0].blocked)
        assertEquals("пятнца → пятница", LearnedExplain.title(rows[0]))
        assertFalse(store.blocked("пятнца"))
    }

    /** П. 6: прежние записи (запрет и «моё» отдельно) показываются одной строкой; формат не меняется. */
    @Test
    fun oldDataShownTheNewWay() {
        val old = "скипнуть\tскинуть\t0\t1\t5\nскипнуть\t\t3\t0\t7\nмочква\tмосква\t4\t0\t6"
        val l = Learned(old)
        val rows = l.rows()
        assertEquals(2, rows.size)
        assertTrue(rows[0].blocked)
        assertEquals("скипнуть", rows[0].typed)
        assertEquals(7L, rows[0].time)
        assertEquals("мочква → москва", LearnedExplain.title(rows[1]))
        assertEquals(old, l.serialize())
    }

    /** П. 4: удаление строки снимает запрет полностью — слово снова исправляется. */
    @Test
    fun deletingRowUnblocks() {
        block()
        learner.finished("пятнца", "пятнца", SuggestLog.How.TYPED, Lang.RU, text)
        assertNull(s.suggest("пятнца", null).autocorrect)
        store.remove(store.rows().first { it.blocked })
        assertFalse(store.blocked("пятнца"))
        assertNull(store.pair("пятнца", ""))
        assertNull(store.pair("пятнца", "пятница"))
        assertTrue(store.rows().isEmpty())
        assertEquals("пятница", s.suggest("пятнца", null).autocorrect)
    }

    /** Сборка 331: прочие записи заблокированного слова скрыты в его строке, удаление строки убирает все. */
    @Test
    fun otherRecordsOfBlockedWordHidden() {
        store.picked("пятнца", "пятна")
        block()
        learner.finished("пятнца", "пятнца", SuggestLog.How.TYPED, Lang.RU, text)
        store.picked("пятнй", "пятна")
        assertTrue(store.pair("пятнца", "пятна") != null)
        val rows = store.rows()
        assertEquals(listOf(true, false), rows.sortedBy { it.typed != "пятнца" }.map { it.blocked })
        assertTrue(rows.none { !it.blocked && it.typed == "пятнца" })
        store.remove(rows.first { it.blocked })
        assertTrue(store.items().none { it.typed == "пятнца" })
        assertEquals(listOf("пятнй"), store.rows().map { it.typed })
    }

    /** П. 4: выбор другого слова в подсказках снимает запрет полностью, «моё» не остаётся. */
    @Test
    fun pickingOtherWordUnblocks() {
        block()
        learner.finished("пятнца", "пятнца", SuggestLog.How.TYPED, Lang.RU, text)
        assertTrue(store.blocked("пятнца"))
        learner.finished("пятнца", "пятна", SuggestLog.How.PICKED, Lang.RU, text)
        assertFalse(store.blocked("пятнца"))
        assertNull(store.pair("пятнца", ""))
        assertNull(store.pair("пятнца", "пятница"))
        assertTrue(store.ownWords().isEmpty())
        assertEquals(Learned.PICK, store.pair("пятнца", "пятна")!!.count)
        assertTrue(store.rows().none { it.blocked })
    }
}
