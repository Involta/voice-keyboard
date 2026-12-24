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
import java.util.Random

/** Сборка 331: нижняя половина букв над пробелом — промах мимо пробела ([SpaceZone]). */
class SpaceZoneTest {
    private fun load(f: File?) = f?.takeIf { it.isFile }?.let { RandomAccessFile(it, "r").use { r -> WordDict(r.channel.map(FileChannel.MapMode.READ_ONLY, 0, r.length())) } }
    private val ru: WordDict? by lazy { load(lockedDict("main_ru.dict")) }
    private val en: WordDict? by lazy { load(lockedDict("main_en_us.dict")) }

    private fun rects(lang: Lang, dp: Int? = null): KeyRects {
        val b = if (lang == Lang.EN) KeyRects.PHONE_EN else KeyRects.PHONE
        return if (dp == null) b else KeyRects(b.keys, b.space, lang, b.tuning.copy(ruSpaceZoneDp = dp, enSpaceZoneDp = dp))
    }
    private fun sugg(lang: Lang, r: KeyRects = rects(lang)) = Suggester(if (lang == Lang.EN) en!! else ru!!, keys = { r }, lang = lang)

    /** Касание буквы [c]: [v] — доля полувысоты вниз (+) или вверх (−) от середины; [toward] — в середину соседней клавиши. */
    private fun t(c: Char, r: KeyRects, v: Float = 0f, toward: Char? = null): Touch {
        val k = r.of(TouchKeys.base(c))!!
        if (toward != null) { val o = r.of(toward)!!; return Touch(0f, 0f, KeyHit(k.left, k.top, k.right, k.bottom, o.centerX, o.centerY)) }
        return touchOn(c, 0f, (k.bottom - k.top) / 2f * v, r)
    }

    @Test
    fun zoneFromGeometry() {
        for ((lang, letters) in listOf(Lang.RU to SpaceZone.RU_LETTERS, Lang.EN to SpaceZone.EN_LETTERS)) for (land in listOf(false, true)) {
            val r = if (land) (if (lang == Lang.EN) KeyRects.LAND_EN else KeyRects.LAND) else rects(lang)
            val bar = r.space!!
            for (c in letters) {
                val k = r.of(c)!!
                assertEquals(SpaceZone.Where.LOWER, SpaceZone.of(r, k.centerX, k.centerY).second)
                assertEquals(SpaceZone.Where.LOWER, SpaceZone.of(r, k.centerX, k.bottom).second)
                assertEquals(SpaceZone.Where.LOWER, SpaceZone.of(r, k.centerX, (k.bottom + bar.top) / 2).second)
                assertEquals(SpaceZone.Where.UPPER, SpaceZone.of(r, k.centerX, k.centerY - 1f).second)
                assertEquals(if (lang == Lang.EN) SpaceZone.EN_DP else SpaceZone.RU_DP, SpaceZone.of(r, k.centerX, k.bottom - 1f).first)
            }
            // Прочие буквы нижнего ряда — не зона.
            val other = if (lang == Lang.EN) 'm' else 'я'
            r.of(other)?.let { k -> assertEquals(SpaceZone.Where.NONE, SpaceZone.of(r, k.centerX, k.bottom - 1f).second) }
        }
    }

