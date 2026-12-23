package com.involta.voice.words

import com.involta.voice.keys.GridOptions
import com.involta.voice.keys.Lang
import com.involta.voice.keys.Sheet
import com.involta.voice.keys.Sheets
import com.involta.voice.keys.Tap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Портрет без строки подсказок (сборка 254). Строка подсказок — отдельный вид над полем клавиш,
 * а касания и сетка автозамены — в координатах поля клавиш (dp от его левого верхнего угла):
 * без строки окно ниже, но клавиши в поле стоят там же. Проверка:
 * - клавиши поля — те же, что в эталоне 253 (portrait-geometry.txt);
 * - касание середины и краёв каждой буквы попадает в неё же (ближайшая клавиша сетки);
 * - решения автозамены для слов, набранных серединами и краями клавиш, — те же, что в 253
 *   (эталон portrait-decisions.txt снят кодом 253: код подсказок с тех пор не менялся).
 */
class NoStripPathTest {
    private val widthPx = 1080f
    private val density = 2.75f
    private val widthDp = widthPx / density

    private fun dict(name: String): WordDict? =
        lockedDict(name)?.let { f -> RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) } }
    private val en by lazy { dict("main_en_us.dict") }
    private val ru by lazy { dict("main_ru.dict") }

    /** Эталон 253: клавиши листа букв с рядом цифр, dp. */
    private fun golden(lang: Lang): Map<Char, FloatArray> {
        val lines = javaClass.getResource("/portrait-geometry.txt")!!.readText().replace("\r\n", "\n").lines()
        val head = lines.indexOfFirst { it.startsWith("# $widthDp $lang LETTERS true ") }
        assertTrue("нет раздела $lang в эталоне", head >= 0)
        val out = LinkedHashMap<Char, FloatArray>()
        for (l in lines.drop(head + 1).takeWhile { !it.startsWith("#") && it.isNotBlank() }) {
            val m = Regex("""^Type\(text=(.), more=\[.*]\) (\S+) (\S+) (\S+) (\S+)$""").find(l) ?: continue
            val c = m.groupValues[1].single()
            if (c.isLetter()) out[c] = floatArrayOf(m.groupValues[2].toFloat(), m.groupValues[3].toFloat(), m.groupValues[4].toFloat(), m.groupValues[5].toFloat())
        }
        return out
    }

    /** Клавиши сетки автозамены (как VoiceIme.syncKeys в портрете), dp. */
    private fun rects(lang: Lang): Map<Char, Rect> =
        KeyRects.place(Sheets.build(Sheet.LETTERS, lang, GridOptions()), widthDp, true)
            .mapNotNull { (c, r) -> (c.tap as? Tap.Type)?.text?.singleOrNull()?.takeIf { it.isLetter() }?.let { it to r } }.toMap()

    /** Точки касания: середина и 4 края (0,45 ширины/высоты от середины). */
    private val spots = listOf("c" to (0f to 0f), "l" to (-0.45f to 0f), "r" to (0.45f to 0f), "t" to (0f to -0.45f), "b" to (0f to 0.45f))

    private fun hit(k: FloatArray, dx: Float, dy: Float): KeyHit {
        val (l, t, r, b) = k.toList()
        return KeyHit(l, t, r, b, (l + r) / 2f + dx * (r - l), (t + b) / 2f + dy * (b - t))
    }

    @Test
    fun keysWhereTheyWereIn253() {
        for (lang in Lang.entries) {
            val g = golden(lang)
            val r = rects(lang)
            assertEquals(g.keys, r.keys)
            for ((c, k) in g) {
                val x = r.getValue(c)
                assertEquals("$lang $c", k.toList(), listOf(x.left, x.top, x.right, x.bottom))
            }
        }
    }

    /** Середина и края каждой буквы — ближе всего к ней самой. */
    @Test
    fun centreAndEdgesHitTheSameKey() {
        for (lang in Lang.entries) {
            val r = rects(lang)
            for ((c, k) in golden(lang)) for ((name, d) in spots) {
                val h = hit(k, d.first, d.second)
                val nearest = r.minByOrNull { (_, q) -> q.distance(h.x, h.y) }!!.key
                assertEquals("$lang $c $name", c, nearest)
            }
        }
    }

    private val words = mapOf(
        Lang.EN to listOf("wprld", "wipl", "teh", "helko", "thsnk", "yrs", "ti", "os", "kn", "wr", "anf", "becuase", "sometjing", "qorld", "hello", "the"),
        Lang.RU to listOf("спасиюо", "хорршо", "сегрдня", "нк", "тв", "чио", "можнр", "прмвет", "здравствуйте", "приает", "привет", "пркмет"),
    )

    private fun decisions(): String {
        val sb = StringBuilder()
        for ((lang, list) in words) {
            val d = (if (lang == Lang.EN) en else ru) ?: return ""
            val g = golden(lang)
            val s = Suggester(d, keys = { KeyRects.of(widthDp, true, lang) }, lang = lang)
            for (w in list) for ((name, sp) in spots) {
                val touches = w.map { c -> Touch(0f, 0f, hit(g.getValue(c), sp.first, sp.second)) }
                sb.append("$lang $w $name -> ${s.suggest(w, null, touches).autocorrect}\n")
            }
        }
        return sb.toString()
    }

    @Test
    fun autocorrectLike253() {
        assumeTrue("нет словарей", en != null && ru != null)
        val got = decisions()
        System.getenv("WRITE_PORTRAIT_DECISIONS")?.let { File(it).writeText(got) }
        val want = javaClass.getResource("/portrait-decisions.txt")!!.readText().replace("\r\n", "\n")
        assertEquals(want, got)
    }

    /** Подпись пробела: замена; после ⌫ сразу за заменой — язык (без исходного в кавычках); иначе язык. */
    @Test
    fun spaceWord() {
        assertNull(SuggestionRow.spaceWord(null))
        assertNull(SuggestionRow.spaceWord(Suggestions("а", "б", "в", null)))
        assertEquals("привет", SuggestionRow.spaceWord(Suggestions("приветик", "привет", "приветствия", "привет")))
        val undo = CorrectionUndo.row(AutoCorrection("пркмет", "привет", " "))
        assertNull(SuggestionRow.spaceWord(undo))
    }
}
