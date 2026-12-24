package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Сборка 330: обучение в английской раскладке, раздельные хранилища, общий список, регистр на экране. */
class EnLearnedTest {
    private val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
    private val password = SuggestionRow.Field(plainText = true, password = true, noSuggestions = false)
    private val ru = Learned(lang = Lang.RU)
    private val en = Learned(lang = Lang.EN)
    private val learner = Learner.byLang { if (it == Lang.EN) en else ru }
    private val dict = buildTestDict(mapOf("hello" to 150, "help" to 140, "and" to 200))
    private val s = Suggester(dict, lang = Lang.EN, learned = { en })

    private fun auto(typed: String, fix: String, lang: Lang = Lang.EN) = learner.finished(typed, fix, SuggestLog.How.AUTOCORRECT, lang, text)
    private fun next(lang: Lang = Lang.EN) = learner.finished(if (lang == Lang.EN) "and" else "и", if (lang == Lang.EN) "and" else "и", SuggestLog.How.TYPED, lang, text)
    private fun undo(typed: String, word: String, lang: Lang = Lang.EN) { auto(typed, word, lang); learner.undone(typed, word) }

    @Test
    fun rulesSeparateButSameNumbers() {
        assertEquals(Lang.EN, en.lang)
        assertEquals(Learned.EN_RULES, en.rules)
        assertEquals(Learned.RU_RULES, ru.rules)
        assertEquals(Learned.RU_RULES.copy(), Learned.EN_RULES.copy())
        assertTrue(Learned.allowedEn(text) && Learned.allowedRu(text))
        assertFalse(Learned.allowedEn(password) || Learned.allowed(Lang.EN, password))
    }

    /** Принятая замена: 3 подтверждения — бонус; в RU ничего не попадает. */
    @Test
    fun acceptedAndPickedLearnedInEnglishOnly() {
        assertEquals("hello", s.suggest("helo", null).autocorrect)
        repeat(3) { auto("helo", "hello"); next() }
        assertEquals(3, en.pair("helo", "hello")!!.count)
        assertEquals(Learned.EN_RULES.bonus(3), en.bonus("helo", "hello"))
        learner.finished("hepl", "help", SuggestLog.How.PICKED, Lang.EN, text)
        assertEquals(Learned.EN_PICK, en.pair("hepl", "help")!!.count)
        assertEquals(0, ru.size)
        // Пароль — не учимся.
        learner.finished("hepl", "help", SuggestLog.How.PICKED, Lang.EN, password)
        assertEquals(Learned.EN_PICK, en.pair("hepl", "help")!!.count)
    }

    /** Две отмены подряд — слово заблокировано полностью; отмена в русском — только в русском хранилище. */
    @Test
    fun twoUndosBlockInEnglishOnly() {
        undo("helo", "hello"); next()
        assertFalse(en.blocked("helo"))
        assertEquals("hello", s.suggest("helo", null).autocorrect)
        undo("helo", "hello")
        assertTrue(en.blocked("helo"))
        assertNull(s.suggest("helo", null).autocorrect)
        assertTrue(s.explain("helo", null).decision.checks.first().text.contains("вы дважды отменили"))
        assertFalse(ru.blocked("helo"))
        assertEquals(0, ru.size)
        // Русская отмена — в русском.
        undo("пятнца", "пятница", Lang.RU); next(Lang.RU); undo("пятнца", "пятница", Lang.RU)
        assertTrue(ru.blocked("пятнца"))
        assertFalse(en.blocked("пятнца"))
    }

    /** Трижды отправленное без исправления — «моё»; регистр на экране — как набрано. */
    @Test
    fun ownWordAndCaseShown() {
        repeat(3) { learner.sent("NASA", Lang.EN, text) }
        assertEquals(listOf("nasa"), en.ownWords())
        val own = en.rows().first { it.item.own }
        assertEquals("NASA", LearnedExplain.title(own))
        learner.finished("im", "I'm", SuggestLog.How.PICKED, Lang.EN, text)
        assertEquals("im → I'm", LearnedExplain.title(en.rows().first { it.item.word == "i'm" }))
        learner.finished("jhon", "John", SuggestLog.How.PICKED, Lang.EN, text)
        assertEquals("jhon → John", LearnedExplain.title(en.rows().first { it.item.word == "john" }))
        // Ключи — строчные: на выбор влияет без регистра.
        assertNotNull(en.pair("IM", "i'm"))
        // Сохранение и чтение — регистр не теряется.
        val back = Learned(en.serialize(), lang = Lang.EN)
        assertEquals(en.rows().map { LearnedExplain.title(it) }, back.rows().map { LearnedExplain.title(it) })
        // В русском регистр не хранится — как до 330.
        learner.finished("Пятнца", "Пятница", SuggestLog.How.PICKED, Lang.RU, text)
        assertEquals("пятнца\tпятница\t3\t0\t1", ru.serialize())
    }