    @Test
    fun acceptance() {
        assumeTrue(ru != null && en != null)
        val out = StringBuilder()
        fun check(lang: Lang, typed: String, want: String?, touches: List<Touch?>, note: String) {
            val s = sugg(lang)
            val res = s.suggest(typed, null, touches)
            val x = s.explain(typed, null, touches)
            out.append("$typed ($note) → ${res.autocorrect}\n")
            x.decision.checks.filter { it.text.contains("половин") || it.text.contains("пробел") }.forEach { out.append("  ${if (it.ok) "+" else "-"} ${it.text}\n") }
            val ok = if (want == null) res.autocorrect?.contains(' ') != true else res.autocorrect == want
            if (!ok) out.append("  ОШИБКА: нужно ${want ?: "не делить"}\n")
        }
        val r = rects(Lang.RU); val e = rects(Lang.EN)
        // «уакидела»: снимок пользователя (клавиатура 411 dp).
        run {
            val k = KeyRects.of(411f, true, Lang.RU)
            val u = k.of('у')!!; val dx = u.left - 80f; val dy = u.top - 56f
            val pts = listOf(95f to 95f, 138f to 153f, 135f to 92f, 210f to 218f, 310f to 151f, 162f to 83f, 265f to 136f, 138f to 138f)
            val tt = "уакидела".mapIndexed { j, c -> val key = k.of(c)!!; Touch(0f, 0f, KeyHit(key.left, key.top, key.right, key.bottom, pts[j].first + dx, pts[j].second + dy)) }
            val s = Suggester(ru!!, keys = { k }, lang = Lang.RU)
            val res = s.suggest("уакидела", null, tt)
            out.append("уакидела (снимок) → ${res.autocorrect}\n")
            if (res.autocorrect != "как дела") out.append("  ОШИБКА\n")
        }
        check(Lang.RU, "уакидела", "как дела", "уакидела".map { t(it, r) }, "все по центру")
        check(Lang.RU, "уакидела", "как дела", "уакидела".mapIndexed { j, c -> t(c, r, if (j == 3) 0.5f else 0f) }, "«и» — середина нижней половины")
        check(Lang.RU, "уакидела", null, "уакидела".mapIndexed { j, c -> t(c, r, if (j == 3) -0.5f else 0f) }, "«и» — верхняя половина")
        for ((typed, want, i) in listOf(Triple("какидела", "как дела", 3), Triple("какмдела", "как дела", 3), Triple("добрыйсдень", "добрый день", 6))) {
            check(Lang.RU, typed, want, typed.mapIndexed { j, c -> t(c, r, if (j == i) 0.5f else 0f) }, "в зоне")
        }
        check(Lang.RU, "лобрыйсдень", "добрый день", "лобрыйсдень".mapIndexed { j, c -> if (j == 0) t(c, r, toward = 'д') else t(c, r, if (j == 6) 0.5f else 0f) }, "в зоне + соседняя буква")
        check(Lang.EN, "thankvyou", "thank you", "thankvyou".mapIndexed { j, c -> t(c, e, if (j == 5) 0.5f else 0f) }, "в зоне")
        check(Lang.EN, "rhankvyou", "thank you", "rhankvyou".mapIndexed { j, c -> if (j == 0) t(c, e, toward = 't') else t(c, e, if (j == 5) 0.5f else 0f) }, "в зоне + соседняя буква")
        // Обычные опечатки в одну букву — одним словом, касание в зоне.
        for ((typed, want) in listOf("cannit" to "cannot", "qctor" to "actor", "morbing" to "morning", "serbice" to "service", "neber" to "never", "exvuse" to "excuse", "evebing" to "evening")) {
            val j = typed.indices.first { typed[it] != want[it] }
            for (v in listOf(0.5f, 0.95f)) check(Lang.EN, typed, want, typed.mapIndexed { i, c -> t(c, e, if (i == j) v else 0f) }, "буква в зоне $v")
        }
        check(Lang.RU, "домтвой", "дом твой", "домтвой".mapIndexed { j, c -> t(c, r, if (j == 2) 0.83f else 0f) }, "«м» у края")
        check(Lang.EN, "amountsblocks", "amounts blocks", "amountsblocks".map { t(it, e) }, "слитно, «b» по центру")
        check(Lang.RU, "богибелым", "боги белым", "богибелым".map { t(it, r) }, "слитно, «и» по центру")
        for ((typed, want) in listOf("машмна" to "машина", "посочь" to "помочь")) {
            val j = typed.indices.first { typed[it] != want[it] }
            for (v in listOf(0f, 0.5f, 0.95f)) check(Lang.RU, typed, want, typed.mapIndexed { i, c -> t(c, r, if (i == j) v else 0f) }, "буква в зоне $v")
        }
        Sweep.report("space-zone-331-accept", out.toString())
        assertFalse(out.toString(), out.contains("ОШИБКА"))
    }

