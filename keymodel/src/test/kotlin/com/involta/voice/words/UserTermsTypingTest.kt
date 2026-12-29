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
 * Сборка 322: слова пользователя — во встроенном «Словаре» (словарь терминов, tools/dict/terms_dictionary-v1.txt), клавиатура получает их
 * как userWords. С пробелом остаются как набраны, причина — «есть в «Словаре»». Перебор: что
 * изменилось у частых слов и опечаток от того, что этих слов стало больше (начало слова из «Словаря»).
 */
class UserTermsTypingTest {
    private fun load(f: File?) = f?.takeIf { it.isFile }?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    private val ru: WordDict? by lazy { load(lockedDict("main_ru.dict")) }
    private val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }

    /** Левые части словаря терминов — как RuEngineConfig.TERMS.hotwords. */
    private val terms: List<String> = File("../tools/dict/terms_dictionary-v1.txt").readLines()
        .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && ':' in it }.map { it.substringBefore(':').trim() }

    private fun s(d: WordDict, lang: Lang, user: List<String>) =
        if (lang == Lang.EN) Suggester(d, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user }) else Suggester(d, userWords = { user })
    private fun rects(lang: Lang) = if (lang == Lang.EN) KeyRects.PHONE_EN else KeyRects.PHONE
    private fun touches(t: String, rects: KeyRects) =
        t.map { c -> runCatching { touchOn(c.lowercaseChar(), rects = rects) }.getOrNull() }.takeIf { l -> l.none { it == null } }

    @Test
    fun termsHaveTheWords() {
        for (w in NEW) assertTrue(w, w in terms)
        assertTrue("Domclick" in terms)
    }

    @Test
    fun wordsStayAsTyped() {
        assumeTrue(ru != null && en != null)
        for ((d, lang, words) in listOf(Triple(ru!!, Lang.RU, NEW.take(2)), Triple(en!!, Lang.EN, NEW.drop(2)))) {
            val sg = s(d, lang, terms)
            for (w in words) {
                val t = touches(w, rects(lang))
                assertNull(w, sg.suggest(w, null, t).autocorrect)
                assertNull(w, SeparatorFix.decide(WordContext(w, null), t, " ") { c, tt -> sg.suggest(c.typed, c.previous, tt) })
                val x = sg.explain(w, null, t)
                assertTrue(w + ": " + x.decision.why.map { it.text }, x.decision.why.any { !it.ok && it.text == "«$w» есть в «Словаре»: не менять" })
            }
            // Без «Словаря» (состояние диктовки ещё не создано) — слово не защищено.
            for (w in words) println("без «Словаря»: $w → ${s(d, lang, emptyList()).suggest(w, null, touches(w, rects(lang))).autocorrect}")
        }
    }

    /** 20 + 20 сочетаний делятся как раньше и с полным «Словарём». */
    @Test
    fun splitsUnchanged() {
        assumeTrue(ru != null && en != null)
        val r = s(ru!!, Lang.RU, terms); val e = s(en!!, Lang.EN, terms)
        for ((t, w) in RU_SPLITS) assertEquals(t, w, r.suggest(t, null, touches(t, KeyRects.PHONE)).autocorrect)
        for ((t, w) in EN_SPLITS) assertEquals(t, w, e.suggest(t, null, touches(t, KeyRects.PHONE_EN)).autocorrect)
    }

    private companion object {
        val NEW = listOf("горгаз", "домклик", "cashapp", "bestbuy", "coinbase", "wayfair", "doomscrolling", "stablecoin")
        val RU_SPLITS = listOf("приветкак" to "привет как", "какдела" to "как дела", "уменя" to "у меня", "ябуду" to "я буду",
            "какты" to "как ты", "стобой" to "с тобой", "незнаю" to "не знаю", "немогу" to "не могу", "чтоделаешь" to "что делаешь",
            "доброеутро" to "доброе утро", "спасибобольшое" to "спасибо большое", "давайзавтра" to "давай завтра",
            "ятебя" to "я тебя", "потомучто" to "потому что", "можетбыть" to "может быть", "всехорошо" to "все хорошо",
            "наработе" to "на работе", "сейчасприеду" to "сейчас приеду", "ктотам" to "кто там", "свами" to "с вами")
        val EN_SPLITS = listOf("hellohow" to "hello how", "howare" to "how are", "areyou" to "are you", "goodmorning" to "good morning",
            "iam" to "I am", "ilove" to "I love", "seeyou" to "see you", "rightnow" to "right now", "callme" to "call me",
            "letme" to "let me", "notsure" to "not sure", "nextweek" to "next week", "soundsgood" to "sounds good",
            "highschool" to "high school", "sofar" to "so far", "tellus" to "tell us", "ineed" to "I need",
            "thankyou" to "thank you", "lastnight" to "last night", "wantto" to "want to")
    }
}
