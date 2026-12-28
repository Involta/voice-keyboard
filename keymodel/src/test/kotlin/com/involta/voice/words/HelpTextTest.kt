package com.involta.voice.words

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Справка «Как читать»: одна на окно отладки и лог, числа — из кода. */
class HelpTextTest {
    private val text = HelpText.parts().joinToString("\n") { it.text }

    @Test
    fun simpleSectionsWithActualValues() {
        val heads = HelpText.parts().filter { it.style == HelpText.Style.HEAD }.map { it.text }
        assertEquals(listOf("Таблица слов", "Строки под таблицей", "Касания (таблица)", "Буквы по касаниям", "Когда слово исправляется", "Правила", "Промах мимо пробела", "Отмена", "Цифра вместо буквы", "Откуда пороги"), heads)
        // Сборка 335: новая формула, пределы новой шкалы, точные пороги частоты и множитель.
        assertTrue(text.contains("Итог = сходство + частота + правило."))
        assertTrue(text.contains("Сходство — насколько слово похоже на то, что вы набрали."))
        assertTrue(text.contains("Сходство = 100 − касания."))
        assertTrue(text.contains("(от 0 до 255) × 0,06"))
        assertTrue(text.contains("Слово до 6 букв: сходство от 76, итог от 82."))
        assertTrue(text.contains("Слово от 7 букв: сходство от 54, итог от 60."))
        for (n in listOf("100 (+6)", "50 (+3)", "75 (+4,5)", "125 (+7,5)", "140 (+8,4)", "60 (+3,6)")) assertTrue(n, text.contains(n))
        for (c in listOf("Зелёные ✓", "Жёлтые ✓", "Красные ✕")) assertTrue(c, text.contains(c))
        assertTrue(text.contains("Пропущенная или лишняя буква — ${TouchKeys.EDIT}, лишняя далёкая клавиша — ${TouchKeys.FAR_EXTRA}, две буквы местами — ${TouchKeys.SWAP}"))
        assertTrue(!text.contains("связь"))
        assertTrue(text.contains("подобраны вручную"))
        assertTrue(text.contains("По пробелу, переносу строки и знакам . , ! ? ; : ) ( [ ] { }"))
        assertTrue(text.contains("и цифры. При отправке («Отправить», «Готово») слово не исправляется."))
        assertTrue(text.contains("замена, которую вы принимали, — до +${Learned.MAX_BONUS}."))
        // Окно сборки 335: зелёная строка — только замена, до 5 слов, одного итога мало.
        for (s in listOf("Зелёная строка — слово, которое поставит пробел. Если зелёной нет, слово остаётся как набрано.", "до ${Explanation.MAX_CANDIDATES} слов",
            "Одного итога мало: и сходство, и итог")) assertTrue(s, text.contains(s))
        for (gone in listOf("Редкое уступает", "Два слова слитно", "Не резать на редкие части", "Первая строка, зелёная", "почему нет", "«ставим»")) assertTrue(gone, !text.contains(gone))
        // Мелкие правила ушли из справки — они видны у конкретного слова.
        for (gone in listOf("конец −", "Без касания", "итог ≥", "Цена", "−цена")) assertTrue(gone, !text.contains(gone))
    }

    /** Каждое название проверки из кода объяснено в справке, лишних нет; правила названы так же, как в окне. */
    @Test
    fun checkNamesAreTheWindowNames() {
        val dir = java.io.File("src/main/kotlin/com/involta/voice/words")
        val code = listOf("Suggester.kt", "DebugTable.kt", "Explanation.kt").joinToString("\n") { java.io.File(dir, it).readText() }
        val names = HelpText.CHECKS.map { it.first }
        assertEquals(names.distinct(), names)
        val direct = Regex("(?:\\b(?:ok|no|note|Lost)\\(|\\bname = |-> )\"([А-Я][а-я]+(?: [а-я]+)?)\"").findAll(code).map { it.groupValues[1] }.toSet()
        assertTrue(direct.size > 15)
        assertEquals(emptySet<String>(), direct - names.toSet())
        for (n in names) assertTrue(n, code.contains("\"$n\"") && text.contains("• $n — "))
        val rules = HelpText.parts().map { it.text }.let { it.subList(it.indexOf("Правила") + 2, it.indexOf("Промах мимо пробела")) }
        for (r in rules) assertTrue(r, names.any { r.startsWith("• $it") })
    }

    @Test
    fun smallRulesShowInTheWordChecks() {
        val s = Suggester(buildTestDict(mapOf("работаю" to 78, "работа" to 142)))
        val x = s.explain("работаб", null)
        assertEquals("работаю", x.decision.autocorrect)
        assertTrue(x.decision.checks.any { it.short == "конец −${Suggester.LAST_NEIGHBOUR}" })
    }

