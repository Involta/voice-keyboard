package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordActionUndoTest {
    private fun checkEdit(before: String, after: String, cursor: Int) {
        val history = EditJournal()
        history.changed("", before, before.length, 10)
        history.changed(before, after, cursor, 20)
        val undo = history.left(EditJournal.Window(after, 0, cursor)) { null } as EditJournal.Left.Undo
        val c = undo.change
        val restored = after.replaceRange(c.at - c.erase, c.at, c.insert)
        assertEquals(before, restored)
        history.applied(c, 30)
        val redo = history.right(EditJournal.Window(restored, 0, history.caret))!!
        assertEquals(after, restored.replaceRange(redo.at - redo.erase, redo.at, redo.insert))
    }

    @Test fun undoAndRedoKeepSpacesAndAdjacentWords() {
        checkEdit("Жду у машина.", "Жду у машины.", 12)
        checkEdit("Включи вай фай", "Включи Wi-Fi", 12)
        checkEdit("Раз два три", "Раз три", 4)
        checkEdit("Раз", "", 0)
    }

    @Test fun cannotUndoAgainstChangedText() {
        val history = EditJournal()
        history.changed("Мы плывём", "Мы плыли", 8, 10)
        assertNull(history.left(EditJournal.Window("Мы плывём!", 0, 8)) { null })
    }

    @Test fun retypingOriginalLeavesNoIntermediateUndoSteps() {
        val j = EditJournal()
        j.changed("", "Дом", 3, 1)
        val mark = j.beginReplacement()
        j.place(0)
        j.typed("Дом", "Дом", 2)
        j.finishReplacement(mark, "Дом", "Дом", 3, 3)
        val c = (j.left(EditJournal.Window("Дом", 0, 3)) { null } as EditJournal.Left.Undo).change
        assertEquals("", "Дом".replaceRange(c.at - c.erase, c.at, c.insert))
    }

    @Test fun customPhraseRestoresTheWholeWordAndKeepsEarlierHistory() {
        val j = EditJournal()
        val before = "Старый ответ"
        val after = "Мой новый ответ"
        j.changed("", before, before.length, 1)
        val mark = j.beginReplacement()
        j.place(0)
        j.typed("Мой", "Старый", 2)
        j.typed(" ", "", 3)
        j.typed("новый", "", 4)
        j.finishReplacement(mark, before, after, 9, 5)
        val c = (j.left(EditJournal.Window(after, 0, 9)) { null } as EditJournal.Left.Undo).change
        assertEquals(before, after.replaceRange(c.at - c.erase, c.at, c.insert))
        j.applied(c, 6)
        val redo = j.right(EditJournal.Window(before, 0, j.caret))!!
        assertEquals(after, before.replaceRange(redo.at - redo.erase, redo.at, redo.insert))
        val prior = (j.left(EditJournal.Window(before, 0, j.caret)) { null } as EditJournal.Left.Undo).change
        assertEquals("", before.replaceRange(prior.at - prior.erase, prior.at, prior.insert))
    }
}
