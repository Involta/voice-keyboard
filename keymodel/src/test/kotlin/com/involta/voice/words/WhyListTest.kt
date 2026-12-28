package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Окно отладки, сборка 320: «Автозамена: да / нет» и условия. По тесту на каждый путь решения:
 * при замене — только ✓, без замены — ✕ только то, из-за чего её нет. Решение — то же, что у
 * автозамены ([Explanation.Decision.autocorrect]).
 */
class WhyListTest {
    private fun load(f: File?) = f?.takeIf { it.isFile }?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    private val ru: WordDict? by lazy { load(File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", "aosp/main_ru.dict")) }
    private val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }

    private fun ruS(user: List<String> = emptyList(), learned: Learned? = null, d: WordDict = ru!!) =
        Suggester(d, userWords = { user }, learned = { learned })
    private fun enS(user: List<String> = emptyList(), learned: Learned? = null, d: WordDict = en!!) =
        Suggester(d, keys = { KeyRects.PHONE_EN }, lang = Lang.EN, userWords = { user }, learned = { learned })

    private fun centre(t: String, rects: KeyRects) =
        t.map { c -> runCatching { touchOn(c.lowercaseChar(), rects = rects) }.getOrNull() }.takeIf { l -> l.none { it == null } }

    private fun run(s: Suggester, t: String, touches: List<Touch?>?, no: String? = null): Pair<Explanation, DebugTable.Verdict> {
        val x = s.explain(t, null, touches)
        val v = DebugTable.verdict(x, no)
        // Решение окна — то же, что у автозамены (и у строки подсказок).
        assertEquals(t, no == null && x.decision.autocorrect != null, v.yes)
        assertEquals(t, x.decision.autocorrect, s.suggest(t, null, touches).autocorrect)
        return x to v
    }

    private fun ru(t: String, touches: List<Touch?>? = centre(t, KeyRects.PHONE), s: Suggester = ruS()) = run(s, t, touches)
    private fun en(t: String, touches: List<Touch?>? = centre(t, KeyRects.PHONE_EN), s: Suggester = enS()) = run(s, t, touches)

    private fun text(v: DebugTable.Verdict) = v.items.joinToString("\n") { (if (it.ok) "✓ " else "✕ ") + it.text }

    /** Замена есть: все строки ✓, среди них — [green]. */
    private fun yes(r: Pair<Explanation, DebugTable.Verdict>, word: String, vararg green: String) {
        val (x, v) = r
        assertEquals(text(v), word, x.decision.autocorrect)
        assertTrue(text(v), v.yes)
        assertTrue(text(v), v.items.isNotEmpty() && v.items.all { it.ok })
        for (g in green) assertTrue("нет «$g»:\n${text(v)}", v.items.any { it.text.contains(g) })
    }

    /** Замены нет: ✕ ровно [red] (по подстроке, в этом порядке), среди ✓ — [green]. */
    private fun no(r: Pair<Explanation, DebugTable.Verdict>, red: List<String>, vararg green: String) {
        val (x, v) = r
        assertEquals(text(v), null, x.decision.autocorrect)
        assertFalse(text(v), v.yes)
        val bad = v.items.filter { !it.ok }
        assertEquals(text(v), red.size, bad.size)
        red.forEachIndexed { i, s -> assertTrue("✕ «$s»:\n${text(v)}", bad[i].text.contains(s)) }
        for (g in green) assertTrue("нет ✓ «$g»:\n${text(v)}", v.items.any { it.ok && it.text.contains(g) })
    }

    // ---- обычная опечатка: слова нет в словарях ----

    @Test fun nearYes() { assumeTrue(ru != null)
        yes(ru("првет"), "привет", "слова «првет» нет в словарях", "букв 5, нужно от 3", "касания: 22 dp, можно до 24", "итог -17, нужно от -18")
        yes(ru("4акой"), "какой", "слова «4акой» нет в словарях", "букв 4, нужно от 3", "касания: 3 dp, можно до 24")
    }

    @Test fun nearNoFar() { assumeTrue(ru != null)
        no(ru("првкт"), listOf("ближайшее слово далеко: 40 dp, можно до 24", "соседний ряд:"), "слова «првкт» нет в словарях", "букв 5, нужно от 3")
    }

    @Test fun nearNoScore() { assumeTrue(en != null)
        no(en("bogtle"), listOf("итог -22, нужно от -18", "соседний ряд: вариантов несколько (bottle, boggle)"), "касания: 22 dp, можно до 24")
    }

    @Test fun nearNoWords() { assumeTrue(en != null)
        no(en("zxqv"), listOf("похожих слов нет", "соседний ряд: одной заменой"))
    }

    @Test fun learnedYes() { assumeTrue(ru != null)
        val l = Learned().apply { repeat(3) { picked("првет", "привет") } }
        val c = l.pair("првет", "привет")!!.count
        yes(ru("првет", s = ruS(learned = l)), "привет", "выучено: вы принимали замену $c ${if (c % 10 in 2..4 && c % 100 !in 12..14) "раза" else "раз"} (+${Learned.bonusFor(c)})")
    }

    @Test fun undoneNo() { assumeTrue(ru != null)
        val d = buildTestDict(mapOf("привет" to 200))
        val l = Learned().apply { repeat(Learned.UNDOS_TO_FORBID) { undone("првет", "привет") } }
        no(run(ruS(d = d, learned = l), "првет", centre("првет", KeyRects.PHONE)), listOf("вы дважды отменили исправление этого слова", "замену на «привет» вы отменяли: не трогать", "соседний ряд: одной заменой"), "слова «првет» нет в словарях")
    }

    // ---- слово есть в словаре ----

    @Test fun knownNo() { assumeTrue(ru != null)
        // Как в макете: «кот».
        val (_, v) = ru("кот")
        assertEquals("✓ букв 3, нужно от 3\n✕ «кот» есть в словаре: это не опечатка", text(v))
    }

    @Test fun knownMuchMoreYes() {
        // «лом» (40) набрано с касанием «л» у «д»: «дом» (200) не дальше и намного чаще.
        val d = buildTestDict(mapOf("лом" to 40, "дом" to 200))
        val t = listOf(touchOn('л', dx = 22f), touchOn('о'), touchOn('м'))
        yes(run(ruS(d = d), "лом", t), "дом", "«лом» есть в словаре, част 40", "«дом» не дальше по касаниям", "«дом» намного чаще: +160, нужно от ${Suggester.MUCH_MORE}")
    }

    @Test fun rareYes() { assumeTrue(ru != null)
        yes(ru("лажно"), "ладно", "«лажно» есть в словаре, но редкое: част 10", "«ладно» чаще на +66, нужно от ${Suggester.RARE_MORE}", "итог -15, нужно от -18")
    }

    @Test fun rareNo() {
        val d = buildTestDict(mapOf("лажно" to 10, "ладно" to 59))
        no(run(ruS(d = d), "лажно", null), listOf("«ладно» чаще только на +49, нужно от ${Suggester.RARE_MORE}"), "«лажно» есть в словаре, но редкое")
    }

    @Test fun nameNo() { assumeTrue(ru != null)
        no(ru("Ващекин", null), listOf("«ващекин» — имя или название: не исправляется"))
    }

    // ---- двухбуквенные ----

    @Test fun ruTwoYes() { assumeTrue(ru != null)
        val k = KeyRects.PHONE.of('в')!!
        val t = listOf(touchOn('т'), touchOn('в', dx = -(k.right - k.left) / 2f))
        yes(ru("тв", t), "ты", "«ТВ» в словаре только заглавными", "двухбуквенное: «ты»")
    }

    @Test fun ruTwoNo() { assumeTrue(ru != null)
        no(ru("тв"), listOf("двухбуквенное: касание в середине"), "«ТВ» в словаре только заглавными")
        no(ru("щл"), listOf("двухбуквенное: на соседних клавишах слов нет"), "слова «щл» нет в словарях")
    }

    @Test fun enTwoYes() { assumeTrue(en != null)
        val k = KeyRects.PHONE_EN.of('i')!!
        val t = listOf(touchOn('t', rects = KeyRects.PHONE_EN), touchOn('i', dx = (k.right - k.left) / 2f, rects = KeyRects.PHONE_EN))
        yes(en("ti", t), "to", "слова «ti» нет в словарях", "двухбуквенное: «to»")
    }

    @Test fun enTwoNo() { assumeTrue(en != null)
        no(en("ti"), listOf("двухбуквенное: касание в середине"), "слова «ti» нет в словарях")
    }

    // ---- буква вместо пробела ----

    @Test fun spaceYes() {
        val d = buildTestDict(mapOf("дом" to 200, "твой" to 200))
        val t = "домтвой".mapIndexed { j, c -> if (j == 2) touchOn(c, dy = 18f) else touchOn(c) }
        yes(run(ruS(d = d), "домтвой", t), "дом твой", "буква вместо пробела", "обе части есть в словаре: «дом твой»")
    }

    // ---- английские правила ----

    @Test fun caseYes() { assumeTrue(en != null)
        yes(en("i"), "I", "«I» в словаре пишется с заглавной")
    }

    @Test fun caseUndoneNo() { assumeTrue(en != null)
        val l = Learned().apply { repeat(Learned.UNDOS_TO_FORBID) { undone("i", "I") } }
        no(en("i", s = enS(learned = l)), listOf("вы дважды отменили исправление этого слова", "замену на «I» вы отменяли"), "«I» в словаре пишется с заглавной")
    }

    @Test fun contractionYes() { assumeTrue(en != null)
        yes(en("dont"), "don't", "слова «dont» нет в словарях", "есть «don't»: не хватает апострофа")
    }

    @Test fun contractionUndoneNo() {
        val d = buildTestDict(mapOf("don't" to 200))
        val l = Learned().apply { repeat(Learned.UNDOS_TO_FORBID) { undone("dont", "don't") } }
        no(run(enS(d = d, learned = l), "dont", null), listOf("вы дважды отменили исправление этого слова", "замену на «don't» вы отменяли"))
    }

    @Test fun slangNo() { assumeTrue(en != null)
        no(en("lol"), listOf("«lol» — слово переписки: не трогать"))
    }

    @Test fun cyrillicInEnglishNo() { assumeTrue(en != null)
        no(en("привет", null), listOf("русские буквы в английской раскладке"))
    }

    // ---- цифры ----

    @Test fun shortDigitYes() { assumeTrue(ru != null && en != null)
        yes(ru("5у"), "ну", "цифра в коротком слове: меняется только она", "цифра: под 5 (е/н) — «ну»")
        yes(en("5o"), "to", "цифра: под 5 (t) — «to»")
    }

    @Test fun shortDigitNo() { assumeTrue(ru != null)
        no(ru("2й"), listOf("цифра: под 2 (ц/у) нет слова"), "цифра в коротком слове")
    }

    @Test fun twoDigitsYes() { assumeTrue(ru != null && en != null)
        yes(ru("4о7да"), "когда", "две цифры в коротком слове: меняются только цифры", "две цифры: под 4 (к/е), 7 (г/ш) — «когда», част 166")
        yes(en("h9us3"), "house", "две цифры: под 9 (o), 3 (e) — «house»")
    }

    @Test fun twoDigitsNo() { assumeTrue(ru != null)
        no(ru("3а4б"), listOf("две цифры: под 3 (у/к), 4 (к/е) нет слова"), "две цифры в коротком слове")
    }

    @Test fun digitsInRowNo() { assumeTrue(ru != null)
        no(ru("4о77а", null), listOf("цифры подряд или их много: это число, не опечатка"))
    }

    // ---- соседний ряд (319) ----

    @Test fun rowYes() { assumeTrue(ru != null && en != null)
        yes(ru("всегба"), "всегда", "соседний ряд: одна буква — клавиша ряда выше или ниже, «всегба» → «всегда»",
            "соседний ряд: вариант один", "соседний ряд: част 149, нужно от 100")
        yes(en("watcu"), "watch", "соседний ряд: одна буква — клавиша ряда выше или ниже, «watcu» → «watch»")
    }

    @Test fun rowNoMany() { assumeTrue(en != null)
        no(en("besf"), listOf("ближайшее слово далеко: 30 dp", "соседний ряд: вариантов несколько (beef, best)"))
    }

    @Test fun rowNoRare() {
        val d = buildTestDict(mapOf("watch" to 90))
        no(run(enS(d = d), "watcu", null), listOf("ближайшее слово далеко", "соседний ряд: «watch» редкое: част 90, нужно от 100"))
    }

    @Test fun rowUndoneNo() {
        val d = buildTestDict(mapOf("watch" to 160))
        val l = Learned().apply { repeat(Learned.UNDOS_TO_FORBID) { undone("watcu", "watch") } }
        no(run(enS(d = d, learned = l), "watcu", null), listOf("вы дважды отменили исправление этого слова", "ближайшее слово далеко", "замену на «watch» вы отменяли"))
    }

    // ---- не трогать ----

    @Test fun userWordNo() { assumeTrue(ru != null)
        no(ru("првет", s = ruS(user = listOf("првет"))), listOf("«првет» есть в «Словаре»: не трогать"))
    }

    @Test fun userPrefixNo() { assumeTrue(ru != null)
        no(ru("првет", s = ruS(user = listOf("првета"))), listOf("«првет» — начало слова из «Словаря»: не трогать"))
    }

    @Test fun abbreviationNo() { assumeTrue(ru != null)
        no(ru("ВАПК", null), listOf("все буквы заглавные: это сокращение"))
        no(ru("ПК", null), listOf("букв 2, нужно от 3"))
    }

    @Test fun oneLetterNo() { assumeTrue(ru != null)
        no(ru("а"), listOf("букв 1: исправления не ищутся"))
    }

    @Test fun noAutocorrectHere() { assumeTrue(ru != null)
        val x = ruS().explain("првет", null, centre("првет", KeyRects.PHONE))
        for (why in listOf("автозамена выключена в настройках", "адресная строка")) {
            val v = DebugTable.verdict(x, why)
            assertFalse(v.yes)
            assertEquals(listOf(Explanation.Check(false, why)), v.items)
        }
        val t = DebugTable.verdict(Explanation.touchesOnly("abc", null, "подсказок нет: подсказки выключены"), null)
        assertFalse(t.yes)
        assertEquals("подсказок нет: подсказки выключены", t.items.single { !it.ok }.text)
    }

    /**
     * Перебор: частые слова с одной опечаткой (соседняя клавиша) и сами слова. Всегда: «да» — ровно
     * когда есть автозамена, при «да» нет ✕, при «нет» есть хотя бы одна ✕ из расчёта (не запасная).
     */
    @Test
    fun sweepVerdictMatchesAutocorrect() {
        for ((d, lang) in listOf(ru to Lang.RU, en to Lang.EN)) {
            assumeTrue(d != null)
            val rects = if (lang == Lang.EN) KeyRects.PHONE_EN else KeyRects.PHONE
            val s = if (lang == Lang.EN) enS() else ruS()
            var n = 0
            for (w in Sweep.words(d!!, lang).filter { it.length in 2..8 }.take(700)) {
                val typos = listOf(w) + (0 until w.length).mapNotNull { j ->
                    val r = rects.of(TouchKeys.base(w[j])) ?: return@mapNotNull null
                    rects.letters.firstOrNull { k -> k != TouchKeys.base(w[j]) && rects.of(k)?.let { rects.distance(it, r.centerX, r.centerY) <= 25f } == true }
                        ?.let { k -> w.substring(0, j) + k + w.substring(j + 1) }
                }.take(2)
                for (t in typos) {
                    val x = s.explain(t, null, centre(t, rects))
                    val v = DebugTable.verdict(x, null)
                    assertEquals(t, x.decision.autocorrect != null, v.yes)
                    if (v.yes) assertTrue("$t:\n${text(v)}", v.items.all { it.ok } && v.items.isNotEmpty())
                    else assertTrue("$t:\n${text(v)}", x.decision.why.any { !it.ok })
                    n++
                }
            }
            assertTrue("$lang $n", n > 1000)
        }
    }

    /** Строки «пороги касаний: портрет / альбом» в окне нет ни для одного пути (сборка 320). */
    @Test
    fun noTuningLineInWindow() { assumeTrue(ru != null && en != null)
        val words = listOf("првет", "првкт", "кот", "4акой", "лажно", "тв", "щл", "5у", "2й", "4о7да", "4о77а", "всегба", "а", "ВАПК", "Ващекин")
        val all = words.map { ruS().explain(it, null, centre(it, KeyRects.PHONE)) } +
            listOf("watcu", "besf", "dont", "lol", "i", "ti", "h9us3", "привет").map { enS().explain(it, null, centre(it, KeyRects.PHONE_EN)) } +
            Explanation.touchesOnly("abc", null, "подсказок нет: подсказки выключены")
        for (x in all) for (no in listOf(null, "автозамена выключена в настройках")) {
            val shown = DebugTable.touchHeader().map { it.text } + DebugTable.touches(x, no == null).flatMap { r -> DebugTable.touchCells(r).map { it.text } } +
                DebugTable.candidateHeader().map { it.text } + DebugTable.candidates(x, no == null, withTyped = false).flatMap { r -> DebugTable.candidateCells(r).map { it.text } } +
                DebugTable.verdict(x, no).items.map { it.text }
            assertTrue(x.typed, shown.none { it.contains("пороги") || it.contains(x.tuning) })
        }
        // Само окно эту строку больше не рисует.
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

    @Test
    fun candidatesWithoutTypedRowInWindow() { assumeTrue(ru != null)
        val x = ruS().explain("првкт", null, centre("првкт", KeyRects.PHONE))
        assertTrue(DebugTable.candidates(x).any { it.typed })
        assertTrue(DebugTable.candidates(x, withTyped = false).none { it.typed })
    }
}
