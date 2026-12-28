package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

class TypingTest {
    @Test
    fun neighbourKeysAreCheap() {
        val m = TouchKeys("ь")
        val t = m.substitution(0, 'т')     // сосед в ряду
        val l = m.substitution(0, 'л')     // сосед над ним (ряды выше ширины клавиши)
        assertTrue("т=$t л=$l", t < l)
        assertTrue("т=$t ≤ автозамены", t <= Suggester.AUTO_DP)
        assertTrue("л=$l > автозамены", l > Suggester.AUTO_DP)
        assertTrue("соседняя клавиша из середины дешевле правки", t < TouchKeys.EDIT)
        assertEquals(TouchKeys.NO, m.substitution(0, 'з'))
        assertEquals(0, m.substitution(0, 'ь'))
        assertEquals(TouchKeys.VARIANT, m.substitution(0, 'ъ'))
    }

    @Test
    fun touchOnEdgeTowardsNeighbourMakesItCheap() {
        val centre = TouchKeys("ь").substitution(0, 'т')
        val edge = TouchKeys("ь", listOf(touchOn('ь', dx = -13f))).substitution(0, 'т')
        val away = TouchKeys("ь", listOf(touchOn('ь', dx = 12f))).substitution(0, 'т')
        assertTrue("край у Т: $edge < центр: $centre", edge < centre)
        assertTrue("край у Б: $away > центр: $centre", away > centre)
        // Касания не на все буквы — не используются.
        assertEquals(centre, TouchKeys("ьа", listOf(touchOn('ь', dx = -13f))).substitution(0, 'т'))
    }

    @Test
    fun keyRectsMatchThePhone() {
        val r = KeyRects.PHONE
        // 11 колонок букв, ряды Й/Ф совпадают по колонкам, Я — со сдвигом на одну.
        assertEquals(r.of('й')!!.left, r.of('ф')!!.left, 0.01f)
        assertEquals(r.of('ц')!!.left, r.of('я')!!.left, 0.01f)
        assertTrue(r.of('1')!!.bottom < r.of('й')!!.top)
        assertEquals(31 + 10, r.letters.size + "1234567890".count { r.of(it) != null })
    }

    // ---- настоящий словарь ----

