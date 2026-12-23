package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Цифра в начале слова — промах по букве под ней (сборка 311): «4акой» → «какой». */
class DigitFirstTest {
    private val dict = buildTestDict(mapOf(
        "какой" to 220, "здравствуй" to 160, "здравствуйте" to 170, "кот" to 180, "дом" to 200,
        "лет" to 210, "года" to 200, "3ds" to 60,
    ))
    private val s = Suggester(dict, userWords = { listOf("2ГИС") })

    @Test
    fun whichWordsQualify() {
        for (w in listOf("4акой", "3дравствуй", "9дравствуй", "2гис")) assertTrue(w, DigitTypo.first(w))
        for (w in listOf("2й", "3д", "4к", "5G", "10й", "2025г", "3-х", "5-й", "кот4", "а4бв", "4")) assertFalse(w, DigitTypo.first(w))
        assertTrue(DigitTypo.fixable("4акой"))
        assertTrue(DigitTypo.fixable("интер4сно"))
    }

    @Test
    fun digitAboveFirstLetterIsFixed() {
        for ((typed, want) in listOf("4акой" to "какой", "9дравствуй" to "здравствуй")) {
            val r = s.suggest(typed, null)
            assertEquals(typed, want, r.autocorrect)
            assertEquals(typed, want, r.middle)
            assertEquals(typed, typed, r.left)
        }
    }

    /** Под «4» — «к» (ближайшая, DIGIT_DP): цифра — по буквам под ней, как внутри слова. */
    @Test
    fun listIsTheLettersBelow() {
        val m = TouchKeys("4акой")
        assertEquals(KeyCost('к', TouchKeys.DIGIT_DP), m.lists[0][0])
        assertEquals('з', TouchKeys("9дравствуй").lists[0][0].key)
        // «3» стоит над «у» и «к», «з» под ней нет: «3дравствуй» по положению клавиш не исправляется
        // (3 похожа на «з» только видом — это не промах по клавише).
        assertEquals(listOf('у', 'к'), TouchKeys("3дравствуй").lists[0].take(2).map { it.key })
        assertNull(s.suggest("3дравствуй", null).autocorrect)
    }

    @Test
    fun shortTailIsLeftAlone() {
        for (w in listOf("2й", "3д", "4к", "5G")) {
            assertNull(w, s.suggest(w, null).autocorrect)
        }
    }

    @Test
    fun twoDigitsAndHyphenAreLeftAlone() {
        for (w in listOf("10й", "2025г", "3-х", "5-й", "10лет")) {
            assertEquals(w, Suggestions.None, s.suggest(w, null))
        }
    }

    /** Слово как есть есть в «Словаре» («2ГИС») или в словаре подсказок («3ds») — не исправляется. */
    @Test
    fun knownWordsAreLeftAlone() {
        assertNull(s.suggest("2ГИС", null).autocorrect)
        assertNull(s.suggest("2гис", null).autocorrect)
        assertNull(s.suggest("3ds", null).autocorrect)
    }

    /** Замена не даёт известного слова — остаётся как набрано. */
    @Test
    fun unknownReplacementLeavesTyped() {
        for (w in listOf("4ыфва", "7ъъъъ")) assertNull(w, s.suggest(w, null).autocorrect)
    }
}
