package com.involta.voice.words

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Свайп-ввод: слово по пути пальца через центры букв. */
class SwipeDecoderTest {
    private val ru = KeyRects.PHONE

    /** Путь по центрам букв [letters]: прямые между соседними буквами. */
    private fun path(vararg letters: Char): List<SwipePoint> {
        val pts = ArrayList<SwipePoint>()
        for (i in 0 until letters.size - 1) {
            val a = center(letters[i])
            val b = center(letters[i + 1])
            val steps = 12
            for (k in 0 until steps) {
                val t = k / steps.toFloat()
                pts.add(SwipePoint(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t))
            }
        }
        val last = center(letters.last())
        pts.add(SwipePoint(last[0], last[1]))
        return pts
    }

    private fun center(c: Char): FloatArray {
        val r = ru.of(if (c == 'ё') 'е' else c)!!
        return floatArrayOf(r.centerX, r.centerY)
    }

    private fun decoder(words: Map<String, Int>) = SwipeDecoder(buildTestDict(words))

    @Test
    fun simpleWordThroughCenters() {
        val d = decoder(mapOf("дом" to 200, "сом" to 100))
        val r = d.decode(path('д', 'о', 'м'), ru)
        assertEquals("дом", r.firstOrNull()?.word)
    }

    @Test
    fun straightLineAcrossRow() {
        val d = decoder(mapOf("да" to 200, "до" to 100))
        assertEquals("да", d.decode(path('д', 'а'), ru).firstOrNull()?.word)
    }

    @Test
    fun straightLineDownColumn() {
        val d = decoder(mapOf("ни" to 200, "он" to 100))
        assertEquals("ни", d.decode(path('н', 'и'), ru).firstOrNull()?.word)
    }

    @Test
    fun doubleLetterOnePass() {
        val d = decoder(mapOf("мама" to 200))
        assertEquals("мама", d.decode(path('м', 'а', 'м', 'а'), ru).firstOrNull()?.word)
    }

    @Test
    fun yoOnEKey() {
        val d = decoder(mapOf("ёлка" to 200))
        assertEquals("ёлка", d.decode(path('е', 'л', 'к', 'а'), ru).firstOrNull()?.word)
    }

    @Test
    fun userWordIsFound() {
        val d = decoder(mapOf("кот" to 200))
        val r = d.decode(path('д', 'в', 'о', 'е', 'к', 'о', 'т'), ru, userWords = listOf("двоекот"))
        assertEquals("двоекот", r.firstOrNull()?.word)
    }

    @Test
    fun unrelatedPathGivesNothing() {
        val d = decoder(mapOf("кот" to 200))
        assertTrue(d.decode(path('д', 'о', 'м'), ru).isEmpty())
    }

    @Test
    fun frequentWordWinsWhenGeometryEqual() {
        // Путь по центрам «дом»; слово «дон» отличается последней буквой на соседнюю клавишу.
        val d = decoder(mapOf("дон" to 200, "дом" to 90))
        assertEquals("дом", d.decode(path('д', 'о', 'м'), ru).firstOrNull()?.word)
    }

    private fun cutPath(w: String): List<SwipePoint> {
        val rnd = java.util.Random(42)
        val cs = w.map { center(it) }
        val pts = cs.mapIndexed { i, p ->
            val prev = cs.getOrNull(i - 1) ?: p
            val next = cs.getOrNull(i + 1) ?: p
            if (i == 0 || i == cs.size - 1) floatArrayOf(p[0], p[1])
            else floatArrayOf(
                p[0] * 0.85f + (prev[0] + next[0]) / 2f * 0.15f + (rnd.nextFloat() - 0.5f) * 4f,
                p[1] * 0.85f + (prev[1] + next[1]) / 2f * 0.15f + (rnd.nextFloat() - 0.5f) * 4f,
            )
        }
        val out = ArrayList<SwipePoint>()
        for (i in 0 until pts.size - 1) {
            val steps = 8
            for (k in 0 until steps) {
                val t = k / steps.toFloat()
                out.add(SwipePoint(pts[i][0] + (pts[i + 1][0] - pts[i][0]) * t, pts[i][1] + (pts[i + 1][1] - pts[i][1]) * t))
            }
        }
        out.add(SwipePoint(pts.last()[0], pts.last()[1]))
        return out
    }