    private val dict: WordDict? by lazy {
        val f = File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")
        if (!f.isFile) null else RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) }
    }

    @Test
    fun privetWithSoftSign() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        assertEquals("Привет", s.suggest("Привеь", null).autocorrect)
        assertEquals("привет", s.suggest("привеь", null).autocorrect)
        assertEquals("привет", s.suggest("привеь", null).middle)
    }

    @Test
    fun knopkaTypos() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        assertEquals("кнопка", s.suggest("ркнопка", null).autocorrect)
        assertEquals("кнопка", s.suggest("кгопка", null).autocorrect)
    }

    @Test
    fun farSubstitutionIsNotCorrected() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        // З далеко от Н: не «кнопка» и вообще без автозамены.
        val r = s.suggest("кзопка", null)
        assertNotEquals("кнопка", r.autocorrect)
        assertEquals(null, r.autocorrect)
    }

    @Test
    fun wordsWithDigitsAreLeftAlone() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        for (text in listOf("covid19", "iPhone15про")) {
            val ctx = WordContext.of(text)
            assertEquals(text, ctx.typed)
            assertEquals("$text: ни подсказок, ни замены", Suggestions.None, s.suggest(ctx.typed, ctx.previous))
        }
        // Обычная опечатка по-прежнему исправляется.
        assertEquals("Привет", s.suggest("Привеь", null).autocorrect)
    }

    @Test
    fun touchOnEdgeOfSoftSignPicksT() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        // «привеь»: касание Ь у самого края к Т.
        val touches = centreTouches("приве") + touchOn('ь', dx = -13f)
        assertEquals("привет", s.suggest("привеь", null, touches).autocorrect)
        // Касание Ь у верхнего края (к Л) — Л дешевле, чем без касаний.
        val up = TouchKeys("привеь", centreTouches("приве") + touchOn('ь', dy = -20f)).substitution(5, 'л')
        assertTrue(up < TouchKeys("привеь").substitution(5, 'л'))
    }

    @Test
    fun examplesOfBuild204() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        // Касание 7 dp от границы Ц и Й (Ц нажата у левого края).
        val nab = centreTouches("набира") + touchOn('ц', dx = -8f)
        assertEquals("Набирай", s.suggest("Набирац", null, nab).autocorrect)
        val fixed = mapOf("кпк" to "как", "тпк" to "так", "Прив4т" to "Привет", "Ппивет" to "Привет",
            "Сецчас" to "Сейчас", "Спасибл" to "Спасибо", "Сдклал" to "Сделал")
        for ((w, want) in fixed) {
            assertEquals("$w без касаний", want, s.suggest(w, null).autocorrect)
            assertEquals("$w по серединам клавиш", want, s.suggest(w, null, centreTouches(w)).autocorrect)
        }
        for (w in listOf("впн", "кринж", "вайфай", "щас", "спс", "норм", "привет", "как", "Привет", "Как")) {
            assertNull("$w — как есть", s.suggest(w, null).autocorrect)
            assertNull("$w — как есть (касания)", s.suggest(w, null, centreTouches(w)).autocorrect)
        }
        // Слова из личного словаря не трогаются.
        val mine = Suggester(dict!!) { listOf("кпк", "Сецчас") }
        assertNull(mine.suggest("кпк", null).autocorrect)
        assertNull(mine.suggest("сецчас", null).autocorrect)
        // Редкое слово через одну правку не ставится («превет» с касанием ровно в Е — без замены).
        assertNull(s.suggest("превет", null, centreTouches("превет")).autocorrect)
        assertNull(s.suggest("шоб", null).autocorrect)
    }

    @Test
    fun rareTypedWordOnDictionaryV21() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        // «лажно» в v21 — слово с частотой 10: редкое, не мешает замене на «ладно».
        for (t in listOf(null, centreTouches("лажно"))) {
            val x = s.explain("лажно", null, t)
            assertEquals("ладно", x.decision.autocorrect)
            assertTrue(x.decision.rule, x.decision.rule.startsWith("набрано редкое слово (част 10)"))
        }
        // Имена, фамилии, топонимы («не слово») и обычные формы — не исправляются.
        for (w in listOf("Ващекин", "Вашнев", "Москва", "человеками", "апрелях")) {
            assertNull("$w — как есть", s.suggest(w, null).autocorrect)
            assertNull("$w — как есть (касания)", s.suggest(w, null, centreTouches(w)).autocorrect)
        }
        assertEquals("имя или название из словаря — не трогать", s.explain("Ващекин", null).decision.rule)
        // Личный словарь важнее: «лажно» пользователя не трогается.
        assertNull(Suggester(dict!!) { listOf("лажно") }.suggest("лажно", null).autocorrect)
    }

    @Test
    fun debugAndLogOnDictionaryV21() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        for (w in listOf("лажно", "Ващекин", "набирац", "прив4т", "человеками", "привет", "щас")) {
            val x = s.explain(w, null, centreTouches(w))
            // Окно отладки: таблица касаний, кандидаты, решение.
            assertEquals(w.length, DebugTable.touches(x).size)
            assertTrue(w, DebugTable.candidates(x).isNotEmpty())
            assertTrue(w, DebugTable.decision(x, null).isNotEmpty())
            // Лог: запись читается обратно с тем же разбором.
            val line = SuggestLog().run { finish(SuggestLog.Entry(x, w, SuggestLog.How.AUTOCORRECT, time = 1, layout = KeyLayout())); flush()!! }
            val r = SuggestLogView.parse(line)!!
            assertEquals(ExplanationText.lines(x).map { it.text }, ExplanationText.lines(r.explanation).map { it.text })
            assertTrue(r.hasTouches)
        }
    }

    @Test
    fun digitInsideWordOnRealDictionary() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        assertEquals("интересно", s.suggest("интер4сно", null).autocorrect)
        assertEquals("привет", s.suggest("прив4т", null).autocorrect)
        for (w in listOf("5г", "covid19", "2й", "ин4ер5сно")) assertEquals(w, Suggestions.None, s.suggest(w, null))
    }

    /** Цифра в начале слова (311), настоящий словарь: промах по букве под цифрой исправляется. */
    @Test
    fun leadingDigitTypoRealDict() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        assertEquals("какой", s.suggest("4акой", null).autocorrect)
        assertEquals("здравствуй", s.suggest("9дравствуй", null).autocorrect)
        // Не опечатка: мало букв после цифры, две цифры, дефис; без известного слова под цифрой — как набрано.
        for (w in listOf("2й", "3д", "4к", "5G", "10й", "2025г", "3-х", "5-й", "3дшка", "1кнпка"))
            assertEquals(w, null, s.suggest(w, null).autocorrect)
    }

    /** Цифра в конце и две цифры (312), настоящий словарь. */
    @Test
    fun digitAnywhereRealDict() {
        assumeTrue(dict != null)
        val s = Suggester(dict!!)
        for ((typed, want) in listOf("коне1" to "конец", "лиц2" to "лицу", "хоч3" to "хочу", "мор4" to "море",
                "оди5" to "один", "дру6" to "друг", "с3оль3о" to "сколько"))
            assertEquals(typed, want, s.suggest(typed, null).autocorrect)
        for (w in listOf("мп3", "covid19", "2025г", "10й"))
            assertEquals(w, null, s.suggest(w, null).autocorrect)
    }
}

