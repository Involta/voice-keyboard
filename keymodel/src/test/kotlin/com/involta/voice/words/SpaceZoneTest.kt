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
            "• Обе части — слова из словаря, от 2 букв. Пары с редкими словами — только в подсказках.", "машмна → машина",
            "• Свайп влево по клавиатуре отменяет последнее действие, а замену — до неё или после. Свайп вправо возвращает.",
            "• Отменили два раза подряд — слово больше не исправляется. Вернуть: Настройки → Исправления, удалить строку.",
            "Больше итог — выше слово.",
            "Не исправляются слова из «Словаря», имена, сокращения заглавными"))
            assertTrue(line, help.contains(line))
        assertTrue(help.indexOf("Когда слово исправляется") in 0 until help.indexOf("Промах мимо пробела") &&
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
}
