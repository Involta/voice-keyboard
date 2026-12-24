package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Английская раскладка: цифра вместо буквы в коротком слове (сборка 315), связи в итоге нет. */
class EnShortDigitTest {
    private val real: WordDict? by lazy {
        val f = lockedDict("main_en_us.dict")
        if (f == null) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    private fun en(d: WordDict, user: List<String> = emptyList(), learned: Learned? = null) =
        Suggester(d, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user }, learned = { learned })

    private val small = buildTestDict(mapOf(
        "to" to 230, "is" to 220, "the" to 222, "you" to 171, "not" to 179, "cat" to 120, "mph" to 120,
        "mp3" to 100, "cow" to 106, "tea" to 60,
    ))

    @Test
    fun whichWordsAreShort() {
        for (w in listOf("5o", "5he", "no5", "y9u", "T9", "8s")) assertTrue(w, EnShortDigit.applies(w))
        for (w in listOf("5", "10s", "mp3s", "5я", "5-o", "co2s", "55")) assertFalse(w, EnShortDigit.applies(w))
        // Русское правило английских слов не трогает, и наоборот.
        assertFalse(ShortDigit.applies("5o"))
        assertFalse(EnShortDigit.applies("5у"))
    }

    @Test
    fun onlyTheDigitBelowChanges() {
        val s = en(small)
        for ((typed, want) in listOf("5o" to "to", "8s" to "is", "5he" to "the", "y9u" to "you", "no5" to "not", "ca5" to "cat", "co2" to "cow"))
            assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        // Сокращение, редкое, слово как набрано («mp3»), не из списка двухбуквенных.
        for (w in listOf("m0h", "5ea", "mp3", "5a")) assertNull(w, s.suggest(w, null).autocorrect)
    }

    @Test
    fun caseFollowsTheTypedFirstLetter() {
        val s = en(small)
        assertEquals("To", s.suggest("T9", null).autocorrect)
        // Цифра первой — регистра у неё нет: строчными.
        assertEquals("the", s.suggest("5he", null).autocorrect)
    }

    @Test
    fun userWordsAndUndoStay() {
        assertNull(en(small, user = listOf("5o")).suggest("5o", null).autocorrect)
        val l = Learned()
        repeat(Learned.UNDOS_TO_FORBID) { l.undone("5o", "to") }
        assertNull(en(small, learned = l).suggest("5o", null).autocorrect)
    }

    @Test
    fun noLinkInTheScore() {
        val x = en(small).explain("5o", "want")
        val c = x.candidates.first { it.word == "to" }
        assertEquals(-c.cost + Suggester.weighted(c.freq) + c.bonus, c.total)
        assertTrue(x.decision.rule, x.decision.rule.startsWith("цифра вместо буквы в коротком слове"))
        assertEquals("5→t", c.edits)
    }

    /** Сборка 317: ex, id, um, uh, eh, ya — только для замены цифры; всего двухзнаковых замен 34. */
    @Test
    fun extraTwoLetterWordsRealDict() {
        assumeTrue(real != null)
        val s = en(real!!)
        for ((typed, want) in listOf("3x" to "ex", "8d" to "id", "7m" to "um", "7h" to "uh", "3h" to "eh", "6a" to "ya"))
            assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        for (w in listOf("4k", "5g", "3d", "3t", "3n")) assertNull(w, s.suggest(w, null).autocorrect)
        assertEquals("Ex", EnShortDigit.capital("ex", "3x", "", capsField = true))
        // Список опечаток в буквах — без новых слов.
        for (w in EnShortDigit.TWO_EXTRA) assertFalse(w, w in EnTwoLetter.WORDS)
        val all = LinkedHashMap<String, String>()
        for (d in '0'..'9') for (c in 'a'..'z') for (w in listOf("$d$c", "$c$d"))
            s.suggest(w, null).autocorrect?.let { all[w] = it }
        val want = mapOf(
            "u0" to "up", "7p" to "up", "2e" to "we", "w3" to "we", "b3" to "be", "h3" to "he", "m3" to "me", "o4" to "or",
            "9r" to "or", "a5" to "at", "i5" to "it", "8t" to "it", "5o" to "to", "t9" to "to", "b6" to "by", "m6" to "my",
            "7s" to "us", "8f" to "if", "h8" to "hi", "8n" to "in", "8s" to "is", "d9" to "do", "9f" to "of", "g9" to "go",
            "9h" to "oh", "9n" to "on", "n9" to "no", "s9" to "so",
            "3x" to "ex", "8d" to "id", "7m" to "um", "7h" to "uh", "3h" to "eh", "6a" to "ya",
        )
        assertEquals(34, want.size)
        assertEquals(want, all)
    }

