package com.involta.voice.words

import com.involta.voice.words.DebugWord.Idle
import org.junit.Assert.assertEquals
import org.junit.Test

/** Окно отладки после разделителя не мигает «Слово не начато» (сборка 320). */
class DebugIdleTest {
    @Test
    fun afterSeparatorKeepUntilExplained() {
        // «привет » только что набрано, разбор ещё считается: прежнее содержимое остаётся.
        assertEquals(Idle.KEEP, DebugWord.idle("привет ", last = null, pending = "привет"))
        assertEquals(Idle.KEEP, DebugWord.idle("Как дела, привет ", last = "дела", pending = "привет"))
        // Автозамена: вставлено «какой» вместо «4акой».
        assertEquals(Idle.KEEP, DebugWord.idle("привет какой ", last = "привет", pending = "какой"))
        // Разбор готов — показывается он.
        assertEquals(Idle.LAST, DebugWord.idle("привет ", last = "привет", pending = null))
    }

    @Test
    fun erasedOrMovedAwayShowsEmpty() {
        // Слово стёрли (и пробел) — пусто, даже если разбор ещё считается.
        assertEquals(Idle.EMPTY, DebugWord.idle("", last = null, pending = "привет"))
        assertEquals(Idle.EMPTY, DebugWord.idle("прив", last = null, pending = "привет"))
        assertEquals(Idle.EMPTY, DebugWord.idle("", last = "привет", pending = null))
        // Ушли курсором к другому месту.
        assertEquals(Idle.EMPTY, DebugWord.idle("Как дела, ", last = "привет", pending = "привет"))
        // Ничего не набирали.
        assertEquals(Idle.EMPTY, DebugWord.idle("", null, null))
    }
}
