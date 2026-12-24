package com.involta.voice.res

import com.involta.voice.words.Learned
import com.involta.voice.words.LearnedExplain
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тексты интерфейса приложения — в res/values/strings.xml, не в коде (сборка 292): в исходниках app
 * не должно быть строковых литералов с кириллицей. Исключения — отладочная панель и лог автозамены
 * (по-русски в коде), служебные логи и строки окна отладки ниже.
 */
class AppStringsTest {
    private val src = File("../app/src/main/kotlin")

    /** Целиком по-русски в коде: отладочная панель, лог автозамены и экран «Исправления» при нём. */
    private val skipFiles = setOf("DebugPanelView.kt", "SuggestLogScreen.kt")

    /** Отдельные литералы: заметки окна отладки (VoiceIme) и слово прогрева словаря форм. */
    private val allowed = setOf(
        "VoiceIme.kt" to "автозамена выключена в настройках",
        "VoiceIme.kt" to "Поле пароля: касания не показываются.",
        "VoiceIme.kt" to "Последнее набранное слово.",
        "VoiceIme.kt" to "Подсказок здесь нет: \$noWords.",
        "VoiceIme.kt" to "подсказок нет: \$noWords",
        "VoiceIme.kt" to "Слово не начато.",
        "VoiceIme.kt" to "Словарь ещё открывается.",
        "VoiceIme.kt" to "пароль, почта или адрес без подсказок",
        "VoiceIme.kt" to "подсказки выключены",
        "VoiceIme.kt" to "подсказок нет: \$why",
        "VoiceIme.kt" to "адресная строка — автозамены нет",
        "RuMorph.kt" to "кнопка",
    )

    private val literal = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val cyrillic = Regex("[А-Яа-яЁё]")
    private val log = Regex("""\bLog\.[vdiwe]\(""")

    @Test
    fun noRussianLiteralsOutsideResources() {
        assertTrue("нет ${src.absolutePath}", src.isDirectory)
        val found = mutableListOf<String>()
        val seen = HashSet<Pair<String, String>>()
        src.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name !in skipFiles }.forEach { f ->
            f.readLines().forEachIndexed { i, line ->
                val t = line.trim()
                if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) return@forEachIndexed
                val code = line.substringBefore(" // ")
                for (m in literal.findAll(code)) {
                    val s = m.groupValues[1]
                    if (!cyrillic.containsMatchIn(s)) continue
                    if (log.containsMatchIn(code.substring(0, m.range.first))) continue
                    if ((f.name to s) in allowed) { seen += f.name to s; continue }
                    found += "${f.name}:${i + 1}: $s"
                }
            }
        }
        assertTrue("русский текст в коде, а не в strings.xml:\n" + found.joinToString("\n"), found.isEmpty())
        // Исключение без литерала — устарело (или проверка перестала находить строки).
        assertTrue("исключения без литерала: ${allowed - seen}", seen == allowed)
    }

    private fun res(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("../app/src/main/res/$dir/strings.xml"))
        val out = LinkedHashMap<String, String>()
        val all = doc.documentElement.childNodes
        for (i in 0 until all.length) {
            val n = all.item(i) as? org.w3c.dom.Element ?: continue
            if (n.getAttribute("translatable") == "false") continue
            out[n.tagName + ":" + n.getAttribute("name")] = n.textContent
        }
        return out
    }

    /** Английский (values, по умолчанию) и русский (values-ru) — одинаковый набор ключей (сборка 293). */
    @Test
    fun englishAndRussianHaveSameKeys() {
        assertEquals(res("values").keys.sorted(), res("values-ru").keys.sorted())
    }

    /** Окно «почему оно здесь» из values-ru — слово в слово как [LearnedExplain.text] до переноса в ресурсы. */
    @Test
    fun learnedRussianMatchesExplain() {
        val ru = res("values-ru")
        fun s(k: String) = ru.getValue("string:$k")
        fun times(n: Int) = LearnedExplain.times(n) // формы plurals learned_times / learned_times_more — те же
        fun item(typed: String, word: String = "", count: Int = 0, forbidden: Boolean = false, undos: Int = 0) =
            Learned.Item(typed, word, count, forbidden, 0L, undos)
        val cases = listOf(
            item("Инвольта", count = 4), item("Инвольта", count = 1), item("кк", "как", forbidden = true, undos = 2),
            item("тв", "то", undos = 1), item("привкт", "привет", count = 5), item("привкт", "привет", count = 2),
        )
        for (i in cases) {
            val text = when (LearnedExplain.kind(i)) {
                LearnedExplain.Kind.OWN_DONE -> s("learned_own_done").format(times(i.count), i.typed)
                LearnedExplain.Kind.OWN_PROGRESS -> s("learned_own_progress").format(times(i.count), i.typed, times(Learned.MIN_COUNT - i.count))
                LearnedExplain.Kind.FORBIDDEN -> s("learned_forbidden").format(i.typed, i.word)
                LearnedExplain.Kind.UNDONE -> s("learned_undone").format(i.typed, i.word)
                LearnedExplain.Kind.ACCEPTED_DONE -> s("learned_accepted_done").format(times(i.count), i.typed, i.word)
                LearnedExplain.Kind.ACCEPTED_PROGRESS -> s("learned_accepted_progress").format(times(i.count), i.typed, i.word, Learned.MIN_COUNT)
                LearnedExplain.Kind.BLOCKED -> error("строка записи не бывает заблокированной")
            }
            assertEquals(LearnedExplain.text(i), text)
        }
        // Заблокированное слово — строкой экрана (сборка 329).
        val row = Learned.Row(item("скипнуть", forbidden = true), blocked = true)
        assertEquals(LearnedExplain.text(row), s("learned_blocked").format(row.typed))
        assertEquals(LearnedExplain.Kind.entries.toSet(), cases.map { LearnedExplain.kind(it) }.toSet() + LearnedExplain.kind(row))
    }
}