    /** Сборка 332: промах на всю соседнюю клавишу ряда в паре слов («у» вместо «к» у дальнего края «у»). */
    @Test
    fun neighbourKey332() {
        assumeTrue(ru != null && en != null)
        val out = StringBuilder()
        fun hit(r: KeyRects, c: Char, x: Float, y: Float): Touch { val k = r.of(TouchKeys.base(c))!!; return Touch(0f, 0f, KeyHit(k.left, k.top, k.right, k.bottom, x, y)) }
        fun run(lang: Lang, r: KeyRects, typed: String, want: String?, tt: List<Touch>, note: String) {
            val s = Suggester(if (lang == Lang.EN) en!! else ru!!, keys = { r }, lang = lang)
            val res = s.suggest(typed, null, tt)
            val x = s.explain(typed, null, tt)
            val m = TouchKeys(typed, tt, r)
            val cand = x.candidates.take(4).joinToString { "${it.word} ${it.cost}" }
            out.append("$typed ($note) → ${res.autocorrect}; кандидаты: $cand; до нужной: ${m.lists[0].joinToString { "${it.key}${it.dp}" }}\n")
            val ok = if (want == null) res.autocorrect?.contains(' ') != true else res.autocorrect == want && x.candidates.any { it.word == want }
            if (!ok) out.append("  ОШИБКА: нужно ${want ?: "не делить"}\n")
        }
        // Снимок пользователя (dp от верхнего левого угла клавиатуры 411 dp; «у» — клавиша с левым краем 80, верхом 56 на снимке 331).
        val k = KeyRects.of(411f, true, Lang.RU)
        val u = k.of('у')!!; val dx = u.left - 80f; val dy = u.top - 56f
        val shot = listOf(93f to 85f, 124f to 136f, 130f to 72f, 207f to 212f, 316f to 155f, 174f to 72f, 279f to 159f, 122f to 147f)
        run(Lang.RU, k, "уакидела", "как дела", "уакидела".mapIndexed { j, c -> hit(k, c, shot[j].first + dx, shot[j].second + dy) }, "снимок")
        val i = k.of('и')!!; val h = i.bottom - i.top
        for ((un, ux) in listOf("«у» у левого края" to u.left + 1f, "«у» в середине" to u.centerX, "«у» у правого края" to u.right - 1f))
            for ((iname, iy) in listOf("«и» середина низа" to i.centerY + h / 4, "«и» у края" to i.bottom - 1f, "«и» в верхней половине" to i.centerY - h / 4)) {
                val tt = "уакидела".mapIndexed { j, c -> when (j) { 0 -> hit(k, c, ux, u.centerY); 3 -> hit(k, c, i.centerX, iy); else -> k.of(TouchKeys.base(c))!!.let { r -> hit(k, c, r.centerX, r.centerY) } } }
                run(Lang.RU, k, "уакидела", if (iname.contains("верхней")) null else "как дела", tt, "$un, $iname")
            }
        // Английский: «r» вместо «t» у дальнего края «r», «v» в нижней половине.
        val e = KeyRects.of(411f, true, Lang.EN)
        val rk = e.of('r')!!; val v = e.of('v')!!
        val et = "rhankvyou".mapIndexed { j, c -> when (j) { 0 -> hit(e, c, rk.left + 1f, rk.centerY); 5 -> hit(e, c, v.centerX, v.centerY + (v.bottom - v.top) / 4); else -> e.of(c)!!.let { r -> hit(e, c, r.centerX, r.centerY) } } }
        run(Lang.EN, e, "rhankvyou", "thank you", et, "«r» у левого края, «v» середина низа")
        Sweep.report("neighbour-332", out.toString())
        assertFalse(out.toString(), out.contains("ОШИБКА"))
    }

