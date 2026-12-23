package com.involta.voice.edit

import org.junit.Assert.assertEquals
import org.junit.Test

class DrumCursorTest {
    private val text = "мы поедем завтра утром"
    // «завтра» — в середине текста.
    private val start = text.indexOf("завтра")
    private val end = start + "завтра".length

    @Test
    fun tapPutsCursorAtWordEnd() {
        assertEquals(end, DrumCursor.open(end))
        assertEquals("мы поедем завтра", text.substring(0, DrumCursor.open(end)))
    }

    @Test
    fun optionPutsCursorAfterNewWord() {
        val c = DrumCursor.option(start, "послезавтра")
        val after = text.replaceRange(start, end, "послезавтра")
        assertEquals("мы поедем послезавтра", after.substring(0, c))
    }

    @Test
    fun deleteKeepsCursorInPlaceWithoutDoubleSpaces() {
        val d = DrumCursor.delete(text, start, end)
        val after = text.removeRange(d.from, d.to)
        assertEquals("мы поедем утром", after)
        assertEquals("мы поедем ", after.substring(0, d.cursor))
        // Последнее слово: пробел перед ним, курсор — в конце предыдущего.
        val last = text.indexOf("утром")
        val dl = DrumCursor.delete(text, last, text.length)
        val afterLast = text.removeRange(dl.from, dl.to)
        assertEquals("мы поедем завтра", afterLast)
        assertEquals(afterLast.length, dl.cursor)
        // Первое слово.
        val df = DrumCursor.delete(text, 0, 2)
        assertEquals("поедем завтра утром", text.removeRange(df.from, df.to))
        assertEquals(0, df.cursor)
    }

    @Test
    fun closedWithoutChoiceStaysAtWordEnd() {
        assertEquals(end, DrumCursor.closed(end))
    }
}
