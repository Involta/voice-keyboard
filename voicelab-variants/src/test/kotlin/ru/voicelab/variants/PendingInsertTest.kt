package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingInsertTest {
    private val chat = PendingInsert.Field("org.telegram.messenger", 42)

    @Test
    fun deliversOnceIntoSameField() {
        val p = PendingInsert()
        p.put(chat, "привет", 0)
        assertEquals("привет", p.onStartInput(chat, 100))
        assertNull(p.onStartInput(chat, 200))
        assertFalse(p.isPending)
    }

    @Test
    fun ignoresOtherPackageAndOwnEditor() {
        val p = PendingInsert()
        p.put(chat, "привет", 0)
        assertNull(p.onStartInput(PendingInsert.Field("com.involta.voice", 1), 50))
        assertNull(p.onStartInput(PendingInsert.Field("com.other", 42), 60))
        assertEquals("привет", p.onStartInput(chat, 70))
    }

    @Test
    fun otherFieldOfSameAppWaits() {
        val p = PendingInsert()
        p.put(chat, "привет", 0)
        assertNull(p.onStartInput(PendingInsert.Field("org.telegram.messenger", 7), 50))
        assertTrue(p.isPending)
        assertEquals("привет", p.onStartInput(chat, 80))
    }

    @Test
    fun noFieldIdMatchesByPackage() {
        for (id in listOf(0, -1)) {
            val p = PendingInsert()
            p.put(PendingInsert.Field("com.app", id), "текст", 0)
            assertEquals("текст", p.onStartInput(PendingInsert.Field("com.app", 99), 10))
        }
    }

    @Test
    fun nullPackageNeverMatches() {
        val p = PendingInsert()
        p.put(PendingInsert.Field(null, 0), "текст", 0)
        assertNull(p.onStartInput(PendingInsert.Field(null, 0), 10))
    }

    @Test
    fun expiresAfterTimeoutAndIsNotLost() {
        val p = PendingInsert(3000)
        p.put(chat, "привет", 1000)
        assertNull(p.expire(3999))
        assertNull(p.onStartInput(chat, 4001))
        assertEquals("привет", p.expire(4001))
        assertNull(p.expire(5000))
        assertNull(p.onStartInput(chat, 5000))
    }

    @Test
    fun newTextReplacesOld() {
        val p = PendingInsert()
        p.put(chat, "раз", 0)
        p.put(chat, "два", 10)
        assertEquals("два", p.onStartInput(chat, 20))
        assertNull(p.onStartInput(chat, 30))
    }
    // Сборка 302: тестовое поле нашего приложения и поле окна редактора — один пакет.
    private val own = "com.involta.voice"
    private val editorField = PendingInsert.Field(own, 0, dictationEditor = true)

    @Test
    fun ownTestFieldWithoutIdGetsTextOnceEditorNever() {
        val p = PendingInsert()
        p.put(PendingInsert.Field(own, 0), "привет", 0)
        // Клавиатура снова в поле окна редактора (setText, закрытие) — туда ничего.
        assertNull(p.onStartInput(editorField, 10))
        assertNull(p.onStartInput(PendingInsert.Field(own, 5, dictationEditor = true), 20))
        assertTrue(p.isPending)
        assertEquals("привет", p.onStartInput(PendingInsert.Field(own, 0), 30))
        assertNull(p.onStartInput(PendingInsert.Field(own, 0), 40))
        assertNull(p.onStartInput(editorField, 50))
    }

    @Test
    fun ownTestFieldWithIdMatchesOnlyItself() {
        val p = PendingInsert()
        val test = PendingInsert.Field(own, 0x7f0a0123)
        p.put(test, "текст", 0)
        assertNull(p.onStartInput(PendingInsert.Field(own, 0x7f0a0123, dictationEditor = true), 10))
        assertNull(p.onStartInput(PendingInsert.Field(own, 0x7f0a0999), 20))
        assertEquals("текст", p.onStartInput(test, 30))
        assertNull(p.onStartInput(test, 40))
    }

    @Test
    fun editorFieldIsNeverATarget() {
        val p = PendingInsert()
        p.put(editorField, "текст", 0)
        assertNull(p.onStartInput(editorField, 10))
        assertNull(p.onStartInput(PendingInsert.Field(own, 0), 20))
        assertFalse(PendingInsert.matches(editorField, editorField))
    }

    @Test
    fun editorMarkIsReadFromPrivateImeOptions() {
        assertTrue(PendingInsert.isEditorField(PendingInsert.EDITOR_MARK))
        assertTrue(PendingInsert.isEditorField("nm, " + PendingInsert.EDITOR_MARK))
        assertFalse(PendingInsert.isEditorField(null))
        assertFalse(PendingInsert.isEditorField(""))
        assertFalse(PendingInsert.isEditorField("com.involta.voice.dictationEditorX"))
    }
    /** Перенесено из DictationNextTest (302): тестовое поле нашего приложения после «Далее» — вставка одна. */
    @Test
    fun ownAppTestFieldGetsTextOnceAfterNext() {
        val p = PendingInsert()
        val test = PendingInsert.Field(own, 0)
        p.put(test, "привет мир", 0)
        val inserts = mutableListOf<PendingInsert.Field>()
        for (field in listOf(PendingInsert.Field(own, 7, dictationEditor = true), editorField, test,
                PendingInsert.Field(own, 7, dictationEditor = true), test)) {
            p.onStartInput(field, 100)?.let { inserts += field }
        }
        assertEquals(listOf(test), inserts)
    }
}
