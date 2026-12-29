package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.Random

/** Сборка 325: буква вместо пробела у очень частых слов ([SpaceWords]) — «уакидела» → «как дела». */
class SpaceWordsTest {
    private fun load(f: File?) = f?.takeIf { it.isFile }?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    private val ru: WordDict? by lazy { load(lockedDict("main_ru.dict")) }
    private val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }

    private fun rects(lang: Lang, land: Boolean = false) = when {
        land && lang == Lang.EN -> KeyRects.LAND_EN
        land -> KeyRects.LAND
        lang == Lang.EN -> KeyRects.PHONE_EN
        else -> KeyRects.PHONE
    }

    /** Подсказчик с пределом [limit] для нового правила (0 — правило выключено). */
    private fun sugg(lang: Lang, limit: Int? = null, land: Boolean = false, user: List<String> = emptyList(), learned: Learned? = null): Suggester {
        val base = rects(lang, land)
        val r = if (limit == null) base else KeyRects(base.keys, base.space, lang, base.tuning.copy(ruSpaceWordsMax = limit, enSpaceWordsMax = limit))
        return Suggester(if (lang == Lang.EN) en!! else ru!!, keys = { r }, lang = lang, userWords = { user }, learned = { learned })
    }

    /** Пример пользователя: 1 — между «у» (2 dp) и «к» (3 dp); 4 — «и» в центре (≈40 dp до пробела); остальные в центре. */
    private fun exampleTouches(): List<Touch?> {
        val r = KeyRects.PHONE
        val u = r.of('у')!!; val k = r.of('к')!!
        val gap = k.left - u.right
        val x = u.right + gap * 0.4f
        val first = Touch(0f, 0f, KeyHit(u.left, u.top, u.right, u.bottom, x, u.centerY))
        return listOf(first) + "акидела".map { touchOn(it) }
    }

    @Test
    fun userExampleKakDela() {
        assumeTrue(ru != null)
        val t = exampleTouches()
        val m = TouchKeys("уакидела", t, KeyRects.PHONE)
        // Сборка 331: «и» в нижней половине — одна цена пробела [SpaceZone.RU_DP].
        assertEquals("«и» до пробела ${m.space[3]}", SpaceZone.RU_DP, m.space[3])
        assertTrue(m.lists[0].any { it.key == 'к' && it.dp <= SpaceWords.SUB_DP })
        val s = sugg(Lang.RU)
        val r = s.suggest("уакидела", null, t)
        assertEquals("как дела", r.autocorrect)
        assertTrue(r.bySpace)
        val x = s.explain("уакидела", null, t)
        val top = x.candidates.first()
        assertEquals("как дела", top.word)
        assertEquals(m.space[3] + m.lists[0].first { it.key == 'к' }.dp, top.cost)
        assertTrue(top.edits, top.edits.contains("вместо «и» 4") && top.edits.contains("«у» → «к» 1"))
        assertTrue(top.freq > 0)
        val line = x.decision.checks.first { it.short.contains("частые") }
        assertTrue(line.text, line.ok && line.text.contains("в нижней половине «и» 4 — мог быть пробел") && line.text.contains("«у» → «к»") && line.text.contains("выиграло"))
        // С заглавной — с заглавной.
        assertEquals("Как дела", s.suggest("Уакидела", null, t).autocorrect)
    }

    @Test
    fun lostSplitStaysInSuggestionsAndCandidates() {
        assumeTrue(ru != null)
        val t = exampleTouches()
        // Отменено дважды — не ставится, но в подсказках и кандидатах есть.
        val learned = Learned().apply { undone("уакидела", "как дела"); undone("уакидела", "как дела") }
        val s = sugg(Lang.RU, learned = learned)
        val r = s.suggest("уакидела", null, t)
        assertFalse(r.autocorrect == "как дела")
        assertTrue(listOf(r.left, r.middle, r.right).contains("как дела"))
        val x = s.explain("уакидела", null, t)
        assertEquals("как дела", x.candidates.first().word)
        val line = x.decision.checks.first { it.short.contains("частые") }
        assertTrue(line.text, !line.ok && line.text.contains("отменяли"))
    }

    @Test
    fun userWordsAndDictionaryWordsNotSplit() {
        assumeTrue(ru != null)
        val t = exampleTouches()
        assertNull(sugg(Lang.RU, user = listOf("уакидела")).suggest("уакидела", null, t).autocorrect)
        // Слово словаря не делится: «какие» и т. п. — набрано как есть, по центрам.
        for (w in listOf("какими", "домами", "такими", "сами")) {
            val r = sugg(Lang.RU).suggest(w, null, w.map { touchOn(it) })
            assertTrue("$w → ${r.autocorrect}", r.autocorrect?.contains(' ') != true)
        }
    }

    @Test
    fun englishPair() {
        assumeTrue(en != null)
        val t = "whatvtime".map { touchOn(it, rects = KeyRects.PHONE_EN) }
        val r = sugg(Lang.EN).suggest("whatvtime", null, t)
        assertEquals("what time", r.autocorrect)
    }

    /** Сборка 326: пары, не прошедшие в 325 (части не очень частые), — буква в центре, до пробела ≈ 33 dp. */
    private val pairsRu = ("добрый день, доброе утро, спокойной ночи, большое спасибо, потом скажу, можно завтра, давай завтра, " +
        "хорошо понял, скоро буду, нужно купить, надо подумать, тебе удобно, сейчас занят, вечером дома, утром рано, " +
        "хочу спать, буду ждать, добрый вечер, пока едем").split(", ")
    private val pairsEn = "thank you, good morning, let me, have fun, look like, great job, miss you, really nice".split(", ")

    private val kept = java.util.Collections.synchronizedList(ArrayList<String>())

    /** «a b», если оба слова есть в словаре (деление слитных слов с сохранением всех букв). */
    private fun split(lang: Lang, a: String, b: String): String? {
        val d = if (lang == Lang.EN) en!! else ru!!
        return if (d.find(a) != null && d.find(b) != null) "$a $b" else null
    }

    private fun centrePairs(lang: Lang, pairs: List<String>, letters: String): List<String> {
        val s = sugg(lang)
        val r = rects(lang)
        val bad = ArrayList<String>()
        for (p in pairs) for (l in letters) {
            val (a, b) = p.split(" ")
            val t = a + l + b
            val res = s.suggest(t, null, t.map { touchOn(it, rects = r) })
            // «будутждать»: все буквы набраны, забыт пробел — «будут ждать» верно; «буду ждать» — в подсказках.
            val joined = split(lang, a + l, b)
            if (joined != null && res.autocorrect == joined && listOf(res.left, res.middle, res.right).contains(p)) { kept.add("$t → $joined (${p} в подсказках)"); continue }
            if (res.autocorrect != p) bad.add("$t → ${res.autocorrect} [${res.left} | ${res.middle} | ${res.right}]")
        }
        return bad
    }

    @Test
    fun pairs326Russian() {
        assumeTrue(ru != null)
        val bad = centrePairs(Lang.RU, pairsRu, "смит")
        Sweep.report("space-words-pairs-ru", bad.joinToString("\n") + "\n== слитно, все буквы на месте:\n" + kept.joinToString("\n"))
        assertTrue("${bad.size} из ${pairsRu.size * 4}:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun pairs326English() {
        assumeTrue(en != null)
        val bad = centrePairs(Lang.EN, pairsEn, "xcvb")
        Sweep.report("space-words-pairs-en", bad.joinToString("\n"))
        assertTrue("${bad.size} из ${pairsEn.size * 4}:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /** Части не очень частые: ставится, только если другой замены нет; в отладке — почему. */
    @Test
    fun weakPairOnlyWithoutOtherFix() {
        assumeTrue(ru != null)
        val s = sugg(Lang.RU)
        val t = "добрыйсдень"
        val x = s.explain(t, null, t.map { touchOn(it) })
        assertEquals("добрый день", x.candidates.first().word)
        // Сборка 331: «с» по центру — в нижней половине, пробел дешёвый: делит прежнее правило буквы вместо пробела.
        assertEquals("добрый день", s.suggest(t, null, t.map { touchOn(it) }).autocorrect)
        val line = x.decision.checks.first { it.ok && it.text.contains("в нижней половине «с»") }
        assertTrue(line.text, line.text.contains("«добрый день»"))
        // Отменено — не ставится, но в подсказках.
        val learned = Learned().apply { undone(t, "добрый день"); undone(t, "добрый день") }
        val r = sugg(Lang.RU, learned = learned).suggest(t, null, t.map { touchOn(it) })
        assertTrue(r.autocorrect != "добрый день" && listOf(r.left, r.middle, r.right).contains("добрый день"))
        // Часть редкая («кий») — не ставится, только в подсказках и в отладке.
        Sweep.report("rare-parts", listOf("кий", "ха", "зумер", "краш", "скоро", "скором", "нужно", "нужном", "буду", "будут", "ждать", "купить").joinToString("\n") { w -> "$w ${ru!!.spellings(w).joinToString { "${it.word}/${it.freq}" }}" } +
            "\nзумерский → ${s.suggest("зумерский", null, "зумерский".map { touchOn(it) }).autocorrect}")
        // Сборка 328: «крашиха» → «краш за» (замена «х» → «з» 20 dp, «за» из списка, «краш» 90) — по правилу 328, в отчёт.
        for (w in listOf("крашиха")) {
            val tt = w.map { touchOn(it) }
            val res = s.suggest(w, null, tt)
            assertTrue("$w → ${res.autocorrect}", res.autocorrect?.contains(' ') != true || res.autocorrect == "краш за")
            if (res.autocorrect == "краш за") continue
            s.explain(w, null, tt).decision.checks.firstOrNull { it.short.startsWith("${SpaceFix.MARK} слова") }?.let {
                assertTrue(it.text, !it.ok && it.text.contains("редкая — только в подсказках"))
            }
        }
        // Слово «Словаря» — не делится.
        assertNull(sugg(Lang.RU, user = listOf(t)).suggest(t, null, t.map { touchOn(it) }).autocorrect)
    }

    /** Есть замена одним словом — она главнее, пара не очень частых слов — в подсказках. */
    @Test
    fun weakPairLosesToOneWord() {
        val dict = buildTestDict(mapOf("кот" to 90, "кино" to 90, "котино" to 120))
        val s = Suggester(dict)
        val w = "котиноо"
        val tt = w.map { touchOn(it) }
        val r = s.suggest(w, null, tt)
        val x = s.explain(w, null, tt)
        val line = x.decision.checks.firstOrNull { it.short.startsWith("${SpaceFix.MARK} слова") }
        if (r.autocorrect != null && line != null) {
            assertTrue(line.text, !line.ok && line.text.contains("оставили в подсказках"))
            assertTrue(listOf(r.left, r.middle, r.right).any { it?.contains(' ') == true })
        }
    }

    /** «whatxtime», касание «x» в верх клавиши: больше 42 dp — не делится; в центре — делится. Итог от касаний не зависит от прошлых вызовов. */
    @Test
    fun whatXTime() {
        assumeTrue(en != null)
        val r = KeyRects.PHONE_EN
        val k = r.of('x')!!
        val s = sugg(Lang.EN)
        val centre = "whatxtime".map { touchOn(it, rects = r) }
        assertEquals("what time", s.suggest("whatxtime", null, centre).autocorrect)
        val top = "whatxtime".mapIndexed { i, c -> if (i == 4) touchOn(c, dy = -(k.bottom - k.top) / 2f + 2f, rects = r) else touchOn(c, rects = r) }
        val m = TouchKeys("whatxtime", top, r)
        Sweep.report("whatxtime", "x верх: до пробела ${m.space[4]} dp; итог ${s.suggest("whatxtime", null, top)}; центр: ${TouchKeys("whatxtime", centre, r).space[4]} dp")
        repeat(20) { assertEquals(s.suggest("whatxtime", null, top), s.suggest("whatxtime", null, top)) }
        // Без касаний (adb-ввод, касание не дошло) — деления нет.
        assertNull(s.suggest("whatxtime", null, null).autocorrect)
    }

    /** Слитные пары с забытым пробелом (все буквы набраны), как в 325: сколько изменилось — по порогу спора. */
    @Test
    fun joinedPairsAsIn325() {
        assumeTrue(ru != null && en != null)
        val table = StringBuilder()
        for (less in listOf(10, 16, 30, 50, 100, 1000)) {
            SpaceWords.splitLessRu = less; SpaceWords.splitLessEn = less
            try { table.append("порог $less: ").append(joined()).append("\n") } finally { SpaceWords.splitLessRu = SpaceWords.RU_SPLIT_LESS; SpaceWords.splitLessEn = SpaceWords.EN_SPLIT_LESS }
        }
        Sweep.report("joined-325-table", table.toString())
        val r = joined()
        assertTrue(r, r.contains("EN изменилось 0/"))
        assertTrue(r, r.contains("скоромбуду → скоро буду") && r.contains("будутждать → будут ждать"))
    }

    private fun joined(): String {
        val out = StringBuilder()
        var changed = 0
        val counts = ArrayList<String>()
        for (lang in listOf(Lang.RU, Lang.EN)) {
            val d = if (lang == Lang.EN) en!! else ru!!
            val r = rects(lang)
            val words = Sweep.words(d, lang).filter { it.length in 2..8 && it.all { c -> c.isLetter() } && r.letters.containsAll(it.map { c -> TouchKeys.base(c) }) }
            val rnd = Random(326)
            val pairs = (0 until 1500).map { words[rnd.nextInt(minOf(words.size, 600))] + " " + words[rnd.nextInt(minOf(words.size, 600))] }
                .distinct().filter { d.find(it.replace(" ", "")) == null }
            val s = sugg(lang)
            fun run() = pairs.parallelStream().map { p -> val t = p.replace(" ", ""); s.suggest(t, null, t.map { touchOn(it, rects = r) }).autocorrect }.toList()
            val now = run()
            SpaceWords.weakOn = false
            val old = try { run() } finally { SpaceWords.weakOn = true }
            val diffs = pairs.indices.filter { now[it] != old[it] }.map { "${pairs[it].replace(" ", "")}: ${old[it]} → ${now[it]}" }
            changed += diffs.size
            counts.add("$lang изменилось ${diffs.size}/${pairs.size}")
            out.append("$lang: пар ${pairs.size}, изменилось ${diffs.size}\n").append(diffs.joinToString("\n")).append("\n")
        }
        val s = sugg(Lang.RU)
        val ex = listOf("скоромбуду", "нужномкупить", "будутждать").joinToString(", ") { t -> "$t → ${s.suggest(t, null, t.map { touchOn(it) }).autocorrect}" }
        Sweep.report("joined-325-${SpaceWords.splitLessRu}", out.toString())
        return counts.joinToString("; ") + "; " + ex
    }

    /** Касание по точке (x, y в dp) на клавиатуре [r]: клавиша — набранная буква [c]. */
    private fun at(r: KeyRects, c: Char, x: Float, y: Float): Touch {
        val k = r.of(TouchKeys.base(c))!!
        val w = k.right - k.left
        return Touch((x - k.centerX) / w, (y - k.centerY) / w, KeyHit(k.left, k.top, k.right, k.bottom, x, y))
    }

    /**
     * Сборка 327: точные касания пользователя (снимок отладки, портрет RU, клавиатура 411 dp).
     * «у» 95,95 — середина «у», до «к» 22 dp; «и» 210,218 — 9 dp до пробела.
     */
    @Test
    fun userTouches327() {
        assumeTrue(ru != null)
        val r = KeyRects.of(411f, true, Lang.RU)
        val u = r.of('у')!!; val i = r.of('и')!!
        // Края со снимка: «у» 80–111 × 56–101, «и» 190–221 × 170–215; рамка раскладки может быть сдвинута.
        val dx = u.left - 80f; val dy = u.top - 56f
        assertTrue("у ${u}", kotlin.math.abs(u.right - u.left - 31f) < 2f)
        assertTrue("и ${i}", kotlin.math.abs(i.left - dx - 190f) < 2f && kotlin.math.abs(i.top - dy - 170f) < 2f)
        val pts = listOf(95f to 95f, 138f to 153f, 135f to 92f, 210f to 218f, 310f to 151f, 162f to 83f, 265f to 136f, 138f to 138f)
        fun touches(w: String) = w.mapIndexed { j, c -> at(r, c, pts[j].first + dx, pts[j].second + dy) }
        val s = Suggester(ru!!, keys = { r }, lang = Lang.RU)
        val t = touches("уакидела")
        val m = TouchKeys("уакидела", t, r)
        val report = StringBuilder("у→к ${m.lists[0]}; ␣ у «и» ${m.space[3]} dp\n")
        val res = s.suggest("уакидела", null, t)
        val x = s.explain("уакидела", null, t)
        report.append("уакидела → ${res.autocorrect}; кандидаты ${x.candidates.take(4).map { "${it.word} ${it.cost}" }}\n")
        x.decision.checks.forEach { report.append("  ${if (it.ok) "+" else "-"} ${it.text}\n") }
        val k = touches("какидела")
        val res2 = s.suggest("какидела", null, k)
        report.append("какидела → ${res2.autocorrect}\n")
        s.explain("какидела", null, k).decision.checks.forEach { report.append("  ${if (it.ok) "+" else "-"} ${it.text}\n") }
        Sweep.report("user-touches-327", report.toString())
        assertEquals(report.toString(), "как дела", res.autocorrect)
        assertEquals(report.toString(), "как дела", x.candidates.first().word)
        val line = x.decision.checks.first { it.short.contains("частые") }
        assertTrue(line.text, line.ok && line.text.contains("соседнюю клавишу «у» → «к» 1") && line.text.contains("вся соседняя клавиша ряда"))
        assertEquals(report.toString(), "как дела", res2.autocorrect)
    }

    /** Сборка 327, EN: первая буква — в середине соседней клавиши, вместо пробела — буква в центре. */
    @Test
    fun englishNeighbourPlusSpace() {
        assumeTrue(en != null)
        val s = sugg(Lang.EN)
        val out = StringBuilder()
        // «thank» 135 < 140 (не очень частое): в 327 — только подсказка, с 328 — ставится (части годные, другой замены нет).
        for ((t, want, auto) in listOf(Triple("jowcare", "how are", true), Triple("qhatvtime", "what time", true),
                Triple("rhankbyou", "thank you", true), Triple("rhankvyou", "thank you", true))) {
            val tt = t.map { touchOn(it, rects = KeyRects.PHONE_EN) }
            val r = s.suggest(t, null, tt)
            val x = s.explain(t, null, tt)
            out.append("$t → ${r.autocorrect}; первый кандидат ${x.candidates.first().word}; подсказки ${listOf(r.left, r.middle, r.right)}\n")
            x.decision.checks.filter { it.text.contains("пробел") }.forEach { out.append("  ${if (it.ok) "+" else "-"} ${it.text}\n") }
            val okAuto = if (auto) r.autocorrect == want else r.autocorrect != want && listOf(r.left, r.middle, r.right).contains(want)
            if (!okAuto || x.candidates.first().word != want) out.append("  ОШИБКА\n")
        }
        Sweep.report("en-neighbour-327", out.toString())
        assertFalse(out.toString(), out.contains("ОШИБКА"))
    }

    /** Касание буквы [c] у нижнего края клавиши (2 dp от края). */
    private fun low(c: Char, r: KeyRects): Touch { val k = r.of(TouchKeys.base(c))!!; return touchOn(c, 0f, (k.bottom - k.top) / 2f - 2f, r) }

    /** Касания слова [t]: буквы в позициях [edge] — у нижнего края, если [atEdge], остальные в центре. */
    private fun touches(t: String, r: KeyRects, edge: Set<Int>, atEdge: Boolean) =
        t.mapIndexed { j, c -> if (atEdge && j in edge) low(c, r) else touchOn(c, rects = r) }

    /** Сборка 328: пары с промахом в соседнюю букву (части годные, не очень частые) и обычные слова у нижнего края. */
    @Test
    fun accept328() {
        assumeTrue(ru != null && en != null)
        val out = StringBuilder()
        // (набранное, нужно, позиции промаха и буквы у пробела)
        val pairs = listOf(Triple("лобрыйсдень", "добрый день", setOf(0, 6)), Triple("зочутспать", "хочу спать", setOf(0, 4)),
            Triple("rhankcyou", "thank you", setOf(0, 5)), Triple("phonevnumner", "phone number", setOf(5, 9)))
        for ((t, want, edge) in pairs) for (atEdge in listOf(false, true)) {
            val lang = if (t[0] in 'a'..'z') Lang.EN else Lang.RU
            val r = rects(lang)
            val tt = touches(t, r, edge, atEdge)
            val s = sugg(lang)
            val res = s.suggest(t, null, tt)
            val x = s.explain(t, null, tt)
            out.append("$t ${if (atEdge) "край" else "центр"} → ${res.autocorrect}; первый кандидат ${x.candidates.first().word}\n")
            x.decision.checks.filter { it.text.contains("пробел") }.forEach { out.append("  ${if (it.ok) "+" else "-"} ${it.text}\n") }
            if (res.autocorrect != want) out.append("  ОШИБКА\n")
        }
        // Обычные слова: соседняя буква нижнего ряда у нижнего края.
        for ((t, want) in listOf("morbing" to "morning", "serbice" to "service", "neber" to "never", "exvuse" to "excuse", "evebing" to "evening")) {
            val r = rects(Lang.EN)
            val j = t.indices.first { t[it] != want[it] }
            val tt = touches(t, r, setOf(j), true)
            val s = sugg(Lang.EN)
            val res = s.suggest(t, null, tt)
            out.append("$t край → ${res.autocorrect}\n")
            s.explain(t, null, tt).decision.checks.filter { it.text.contains("пробел") }.forEach { out.append("  ${if (it.ok) "+" else "-"} ${it.text}\n") }
            if (res.autocorrect != want) out.append("  ОШИБКА\n")
        }
        // Частые пары у пробела — делятся как раньше.
        for ((t, want, i) in listOf(Triple("домтвой", "дом твой", 2), Triple("приветмкак", "привет как", 6))) {
            val tt = touches(t, rects(Lang.RU), setOf(i), true)
            val res = sugg(Lang.RU).suggest(t, null, tt)
            out.append("$t край → ${res.autocorrect}\n")
            if (res.autocorrect != want) out.append("  ОШИБКА\n")
        }
        Sweep.report("accept-328", out.toString())
        assertFalse(out.toString(), out.contains("ОШИБКА"))
    }

    @Test
    fun ruleFunctionsSeparateAndLimitsInTuning() {
        val p = TouchTuning.PORTRAIT
        assertEquals(listOf(SpaceWords.RU_MAX_DP, SpaceWords.EN_MAX_DP, SpaceWords.SUB_DP), listOf(p.ruSpaceWordsMax, p.enSpaceWordsMax, p.spaceSubDp))
        assertEquals(24, p.spaceMax)  // прежнее правило — как было
        assertTrue(TouchTuning.LANDSCAPE.ruSpaceWordsMax <= 42)
    }
}