    /** Реальный словарь: 2 и 3 знака, цифра в начале, середине и конце. */
    @Test
    fun realDictionary() {
        assumeTrue(real != null)
        val s = en(real!!)
        val fixed = listOf(
            "5o" to "to", "8s" to "is", "i5" to "it", "a5" to "at", "m3" to "me", "w3" to "we", "9f" to "of", "8n" to "in",
            "n9" to "no", "b6" to "by", "u0" to "up", "T9" to "To",
            "5he" to "the", "y9u" to "you", "a4e" to "are", "2as" to "was", "no5" to "not", "ca5" to "cat", "9ne" to "one",
            "0ut" to "put", "co2" to "cow", "th3" to "the", "h8s" to "his",
        )
        for ((typed, want) in fixed) assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        for (w in listOf("mp3", "10s", "5g", "c9m", "m8n", "3xt", "4k")) assertNull(w, s.suggest(w, null).autocorrect)
    }
}

/** Сборка 315, правки: строчное написание, заглавная в начале предложения. */
class EnShortDigitFixTest {
    private val real: WordDict? by lazy {
        val f = lockedDict("main_en_us.dict")
        if (f == null) null else java.io.RandomAccessFile(f, "r").use { WordDict(it.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    @Test
    fun lowercaseSpellingEvenIfCapitalIsMoreFrequent() {
        assumeTrue(real != null)
        val s = Suggester(real!!, keys = { KeyRects.PHONE_EN }, lang = Lang.EN)
        for ((typed, want) in listOf("n3w" to "new", "ne2" to "new", "ma6" to "may", "2eb" to "web", "s7n" to "sun", "g9d" to "god", "d9n" to "don"))
            assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        // «ne3»: под 3 — e, получается «nee», не «new» (w — под 2).
        assertEquals(null, s.suggest("ne3", null).autocorrect)
        // Частота двухбуквенного — у строчного написания.
        val x = s.explain("h3", null).candidates.first { it.word == "he" }
        assertEquals(real!!.spellings("he").first { it.word == "he" }.freq, x.freq)
    }

    @Test
    fun capitalAtSentenceStart() {
        // Начало поля и после «. » — с заглавной, в середине предложения — строчными.
        assertEquals("The", EnShortDigit.capital("the", "5he", "", capsField = true))
        assertEquals("The", EnShortDigit.capital("the", "5he", "Hi. ", capsField = true))
        assertEquals("The", EnShortDigit.capital("the", "5he", "Hi!\n", capsField = true))
        assertEquals("the", EnShortDigit.capital("the", "5he", "I saw ", capsField = true))
        // Поле без автозаглавной, буква первой, длинное слово — как есть.
        assertEquals("the", EnShortDigit.capital("the", "5he", "", capsField = false))
        assertEquals("not", EnShortDigit.capital("not", "no5", "", capsField = true))
        assertEquals("To", EnShortDigit.capital("To", "T9", "", capsField = true))
        assertEquals("the", EnShortDigit.capital("the", "5he", "e.g.x", capsField = true))
    }
}