    /** Сборка 333: «␣» в строке «Буквы по касаниям, dp» — по порядку dp вместе с буквами. */
    @Test
    fun spaceInLettersByDp333() {
        assumeTrue(ru != null && en != null)
        val out = StringBuilder()
        fun line(lang: Lang, typed: String, j: Int, v: Float, space: Boolean) {
            val r = rects(lang)
            val tt = typed.mapIndexed { i, c -> t(c, r, if (i == j) v else 0f) }
            val keys = sugg(lang).explain(typed, null, tt).letters[j].keys
            out.append("$typed ${j + 1}: ${keys.joinToString(" · ") { "${it.key} ${it.dp}" }}\n")
            // Буквы — в прежнем порядке (как в модели), пробела нет вне зоны.
            assertEquals(TouchKeys(typed, tt, r).lists[j], keys.filter { it.key != SpaceFix.MARK })
            val at = keys.indexOfFirst { it.key == SpaceFix.MARK }
            assertEquals(space, at >= 0)
            if (at < 0) return
            val d = keys[at].dp
            // До пробела — не дороже (при равной цене буква раньше), после — дороже.
            assertTrue(keys.take(at).all { it.dp <= d } && keys.drop(at + 1).all { it.dp > d })
            assertEquals(typed[j], keys[0].key)
        }
        line(Lang.RU, "какидела", 3, 0f, true)
        line(Lang.RU, "какидела", 3, 0.9f, true)
        line(Lang.EN, "thankvyou", 5, 0f, true)
        line(Lang.EN, "thankvyou", 5, 0.9f, true)
        line(Lang.RU, "какидела", 3, -0.5f, false)
        line(Lang.EN, "thankvyou", 5, -0.5f, false)
        // Равная цена: буква с той же ценой, что пробел, — раньше него (порядок вставки).
        val list = listOf(KeyCost('и', 0), KeyCost('т', 10), KeyCost('м', 24))
        val at = list.indexOfFirst { it.dp > 10 }
        assertEquals(listOf('и', 'т', SpaceFix.MARK, 'м'), (list.take(at) + KeyCost(SpaceFix.MARK, 10) + list.drop(at)).map { it.key })
        Sweep.report("letters-333", out.toString())
    }

    /** Сборка 334: справка про промах мимо пробела (примеры дают то, что написано), строка «правило», жирный «␣». */
    @Test
    fun help334() {
        assumeTrue(ru != null)
        val help = HelpText.parts().joinToString("\n") { it.text }
        for (line in listOf("␣ — пробел. Он появляется в списке, если палец попал в нижнюю половину буквы над пробелом. Его число всегда 10, это не расстояние.",
            "Это буквы ч с м и т ь, в английской раскладке z x c v b n. Верхняя половина — всегда буква.",
            "• Буква вместо пробела: приветмкак → привет как.", "• Пробел пропущен, буква нужна: домтвой → дом твой.",
            "• Одна буква в паре может быть соседней клавишей того же ряда: уакидела → как дела.",
            "• Обе части — слова из словаря, от 2 букв. Редкие слова — только в подсказках.", "машмна → машина",
            "• Свайп влево по клавиатуре отменяет замену, до неё или сразу после.",
            "• Отменили два раза подряд — слово больше не исправляется. Вернуть: Настройки → Исправления, удалить строку.",
            "Больше итог — лучше. Исключение: пара слов при промахе мимо пробела может победить и с меньшим итогом.",
            "Никогда не исправляет: слова из вашего словаря и из словаря терминов, имена и названия"))
            assertTrue(line, help.contains(line))
        assertTrue(help.indexOf("Когда клавиатура исправляет слово") < help.indexOf("Промах мимо пробела") &&
            help.indexOf("Промах мимо пробела") < help.indexOf("Отмена") && help.indexOf("Отмена") < help.indexOf("Цифра вместо буквы"))
        // Примеры справки — касание в нижней половине буквы над пробелом (середина нижней половины).
        val r = rects(Lang.RU)
        val s = sugg(Lang.RU)
        fun at(typed: String, j: Int) = typed.mapIndexed { i, c -> t(c, r, if (i == j) 0.5f else 0f) }
        for ((typed, want, j) in listOf(Triple("приветмкак", "привет как", 6), Triple("домтвой", "дом твой", 2),
            Triple("уакидела", "как дела", 3), Triple("машмна", "машина", 3)))
            assertEquals(typed, want, s.suggest(typed, null, at(typed, j)).autocorrect)
        // Строка «правило»: в зоне — «нижняя половина буквы», замена — «соседняя клавиша», без «≤ dp».
        val kak = s.explain("уакидела", null, at("уакидела", 3))
        assertTrue(kak.decision.rule, kak.decision.rule.contains("нижняя половина буквы") && kak.decision.rule.contains("одна буква — соседняя клавиша") && !kak.decision.rule.contains("≤"))
        val pr = s.explain("приветмкак", null, at("приветмкак", 6))
        assertTrue(pr.decision.rule, pr.decision.rule.contains("нижняя половина буквы") && !pr.decision.rule.contains("dp"))
        // Жирная: пробел вместо «и» — «␣ 10»; «дом твой» — буква «м».
        val kakChosen = DebugTable.touches(kak).map { it.chosen }
        assertEquals("−", kakChosen[3])
        assertEquals(SpaceFix.MARK, DebugTable.bold(kak.letters[3], kakChosen[3])!!.key)
        assertEquals(10, DebugTable.bold(kak.letters[3], kakChosen[3])!!.dp)
        assertEquals('к', DebugTable.bold(kak.letters[0], kakChosen[0])!!.key)
        val dom = s.explain("домтвой", null, at("домтвой", 2))
        val domChosen = DebugTable.touches(dom).map { it.chosen }
        assertEquals('м', DebugTable.bold(dom.letters[2], domChosen[2])!!.key)
    }

