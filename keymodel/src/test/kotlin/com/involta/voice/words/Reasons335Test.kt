package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * «Без объяснения — ошибка» (сборка 335): на всём наборе [Debug335Set] первая строка таблицы — то, что вставит
 * пробел, сумма сходится, порядок по итогу, повторов нет, у каждого слова с итогом (без правила) не ниже
 * первого есть строка с причиной.
 */
class Reasons335Test {
    /** Что не так в таблице и строках [x]; пусто — всё верно. */
    private fun problems(x: Explanation): List<String> {
        val out = ArrayList<String>()
        val rows = DebugTable.rows(x.table!!, x.decision.autocorrect)
        val why = x.decision.why
        val first = rows.first()
        if (first.option.word != (x.decision.autocorrect ?: x.typed)) out.add("первая строка «${first.option.word}»")
        if (x.decision.autocorrect != null && x.table!!.options.none { it.word == first.option.word }) out.add("победителя нет среди слов")
        for (r in DebugTable.candidates(x)) {
            fun n(s: String) = s.replace("+", "").replace('−', '-').ifEmpty { "0" }.toInt()
            if (n(r.accuracy) + n(r.freq) + n(r.rule) != n(r.total)) out.add("сумма не сходится: $r")
        }
        if (rows.map { it.total } != rows.map { it.total }.sortedDescending() || rows.drop(1).any { it.total >= first.total }) out.add("порядок: ${rows.map { it.total }}")
        if (rows.map { it.option.word.lowercase() }.distinct().size != rows.size) out.add("повторы")
        for (r in rows.drop(1)) if (r.option.total >= first.option.total && why.none { it.text.contains("«${r.option.word}»") }) out.add("нет причины у «${r.option.word}»")
        // Деление, где все набранные буквы на месте, — без промахов: точность 100.
        for (r in rows) if (r.option.word.contains(' ') && r.option.word.replace(" ", "").equals(x.typed, ignoreCase = true) && r.option.accuracy != 100)
            out.add("«${r.option.word}»: все буквы на месте, а точность ${r.option.accuracy}")
        // Две буквы без замены: причина есть и у лучшего по итогу слова.
        if (x.typed.length == 2 && x.typed.all { it.isLetter() } && x.decision.autocorrect == null && !x.table!!.typedKnown && rows.size > 1 &&
            why.none { it.text.contains("«${rows[1].option.word}»") }) out.add("нет причины у лучшего «${rows[1].option.word}»")
        if (why.any { it.text.contains(Suggester.UNEXPLAINED) }) out.add("причина не описана")
        if (why.isEmpty()) out.add("нет строк")
        if (x.decision.autocorrect == null && why.none { !it.ok }) out.add("нет красной строки")
        if (x.decision.autocorrect != null && why.any { !it.ok }) out.add("красная строка при замене")
        // «Почему нет» в экспорте: есть у каждой строки, у первой — «ставим» или «набрано», и помещается.
        val cells = DebugTable.candidates(x)
        if (cells.size > Explanation.MAX_CANDIDATES) out.add("строк ${cells.size}")
        if (cells.first().why != if (x.decision.autocorrect == null) DebugTable.TYPED else DebugTable.PUT) out.add("первая: «${cells.first().why}»")
        for (r in cells.drop(1)) if (r.why.isEmpty() || r.why in listOf(DebugTable.NONE, DebugTable.PUT, DebugTable.TYPED, DebugTable.OFF_HERE, Suggester.UNEXPLAINED)) out.add("«${r.word}»: почему нет — «${r.why}»")
        for (r in cells) if (r.why.length > 26) out.add("длинно: ${r.why}")
        for (r in cells) Regex("(\\d+), нужно от (\\d+)").find(r.why)?.destructured?.let { (a, b) -> if (a.toInt() >= b.toInt()) out.add("порог не виден: ${r.why}") }
        // Замены нет, а итог слова прошёл порог — под таблицей сказано, что его остановило.
        if (x.decision.autocorrect == null) {
            val min = 100 - if (x.typed.length >= Suggester.LONG_WORD) Suggester.AUTO_SCORE_LONG else Suggester.AUTO_SCORE
            val whole = why.any { !it.ok && it.name in listOf("Отмены", "Словарь", "Переписка", "Имя", "Заглавные", "Символы", "Цифра", "Частота", "Редкое слово") }
            if (!whole) for (r in cells.drop(1)) if (r.total.toInt() >= min && why.none { it.text.contains("«${r.word}»") }) out.add("итог ${r.total}, а строки нет: «${r.word}» (${r.why})")
        }
        // «Сходство» и «Итог» — числа из строки этого слова в таблице.
        for (c in why) if (c.name == "Сходство") Regex("^«(.+?)»: (\\d+), нужно от").find(c.text)?.destructured?.let { (w, n) ->
            cells.firstOrNull { it.word.equals(w, ignoreCase = true) }?.let { if (it.accuracy != n) out.add("сходство ${it.accuracy}, а в строке $n: ${c.text}") }
        }
        for (c in why) if (c.name.isEmpty() || c.name.length > 12) out.add("название «${c.name}»: ${c.text}")
        // Закреплённые слова видны.
        for (o in x.table!!.options) if (o.pinned && cells.none { it.word.equals(o.word, ignoreCase = true) }) out.add("нет закреплённого «${o.word}»")
        if (why.any { it.text.contains("отменяли") }) out.add("«отменяли» без отмен")
        // Число, которое не прошло порог, не выглядит прошедшим.
        for (c in why) if (!c.ok) Regex("(?:частота (?:частей )?|» )\\+?([\\d,]+), нужно от \\+([\\d,]+)").findAll(c.text).forEach { m ->
            val (a, b) = m.destructured.toList().map { it.replace(',', '.').toDouble() }
            if (a >= b) out.add("порог не виден: ${c.text}")
        }
        return out
    }