    /** Записи прошлых версий читаются (5 и 6 полей), сохраняются как были. */
    @Test
    fun oldRecordsRead() {
        val old = "кк\tкак\t4\t0\t5\nтв\tто\t0\t0\t6\t1\nскипнуть\tскинуть\t0\t1\t7"
        val l = Learned(old, lang = Lang.RU)
        assertEquals(3, l.size)
        assertEquals(1, l.pair("тв", "то")!!.undos)
        assertTrue(l.blocked("скипнуть"))
        assertEquals(old, l.serialize())
        assertEquals("кк → как", LearnedExplain.title(l.rows().first { it.item.word == "как" }))
    }

    /** Общий список: обе раскладки, новые сверху; записи до 330 (счётчик событий) — ниже новых. */
    @Test
    fun mergedListNewestFirst() {
        var t = 1_700_000_000_000L
        val clock = { t }
        val r = Learned("кк\tкак\t4\t0\t5\nтв\tто\t3\t0\t9", lang = Lang.RU, now = clock)
        val e = Learned(lang = Lang.EN, now = clock)
        e.picked("helo", "hello"); t += 1000
        r.picked("пятнца", "пятница"); t += 1000
        e.picked("hepl", "help")
        val rows = Learned.merged(listOf(r, e))
        assertEquals(listOf("hepl → help", "пятнца → пятница", "helo → hello", "тв → то", "кк → как"), rows.map { LearnedExplain.title(it) })
        assertEquals(listOf(Lang.EN, Lang.RU, Lang.EN, Lang.RU, Lang.RU), rows.map { it.lang })
        // Время идёт вперёд, даже если часы отстали.
        t -= 10_000
        e.picked("teh", "the")
        assertTrue(e.pair("teh", "the")!!.time > e.pair("hepl", "help")!!.time)
        // Удаление строки — в своём хранилище.
        e.remove(rows.first())
        assertNull(e.pair("hepl", "help"))
        assertEquals(3, r.size)
    }

    // ---- полный запрет по всем путям замены в английской раскладке (реальный словарь) ----

    private val real: WordDict? by lazy {
        lockedDict("main_en_us.dict")?.takeIf { it.isFile }?.let { f ->
            java.io.RandomAccessFile(f, "r").use { r -> WordDict(r.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, r.length())) }
        }
    }
    private val keys = KeyRects.PHONE_EN
    private fun centre(w: String): List<Touch?> = w.map { touchOn(it.lowercaseChar(), rects = keys) }
    /** Буква [i] — у края своей клавиши в сторону [want]. */
    private fun toward(w: String, i: Int, want: Char): List<Touch?> = w.mapIndexed { j, c ->
        if (j != i) touchOn(c.lowercaseChar(), rects = keys) else {
            val k = keys.of(c.lowercaseChar())!!; val o = keys.of(want)!!
            val x = k.centerX + (o.centerX - k.centerX) * 0.45f; val y = k.centerY + (o.centerY - k.centerY) * 0.45f
            Touch(0f, 0f, KeyHit(k.left, k.top, k.right, k.bottom, x, y))
        }
    }

    @Test
    fun blockCoversEveryPath() {
        assumeTrue(real != null)
        val cases = listOf(
            "регистр" to ("i" to centre("i")),
            "апостроф" to ("dont" to centre("dont")),
            "одно слово" to ("helo" to centre("helo")),
            "две буквы" to ("ti" to toward("ti", 1, 'o')),
            "цифра" to ("5o" to null),
            "буква вместо пробела" to ("thankvyou" to centre("thankvyou")),
            "слитно" to ("thankyou" to centre("thankyou")),
            "соседний ряд" to ("yhe" to centre("yhe")),
        )
        val out = StringBuilder()
        for ((path, c) in cases) {
            val (typed, tt) = c
            val l = Learned(lang = Lang.EN)
            val s = Suggester(real!!, keys = { keys }, lang = Lang.EN, learned = { l })
            val before = s.suggest(typed, null, tt).autocorrect
            if (before == null) { out.append("$path «$typed»: замены и без запрета нет — путь не проверен\n"); continue }
            l.undone(typed, before); l.undone(typed, before)
            val r = s.suggest(typed, null, tt)
            val x = s.explain(typed, null, tt)
            out.append("$path «$typed» → «$before»; после запрета ${r.autocorrect}, bySpace ${r.bySpace}; в подсказках ${listOf(r.left, r.middle, r.right)}\n")
            if (r.autocorrect != null || r.bySpace) out.append("  ОШИБКА: замена осталась\n")
            if (x.decision.checks.none { it.text.contains("вы дважды отменили") }) out.append("  ОШИБКА: нет причины в отладке\n")
            if (listOf(r.left, r.middle, r.right).none { it.equals(before, ignoreCase = true) }) out.append("  ОШИБКА: варианта нет в подсказках\n")
        }
        Sweep.report("en-block-paths-330", out.toString())
        assertFalse(out.toString(), out.contains("ОШИБКА"))
        // Проверено не меньше шести путей.
        assertTrue(out.toString(), out.lines().count { it.contains("после запрета") } >= 6)
    }
}
