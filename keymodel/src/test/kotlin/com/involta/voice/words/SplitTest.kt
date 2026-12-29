package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Сборка 321: слитно набранные слова делятся по пробелу ([RuSplit], [EnSplit]). Словари v25 / v6. */
class SplitTest {
    private fun load(f: File?) = f?.takeIf { it.isFile }?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    private val ru: WordDict? by lazy { load(lockedDict("main_ru.dict")) }
    private val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }

    private fun ruS(user: List<String> = emptyList(), learned: Learned? = null, splitting: Boolean = true) =
        Suggester(ru!!, userWords = { user }, learned = { learned }, splitting = splitting)
    private fun enS(user: List<String> = emptyList(), learned: Learned? = null, splitting: Boolean = true) =
        Suggester(en!!, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user }, learned = { learned }, splitting = splitting)

    private fun touches(t: String, rects: KeyRects) =
        t.map { c -> runCatching { touchOn(c.lowercaseChar(), rects = rects) }.getOrNull() }.takeIf { l -> l.none { it == null } }
    private fun ruA(t: String, s: Suggester = ruS(), prev: String? = null) = s.suggest(t, prev, touches(t, KeyRects.PHONE))
    private fun enA(t: String, s: Suggester = enS(), prev: String? = null) = s.suggest(t, prev, touches(t, KeyRects.PHONE_EN))

    @Test
    fun dictionariesWithoutJunk() {
        assumeTrue(ru != null && en != null)
        for (w in listOf("ввиде", "свами", "ясам", "неготов", "Себеже")) assertNull(w, ru!!.spellings(w).firstOrNull { it.word == w })
        for (w in listOf("highschool", "sofar", "doit", "Tellus", "truelove", "Truelove")) assertNull(w, en!!.spellings(w).firstOrNull { it.word == w })
        // Живые слова и редкие имена — на месте.
        for (w in listOf("итак", "негде", "снами", "Яне", "толи")) assertTrue(w, ru!!.find(w) != null)
        for (w in listOf("goodnight", "anyhow", "popup", "lockdown")) assertTrue(w, en!!.find(w) != null)
    }

    /** По 20 слитных сочетаний на язык (для проверки на эмуляторе — те же). */
    @Test
    fun russianSplits() {
        assumeTrue(ru != null)
        val cases = listOf("приветкак" to "привет как", "какдела" to "как дела", "уменя" to "у меня", "ябуду" to "я буду",
            "какты" to "как ты", "стобой" to "с тобой", "незнаю" to "не знаю", "немогу" to "не могу", "чтоделаешь" to "что делаешь",
            "доброеутро" to "доброе утро", "спасибобольшое" to "спасибо большое", "давайзавтра" to "давай завтра",
            "ятебя" to "я тебя", "потомучто" to "потому что", "можетбыть" to "может быть", "всехорошо" to "все хорошо",
            "наработе" to "на работе", "сейчасприеду" to "сейчас приеду", "ктотам" to "кто там", "свами" to "с вами")
        for ((t, w) in cases) {
            val s = ruA(t)
            assertEquals(t, w, s.autocorrect)
            assertTrue(t, s.bySpace)
        }
    }

    @Test
    fun englishSplits() {
        assumeTrue(en != null)
        val cases = listOf("hellohow" to "hello how", "howare" to "how are", "areyou" to "are you", "goodmorning" to "good morning",
            "iam" to "I am", "ilove" to "I love", "seeyou" to "see you", "rightnow" to "right now", "callme" to "call me",
            "letme" to "let me", "notsure" to "not sure", "nextweek" to "next week", "soundsgood" to "sounds good",
            "highschool" to "high school", "sofar" to "so far", "tellus" to "tell us", "ineed" to "I need",
            "thankyou" to "thank you", "lastnight" to "last night", "wantto" to "want to")
        for ((t, w) in cases) assertEquals(t, w, enA(t).autocorrect)
    }

    @Test
    fun caseFollowsTyped() {
        assumeTrue(ru != null && en != null)
        assertEquals("Привет как", ruA("Приветкак").autocorrect)
        assertEquals("У меня", ruA("Уменя").autocorrect)
        assertEquals("I am", enA("Iam").autocorrect)
        assertEquals("Good morning", enA("Goodmorning").autocorrect)
    }

    @Test
    fun rareNamesSplit() {
        assumeTrue(ru != null)
        for ((t, w) in RuSplit.NAMES) if (ru!!.find(t) != null) assertEquals(t, w, ruA(t).autocorrect)
        assertEquals("я не", ruA("яне").autocorrect)
        assertEquals("Я не", ruA("Яне").autocorrect)           // начало предложения
        assertNull(ruA("Яне", prev = "подарил").autocorrect)   // имя посреди предложения
        assertEquals("то ли", ruA("толи").autocorrect)
        assertNull(ruA("Толи").autocorrect)
        assertNull(ruA("Толи", prev = "у").autocorrect)
    }

    @Test
    fun notSplit() {
        assumeTrue(ru != null && en != null)
        // Живые слова.
        for (t in listOf("итак", "негде", "некуда", "снами", "сними", "увы", "умной", "тонет", "меняли", "ане", "ани", "иза", "ион"))
            assertNull(t, ruA(t).autocorrect?.takeIf { it.contains(' ') })
        for (t in listOf("goodnight", "anyhow", "goto", "hangout", "popup", "lockdown")) assertNull(t, enA(t).autocorrect?.takeIf { it.contains(' ') })
        // Приставки и составные (STOP, TAIL); новые слова.
        for (t in listOf("автомойка", "фотоотчет", "супергерой", "вайбкодинг")) assertFalse(t, ruA(t).autocorrect.orEmpty().contains(' '))
        for (t in listOf("doordash", "screenshot", "airbnb", "workshop", "bookcase")) assertFalse(t, enA(t).autocorrect.orEmpty().contains(' '))
        // Опечатки частых слов — исправляются одним словом, не делятся.
        assertEquals("привет", ruA("првет").autocorrect)
        assertEquals("сколько", ruA("скоько").autocorrect)
        assertEquals("hello", enA("helo").autocorrect)
        // Обе части по 1–2 буквы; часть не слово.
        assertFalse(enA("doit").autocorrect.orEmpty().contains(' '))
        // Слово из «Словаря», начало слова из «Словаря».
        assertNull(ruA("приветкак", ruS(user = listOf("приветкак"))).autocorrect)
        assertNull(ruA("приветкак", ruS(user = listOf("приветкакдела"))).autocorrect)
        // Только буквы: цифры, дефис.
        assertNull(ruA("привет-как").autocorrect?.takeIf { it == "привет как" })
    }

    @Test
    fun oldRuleKeptUnlessPartsVeryFrequent() {
        assumeTrue(ru != null)
        // «какты»: одним словом — «акты», но «как» и «ты» намного частее.
        assertEquals("как ты", ruA("какты").autocorrect)
        assertEquals("с тобой", ruA("стобой").autocorrect)
        // Буква вместо пробела (касание у пробела) — прежнее правило.
        val t = "домтвой".mapIndexed { j, c -> if (j == 2) touchOn(c, dy = 18f) else touchOn(c) }
        assertEquals("дом твой", ruS().suggest("домтвой", null, t).autocorrect)
    }

    @Test
    fun undoStopsSplitting() {
        assumeTrue(ru != null)
        val l = Learned()
        repeat(Learned.UNDOS_TO_FORBID) { l.undone("приветкак", "привет как") }
        assertNull(ruA("приветкак", ruS(learned = l)).autocorrect)
        val x = ruS(learned = l).explain("приветкак", null, touches("приветкак", KeyRects.PHONE))
        assertTrue(x.decision.why.any { !it.ok && it.text.contains("вы дважды отменили замену") })
        // ⌫ сразу после — откат, как у любой автозамены.
        val fix = SeparatorFix.decide(WordContext("приветкак", null), touches("приветкак", KeyRects.PHONE)) { c, tt -> ruS().suggest(c.typed, c.previous, tt) }!!
        assertEquals("привет как", fix.corrected)
        assertTrue(fix.canRevert("ну привет как"))
        // Деление — только пробелом (как буква вместо пробела).
        assertNull(SeparatorFix.decide(WordContext("приветкак", null), touches("приветкак", KeyRects.PHONE), ",") { c, tt -> ruS().suggest(c.typed, c.previous, tt) })
    }

    @Test
    fun debugLines() {
        assumeTrue(ru != null)
        val x = ruS().explain("приветкак", null, touches("приветкак", KeyRects.PHONE))
        val v = DebugTable.verdict(x, null)
        assertTrue(v.yes)
        assertTrue(v.items.any { it.text == "«привет» и «как» есть в словаре" })
        assertEquals("привет как", x.candidates.first().word)
        val n = DebugTable.verdict(ruS().explain("автомойка", null, touches("автомойка", KeyRects.PHONE)), null)
        assertFalse(n.yes)
        assertTrue(n.items.any { !it.ok && it.name == "Два слова" && it.text == "«авто мойка»: «авто» — часть сложного слова" })
        assertTrue(HelpText.parts().any { it.text.contains("приветкак → привет как") })
    }

    private companion object {
        /** Потоков перебора: ядра минус два (под эмуляторы), не больше 6. */
        val SWEEP_THREADS = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 6)
    }
}
