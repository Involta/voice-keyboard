package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Test

/** Сборка 286: глобус на листе символов — на буквы нового языка; в цифровом поле лист прежний. */
class GlobeSheetTest {
    private val text = 0x1 or 0x4000      // TYPE_CLASS_TEXT | CAP_SENTENCES
    private val number = 0x2              // TYPE_CLASS_NUMBER
    private val phone = 0x3               // TYPE_CLASS_PHONE
    private val datetime = 0x4            // TYPE_CLASS_DATETIME

    private fun after(sheet: Sheet, inputType: Int) = LangCycle.sheetAfterGlobe(sheet, EnterRule.startSheet(inputType))

    @Test
    fun symbolsToLettersInTextField() {
        assertEquals(Sheet.LETTERS, after(Sheet.SYMBOLS, text))
        assertEquals(Sheet.LETTERS, after(Sheet.LETTERS, text))
        assertEquals(Lang.EN, LangCycle.next(Lang.RU, listOf(Lang.RU, Lang.EN)))
    }

    @Test
    fun numericFieldsKeepSheet() {
        for (t in listOf(number, phone, datetime)) {
            assertEquals(Sheet.SYMBOLS, after(Sheet.SYMBOLS, t))
            assertEquals(Sheet.LETTERS, after(Sheet.LETTERS, t))
        }
    }
}