    // ---- короткий замер 330 → 331 ----

    private fun strong(d: WordDict, lang: Lang, r: KeyRects): List<String> = Sweep.words(d, lang)
        .filter { w -> w.length in 2..7 && w.all { it.isLetter() } && r.letters.containsAll(w.map { TouchKeys.base(it) }) }
        .filter { w ->
            val f = d.spellings(w).filter { it.word == w && it.freq >= 0 && !it.notAWord && !it.offensive }.maxOfOrNull { it.freq } ?: return@filter false
            if (lang == Lang.EN) EnSplit.strong(w, f) else RuSplit.strong(w, f)
        }

    private fun gauss(rnd: Random, sd: Float) = (rnd.nextGaussian() * sd).toFloat()
    private fun scatter(w: String, r: KeyRects, rnd: Random) = w.map { c -> touchOn(c, gauss(rnd, 3.5f), gauss(rnd, 3.5f), r) }

    private fun measure(lang: Lang): String {
        val d = if (lang == Lang.EN) en!! else ru!!
        val r = rects(lang)
        val rnd = Random(331)
        val zone = if (lang == Lang.EN) SpaceZone.EN_LETTERS else SpaceZone.RU_LETTERS
        val pool = strong(d, lang, r)
        // Пары частых слов: буква над пробелом в нижней половине (случайно), в половине — ещё промах в середину соседней буквы.
        val pairs = ArrayList<Triple<String, String, List<Touch?>>>()
        while (pairs.size < 300) {
            val a = pool[rnd.nextInt(pool.size)]; val b = pool[rnd.nextInt(pool.size)]
            val l = zone[rnd.nextInt(zone.length)]
            var t = a + l + b
            if (d.find(t) != null || d.find(a + b) != null) continue
            val tt = scatter(t, r, rnd).toMutableList()
            tt[a.length] = t(l, r, rnd.nextFloat() * 0.95f)
            if (rnd.nextBoolean()) {
                val j = rnd.nextInt(t.length).let { if (it == a.length) (it + 1) % t.length else it }
                val own = r.of(TouchKeys.base(t[j]))!!
                val near = r.letters.filter { k -> k != TouchKeys.base(t[j]) && kotlin.math.abs(r.of(k)!!.centerY - own.centerY) < 1f && r.gap(own, r.of(k)!!) <= TouchKeys.ADJACENT_DP }
                if (near.isEmpty()) continue
                val k = near[rnd.nextInt(near.size)]
                t = t.substring(0, j) + k + t.substring(j + 1)
                if (d.find(t) != null) continue
                tt[j] = t(k, r)
            }
            pairs.add(Triple(t, "$a $b", tt))
        }
        // Опечатки частых слов: соседняя буква (у края нужной), касания с разбросом; буква в зоне — в нижней половине.
        val words = Sweep.words(d, lang).filter { it.length in 4..9 && it.all { c -> c.isLetter() } && r.letters.containsAll(it.map { c -> TouchKeys.base(c) }) }.take(3000)
        val typos = ArrayList<Triple<String, String, List<Touch?>>>()
        while (typos.size < 300) {
            val w = words[rnd.nextInt(words.size)]
            val j = rnd.nextInt(w.length)
            val own = r.of(TouchKeys.base(w[j])) ?: continue
            val near = r.letters.filter { k -> k != TouchKeys.base(w[j]) && r.gap(own, r.of(k)!!) <= TouchKeys.ADJACENT_DP }
            if (near.isEmpty()) continue
            val k = near[rnd.nextInt(near.size)]
            val t = w.substring(0, j) + k + w.substring(j + 1)
            if (d.find(t) != null) continue
            val tt = scatter(t, r, rnd).toMutableList()
            tt[j] = if (k in zone) t(k, r, 0.2f + rnd.nextFloat() * 0.75f) else t(k, r)
            typos.add(Triple(t, w, tt))
        }
        val unknown = SpaceWordsTest().let { w -> if (lang == Lang.EN) w.unknownEn else w.unknownRu }
            .filter { w -> d.find(w) == null && w.all { c -> r.of(TouchKeys.base(c.lowercaseChar())) != null } }.map { it to scatter(it, r, rnd) }
        val top = Sweep.words(d, lang).filter { it.length in 2..8 && it.all { c -> c.isLetter() } && r.letters.containsAll(it.map { c -> TouchKeys.base(c) }) }
        val joined = (0 until 300).map { top[rnd.nextInt(minOf(top.size, 600))] + top[rnd.nextInt(minOf(top.size, 600))] }
            .distinct().filter { d.find(it) == null }.map { it to it.map { c -> touchOn(c, rects = r) } }

        fun run(on: Boolean, dp: Int? = null): List<List<String?>> {
            SpaceZone.on = on
            try {
                val s = sugg(lang, rects(lang, dp))
                fun all(set: List<Pair<String, List<Touch?>>>) = set.parallelStream().map { (t, tt) -> s.suggest(t, null, tt).autocorrect }.toList()
                return listOf(all(pairs.map { it.first to it.third }), all(typos.map { it.first to it.third }), all(unknown), all(joined))
            } finally { SpaceZone.on = true }
        }
        fun line(name: String, a: List<List<String?>>, base: List<List<String?>>?): String {
            val p = pairs.indices.count { a[0][it] == pairs[it].second }
            // Другое чтение без потерь: все буквы на месте («мнениемвплоть» → «мнением вплоть»).
            val alt = pairs.indices.count { a[0][it] != pairs[it].second && a[0][it]?.replace(" ", "")?.equals(pairs[it].first, ignoreCase = true) == true }
            val ty = typos.indices.count { a[1][it] == typos[it].second }
            val spoiled = if (base == null) "" else ", испорчено из верных в 330 ${typos.indices.count { base[1][it] == typos[it].second && a[1][it] != base[1][it] }}"
            val un = unknown.indices.count { a[2][it]?.contains(' ') == true }
            val jd = if (base == null) "" else ", слитные изменились ${joined.indices.count { a[3][it] != base[3][it] }}/${joined.size}"
            return "  $name: пары в зоне верно $p/${pairs.size} (+ другое чтение без потерь $alt); опечатки верно $ty/${typos.size}$spoiled; незнакомые разделены $un/${unknown.size}$jd\n"
        }
        val before = run(false)
        val sb = StringBuilder("$lang портрет:\n").append(line("330", before, null))
        val det = StringBuilder()
        for (dp in listOf(4, 10, 20)) {
            val a = run(true, dp)
            sb.append(line("331, цена $dp dp", a, before))
            if (dp == (if (lang == Lang.EN) SpaceZone.EN_DP else SpaceZone.RU_DP)) {
                det.append("== $dp dp: опечатки, испорченные против 330:\n")
                typos.indices.filter { before[1][it] == typos[it].second && a[1][it] != before[1][it] }.forEach { det.append("  ${typos[it].first} (${typos[it].second}) → ${a[1][it]}\n") }
                det.append("== незнакомые разделены (в 330):\n"); unknown.indices.filter { a[2][it]?.contains(' ') == true }.forEach { det.append("  ${unknown[it].first} → ${a[2][it]} (${before[2][it]})\n") }
                det.append("== слитные изменились:\n"); joined.indices.filter { a[3][it] != before[3][it] }.forEach { det.append("  ${joined[it].first}: ${before[3][it]} → ${a[3][it]}\n") }
                det.append("== пары: не верно (первые 30):\n"); pairs.indices.filter { a[0][it] != pairs[it].second }.take(30).forEach { det.append("  ${pairs[it].first} → ${a[0][it]} (нужно ${pairs[it].second})\n") }
            }
        }
        Sweep.report("space-zone-331-$lang", sb.toString() + det)
        return sb.toString()
    }

    @Test
    fun sweep331() {
        assumeTrue(ru != null && en != null)
        val text = measure(Lang.RU) + measure(Lang.EN)
        Sweep.report("space-zone-331", text)
        println(text)
    }
}
