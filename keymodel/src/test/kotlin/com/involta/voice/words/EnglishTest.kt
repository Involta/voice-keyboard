package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Английская раскладка: касания по клавишам QWERTY, регистр по словарю, сокращения без
 * апострофа, кириллица. Реальный словарь — main_en_us__experimental (если есть на машине).
 */
class EnglishTest {
    private val real: WordDict? by lazy {
        val f = lockedDict("main_en_us.dict")
        if (f == null) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    private fun en(d: WordDict, user: List<String> = emptyList()) =
        Suggester(d, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user })

    /** Касания по серединам клавиш английской раскладки; апострофа на листе букв нет — без касания. */
    private fun touches(word: String): List<Touch?> = word.map { c -> if (c.isLetter()) touchOn(c, rects = KeyRects.PHONE_EN) else null }

    private fun auto(s: Suggester, typed: String) = s.suggest(typed, null, touches(typed)).autocorrect

    @Test
    fun keyRectsFollowLanguage() {
        val r = KeyRects.PHONE_EN
        assertEquals(Lang.EN, r.lang)
        assertEquals(26, r.letters.size)
        assertTrue(r.letters.all { it in 'a'..'z' })
        // Соседи QWERTY: «s» рядом с «a» и «d», «q» — нет.
        val s = r.of('s')!!
        assertTrue(s.gap(r.of('a')!!) <= TouchKeys.ADJACENT_DP)
        assertTrue(s.gap(r.of('d')!!) <= TouchKeys.ADJACENT_DP)
        assertTrue(s.gap(r.of('p')!!) > TouchKeys.ADJACENT_DP)
        assertEquals(Lang.RU, KeyRects.PHONE.lang)
        assertTrue(KeyRects.PHONE.letters.none { it in 'a'..'z' })
    }

    @Test
    fun apostropheIsCheapOnlyInEnglish() {
        val enModel = TouchKeys("dont", touches("dont"), KeyRects.PHONE_EN)
        assertEquals(TouchKeys.APOSTROPHE, enModel.insertion('\''))
        assertEquals(TouchKeys.EDIT, enModel.insertion('t'))
        assertEquals(TouchKeys.EDIT, TouchKeys("дом").insertion('\''))
        val d = buildTestDict(mapOf("don't" to 185, "done" to 180))
        val near = d.near("dont", 46, model = enModel)
        assertEquals("don't", near.first().word)
        assertEquals(TouchKeys.APOSTROPHE, near.first().distance)
    }

    @Test
    fun capitalByDictionary() {
        val d = buildTestDict(mapOf("I" to 196, "i" to 0, "I'm" to 116, "Monday" to 166, "English" to 144, "english" to 67,
            "us" to 160, "US" to 150, "u" to 91, "U" to 174, "may" to 164, "May" to 168))
        val s = en(d)
        assertEquals("I", auto(s, "i"))
        assertEquals("I'm", auto(s, "i'm"))
        assertEquals("Monday", auto(s, "monday"))
        // Язык — с заглавной, хотя в словаре есть и строчное «english» (67).
        assertEquals("English", auto(s, "english"))
        // Строчное написание — обычное слово: регистр не меняется.
        for (w in listOf("us", "u", "may")) assertNull(w, auto(s, w))
        // Набрано с заглавной — не трогать.
        assertNull(auto(s, "Monday"))
        // Своё слово — не трогать.
        assertNull(en(d, listOf("monday")).suggest("monday", null).autocorrect)
    }