    @Test
    fun realDictionaryCommonWords() {
        val dict = realRu() ?: run { assumeTrue("нет словаря на этой машине", false); return }
        val d = SwipeDecoder(dict)
        for (w in listOf("привет", "дом", "мама", "да", "ни", "стол", "работа", "телефон", "сегодня", "клавиатура",
            "нет", "что", "как", "это", "пожалуйста", "спасибо", "хорошо", "человек", "компьютер", "слово", "текст", "молоко")) {
            val r = d.decode(path(*w.toCharArray()), ru)
            assertEquals("свайп «$w»: ${r.take(3)}", w, r.firstOrNull()?.word)
        }
    }

    /** Быстрый свайп срезает углы: путь не доходит до центра буквы, а срезает к следующей. */
    @Test
    fun cornerCutAndNoise() {
        val dict = realRu() ?: run { assumeTrue("нет словаря на этой машине", false); return }
        val d = SwipeDecoder(dict)
        for (w in listOf("привет", "телефон", "работа", "клавиатура", "сегодня", "хорошо", "человек")) {
            val r = d.decode(cutPath(w), ru)
            assertEquals("срезанный свайп «$w»: ${r.take(3)}", w, r.firstOrNull()?.word)
        }
    }

    @Test
    fun shortPathIsNotSwipe() {
        val d = decoder(mapOf("да" to 200))
        assertTrue(d.decode(listOf(SwipePoint(10f, 10f), SwipePoint(12f, 11f)), ru).isEmpty())
    }


    private fun realEn(): WordDict? {
        val dirs = listOfNotNull(
            System.getenv("VOICELAB_DICT_DIR"),
            "../.cache/assets/dictionaries",
            ".cache/assets/dictionaries",
            "E:/voicelab/dictionaries",
        )
        for (dir in dirs) {
            val f = File(dir, "aosp-en/main_en_us.dict")
            if (!f.isFile) continue
            RandomAccessFile(f, "r").use { raf ->
                return WordDict(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()))
            }
        }
        return null
    }

    @Test
    fun realEnglishWords() {
        val dict = realEn() ?: run { assumeTrue("нет английского словаря", false); return }
        val en = KeyRects.PHONE_EN
        val d = SwipeDecoder(dict)
        for (w in listOf("hello", "world", "today", "morning", "keyboard", "thanks", "tomorrow", "message")) {
            val pts = ArrayList<SwipePoint>()
            for (i in 0 until w.length - 1) {
                val a = en.of(w[i])!!
                val b = en.of(w[i + 1])!!
                for (k in 0 until 12) {
                    val t = k / 12f
                    pts.add(SwipePoint(a.centerX + (b.centerX - a.centerX) * t, a.centerY + (b.centerY - a.centerY) * t))
                }
            }
            val last = en.of(w.last())!!
            pts.add(SwipePoint(last.centerX, last.centerY))
            val r = d.decode(pts, en)
            assertEquals("свайп «$w»: ${r.take(3)}", w, r.firstOrNull()?.word)
        }
    }

    private fun realRu(): WordDict? {
        val dirs = listOfNotNull(
            System.getenv("VOICELAB_DICT_DIR"),
            "../.cache/assets/dictionaries",
            ".cache/assets/dictionaries",
            "E:/voicelab/dictionaries",
        )
        for (dir in dirs) {
            val f = File(dir, "aosp/main_ru.dict")
            if (!f.isFile) continue
            RandomAccessFile(f, "r").use { raf ->
                return WordDict(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length()))
            }
        }
        return null
    }
}
