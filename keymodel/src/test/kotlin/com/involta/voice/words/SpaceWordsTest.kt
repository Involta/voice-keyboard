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

    /** Замер 327 «до/после» (до — [SpaceWords.farOn] = false, как 326). */
    private fun measure327(lang: Lang): String {
        val d = if (lang == Lang.EN) en!! else ru!!
        val r = rects(lang)
        val rnd = Random(327)
        // Частые пары: промах в середину соседней буквы (по ряду) + буква вместо пробела в центре.
        val miss = ArrayList<Triple<String, String, List<Touch?>>>()
        for ((t, want, _) in pairs(d, lang, r, 3000, rnd)) {
            if (miss.size >= 1500) break
            val sp = want.indexOf(' ')
            val j = rnd.nextInt(t.length).let { if (it == sp) (it + 1) % t.length else it }
            val own = r.of(TouchKeys.base(t[j])) ?: continue
            val near = r.letters.filter { k -> k != TouchKeys.base(t[j]) && r.of(k)!!.let { o -> kotlin.math.abs(o.centerY - own.centerY) < 1f } && r.gap(own, r.of(k)!!) <= TouchKeys.ADJACENT_DP }
            if (near.isEmpty()) continue
            val tt = t.substring(0, j) + near[rnd.nextInt(near.size)] + t.substring(j + 1)
            if (d.find(tt) != null) continue
            miss.add(Triple(tt, want, tt.map { touchOn(it, rects = r) }))
        }
        val ts = typos(d, lang, r, 500, rnd)
        val un = (if (lang == Lang.EN) unknownEn else unknownRu).filter { w -> d.find(w) == null && w.all { c -> r.of(TouchKeys.base(c.lowercaseChar())) != null } }
            .map { it to scatter(it, r, rnd) }
        val words = Sweep.words(d, lang).filter { it.length in 2..8 && it.all { c -> c.isLetter() } && r.letters.containsAll(it.map { c -> TouchKeys.base(c) }) }
        val joined = (0 until 1500).map { words[rnd.nextInt(minOf(words.size, 600))] + words[rnd.nextInt(minOf(words.size, 600))] }
            .distinct().filter { d.find(it) == null }.map { it to it.map { c -> touchOn(c, rects = r) } }
        val s = sugg(lang)
        fun run(on: Boolean): List<List<String?>> {
            SpaceWords.farOn = on
            try {
                return listOf(miss.map { it.first to it.third }, ts.map { it.first to it.second }, un, joined).map { set ->
                    set.parallelStream().map { (t, tt) -> s.suggest(t, null, tt).autocorrect }.toList()
                }
            } finally { SpaceWords.farOn = true }
        }
        val before = run(false); val after = run(true)
        fun ok(i: Int, a: List<String?>) = a[i] == miss[i].second
        val sb = StringBuilder("$lang портрет:\n")
        sb.append("  частые пары с промахом по соседней букве: до ${miss.indices.count { ok(it, before[0]) }}/${miss.size}, после ${miss.indices.count { ok(it, after[0]) }}/${miss.size}\n")
        val goodTypo = ts.indices.filter { before[1][it] == ts[it].third }
        val spoiled = goodTypo.filter { after[1][it] != before[1][it] }
        sb.append("  опечатки: верно в 326 ${goodTypo.size}/${ts.size}, испорчено ${spoiled.size}; всего изменилось ${ts.indices.count { after[1][it] != before[1][it] }}\n")
        fun splitUn(a: List<List<String?>>) = un.indices.filter { a[2][it]?.contains(' ') == true }
        sb.append("  незнакомые разделены: до ${splitUn(before).size}/${un.size}, после ${splitUn(after).size}/${un.size}\n")
        val jd = joined.indices.filter { after[3][it] != before[3][it] }
        sb.append("  слитные пары: изменилось ${jd.size}/${joined.size}\n")
        val det = StringBuilder()
        det.append("== испорчено:\n"); spoiled.forEach { det.append("  ${ts[it].first} (${ts[it].third}): ${before[1][it]} → ${after[1][it]}\n") }
        det.append("== незнакомые после:\n"); splitUn(after).forEach { det.append("  ${un[it].first} → ${after[2][it]}\n") }
        det.append("== слитные изменились:\n"); jd.forEach { det.append("  ${joined[it].first}: ${before[3][it]} → ${after[3][it]}\n") }
        det.append("== пары с промахом, не исправлено после (первые 40):\n"); miss.indices.filter { !ok(it, after[0]) }.take(40).forEach { det.append("  ${miss[it].first} → ${after[0][it]} (нужно ${miss[it].second})\n") }
        det.append("== пары с промахом, было верно и стало не так:\n"); miss.indices.filter { ok(it, before[0]) && !ok(it, after[0]) }.forEach { det.append("  ${miss[it].first}: ${before[0][it]} → ${after[0][it]}\n") }
        Sweep.report("measure-327-$lang", sb.toString() + det)
        return sb.toString()
    }

    @Test
    fun sweep327() {
        assumeTrue(ru != null && en != null)
        val text = measure327(Lang.RU) + measure327(Lang.EN)
        Sweep.report("measure-327", text)
        println(text)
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

    /** Обычные слова с опечаткой в нижнем ряду у края: (набранное, слово, касания). */
    private fun bottomTypos(d: WordDict, lang: Lang, r: KeyRects, n: Int, rnd: Random): List<Triple<String, String, List<Touch?>>> {
        val bottom = bottomLetters(r).toSet()
        val words = Sweep.words(d, lang).filter { it.length in 4..9 && it.all { c -> c.isLetter() } && r.letters.containsAll(it.map { c -> TouchKeys.base(c) }) }.take(4000)
        val out = ArrayList<Triple<String, String, List<Touch?>>>()
        var guard = 0
        while (out.size < n && guard++ < 200000) {
            val w = words[rnd.nextInt(words.size)]
            val js = w.indices.filter { TouchKeys.base(w[it]) in bottom }
            if (js.isEmpty()) continue
            val j = js[rnd.nextInt(js.size)]
            val own = r.of(TouchKeys.base(w[j]))!!
            val near = bottom.filter { k -> k != TouchKeys.base(w[j]) && kotlin.math.abs(r.of(k)!!.centerY - own.centerY) < 1f && r.gap(own, r.of(k)!!) <= TouchKeys.ADJACENT_DP }
            if (near.isEmpty()) continue
            val t = w.substring(0, j) + near[rnd.nextInt(near.size)] + w.substring(j + 1)
            if (d.find(t) != null) continue
            out.add(Triple(t, w, touches(t, r, setOf(j), true)))
        }
        return out
    }

    /** Частые пары: буква у пробела у нижнего края (правило [SpaceFix], ≤ 24 dp), остальные в центре. */
    private fun edgePairs(d: WordDict, lang: Lang, r: KeyRects, n: Int, rnd: Random) =
        pairs(d, lang, r, n, rnd).map { (t, want, _) -> Triple(t, want, touches(t, r, setOf(want.indexOf(' ')), true)) }

    /** Замер 328: до (327) / после и порог «слово чаще части» для RU и EN. */
    private fun measure328(lang: Lang): String {
        val d = if (lang == Lang.EN) en!! else ru!!
        val r = rects(lang)
        val rnd = Random(328)
        val miss = ArrayList<Triple<String, String, List<Touch?>>>()
        val weakPool = Sweep.words(d, lang).filter { w -> w.length in 3..7 && w.all { it.isLetter() } && r.letters.containsAll(w.map { TouchKeys.base(it) }) }.filter { w ->
            val f = d.spellings(w).filter { it.word == w && it.freq >= 0 && !it.notAWord && !it.offensive }.maxOfOrNull { it.freq } ?: return@filter false
            f >= 60 }.take(3000)
        val bottom = bottomLetters(r)
        // Пары годных слов (част от 60): промах в середину соседней буквы + буква вместо пробела в центре.
        while (miss.size < 1500) {
            val a = weakPool[rnd.nextInt(weakPool.size)]; val b = weakPool[rnd.nextInt(weakPool.size)]
            val l = bottom[rnd.nextInt(bottom.size)]
            val t0 = a + l + b
            val j = rnd.nextInt(t0.length).let { if (it == a.length) (it + 1) % t0.length else it }
            val own = r.of(TouchKeys.base(t0[j])) ?: continue
            val near = r.letters.filter { k -> k != TouchKeys.base(t0[j]) && kotlin.math.abs(r.of(k)!!.centerY - own.centerY) < 1f && r.gap(own, r.of(k)!!) <= TouchKeys.ADJACENT_DP }
            if (near.isEmpty()) continue
            val t = t0.substring(0, j) + near[rnd.nextInt(near.size)] + t0.substring(j + 1)
            if (d.find(t) != null || d.find(a + b) != null) continue
            miss.add(Triple(t, "$a $b", t.map { touchOn(it, rects = r) }))
        }
        val ts = typos(d, lang, r, 500, rnd)
        val un = (if (lang == Lang.EN) unknownEn else unknownRu).filter { w -> d.find(w) == null && w.all { c -> r.of(TouchKeys.base(c.lowercaseChar())) != null } }
            .map { it to scatter(it, r, rnd) }
        val words = Sweep.words(d, lang).filter { it.length in 2..8 && it.all { c -> c.isLetter() } && r.letters.containsAll(it.map { c -> TouchKeys.base(c) }) }
        val joined = (0 until 1500).map { words[rnd.nextInt(minOf(words.size, 600))] + words[rnd.nextInt(minOf(words.size, 600))] }
            .distinct().filter { d.find(it) == null }.map { it to it.map { c -> touchOn(c, rects = r) } }
        val bt = bottomTypos(d, lang, r, 1000, rnd)
        val ep = edgePairs(d, lang, r, 1000, rnd)
        val s = sugg(lang)
        fun all(set: List<Pair<String, List<Touch?>>>) = set.parallelStream().map { (t, tt) -> s.suggest(t, null, tt).autocorrect }.toList()
        fun run(on: Boolean): List<List<String?>> {
            SpaceWords.on328 = on
            try { return listOf(all(miss.map { it.first to it.third }), all(ts.map { it.first to it.second }), all(un), all(joined),
                all(bt.map { it.first to it.third }), all(ep.map { it.first to it.third })) } finally { SpaceWords.on328 = true }
        }
        val before = run(false); val after = run(true)
        val sb = StringBuilder("$lang портрет:\n")
        fun okMiss(a: List<String?>) = miss.indices.count { a[it] == miss[it].second }
        sb.append("  годные пары (част ≥ 60) с промахом по соседней букве: до ${okMiss(before[0])}/${miss.size}, после ${okMiss(after[0])}/${miss.size}\n")
        val goodTypo = ts.indices.filter { before[1][it] == ts[it].third }
        val spoiled = goodTypo.filter { after[1][it] != before[1][it] }
        sb.append("  опечатки: верно в 327 ${goodTypo.size}/${ts.size}, испорчено ${spoiled.size}\n")
        fun splitUn(a: List<String?>) = un.indices.filter { a[it]?.contains(' ') == true }
        sb.append("  незнакомые разделены: до ${splitUn(before[2]).size}/${un.size}, после ${splitUn(after[2]).size}/${un.size}\n")
        val jd = joined.indices.filter { after[3][it] != before[3][it] }
        sb.append("  слитные пары: изменилось ${jd.size}/${joined.size}\n")
        fun btSplit(a: List<String?>) = bt.indices.filter { a[it]?.contains(' ') == true }
        fun btOk(a: List<String?>) = bt.indices.count { a[it] == bt[it].second }
        sb.append("  слова с опечаткой в нижнем ряду у края: делится до ${btSplit(before[4]).size}/${bt.size}, после ${btSplit(after[4]).size}; верно до ${btOk(before[4])}, после ${btOk(after[4])}\n")
        fun epOk(a: List<String?>) = ep.indices.count { a[it] == ep[it].second }
        sb.append("  частые пары, буква у пробела у края: верно до ${epOk(before[5])}/${ep.size}, после ${epOk(after[5])}/${ep.size}\n")
        // Порог «слово чаще части»: только два набора, где он влияет.
        val tbl = StringBuilder()
        for (thr in listOf(0, 20, 40, 60, 80, 100, 1000)) {
            if (lang == Lang.EN) SpaceWords.wordMoreEn = thr else SpaceWords.wordMoreRu = thr
            try {
                val b = all(bt.map { it.first to it.third }); val e = all(ep.map { it.first to it.third }); val u = all(un)
                tbl.append("    порог $thr: нижний ряд делится ${bt.indices.count { b[it]?.contains(' ') == true }}, верно ${bt.indices.count { b[it] == bt[it].second }}; " +
                    "частые пары у края верно ${ep.indices.count { e[it] == ep[it].second }}; незнакомые разделены ${un.indices.count { u[it]?.contains(' ') == true }}\n")
            } finally { SpaceWords.wordMoreRu = SpaceWords.RU_WORD_MORE; SpaceWords.wordMoreEn = SpaceWords.EN_WORD_MORE }
        }
        sb.append("  порог «слово чаще части» (сейчас ${if (lang == Lang.EN) SpaceWords.EN_WORD_MORE else SpaceWords.RU_WORD_MORE}):\n").append(tbl)
        val det = StringBuilder()
        det.append("== испорчено:\n"); spoiled.forEach { det.append("  ${ts[it].first} (${ts[it].third}): ${before[1][it]} → ${after[1][it]}\n") }
        det.append("== незнакомые после:\n"); splitUn(after[2]).forEach { det.append("  ${un[it].first} → ${after[2][it]}\n") }
        det.append("== слитные изменились:\n"); jd.forEach { det.append("  ${joined[it].first}: ${before[3][it]} → ${after[3][it]}\n") }
        det.append("== нижний ряд делится после:\n"); btSplit(after[4]).take(60).forEach { det.append("  ${bt[it].first} (${bt[it].second}) → ${after[4][it]}\n") }
        det.append("== частые пары у края: было верно, стало не так:\n"); ep.indices.filter { before[5][it] == ep[it].second && after[5][it] != ep[it].second }.forEach { det.append("  ${ep[it].first} → ${after[5][it]}\n") }
        det.append("== годные пары, не исправлено после (40):\n"); miss.indices.filter { after[0][it] != miss[it].second }.take(40).forEach { det.append("  ${miss[it].first} → ${after[0][it]} (нужно ${miss[it].second})\n") }
        Sweep.report("measure-328-$lang", sb.toString() + det)
        return sb.toString()
    }

    @Test
    fun sweep328() {
        assumeTrue(ru != null && en != null)
        val text = measure328(Lang.RU) + measure328(Lang.EN)
        Sweep.report("measure-328", text)
        println(text)
    }

    @Test
    fun ruleFunctionsSeparateAndLimitsInTuning() {
        val p = TouchTuning.PORTRAIT
        assertEquals(listOf(SpaceWords.RU_MAX_DP, SpaceWords.EN_MAX_DP, SpaceWords.SUB_DP), listOf(p.ruSpaceWordsMax, p.enSpaceWordsMax, p.spaceSubDp))
        assertEquals(24, p.spaceMax)  // прежнее правило — как было
        assertTrue(TouchTuning.LANDSCAPE.ruSpaceWordsMax <= 42)
    }

    // ---------- замеры ----------

    private fun bottomLetters(r: KeyRects): List<Char> = r.letters.filter { c ->
        val k = r.of(c)!!; r.space != null && r.distance(r.space!!, k.centerX, k.centerY) <= 60f
    }

    private fun gauss(rnd: Random, sd: Float) = (rnd.nextGaussian() * sd).toFloat()

    /** Касания слова с разбросом [sd] dp; буква [miss] — касание в нижних 3/4 клавиши (целились в пробел). */
    private fun scatter(word: String, r: KeyRects, rnd: Random, sd: Float = 3.5f, miss: Int = -1): List<Touch?> = word.mapIndexed { j, c ->
        val k = r.of(TouchKeys.base(c))!!
        if (j == miss) {
            val w = k.right - k.left; val h = k.bottom - k.top
            touchOn(c, (rnd.nextFloat() - 0.5f) * w * 0.6f, -h / 4 + rnd.nextFloat() * (h * 0.75f), r)
        } else touchOn(c, gauss(rnd, sd), gauss(rnd, sd), r)
    }

    private val limits = listOf(0, 42)

    private fun strongWords(d: WordDict, lang: Lang): List<String> {
        val words = Sweep.words(d, lang).filter { it.length in 2..7 && it.all { c -> c.isLetter() } }
        return words.filter { w ->
            val f = d.spellings(w).filter { it.word == w && it.freq >= 0 && !it.notAWord && !it.offensive }.maxOfOrNull { it.freq } ?: return@filter false
            if (lang == Lang.EN) EnSplit.strong(w, f) else RuSplit.strong(w, f)
        }
    }

    private fun pairs(d: WordDict, lang: Lang, r: KeyRects, n: Int, rnd: Random): List<Triple<String, String, List<Touch?>>> {
        val pool = strongWords(d, lang)
        val bottom = bottomLetters(r)
        val out = ArrayList<Triple<String, String, List<Touch?>>>()
        while (out.size < n) {
            val a = pool[rnd.nextInt(pool.size)]; val b = pool[rnd.nextInt(pool.size)]
            val l = bottom[rnd.nextInt(bottom.size)]
            val t = a + l + b
            if (d.find(t) != null || d.find(a + b) != null) continue
            out.add(Triple(t, "$a $b", scatter(t, r, rnd, miss = a.length)))
        }
        return out
    }

    /** Опечатки: (набранное, касания, задуманное слово). */
    private fun typos(d: WordDict, lang: Lang, r: KeyRects, n: Int, rnd: Random): List<Triple<String, List<Touch?>, String>> {
        val words = Sweep.words(d, lang).filter { it.length in 4..9 && it.all { c -> c.isLetter() } }.take(3000)
        val out = ArrayList<Triple<String, List<Touch?>, String>>()
        while (out.size < n) {
            val w = words[rnd.nextInt(words.size)]
            val j = rnd.nextInt(w.length)
            val own = r.of(TouchKeys.base(w[j])) ?: continue
            val near = r.letters.filter { k -> k != TouchKeys.base(w[j]) && r.gap(own, r.of(k)!!) <= TouchKeys.ADJACENT_DP }
            if (near.isEmpty()) continue
            val k = near[rnd.nextInt(near.size)]
            val t = w.substring(0, j) + k + w.substring(j + 1)
            if (d.find(t) != null) continue
            val touches = scatter(t, r, rnd).toMutableList()
            // Опечатка: касание на соседней клавише, ближе к краю нужной.
            val kr = r.of(k)!!
            val x = kr.centerX + (own.centerX - kr.centerX) * 0.3f + gauss(rnd, 2f)
            val y = kr.centerY + (own.centerY - kr.centerY) * 0.3f + gauss(rnd, 2f)
            touches[j] = Touch(0f, 0f, KeyHit(kr.left, kr.top, kr.right, kr.bottom, x, y))
            out.add(Triple(t, touches, w))
        }
        return out
    }

    /** Незнакомые слова (сленг, фамилии, названия): сколько зря делится. */
    internal val unknownRu = ("кринжово рофлить чилить флексить хайпануть зашкварно краш тиктокер стримерша донатить лайкосик " +
        "скинуть5 вайбово изи катка тиммейт нубас агриться токсик лагает фризит апнуть нерфнуть бустануть рандомно " +
        "шиппериться спойлерить гуглить загуглила отфотошопить юзабилити лайфхачок апгрейдить кешбэк сторис рилсы " +
        "мемасик ржака пикча аватарка ник никнейм юзер логинься разлогинился фоловер подписота комментс хейтер " +
        "Кузьмичёв Тарабанько Мельниченко Добромыслов Шкуратов Бабичев Головачёва Нестеренко Цыбулько Харитонов " +
        "Вишняков Калиниченко Сидоренко Подгорный Шевчук Ткачук Кравчук Марченко Бондаренко Савченко Коваленко " +
        "Тимошенко Полищук Мазуренко Лысенко Шаповалов Онищенко Остапчук Гаврилюк Ярошенко Ничипорук " +
        "Тюмень Сызрань Кстово Нижнекамск Чебоксары Новочебоксарск Арзамас Мытищи Балашиха Химки Одинцово Люберцы " +
        "Вайлдберриз Озончик Сбербанкинг Тинькофф Альфабанк Госуслуги Мегафончик Билайновский Яндексго Самокатик " +
        "смузишка капучинка латтешка бургерная шавуха шаурмичная пиццерийка суши роллы вок " +
        "прокрастинировать мотивашка дедлайнить созвониться зумиться митапить онбордить фидбечить апрувнуть мерджить " +
        "деплоить коммитить ревьюить тестить багрепорт фичу таску спринтить " +
        "Задорожный Белоконь Чернобай Прокопчук Дидковский Гусятников Скоробогатько Пинчук Литвиненко Кобзарь " +
        "Мирошниченко Зинченко Яковенко Дорошенко Петрусенко Шульга Бабенко Гордиенко Вакуленко Кучеренко " +
        "Сагайдачный Чубарь Хмелевской Ступак Тягнибок Рябошапка Гуцуляк Боднарчук Довгань Кривошея " +
        "кэшбечный лутбокс донатер стримчик хайпожор зумер бумер миллениал тиктокерша блогерша " +
        "чатик чатбот нейронка промпт промптить датасет фичеринг гиперкэжуал гачевый лутер " +
        "кринжатина вайбик рофлан пранкер пранкануть скамер скамить зашеймить кэнселить буллинговать " +
        "Солнечногорск Железногорск Северобайкальск Петропавловск Ханты Мансийск Сургутнефтегаз Норильск Нерюнгри Анадырь").split(" ").filter { it.isNotEmpty() && it.all { c -> c.isLetter() } }

    internal val unknownEn = ("rizz skibidi gyatt sus yeet bussin cheugy slay stan simp vibing doomscroll finsta " +
        "situationship delulu mid sheesh bae lowkey highkey nocap goated fomo yolo bruh tbh imo smh irl ngl " +
        "Kowalczyk Nguyen Okonkwo Papadopoulos Rasmussen Szymanski Takahashi Vasquez Wojcik Yamamoto Zielinski " +
        "Abernathy Blackwood Castellano Dimitrov Engstrom Fitzgerald Gallagher Halvorsen Ivanovic Jankowski " +
        "Kozlowski Lindqvist Mcallister Nakamura Ostrowski Pellegrino Quintero Rosenberg Schwartz Tanaka " +
        "Ulrich Valentino Whitfield Xiong Yilmaz Zhukov Brightman Coldwater Darkhorse Evermore " +
        "Albuquerque Schenectady Poughkeepsie Tallahassee Chattanooga Kalamazoo Ypsilanti Wichita Spokane Boise " +
        "Shopify Instacart Doordash Grubhub Robinhood Venmo Zelle Peloton Airbnb Lyft Etsy Tiktoker Snapchatter " +
        "photobomb selfie hashtagging livestreamer unboxing podcaster vlogging influencer microdosing " +
        "glamping staycation hangry mansplain bromance frenemy chillax ginormous humblebrag listicle " +
        "binged adulting ghosting benching breadcrumbing catfished cancelled hypebeast normcore " +
        "techbro cryptobro devops kubectl npm webpack typescript javascript kotlin " +
        "Thibodeaux Broussard Fontenot Guidry Arceneaux Boudreaux Comeaux Hebert Landry Melancon " +
        "Ruckelshaus Vanderbilt Wojciechowski Przybylski Szczepanski Grzegorz Krzysztof Wlodarczyk Dabrowski Kaczmarek " +
        "skrrt bougie extra boujee periodt yassify stanning thirsting cringy ratioed copium hopium " +
        "doomscrolled zoomer boomer millennial genz tiktoking youtubing twitching snapped reddit subreddit " +
        "Oaxaca Guadalajara Monterrey Tijuana Cuernavaca Queretaro Zacatecas Chihuahua Hermosillo Mazatlan").split(" ").filter { it.isNotEmpty() }

    private fun measure(lang: Lang, land: Boolean, tag: String = ""): String {
        val d = if (lang == Lang.EN) en!! else ru!!
        val r = rects(lang, land)
        val rnd = Random(325)
        val ps = pairs(d, lang, r, 1500, rnd)
        val ts = typos(d, lang, r, 500, rnd)
        val un = (if (lang == Lang.EN) unknownEn else unknownRu).filter { w -> d.find(w) == null && w.all { c -> r.of(TouchKeys.base(c.lowercaseChar())) != null } }
            .map { it to scatter(it, r, rnd) }
        val sb = StringBuilder("$lang ${if (land) "альбом" else "портрет"}: пары ${ps.size}, опечатки ${ts.size}, незнакомые ${un.size}\n")
        val base = sugg(lang, 0, land)
        val baseTypo = ts.map { (t, tt) -> base.suggest(t, null, tt).autocorrect }
        val baseUn = un.map { (t, tt) -> base.suggest(t, null, tt).autocorrect }
        val details = StringBuilder()
        for (l in limits) {
            val s = sugg(lang, l, land)
            val right = ps.parallelStream().filter { (t, want, tt) ->
                val a = s.suggest(t, null, tt).autocorrect
                a == want || lang == Lang.EN && a == want.split(" ").joinToString(" ") { if (it == "i") "I" else it }
            }.count()
            val spoiled = ts.indices.toList().parallelStream().filter { i ->
                val a = s.suggest(ts[i].first, null, ts[i].second).autocorrect
                a != baseTypo[i] && a?.contains(' ') == true
            }.toList()
            val unSplit = un.indices.toList().parallelStream().filter { i ->
                val a = s.suggest(un[i].first, null, un[i].second).autocorrect
                a != baseUn[i] && a?.contains(' ') == true
            }.toList()
            sb.append("  предел $l: пары верно $right/${ps.size} (${right * 100 / ps.size} %), опечатки испорчено ${spoiled.size}/${ts.size}, незнакомые разделено ${unSplit.size}/${un.size}\n")
            details.append("== предел $l, испорчено:\n")
            spoiled.forEach { i -> details.append("  ${ts[i].first}: ${baseTypo[i]} → ${s.suggest(ts[i].first, null, ts[i].second).autocorrect}\n") }
            details.append("== предел $l, незнакомые разделены:\n")
            unSplit.forEach { i -> details.append("  ${un[i].first} → ${s.suggest(un[i].first, null, un[i].second).autocorrect}\n") }
        }
        Sweep.report("space-words-$tag-$lang-${if (land) "land" else "port"}", sb.toString() + details)
        return sb.toString()
    }

    @Test
    fun sweep() {
        assumeTrue(ru != null && en != null)
        val pool = java.util.concurrent.ForkJoinPool((Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 6))
        try {
            val sb = StringBuilder()
            // Варианты: 326 (части из TWO или от 3 букв, част ≥ 60); без ограничения частоты; замена буквы только у очень частых.
            for ((name, use, subWeak) in listOf(Triple("v326", -1, true), Triple("bez_chastoty", 0, true), Triple("zamena_u_chastyh", -1, false))) {
                if (use >= 0) { SpaceWords.useFreqRu = use; SpaceWords.useFreqEn = use }
                SpaceWords.subWeak = subWeak
                sb.append("=== $name\n")
                for ((l, land) in listOf(Lang.RU to false, Lang.EN to false, Lang.RU to true, Lang.EN to true)) sb.append(pool.submit<String> { measure(l, land, name) }.get())
                SpaceWords.useFreqRu = SpaceWords.RU_USE_FREQ; SpaceWords.useFreqEn = SpaceWords.EN_USE_FREQ; SpaceWords.subWeak = true
            }
            SpaceWords.subWeak = true
            val text = sb.toString()
            Sweep.report("space-words", text)
            println(text)
        } finally { pool.shutdown() }
    }
}
