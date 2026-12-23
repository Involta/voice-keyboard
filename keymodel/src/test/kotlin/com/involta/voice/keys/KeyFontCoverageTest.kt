package com.involta.voice.keys

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Текст рисуется только Involta Volki, а знак, которого в нём нет, — только Inter Regular (сборка 298):
 * каждая подпись клавиши, каждый вариант меню долгого нажатия (оба регистра), подписи языков и строки
 * интерфейса (res/values*\/strings.xml) должны быть в Volki (все 4 начертания) ∪ Inter.
 * Значки клавиш (⇧ ⌫ ↵ ✱ глобус, смайлик) — формы IconShapes, не знаки шрифта: их здесь нет.
 *
 * Volki — из VOICELAB_VOLKI_DIR (build.sh) или .cache/assets/volki (tools/fetch-volki.sh).
 */
class KeyFontCoverageTest {
    private val volkiDir = File(System.getenv("VOICELAB_VOLKI_DIR") ?: "../.cache/assets/volki")
    private val weights = listOf("Regular", "Medium", "SemiBold", "Bold")

    private fun volki(weight: String): Set<Int> {
        val f = File(volkiDir, "ttf/InvoltaVolki-$weight.ttf")
        assertTrue("нет $f: сначала tools/fetch-volki.sh", f.isFile)
        return cmap(f.readBytes())
    }

    private val volkiAll: Set<Int> by lazy { weights.map { volki(it) }.reduce { a, b -> a intersect b } }
    private val inter: Set<Int> by lazy { cmap(File("../tools/font/Inter-Regular.ttf").readBytes()) }

    /** Подписи и варианты долгого нажатия всех листов, языков и настроек ряда цифр, оба регистра. */
    private fun keyTexts(): List<String> {
        val out = ArrayList<String>()
        for (lang in Lang.entries) {
            out += listOf(lang.title, lang.short, lang.lettersLabel)
            for (sheet in Sheet.entries) for (digits in listOf(true, false)) {
                for (cell in Sheets.build(sheet, lang, GridOptions(digitsRow = digits)).lines.flatten()) {
                    cell.label?.let { out += it }
                    when (val t = cell.tap) {
                        is Tap.Type -> (listOf(t.text) + t.more.filter { it != MORE_EMOJI }).forEach {
                            out += it
                            out += ShiftLatch.upper(it)
                        }
                        is Tap.Page -> if (!t.star) out += t.label
                        else -> {}
                    }
                }
            }
        }
        return out
    }

    private fun missing(texts: List<String>): Map<String, List<String>> {
        val covered = volkiAll + inter
        val miss = LinkedHashMap<String, MutableList<String>>()
        for (t in texts) {
            var i = 0
            while (i < t.length) {
                val cp = t.codePointAt(i)
                if (cp > 0x20 && cp !in covered) miss.getOrPut("U+%04X %s".format(cp, String(Character.toChars(cp)))) { ArrayList() } += t
                i += Character.charCount(cp)
            }
        }
        return miss
    }

    @Test fun keyLabelsAndLongPressAreCovered() {
        val miss = missing(keyTexts())
        assertTrue("знаков нет ни в Volki, ни в Inter: $miss", miss.isEmpty())
    }

    @Test fun appStringsAreCovered() {
        val res = File("../app/src/main/res")
        val strings = res.listFiles { f -> f.name.startsWith("values") }.orEmpty()
            .map { File(it, "strings.xml") }.filter { it.isFile }
        assertTrue(strings.isNotEmpty())
        val texts = strings.flatMap { f ->
            Regex("<string[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(f.readText()).map { m ->
                m.groupValues[1].replace(Regex("<[^>]+>"), "").replace("\\n", " ").replace("\\'", "'").replace("\\\"", "\"")
                    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&quot;", "\"").replace("&apos;", "'")
            }.toList()
        }
        val miss = missing(texts)
        assertTrue("знаков нет ни в Volki, ни в Inter: $miss", miss.isEmpty())
    }

    /**
     * KeyFont.INTER_CHARS (запасной путь, если Inter не подключился к Volki) — ровно знаки подписей клавиш
     * и меню долгого нажатия, которых нет в Volki; все они есть в Inter.
     */
    @Test fun interCharsMatchKeyTexts() {
        val src = File("../app/src/main/kotlin/com/involta/voice/ime/KeyFont.kt").readText()
        val decl = Regex("""const val INTER_CHARS = ((?:\s*"[^"]*"\s*\+?)+)""").find(src)!!.groupValues[1]
        val chars = Regex("\"([^\"]*)\"").findAll(decl).joinToString("") { it.groupValues[1] }
        val declared = chars.codePoints().toArray().toSet()
        assertEquals(declared.size, chars.codePointCount(0, chars.length))
        val notInVolki = keyTexts().flatMap { t -> t.codePoints().toArray().toList() }.filter { it !in volkiAll }.toSet()
        assertEquals(notInVolki, declared)
        assertTrue((declared - inter).isEmpty())
    }

    /** Таблица cmap шрифта: форматы 4 и 12 (Unicode-подтаблицы). */
    private fun cmap(font: ByteArray): Set<Int> {
        val b = ByteBuffer.wrap(font)
        val tables = b.getShort(4).toInt() and 0xFFFF
        var cmap = -1
        for (i in 0 until tables) {
            val rec = 12 + 16 * i
            if (String(font, rec, 4, Charsets.US_ASCII) == "cmap") cmap = b.getInt(rec + 8)
        }
        check(cmap >= 0) { "нет cmap" }
        val out = HashSet<Int>()
        val n = b.getShort(cmap + 2).toInt() and 0xFFFF
        for (i in 0 until n) {
            val platform = b.getShort(cmap + 4 + 8 * i).toInt()
            val encoding = b.getShort(cmap + 6 + 8 * i).toInt()
            if (!(platform == 0 || (platform == 3 && (encoding == 1 || encoding == 10)))) continue
            val sub = cmap + b.getInt(cmap + 8 + 8 * i)
            when (b.getShort(sub).toInt() and 0xFFFF) {
                4 -> {
                    val segs = (b.getShort(sub + 6).toInt() and 0xFFFF) / 2
                    val ends = sub + 14
                    val starts = ends + 2 * segs + 2
                    val deltas = starts + 2 * segs
                    val offsets = deltas + 2 * segs
                    for (s in 0 until segs) {
                        val end = b.getShort(ends + 2 * s).toInt() and 0xFFFF
                        val start = b.getShort(starts + 2 * s).toInt() and 0xFFFF
                        val delta = b.getShort(deltas + 2 * s).toInt()
                        val ro = b.getShort(offsets + 2 * s).toInt() and 0xFFFF
                        for (c in start..end) {
                            if (c == 0xFFFF) continue
                            val glyph = if (ro == 0) (c + delta) and 0xFFFF else {
                                val g = b.getShort(offsets + 2 * s + ro + 2 * (c - start)).toInt() and 0xFFFF
                                if (g == 0) 0 else (g + delta) and 0xFFFF
                            }
                            if (glyph != 0) out += c
                        }
                    }
                }
                12 -> {
                    val groups = b.getInt(sub + 12)
                    for (g in 0 until groups) {
                        val start = b.getInt(sub + 16 + 12 * g)
                        val end = b.getInt(sub + 20 + 12 * g)
                        val glyph = b.getInt(sub + 24 + 12 * g)
                        for (c in start..end) if (glyph + (c - start) != 0) out += c
                    }
                }
            }
        }
        return out
    }
}
