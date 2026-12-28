package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Строки «Автозамена: да / нет» окна отладки (сборка 335): по тесту на каждый путь решения. Порядок —
 * зелёные, жёлтые (правило, поправка), красные; при замене красных нет. Решение — то же, что у автозамены.
 */
class WhyListTest {
    private val ru: WordDict? get() = Debug335Set.ru
    private val en: WordDict? get() = Debug335Set.en

    private fun ruS(user: List<String> = emptyList(), learned: Learned? = null, d: WordDict = ru!!) =
        Suggester(d, userWords = { user }, learned = { learned })
    private fun enS(user: List<String> = emptyList(), learned: Learned? = null, d: WordDict = en!!) =
        Suggester(d, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user }, learned = { learned })

    private fun centre(t: String, rects: KeyRects) =
        t.map { c -> runCatching { touchOn(c.lowercaseChar(), rects = rects) }.getOrNull() }.takeIf { l -> l.none { it == null } }

    private fun run(s: Suggester, t: String, touches: List<Touch?>?): Pair<Explanation, DebugTable.Verdict> {
        val x = s.explain(t, null, touches)
        val v = DebugTable.verdict(x, null)
        assertEquals(t, x.decision.autocorrect != null, v.yes)
        assertEquals(t, x.decision.autocorrect, s.suggest(t, null, touches).autocorrect)
        val order = v.items.map { if (!it.ok) 2 else if (it.rule) 1 else 0 }
        assertEquals(text(v), order.sorted(), order)
        assertEquals(t, x.decision.autocorrect ?: t, DebugTable.candidates(x).first().word)
        return x to v
    }

    private fun ru(t: String, touches: List<Touch?>? = centre(t, KeyRects.PHONE), s: Suggester = ruS()) = run(s, t, touches)
    private fun en(t: String, touches: List<Touch?>? = centre(t, KeyRects.PHONE_EN), s: Suggester = enS()) = run(s, t, touches)

    /** Строки: «✓» зелёная, «!» жёлтая, «✕» красная. */
    private fun text(v: DebugTable.Verdict) = v.items.joinToString("\n") { (if (!it.ok) "✕ " else if (it.rule) "! " else "✓ ") + it.name + ": " + it.text }

    /** Замена на [word], красных строк нет, есть строки [lines] (со знаком). */
    private fun yes(r: Pair<Explanation, DebugTable.Verdict>, word: String, vararg lines: String) {
        assertEquals(text(r.second), word, r.first.decision.autocorrect)
        assertTrue(text(r.second), r.second.items.isNotEmpty() && r.second.items.all { it.ok })
        has(r, *lines)
    }

    /** Замены нет, есть красная строка и строки [lines]. */
    private fun no(r: Pair<Explanation, DebugTable.Verdict>, vararg lines: String): Pair<Explanation, DebugTable.Verdict> {
        assertEquals(text(r.second), null, r.first.decision.autocorrect)
        assertTrue(text(r.second), r.second.items.any { !it.ok })
        has(r, *lines)
        return r
    }

    private fun has(r: Pair<Explanation, DebugTable.Verdict>, vararg lines: String) {
        val all = text(r.second).lines()
        for (l in lines) assertTrue("нет «$l»:\n${text(r.second)}", l in all)
    }

    // ---- одно слово ----

    @Test fun near() { assumeTrue(ru != null && en != null)
        yes(ru("првет"), "привет", "✓ Сходство: «привет»: 78, нужно от 76", "✓ Итог: «привет»: 83, нужно от 82")
        // Длинное слово — свои пределы; лишняя далёкая буква.
        yes(ru("конечщно"), "конечно", "✓ Сходство: «конечно»: 70, нужно от 54", "✓ Итог: «конечно»: 78, нужно от 60",
            "! Поправка: лишняя «щ» далеко от соседних букв: сходство меньше на 8")
        yes(ru("кофн"), "кофе", "! Поправка: последняя буква «н» → «е» на соседней клавише: сходство больше на 6")
        no(ru("превет"), "✓ Сходство: «прервет»: 78, нужно от 76", "✕ Итог: «прервет»: 80, нужно от 82")
            // «Через соседний ряд слов нет» к слову не относится.
            .also { r -> assertTrue(r.second.items.none { it.name == "Соседний ряд" }) }
        no(ru("абвгд"), "✕ Сходство: слов со сходством от 54 нет")
    }

    @Test fun rareYields() { assumeTrue(en != null)
        yes(en("bads"), "bands", "✓ Итог: «bands»: 86 без правила, нужно от 82", "! Редкое слово: «bad's»: частота 0, «bands» важнее")
    }

    @Test fun known() { assumeTrue(ru != null && en != null)
        assertEquals("✕ Словарь: «дома» есть в словаре: это не опечатка", text(ru("дома").second))
        no(en("cant"), "✕ Словарь: «cant» есть в словаре: это не опечатка", "✕ Апостроф: «can't»: «cant» — тоже слово, апостроф только в подсказках")
        no(ru("тае"), "✕ Имя: «Тае» — имя или название: не менять")
        yes(ru("лажно"), "ладно", "! Редкое слово: частота «ладно» +5 против +1 у «лажно», нужно больше на 3")
        // «лом» с касанием у «д»: «дом» не дальше и намного чаще.
        val d = buildTestDict(mapOf("лом" to 40, "дом" to 200))
        yes(run(ruS(d = d), "лом", listOf(touchOn('л', dx = 22f), touchOn('о'), touchOn('м'))), "дом",
            "✓ Частота: «дом» +12 против +2 у «лом», нужно больше на 6")
        // Редкое, но другое чаще меньше чем на 50.
        no(run(ruS(d = buildTestDict(mapOf("лажно" to 10, "ладно" to 59))), "лажно", null), "✕ Редкое слово: частота «ладно» +3,5 против +0,6 у «лажно», нужно больше на 3,0")
    }

    @Test fun ownWordsAndAbbreviations() { assumeTrue(ru != null && en != null)
        no(ru("првет", s = ruS(user = listOf("првет"))), "! Словарь: слово из «Словаря»: +30 к частоте", "✕ Словарь: «првет» есть в «Словаре»: не менять")
        no(ru("првет", s = ruS(user = listOf("првета"))), "✕ Словарь: «првет» — начало слова «првета» из «Словаря»: не менять")
        no(ru("КТР"), "✕ Заглавные: все буквы заглавные: это сокращение")
        no(en("lol"), "✕ Переписка: «lol» — слово переписки: не менять")
        no(en("привет", null), "✕ Раскладка: русские буквы в английской раскладке: не менять")
        no(ru("4о77а", null), "✕ Цифра: цифры подряд или их больше 2: это число, не опечатка")
    }

    // ---- две буквы ----

    @Test fun two() { assumeTrue(ru != null && en != null)
        val k = KeyRects.PHONE.of('в')!!
        yes(ru("тв", listOf(touchOn('т'), touchOn('в', dx = -(k.right - k.left) / 2f))), "ты",
            "✓ Две буквы: «ты»: сходство 94, нужно от 88")
        no(ru("дв"), "✕ Две буквы: «да»: сходство 80, нужно от 88")
        no(ru("мц"), "✕ Две буквы: «му»: сходство 80, нужно от 88", "✕ Две буквы: «мы»: сходство 67, через ряд нужно от 80")
        no(en("ti"), "✕ Две буквы: «to»: сходство 78, нужно от 88")
    }

    // ---- цифры ----

    @Test fun digits() { assumeTrue(ru != null && en != null)
        yes(ru("4то"), "кто", "✓ Цифра: «4» → «к», 3 dp", "✓ Частота: «кто»: +9, нужно от +5")
        yes(ru("4о7да"), "когда", "✓ Цифра: «4» → «к», 3 dp")
        yes(en("5o"), "to", "✓ Частота: «to» есть в списке коротких слов")
        no(ru("5к"), "✕ Цифра: под 5 «е» и «н»: слова нет")
        no(en("7ou"), "✕ Цифра: под 7 «u»: слова нет")
    }

    // ---- пробел ----

    @Test fun space() { assumeTrue(ru != null && en != null)
        yes(ru("уменя"), "у меня", "✓ Два слова: «у» + «меня» есть в списке коротких слов")
        yes(ru("былидома"), "были дома", "✓ Два слова: «были» и «дома» есть в словаре", "✓ Пробел: рядом с «и»: 10 dp, можно до 24")
        yes(ru("толи"), "то ли", "✓ Два слова: в списке: «толи» — обычно «то ли»")
        yes(ru("уакидела"), "как дела", "✓ Пробел: «и» вместо пробела: 10 dp, можно до 42", "✓ Буква: «у» → «к»: 20 dp, соседняя клавиша", "✓ Два слова: «как» и «дела»: частота от +8, нужно от +8")
        yes(ru("нетвремени"), "не времени", "✓ Пробел: «т» вместо пробела: 10 dp, можно до 24")
        yes(ru("потомучто"), "потому что", "! Два слова: «потому-что»: те же слова через дефис, ставим пробел")
        yes(ru("сапсибо"), "спасибо", "! Пробел: «сап ибо»: частота +2, у «спасибо» +5")
        yes(en("everyxday"), "everyday", "! Пробел: «every day»: «everyday» — опечатка в одну букву: лишняя «x»")
        no(ru("дотога"), "✕ Пробел: «до она»: все буквы есть в «до тога»", "✕ Два слова: «до тога»: у «тога» +4, нужно от +5")
        no(ru("хорьшо"), "✕ Пробел: «хор го»: «го» нет в списке коротких слов")
        no(ru("автомойка"), "✕ Два слова: «авто мойка»: «авто» — часть сложного слова")
    }

    /** Ошибка 334: «это деление вы отменяли» писалось без всякой отмены. */
    @Test fun noFalseUndo() { assumeTrue(ru != null)
        for (w in listOf("челосек", "сегьдня", "щавтра")) assertFalse(w, text(ru(w).second).contains("отмен"))
        yes(ru("сегьдня"), "сегодня", "! Пробел: «сен дня»: «сегодня» — опечатка в одну букву: «ь» → «о»")
    }

    // ---- английские правила ----

    @Test fun english() { assumeTrue(en != null)
        yes(en("paris"), "Paris", "✓ Заглавная: «Paris» в словаре с заглавной")
        yes(en("dont"), "don't", "✓ Апостроф: есть «don't»: не хватает апострофа")
        yes(en("iam"), "I am", "✓ Два слова: «i» + «am» есть в списке коротких слов")
    }

    // ---- соседний ряд ----

    @Test fun row() { assumeTrue(ru != null && en != null)
        yes(ru("стрсна"), "страна", "! Соседний ряд: «с» → «а», слово одно, частота +8, нужно от +6",
            "! Два слова: «стр сна»: частота частей +6, нужно от +8", "! Пробел: «стр на»: «страна» — опечатка в одну букву: «с» → «а»")
        no(ru("еривет"), "✕ Сходство: «привет»: 67, нужно от 76", "✕ Соседний ряд: «привет»: частота +5, нужно от +6")
        no(en("besf"), "✕ Соседний ряд: подходят два слова, «beef» и «best»")
        // 5,94 против 6: после округления равны — видны десятые.
        no(run(enS(d = buildTestDict(mapOf("watch" to 99))), "watcu", null), "✕ Соседний ряд: «watch»: частота +5,9, нужно от +6,0")
    }

    // ---- выученное и отмены ----

    @Test fun learnedAndUndone() { assumeTrue(ru != null && en != null)
        yes(ru("жтзнь", s = ruS(learned = Learned().apply { picked("жтзнь", "жизнь") })), "жизнь", "! Исправления: вы принимали эту замену 3 раза: +6 к частоте")
        val twice = Learned().apply { repeat(Learned.UNDOS_TO_FORBID) { undone("жтзнь", "жизнь") } }
        no(ru("жтзнь", s = ruS(learned = twice)), "✕ Отмены: вы дважды отменили замену: не менять", "✕ Отмены: вернуть: удалить строку в «Исправлениях»")
        for ((w, fix) in listOf("i" to "I", "dont" to "don't", "watcu" to "watch"))
            no(en(w, s = enS(learned = Learned().apply { repeat(2) { undone(w, fix) } }))).also { r -> assertTrue(text(r.second), r.second.items.any { !it.ok && it.text.startsWith("вы дважды отменили замену: не менять") }) }
    }

    // ---- окно целиком ----

    @Test fun noAutocorrectHere() { assumeTrue(ru != null)
        val x = ruS().explain("првет", null, centre("првет", KeyRects.PHONE))
        for ((why, name) in listOf(DebugTable.OFF to "Настройка", "адресная строка" to "Поле", DebugTable.KEPT to "Отмены")) {
            val v = DebugTable.verdict(x, why)
            assertFalse(v.yes)
            assertEquals(listOf(Explanation.Check(false, why, name = name)), v.items)
            // Пробел оставит набранное — оно и первое.
            val rows = DebugTable.candidates(x, autocorrectHere = false)
            assertEquals(listOf("првет", "набрано"), listOf(rows.first().word, rows.first().why))
            assertEquals(DebugTable.OFF_HERE, rows.first { it.word == "привет" }.why)
        }
        val t = DebugTable.verdict(Explanation.touchesOnly("abc", null, "подсказок нет: подсказки выключены"), null)
        assertFalse(t.yes)
        assertEquals("подсказок нет: подсказки выключены", t.items.single { !it.ok }.text)
    }

    /** Лог показывает те же таблицу и строки, что окно, и после записи в JSON. */
    @Test fun logShowsTheSame() { assumeTrue(ru != null && en != null)
        for ((s, w, r) in listOf(Triple(ruS(), "стрсна", KeyRects.PHONE), Triple(ruS(), "лажно", KeyRects.PHONE), Triple(enS(), "bads", KeyRects.PHONE_EN))) {
            val x = s.explain(w, null, centre(w, r))
            val back = SuggestLogView.parse(SuggestLog.json(SuggestLog.Entry(x, x.decision.autocorrect!!, SuggestLog.How.AUTOCORRECT, time = 1)))!!.explanation
            assertEquals(x.table, back.table)
            assertEquals(x.decision.why, back.decision.why)
            val lines = ExplanationText.lines(back)
            assertEquals(ExplanationText.lines(x).map { it.text }, lines.map { it.text })
            assertTrue(lines.any { it.text == "Автозамена: да" && it.kind == ExplanationText.Kind.AUTO })
            assertEquals(x.decision.why.count { it.rule }, lines.count { it.kind == ExplanationText.Kind.RULE })
        }
    }

    /** Записи до 335 (без таблицы и строк причин) открываются: новые столбцы, прежние условия. */
    @Test fun oldLogRecordOpens() { assumeTrue(ru != null)
        val x = ruS().explain("првет", null, centre("првет", KeyRects.PHONE))
        val old = SuggestLog.json(SuggestLog.Entry(x, "привет", SuggestLog.How.AUTOCORRECT, time = 1)).let { it.substring(0, it.indexOf(",\"table\":")) + "}" }
        val back = SuggestLogView.parse(old)!!.explanation
        assertEquals(null, back.table)
        val row = DebugTable.candidates(back).first()
        assertEquals(listOf("привет", "78", "+5", "", "83"), listOf(row.word, row.accuracy, row.freq, row.rule, row.total))
        val lines = ExplanationText.lines(back)
        assertTrue(lines.any { it.text == "Решение: АВТОЗАМЕНА → «привет»" })
        assertEquals(x.decision.checks.size, lines.count { it.kind == ExplanationText.Kind.OK || it.kind == ExplanationText.Kind.BAD })
    }

    /** Строки «пороги касаний: портрет / альбом» в окне нет (сборка 320). */
    @Test
    fun noTuningLineInWindow() { assumeTrue(ru != null)
        for (w in listOf("првет", "кот", "тв", "5у", "ВАПК")) assertTrue(w, ru(w).second.items.none { it.text.contains("пороги") })
        val src = File("../app/src/main/kotlin/com/involta/voice/ime/DebugPanelView.kt")
        assumeTrue(src.isFile)
        val code = src.readText()
        assertFalse(code.contains("пороги касаний"))
        assertFalse(code.contains(".tuning"))
    }

    @Test
    fun dpColorsAreSmooth() {
        assertEquals(0xFF81C995.toInt(), DebugTable.dpColor(0))
        assertEquals(0xFFFDD663.toInt(), DebugTable.dpColor(20))
        assertEquals(0xFFF28B82.toInt(), DebugTable.dpColor(40))
        assertEquals(0xFFF28B82.toInt(), DebugTable.dpColor(99))
        // Между точками — смесь: красный канал растёт от зелёного к жёлтому.
        val r10 = (DebugTable.dpColor(10) shr 16) and 0xFF
        assertTrue(r10 in 0x82..0xFC)
    }
}