    @Test
    fun contractions() {
        val d = buildTestDict(mapOf("don't" to 185, "done" to 180, "I'm" to 116, "its" to 158, "it's" to 162,
            "well" to 168, "we'll" to 136, "whats" to 73, "what's" to 154, "you're" to 160))
        val s = en(d)
        assertEquals("don't", auto(s, "dont"))
        assertEquals("Don't", auto(s, "Dont"))
        assertEquals("I'm", auto(s, "im"))
        assertEquals("you're", auto(s, "youre"))
        assertEquals("what's", auto(s, "whats"))
        // Набранное — тоже слово: сокращение только в подсказках, рядом с набранным.
        for ((w, c) in listOf("its" to "it's", "well" to "we'll")) {
            val r = s.suggest(w, null, touches(w))
            assertNull(w, r.autocorrect)
            assertEquals(w, w, r.middle)
            assertEquals(w, c, r.left)
        }
        // Аббревиатура — не сокращение.
        assertNull(auto(s, "IM"))
        // Отменённая пользователем замена не повторяется.
        val l = Learned().apply { repeat(Learned.UNDOS_TO_FORBID) { undone("dont", "don't") } }
        assertNull(Suggester(d, keys = { KeyRects.PHONE_EN }, learned = { l }, lang = Lang.EN).suggest("dont", null, touches("dont")).autocorrect)
    }

    @Test
    fun possessivesDoublesAndSlang() {
        val d = buildTestDict(mapOf("Ali" to 150, "also" to 200, "Mae's" to 60, "makes" to 170, "bad's" to 40, "bands" to 120,
            "hello" to 120, "help" to 190, "lola" to 0, "Lola" to 100))
        val s = en(d)
        // Притяжательное имени и «bad's» — не сокращения (и как исправления слабые: [Suggester.weak]).
        assertTrue(EnglishRules.contractions("maes", d::find).isEmpty())
        assertTrue(EnglishRules.contractions("bads", d::find).isEmpty())
        assertTrue(EnglishRules.possessive("bad's") && EnglishRules.possessive("Mae's") && !EnglishRules.possessive("it's"))
        // Пропущенная вторая из двойных букв дешевле обычного пропуска (в русской раскладке — как обычно).
        val near = d.near("helo", 46, model = TouchKeys("helo", touches("helo"), KeyRects.PHONE_EN))
        assertEquals(TouchKeys.DOUBLE, near.first { it.word == "hello" }.distance)
        assertEquals(TouchKeys.EDIT, TouchKeys("кот").insertion('т', 'т'))
        // Слово переписки не исправляется.
        assertNull(auto(s, "lol"))
    }

    /** Личный «Словарь» (термины диктовки: Monday.com, IME, WhatsApp) не мешает английским правилам (проверка 242). */
    @Test
    fun userWordPrefixDoesNotBlock() {
        val d = buildTestDict(mapOf("I" to 196, "i" to 0, "I'm" to 116, "Monday" to 166, "Mondays" to 100, "whats" to 73,
            "what's" to 154, "image" to 150, "english" to 67, "English" to 144))
        val terms = listOf("Monday.com", "IME", "IMDb", "iMac", "iMessage", "WhatsApp", "Englishman")
        val s = en(d, terms)
        assertEquals("I", auto(s, "i"))
        assertEquals("I'm", auto(s, "im"))
        assertEquals("Monday", auto(s, "monday"))
        assertEquals("what's", auto(s, "whats"))
        assertEquals("English", auto(s, "english"))
        // Замена — в середине, личные слова не впереди частых.
        assertEquals("I'm", s.suggest("im", null, touches("im")).middle)
        val m = s.suggest("monday", null, touches("monday"))
        assertEquals("Monday", m.middle)
        // Начало личного слова, которого нет в словаре, по-прежнему не исправляется.
        assertNull(auto(s, "whatsap"))
        // Личное слово набрано целиком — не трогать.
        assertNull(en(d, listOf("im")).suggest("im", null, touches("im")).autocorrect)
        // Дополнение личного слова в подсказках есть, но не выше частого словарного.
        val ima = s.suggest("ima", null, touches("ima"))
        assertEquals("image", ima.middle)
    }

    @Test
    fun russianUserPrefixStillBlocks() {
        // Русская раскладка: начало личного слова, даже словарное, не исправляется (как в 238).
        val d = buildTestDict(mapOf("кот" to 100, "кол" to 200))
        val s = Suggester(d, userWords = { listOf("котлован") })
        assertNull(s.suggest("кот", null).autocorrect)
        assertTrue(s.explain("кот", null).decision.rule.contains("вашего словаря"))
    }

