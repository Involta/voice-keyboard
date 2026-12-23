package com.involta.voice.words

import com.involta.voice.keys.GridOptions
import com.involta.voice.keys.KeyMetrics
import com.involta.voice.keys.LandscapeMetrics
import com.involta.voice.keys.Lang
import com.involta.voice.keys.Sheet
import com.involta.voice.keys.Sheets
import com.involta.voice.keys.Tap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * Путь касания, как на устройстве: поле клавиш раскладывает клавиши в px ([LandscapeMetrics] /
 * [KeyMetrics]), касание — точка в px, клавиша и точка уходят в dp ([KeyHit], как в KeyPadView.release),
 * сетка для подсказок — [KeyRects.of] по ширине поля в dp (как VoiceIme.syncKeys). Набор по серединам
 * клавиш в альбомной даёт ту же автозамену, что в портретной (эмулятор 2400 × 1080, 420 dpi:
 * «wprld» → «world», не «Wprld»).
 */
class LandscapePathTest {
    private val widthPx = 2400f
    private val shortPx = 1080f
    private val density = 420f / 160f

    private val real: WordDict? by lazy {
        lockedDict("main_en_us.dict")?.let { f -> RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) } }
    }
    private val realRu: WordDict? by lazy {
        lockedDict("main_ru.dict")?.let { f -> RandomAccessFile(f, "r").use { WordDict(it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length())) } }
    }

    /** Клавиши листа букв, px: буква → (лево, верх, право, низ). */
    private fun landKeys(lang: Lang): Map<Char, FloatArray> =
        LandscapeMetrics(widthPx, shortPx, density).place(Sheets.build(Sheet.LETTERS, lang, GridOptions()), true)
            .mapNotNull { k -> (k.cell.tap as? Tap.Type)?.text?.singleOrNull()?.let { it to floatArrayOf(k.left, k.top, k.right, k.bottom) } }.toMap()

    private fun portraitKeys(lang: Lang): Map<Char, FloatArray> =
        KeyRects.place(Sheets.build(Sheet.LETTERS, lang, GridOptions()), shortPx, true)
            .mapNotNull { (c, r) -> (c.tap as? Tap.Type)?.text?.singleOrNull()?.let { it to floatArrayOf(r.left, r.top, r.right, r.bottom) } }.toMap()

    /** Касание середины клавиши [c] (px), переданное как в KeyPadView: всё — в dp. */
    private fun tap(keys: Map<Char, FloatArray>, c: Char): Touch {
        val (l, t, r, b) = keys.getValue(c).toList()
        val x = (l + r) / 2f; val y = (t + b) / 2f
        return Touch(0f, 0f, KeyHit(l / density, t / density, r / density, b / density, x / density, y / density))
    }

    private fun landscape(d: WordDict, lang: Lang) =
        Suggester(d, keys = { KeyRects.of(widthPx / density, true, lang, shortPx / density) }, lang = lang)

    private fun portrait(d: WordDict, lang: Lang) =
        Suggester(d, keys = { KeyRects.of(shortPx / density, true, lang) }, lang = lang)

    /**
     * Сборка 258: строки подсказок нет, ряды ниже на [LandscapeMetrics.top]. Сетка для подсказок
     * ([KeyRects.of]) — те же клавиши, что рисует поле клавиш (px → dp), со сдвигом рядов.
     */
    @Test
    fun gridFollowsShiftedRows() {
        val m = LandscapeMetrics(widthPx, shortPx, density)
        assertTrue("ряды сдвинуты вниз", m.top > 10f * density)
        for (lang in Lang.entries) {
            val px = landKeys(lang)
            val grid = KeyRects.of(widthPx / density, true, lang, shortPx / density)
            for ((c, r) in px) {
                val g = grid.of(c) ?: continue
                for ((name, want, got) in listOf(Triple("лево", r[0], g.left), Triple("верх", r[1], g.top), Triple("право", r[2], g.right), Triple("низ", r[3], g.bottom)))
                    assertEquals("$lang «$c» $name", want / density, got, 0.01f)
            }
            // Ряд цифр — в [top] от верха поля, первый ряд букв — на шаг ряда ниже.
            assertEquals(m.top, px.getValue('1')[1], 0.01f)
            assertEquals(m.top + m.rowPitch, px.getValue(if (lang == Lang.RU) 'й' else 'q')[1], 0.01f)
        }
    }

    @Test
    fun englishCentreTapsLikePortrait() {
        val d = real
        assumeTrue("нет словаря", d != null)
        val land = landKeys(Lang.EN); val port = portraitKeys(Lang.EN)
        // На устройстве: «wprld» → «world», «wipl» — как в портрете (в 251 было «WIPO»).
        val words = listOf("wprld", "wipl", "teh", "helko", "thsnk", "yrs", "ti", "os", "kn", "wr", "anf", "becuase", "sometjing", "qorld")
        for (w in words) {
            val a = landscape(d!!, Lang.EN).suggest(w, null, w.map { tap(land, it) }).autocorrect
            val b = portrait(d, Lang.EN).suggest(w, null, w.map { tap(port, it) }).autocorrect
            assertEquals("«$w»: альбомная как портретная", b, a)
        }
        assertEquals("world", landscape(d!!, Lang.EN).suggest("wprld", null, "wprld".map { tap(land, it) }).autocorrect)
    }

    @Test
    fun russianCentreTapsLikePortrait() {
        val d = realRu
        assumeTrue("нет словаря", d != null)
        val land = landKeys(Lang.RU); val port = portraitKeys(Lang.RU)
        // «приает» не здесь: пропорции клавиш альбомной не точно портретные, в портрете «придает», в альбомной «привет».
        val words = listOf("спасиюо", "хорршо", "сегрдня", "нк", "тв", "чио", "можнр", "прмвет", "здравствуйте")
        for (w in words) {
            val a = landscape(d!!, Lang.RU).suggest(w, null, w.map { tap(land, it) }).autocorrect
            val b = portrait(d, Lang.RU).suggest(w, null, w.map { tap(port, it) }).autocorrect
            assertEquals("«$w»: альбомная как портретная", b, a)
        }
    }
}