class WordTouchesTest {
    @Test
    fun keepsTouchesOfTheCurrentWordOnly() {
        val w = WordTouches()
        w.typed("п", Touch(0.1f, 0f)); w.typed("р", null); w.typed("и", Touch(0f, 0.2f))
        assertEquals(listOf(Touch(0.1f, 0f), null, Touch(0f, 0.2f)), w.forWord("при"))
        assertEquals(null, w.forWord("пра"))
        w.erased()
        assertEquals(2, w.forWord("пр")!!.size)
        w.typed(" ", null)
        // Курсор вернулся к законченному слову — его касания помнятся.
        assertEquals(listOf(Touch(0.1f, 0f), null), w.forWord("пр"))
        w.typed("К", Touch(0f, 0f))
        assertEquals(1, w.forWord("к")!!.size)
        // Цифра — часть слова, и у неё есть касание (точка в окне отладки).
        w.typed("1", touchOn('1'))
        assertEquals(2, w.forWord("к1")!!.size)
        w.erased()
        assertEquals(1, w.forWord("к")!!.size)
        // Дефис — тоже часть слова.
        w.typed("-", null); w.typed("т", null)
        assertEquals(3, w.forWord("к-т")!!.size)
    }

    @Test
    fun erasedBackIntoWordAndRetypedKeepsCoordinates() {
        val p = touchOn('п'); val r = touchOn('р'); val i = touchOn('и'); val v = touchOn('в')
        val w = WordTouches()
        listOf("п" to p, "р" to r, "и" to i, "в" to v).forEach { (c, t) -> w.typed(c, t) }
        w.typed(" ", null)
        // ⌫ стёр пробел и «в» — слово «при»: касания из законченного слова.
        w.erased(); w.erased()
        assertEquals(listOf(p, r, i), w.forWord("при"))
        // Дописали «т»: начало — из памяти, конец — новое касание.
        val t = touchOn('т')
        w.typed("т", t)
        assertEquals(listOf(p, r, i, t), w.forWord("прит"))
        // Слово, которого не набирали, — без касаний.
        w.typed(" ", null)
        assertNull(w.forWord("кот"))
        // Другое поле — память сброшена.
        w.reset()
        assertNull(w.forWord("при"))
    }

    /** Глобус и обратно (335): слово отложено clear(), его касания те же; дописали — добавляются; новое слово — своё. */
    @Test
    fun languageThereAndBackKeepsTouches() {
        val e = touchOn('е', dy = 18f); val r = touchOn('р'); val t = touchOn('т')
        val ru = WordTouches(); val en = WordTouches()
        ru.typed("е", e); ru.typed("р", r)
        ru.clear()
        assertNull(en.forWord("ер"))
        en.clear()
        assertEquals(listOf(e, r), ru.forWord("ер"))
        ru.typed("т", t)
        assertEquals(listOf(e, r, t), ru.forWord("ерт"))
        // Слово закончили на другом языке, вернулись и начали новое.
        ru.clear(); ru.typed("р", r)
        assertEquals(listOf(r), ru.forWord("р"))
    }

    @Test
    fun touchesOnlyExplanationHasTheTable() {
        val x = Explanation.touchesOnly("Hi", listOf(touchOn('р'), null), "подсказок нет: не русская раскладка")
        val rows = DebugTable.touches(x)
        assertEquals(listOf("h", "i"), rows.map { it.pressed })
        assertTrue(rows[0].touch != "—" && rows[0].touch.isNotEmpty())
        val lines = ExplanationText.lines(x)
        assertTrue(lines.any { it.text.contains("края x") })
        assertTrue(lines.none { it.text.startsWith("Кандидаты") })
    }
}