    @Test
    fun cyrillicInEnglishLayoutIsLeftAlone() {
        val d = buildTestDict(mapOf("hello" to 120))
        val s = en(d)
        assertTrue(s.suggest("привет", null).isEmpty)
        assertNull(s.suggest("hеllo", null).autocorrect)
        assertTrue(s.explain("привет", null).decision.rule.isNotEmpty())
    }

    @Test
    fun russianUnchanged() {
        // В русской раскладке регистр по словарю и сокращения не работают.
        val d = buildTestDict(mapOf("Москва" to 150, "i" to 0, "I" to 196))
        val s = Suggester(d)
        assertNull(s.suggest("москва", null).autocorrect)
        assertNull(s.suggest("i", null).autocorrect)
        assertEquals(listOf("не", "и", "что"), Suggester.fallback().let { listOf(it.left, it.middle, it.right) })
    }

    // ---- реальный словарь ----

    private fun pairs(s: String) = s.trim().split(Regex("\\s+")).chunked(2).map { it[0] to it[1] }

    /** Опечатки по центрам клавиш: набрано → что должна поставить автозамена. */
    private val typos = pairs("""
        helli hello thabks thanks plesse please tomorrpw tomorrow yesterdsy yesterday meetimg meeting
        beautigul beautiful importamt important becsuse because peoole people somethinf something
        hpme home goinf going wprk work
        helo hello thnks thanks pleae please tomorow tomorrow becuse because peple people
        somthing something diferent different realy really probaly probably
        helllo hello thankss thanks pleasse please goood good becausee because
        teh the adn and waht what recieve receive freind friend thier their becuase because wiht with
        alo also borh both ciry city
    """)

    /** Сокращения без апострофа и регистр по словарю. */
    private val english = pairs("""
        dont don't im I'm ive I've youre you're didnt didn't doesnt doesn't isnt isn't wasnt wasn't
        wouldnt wouldn't couldnt couldn't shouldnt shouldn't thats that's whats what's theyre they're
        theres there's havent haven't arent aren't hasnt hasn't werent weren't
        i I i'm I'm i'll I'll i've I've monday Monday friday Friday january January english English american American
    """)

    /** Слова, которые автозамена не трогает. */
    private val keep = listOf("its", "well", "were", "ill", "wont", "cant", "id", "hell", "shell", "lets", "us", "may", "u",
        "the", "a", "ok", "polish", "lol", "gonna", "hello", "to", "in", "of", "it", "is", "on", "at", "be", "he", "we", "me",
        "my", "no", "so", "up", "do", "go", "if", "or", "an", "as", "by", "am", "good", "work", "time")

    @Test
    fun realDictionary() {
        assumeTrue("нет английского словаря на этой машине", real != null)
        val s = en(real!!)
        val wrong = ArrayList<String>()
        for ((t, want) in typos + english) {
            val x = s.explain(t, null, touches(t))
            val got = x.decision.autocorrect
            if (got != want) wrong.add("$t → $got (нужно $want) | ${x.decision.rule} | " +
                x.candidates.take(4).joinToString { "${it.word}:${it.edits}:${it.cost}:${it.freq}:${it.total}" })
        }
        for (t in keep) {
            val x = s.explain(t, null, touches(t))
            if (x.decision.autocorrect != null) wrong.add("$t → ${x.decision.autocorrect} (нужно без замены) | ${x.decision.rule}")
        }
        val total = typos.size + english.size + keep.size
        File(System.getProperty("java.io.tmpdir"), "english.txt").writeText("ok ${total - wrong.size}/$total\n" + wrong.joinToString("\n"))
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
    }

    @Test
    fun realHintsAndNext() {
        assumeTrue("нет английского словаря на этой машине", real != null)
        val s = en(real!!)
        // Сокращение подсказкой у словарного слова.
        assertEquals("it's", s.suggest("its", null, touches("its")).left)
        // Дополнения и следующие слова.
        val hel = s.suggest("hel", null, touches("hel"))
        assertTrue(listOf(hel.left, hel.middle, hel.right).toString(), listOf(hel.left, hel.middle, hel.right).any { it == "help" || it == "hello" })
        val next = s.suggest("", "I")
        assertTrue(next.toString(), !next.isEmpty)
    }
}
