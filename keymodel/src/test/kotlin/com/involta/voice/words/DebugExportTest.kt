package com.involta.voice.words

import com.involta.voice.keys.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.ZoneOffset

/** Файл «Поделиться» одного слова: читается обратно, числа — как в окне, старые записи не падают. */
class DebugExportTest {
    private val info = DebugExport.Info("1.2", 335, "dict/main_ru.dict", "b3d3", "Test Phone", "15", 35, 1080, 2400, 2.625f)
    private val settings = DebugExport.Settings(true, false, false, null)
    private val time = 1_798_000_000_000L

    private fun explain(typed: String, learned: Learned? = null) =
        Debug335Set.suggester(Lang.RU, learned = learned).explain(typed, null, Debug335Set.touches(typed, Lang.RU, "середина"))!!

    @Suppress("UNCHECKED_CAST")
    private fun read(s: String) = MiniJson.parse(s) as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.obj(k: String) = this[k] as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.list(k: String) = this[k] as List<Map<String, Any?>>

    private fun json(w: DebugExport.Word, s: DebugExport.Settings = settings) = DebugExport.json(w, info, s, time, ZoneOffset.UTC)

    @Test fun finishedWordAsInWindow() { assumeTrue(Debug335Set.ru != null)
        val x = explain("првет")
        assertEquals("привет", x.decision.autocorrect)
        val e = SuggestLog.Entry(x, "привет", SuggestLog.How.AUTOCORRECT, undone = true, time = time, layout = KeyLayout())
        val text = json(DebugExport.Word.finished(e, null))
        val o = read(text)
        assertEquals(1.0, o["format"])
        assertEquals(listOf("првет", "привет", "autocorrect", true), listOf(o["typed"], o["inserted"], o["how"], o["undone"]))
        assertEquals("2026-12-23T04:26:40Z", o["time"])
        // Все слова таблицы, числа — DebugTable.rows; видимые в окне — первыми.
        val rows = DebugTable.rows(x.table!!, x.decision.autocorrect, all = true)
        assertEquals(rows.map { listOf(it.option.word, it.option.accuracy.toDouble(), it.option.freq.toDouble(), it.rule.toDouble(), it.total.toDouble(), it.winner) },
            o.list("candidates").map { listOf(it["word"], it["similarity"], it["frequency"], it["rule"], it["total"], it["first"]) })
        val seen = DebugTable.rows(x.table!!, x.decision.autocorrect)
        assertEquals(seen, rows.take(seen.size))
        assertTrue(rows.size >= x.table!!.options.map { it.word.lowercase() }.toSet().size)
        val v = DebugTable.verdict(x, null)
        assertEquals(v.yes, o.obj("autocorrect")["yes"])
        assertEquals(v.items.map { listOf(it.ok, it.text) }, o.obj("autocorrect").list("reasons").map { listOf(it["ok"], it["text"]) })
        val touches = o.list("touches")
        assertEquals("првет".map { it.toString() }, touches.map { it["letter"] })
        assertTrue(o.list("candidates").all { !(it["why"] as String?).isNullOrEmpty() })
        assertEquals(DebugTable.touches(x).map { it.chosen }, touches.map { it["chosen"] })
        val hit = x.letters[0].touch!!.hit!!
        assertEquals(hit.x.toDouble(), touches[0].obj("point")["x"] as Double, 0.001)
        assertEquals(hit.left.toDouble(), touches[0].obj("key")["left"] as Double, 0.001)
        assertEquals(x.letters[0].keys.map { listOf(it.key.toString(), it.dp.toDouble()) }, touches[0].list("distances").map { listOf(it["letter"], it["dp"]) })
        assertEquals("ru", o.obj("layout")["lang"])
        assertEquals(listOf("1.2", 335.0), o.obj("app").values.toList())
        assertEquals(2.625, o.obj("device")["density"])
        assertEquals("b3d3", o.obj("dictionary")["sha256"])
        // Вложенная строка лога — та же запись.
        assertEquals(MiniJson.parse(SuggestLog.json(e)), o["log"])
    }