    private fun show(x: Explanation) = "«${x.typed}» → ${x.decision.autocorrect ?: "—"}\n" +
        DebugTable.candidates(x).joinToString("\n") { "    ${it.word} | ${it.accuracy} | ${it.freq} | ${it.rule} | ${it.total} | ${it.why}" } + "\n" +
        x.decision.why.joinToString("\n") { "  ${if (!it.ok) "✕" else if (it.rule) "!" else "✓"} ${it.name} | ${it.text}" }

    @Test
    fun everyWordIsExplained() {
        assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val bad = ArrayList<String>()
        val dump = StringBuilder()
        for (c in Debug335Set.cases) {
            val x = Debug335Set.suggester(c.lang, c.shift == "альбом").explain(c.typed, null, c.touches)
            val p = problems(x)
            if (p.isNotEmpty()) bad.add("${c.shift}: ${p.joinToString("; ")}\n${show(x)}")
            dump.append("[${c.shift}] ").append(show(x)).append("\n\n")
        }
        System.getenv("VOICELAB_SHOW335")?.let { File(it).writeText(dump.toString()) }
        println("слов с касаниями ${Debug335Set.cases.size}, ошибок ${bad.size}")
        assertTrue("ошибок ${bad.size} из ${Debug335Set.cases.size}\n" + bad.take(25).joinToString("\n\n"), bad.isEmpty())
    }

    /** «given back», «then what»: буквы на месте — точность 100, правило не нужно. */
    @Test
    fun keptLettersCostNothing() {
        assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val list = listOf(Lang.EN to "givenback", Lang.EN to "thenwhat", Lang.RU to "былидома", Lang.RU to "домтвой", Lang.RU to "будутждать", Lang.RU to "приветкак")
        for ((lang, w) in list) for (shift in Debug335Set.SHIFTS) {
            val x = Debug335Set.suggester(lang, shift == "альбом").explain(w, null, Debug335Set.touches(w, lang, shift))
            if (shift == "середина") println(show(x))
            assertTrue("${problems(x)}\n${show(x)}", problems(x).isEmpty())
            val first = DebugTable.candidates(x).first()
            if (first.word.replace(" ", "") == w) assertTrue(show(x), first.accuracy == "100" && first.rule == "")
        }
    }

    /** «Словарь», его начало, две отмены, выученная замена, слово, оставленное без исправления. */
    @Test
    fun ownWordsAndUndo() {
        assumeTrue(Debug335Set.ru != null && Debug335Set.en != null)
        val undone = Learned().apply { repeat(2) { undone("конечщно", "конечно") }; keptTyped("конечщно") }
        val onlyPair = Learned().apply { repeat(2) { undone("жтзнь", "жизнь") } }
        val once = Learned().apply { undone("жтзнь", "жизнь") }
        val taught = Learned().apply { picked("жтзнь", "жизнь") }
        val own = Learned().apply { repeat(3) { sent("превет") } }
        val list = listOf(
            Triple(Lang.RU, "конечщно", Debug335Set.suggester(Lang.RU, learned = undone)),
            Triple(Lang.RU, "жтзнь", Debug335Set.suggester(Lang.RU, learned = onlyPair)),
            Triple(Lang.RU, "жтзнь", Debug335Set.suggester(Lang.RU, learned = once)),
            Triple(Lang.RU, "жтзнь", Debug335Set.suggester(Lang.RU, learned = taught)),
            Triple(Lang.RU, "превет", Debug335Set.suggester(Lang.RU, learned = own)),
            Triple(Lang.EN, "acer", Debug335Set.suggester(Lang.EN, user = listOf("acer"))),
            Triple(Lang.EN, "ableto", Debug335Set.suggester(Lang.EN, user = listOf("Ableton"))),
        ).map { (lang, w, s) -> s.explain(w, null, Debug335Set.touches(w, lang, "середина")) }
        System.getenv("VOICELAB_SHOW335")?.let { File("$it.own").writeText(list.joinToString("\n\n") { show(it) }) }
        val bad = list.filter { problems(it).isNotEmpty() }
        assertTrue(bad.joinToString("\n") { "${problems(it)}\n${show(it)}" }, bad.isEmpty())
        fun has(i: Int, s: String) = assertTrue("нет «$s»:\n${show(list[i])}", list[i].decision.why.any { it.text.contains(s) })
        has(0, "вы дважды отменили замену: не менять"); has(0, "вернуть: удалить строку в «Исправлениях»")
        has(1, "вы дважды отменили замену: не менять")
        has(2, "вы отменили эту замену 1 раз")
        has(3, "вы принимали эту замену 3 раза: +6 к частоте")
        has(4, "вы не раз оставили «превет» без исправления: +30 к частоте")
        has(5, "слово из «Словаря»: +30 к частоте"); has(5, "«acer» есть в «Словаре»: не менять")
        has(6, "«ableto» — начало слова «Ableton» из «Словаря»: не менять")
    }
}
