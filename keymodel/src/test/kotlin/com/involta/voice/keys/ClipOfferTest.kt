package com.involta.voice.keys

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipOfferTest {
    @Test
    fun freshClipIsOfferedForTwoMinutes() {
        val o = ClipOffer()
        assertNull(o.current(0))
        o.copied("адрес доставки", 1_000)
        assertEquals("адрес доставки", o.current(60_000))
        assertNull(o.current(1_000 + ClipOffer.SHOW_MS + 1))
        // Ушло — само не возвращается.
        assertNull(o.current(1_000))
    }

    @Test
    fun dismissedAfterPasteOrTypingAndBackOnNewCopy() {
        val o = ClipOffer()
        o.copied("код 1234", 0)
        o.dismiss()
        assertNull(o.current(10))
        o.copied("код 1234", 20)
        assertEquals("код 1234", o.current(30))
        o.copied("   ", 40)
        assertEquals("код 1234", o.current(50))
    }

    @Test
    fun previewIsOneShortLine() {
        assertEquals("раз два", ClipOffer.preview("  раз\n\tдва "))
        val long = "слово ".repeat(20)
        val p = ClipOffer.preview(long)
        assertEquals(true, p.endsWith("…") && p.length <= ClipOffer.PREVIEW_CHARS + 1)
    }
}