    @Test fun typingWordHasNoInserted() { assumeTrue(Debug335Set.ru != null)
        val o = read(json(DebugExport.Word.typing(explain("еривет"), null, "автозамена выключена в настройках")))
        for (k in listOf("inserted", "how", "undone", "time", "layout")) { assertTrue(k, k in o); assertEquals(k, null, o[k]) }
        assertEquals(false, o.obj("autocorrect")["yes"])
        assertEquals(null, o.obj("autocorrect")["word"])
        val reasons = o.obj("autocorrect").list("reasons")
        assertEquals(listOf("Настройка", "red"), listOf(reasons.first()["check"], reasons.first()["color"]))
        assertTrue(reasons.any { it["check"] == "Сходство" })
        assertEquals("еривет", o.list("candidates").first()["word"])
        assertEquals("еривет".map { it.toString() }, o.list("touches").map { it["chosen"] })
    }

    /** Слово без автозамены («еривет»): в файле видно, почему и что было рядом. */
    @Test fun wordWithoutAutocorrect() { assumeTrue(Debug335Set.ru != null)
        val x = explain("еривет")
        val text = json(DebugExport.Word.typing(x, KeyLayout(), null))
        println(text)
        val o = read(text)
        assertEquals(DebugTable.verdict(x, null).yes, o.obj("autocorrect")["yes"])
        assertEquals(x.decision.autocorrect ?: "еривет", o.list("candidates").first()["word"])
        assertEquals("сходство 67, нужно от 76", o.list("candidates").first { it["word"] == "привет" }["why"])
        assertEquals("набрано", o.list("candidates").first()["why"])
    }

    @Test fun oldRecordsDoNotCrash() { assumeTrue(Debug335Set.ru != null)
        val line = SuggestLog.json(SuggestLog.Entry(explain("првет"), "привет", SuggestLog.How.AUTOCORRECT, time = 1))
        val before335 = line.substring(0, line.indexOf(",\"table\":")) + "}"
        val a = read(json(DebugExport.Word.logged(SuggestLogView.parse(before335)!!)))
        val first = a.list("candidates").first()
        assertEquals(listOf("привет", 78.0, 5.0, 0.0, 83.0, true, "ставим"), first.values.toList())
        // Самая старая: ни времени, ни касаний, ни кандидатов.
        val bare = """{"typed":"првет","inserted":"привет","how":"autocorrect","undone":false,"auto":"привет","touches":[{"c":"п","top":[["п",0.9]]},{"c":"р"},{"c":"в"},{"c":"е"},{"c":"т"}]}"""
        val none = DebugExport.Settings(null, null, null, null)
        val b = read(DebugExport.json(DebugExport.Word.logged(SuggestLogView.parse(bare)!!), DebugExport.Info(null, null, null, null, null, null, null, null, null, null), none, time, ZoneOffset.UTC))
        assertEquals(null, b["time"])
        assertEquals(null, b["layout"])
        assertEquals(null, b.list("touches")[0]["point"])
        assertEquals(null, b.list("touches")[0]["distances"])
        assertEquals(null, b.list("candidates").first()["total"])
        assertEquals(null, b.obj("settings")["corrections"])
    }

    /** «Исправления» — только о набранном слове. */
    @Test fun correctionsOnlyOfThisWord() { assumeTrue(Debug335Set.ru != null)
        val store = Learned()
        store.undone("еривет", "привет"); store.undone("еривет", "привет"); store.picked("другое", "секрет")
        val text = json(DebugExport.Word.typing(explain("еривет", store), null, null),
            DebugExport.Settings(true, DebugExport.contains(listOf("Еривет"), "еривет"), DebugExport.contains(null, "привет"), DebugExport.Fixes.of(store, "Еривет")))
        assertFalse(text.contains("секрет") || text.contains("другое"))
        val s = read(text).obj("settings")
        assertEquals(true, s["typedInDictionary"])
        assertEquals(null, s["resultInDictionary"])
        assertEquals(true, s.obj("corrections")["blocked"])
        val r = s.obj("corrections").list("records").single()
        assertEquals(listOf("еривет", "привет", 2.0, true), listOf(r["typed"], r["word"], r["undos"], r["forbidden"]))
    }

    @Test fun fileNames() {
        fun name(w: String) = DebugExport.fileName(w, time, ZoneOffset.UTC)
        assertEquals("involta-debug-еривет-2026-12-23-0426.json", name("еривет"))
        assertEquals("involta-debug-don't-2026-12-23-0426.json", name("don't"))
        assertEquals("involta-debug-ab-2026-12-23-0426.json", name("../a\\b:*?\"<>|\n"))
        assertEquals("involta-debug-слово-2026-12-23-0426.json", name("/"))
        assertTrue(name("а".repeat(300)).length < 100)
    }
}
