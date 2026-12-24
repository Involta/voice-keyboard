package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Цифра-опечатка в конце слова и две цифры в слове (сборка 312). */
class DigitAnyTest {
    private val dict = buildTestDict(mapOf(
        "конец" to 200, "лицу" to 150, "хочу" to 210, "море" to 190, "один" to 220, "друг" to 200,
        "сколько" to 210, "когда" to 220, "mp3" to 80, "covid" to 60,
    ))
    private val s = Suggester(dict, userWords = { listOf("2ГИС") })

    @Test
    fun whichWordsQualify() {
        for (w in listOf("коне1", "лиц2", "хоч3", "мор4", "оди5", "дру6")) assertTrue(w, DigitTypo.last(w))
        for (w in listOf("мп3", "т2", "covid19", "2025г", "к4", "10й")) assertFalse(w, DigitTypo.last(w))
        for (w in listOf("с3оль3о", "3акон4")) assertTrue(w, DigitTypo.two(w))
        // «3о3да»: букв 3 — меньше 4, не опечатка.
        assertFalse(DigitTypo.two("3о3да"))
        for (w in listOf("с33ль", "к1о2т3а", "3а4б", "10й", "2025г", "с3-ль3о")) assertFalse(w, DigitTypo.two(w))
        for (w in listOf("коне1", "с3оль3о", "4акой", "интер4сно")) assertTrue(w, DigitTypo.fixable(w))
        for (w in listOf("2й", "3д", "4к", "5G", "10й", "3-х", "мп3", "т2", "covid19", "с33ль", "к1о2т3а")) assertFalse(w, DigitTypo.fixable(w))
    }

    @Test
    fun digitAtTheEndIsFixed() {
        for ((typed, want) in listOf("коне1" to "конец", "лиц2" to "лицу", "хоч3" to "хочу", "мор4" to "море", "оди5" to "один", "дру6" to "друг")) {
            val r = s.suggest(typed, null)
            assertEquals(typed, want, r.autocorrect)
            assertEquals(typed, typed, r.left)
        }
    }

    @Test
    fun twoSeparateDigitsAreFixed() {
        assertEquals("сколько", s.suggest("с3оль3о", null).autocorrect)
        val m = TouchKeys("с3оль3о")
        assertEquals('у', m.lists[1][0].key)
        assertEquals('у', m.lists[5][0].key)
    }

    /** «3о3да»: букв 3 (меньше 4), и под «3» — у, к, ц, е, «г» нет — «когда» не получается. */
    @Test
    fun secondDigitWithoutTheLetterBelowStays() {
        assertTrue(TouchKeys("3о3да").lists[2].none { it.key == 'г' })
        assertNull(s.suggest("3о3да", null).autocorrect)
    }

    @Test
    fun notTypos() {
        for (w in listOf("мп3", "т2", "covid19", "2025г", "10й", "с33ль", "к1о2т3а", "2й", "3д", "4к", "3-х"))
            assertNull(w, s.suggest(w, null).autocorrect)
        // Слово с цифрой есть в словаре как есть — не трогать.
        assertNull(s.suggest("mp3", null).autocorrect)
        assertNull(s.suggest("2ГИС", null).autocorrect)
    }

    @Test
    fun helpListsTheDigitRules() {
        val text = HelpText.parts().joinToString("\n") { it.text }
        assertTrue(text.contains("Цифра вместо буквы"))
        for (s in listOf("4акой → какой", "интер4сно → интересно", "коне1 → конец", "с3оль3о → сколько", "2й, 3д, 4к, 5г, мп3", "10й, 2025г", "3-х", "3ds, 2ГИС"))
            assertTrue(s, text.contains(s))
    }
}