    @Test
    fun exampleLineAddsUp() {
        val x = Suggester(buildTestDict(mapOf("привет" to 81))).explain("привеь", null, "привеь".map { touchOn(it) })
        val r = DebugTable.rows(x.table!!, x.decision.autocorrect).first()
        val ex = HelpText.parts(x).single { it.style == HelpText.Style.EXAMPLE && it.text.startsWith("привет:") }
        assertEquals("привет:  ${r.option.accuracy} + 5 = ${r.total}", ex.text)
    }
}

class HelpExampleTest {
    @Test
    fun exampleNumbersComeFromTheAlgorithm() {
        // Тот же расчёт, что у автозамены: касание в зазоре «й»–«ц» на раскладке примера.
        val rects = KeyRects.of(HelpExample.layout.widthDp, HelpExample.layout.digitsRow)
        val touches = HelpExample.TYPED.mapIndexed { i, c ->
            if (i == HelpExample.NUMBER - 1) HelpExample.touch() else null
        }
        val all = TouchKeys(HelpExample.TYPED, touches.map { it ?: Touch(0f, 0f) }, rects)
        val list = all.lists[HelpExample.NUMBER - 1]
        assertEquals(HelpExample.keys, list)
        assertEquals("Строка в отладке: 7 → " + list.joinToString(" · ") { "${it.key} ${it.dp}" }, HelpExample.debugLine())
        // Точка в зазоре, ближе к «ц»; «ц» — попадание, «й» рядом, остальные — соседи до 40 dp.
        assertEquals('ц', list[0].key)
        assertEquals('й', list[1].key)
        assertTrue(list[0].dp < list[1].dp)
        assertTrue(list.all { it.dp <= TouchKeys.REACH_DP })
        assertEquals(setOf('ц', 'й', 'у', 'ф', 'ы'), list.map { it.key }.toSet())
        // Числа в пояснении — те же.
        assertTrue(HelpExample.explanation().contains("«ц» (${list[0].dp} dp)"))
        assertTrue(HelpExample.explanation().contains("«й» почти так же близко (${list[1].dp} dp)"))
        // Справка показывает пример после описания раздела.
        val parts = HelpText.parts()
        val pic = parts.indexOfFirst { it.style == HelpText.Style.PICTURE }
        assertTrue(pic > parts.indexOfFirst { it.text == "Буквы по касаниям" })
        assertEquals(HelpExample.debugLine(), parts[pic + 2].text)
        // Красные линии — до ближайшего края каждой клавиши, длина = dp.
        val (x, y) = HelpExample.point
        for (m in HelpExample.marks()) assertEquals(m.dp.toFloat(), Math.hypot((m.edgeX - x).toDouble(), (m.edgeY - y).toDouble()).toFloat(), 0.5f)
    }
}

class FarExtraTest {
    @Test
    fun farExtraLetterCostsMore() {
        // «ц» в «пятнца» — не рядом ни с «н», ни с «а»: убрать её дороже, чем вставить «и».
        val t = TouchKeys("пятнца")
        assertTrue(t.farExtra(4))
        assertEquals(TouchKeys.FAR_EXTRA, t.extra(4))
        assertEquals(TouchKeys.FAR_EXTRA, Edits.describe("пятнца", "пятна").cost)
        assertEquals("−ц далёкая лишняя +${TouchKeys.FAR_EXTRA - TouchKeys.EDIT}", Edits.describe("пятнца", "пятна").label)
        // Повтор (двойное нажатие) и соседняя клавиша соседней буквы — обычная цена.
        assertEquals(TouchKeys.EDIT, TouchKeys("приввет").extra(4))
        assertEquals(TouchKeys.EDIT, TouchKeys("работаа").extra(6))
        // «к» в «привект» — соседняя клавиша «е»: задел соседнюю.
        assertEquals(TouchKeys.EDIT, TouchKeys("привект").extra(5))
    }

    @Test
    fun farExtraIsShownInTheChecks() {
        val s = Suggester(buildTestDict(mapOf("пятна" to 114, "пятница" to 93)))
        val x = s.explain("пятнца", null)
        assertEquals("пятница", x.decision.autocorrect)
        assertTrue(x.decision.checks.any { it.short == "«пятна» далёкая лишняя +${TouchKeys.FAR_EXTRA - TouchKeys.EDIT}" })
        // Короткое слово с далёкой лишней буквой больше не исправляется: одна правка уже дороже порога.
        val d = Suggester(buildTestDict(mapOf("дома" to 150)))
        assertTrue(TouchKeys.FAR_EXTRA > Suggester.AUTO_DP)
        assertEquals(null, d.suggest("доцма", null).autocorrect)
    }
}
