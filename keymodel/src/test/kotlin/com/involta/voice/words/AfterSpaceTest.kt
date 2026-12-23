package com.involta.voice.words

import com.involta.voice.keys.Lang
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Строка подсказок после пробела не пустеет (регрессия: после слова без продолжений было пусто). */
class AfterSpaceTest {
    private val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)

    private fun real(): WordDict? {
        val dir = System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries"
        val f = File(dir, "aosp/main_ru.dict")
        if (!f.isFile) return null
        RandomAccessFile(f, "r").use { raf -> return WordDict(raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())) }
    }

    private fun words(s: Suggestions) = listOf(s.left, s.middle, s.right)

    @Test
    fun fillTopsUpWithoutRepeats() {
        assertEquals(listOf("всем", "и", "не"), Suggester.fill(listOf("всем"), Suggester.FALLBACK))
        assertEquals(listOf("не", "и", "что"), Suggester.fill(listOf("не"), Suggester.FALLBACK))
        assertEquals(listOf("и", "не", "что"), Suggester.fill(emptyList(), Suggester.FALLBACK))
        assertEquals(listOf("не", "и", "что"), words(Suggester.fallback()))
    }

    @Test
    fun afterSpaceNeverEmpty() {
        val d = real()
        assumeTrue("нет словаря на этой машине", d != null)
        val s = Suggester(d!!)
        fun after(before: String): Suggestions {
            val ctx = WordContext.of(before)
            return s.suggest(ctx.typed, ctx.previous)
        }
        // После слова и пробела — продолжения из словаря, как задумано.
        assertEquals("всем", after("Привет ").middle)
        // Продолжений нет («ок»), слово не из словаря, после запятой, слово с цифрой — частые слова.
        for (b in listOf("Ок ", "Ну ок ", "Кнопкинс ", "Привет, ", "Купил 3дшку ")) {
            val r = after(b)
            assertFalse(b, r.isEmpty)
            assertTrue(b, words(r).all { it != null })
        }
        assertEquals(listOf("не", "и", "что"), words(after("Ок ")))
    }

    @Test
    fun englishRowIsFullWhenNoWordStarted() {
        assertEquals(listOf("I", "the", "to"), words(Suggester.fallback(Lang.EN)))
        // Английский словарь: слово не начато и продолжений нет — частые английские слова.
        val s = Suggester(buildTestDict(mapOf("hello" to 120)), keys = { KeyRects.PHONE_EN }, lang = Lang.EN)
        assertEquals(listOf("I", "the", "to"), words(s.suggest("", "Zzz")))
    }

    @Test
    fun rowStateByPlace() {
        // Начало предложения — слова по умолчанию; после слова — нет (там словарь/частые слова).
        assertTrue(SuggestionRow.showStart(true, Lang.RU, text, "Да. "))
        assertTrue(SuggestionRow.showStart(true, Lang.RU, text, "Да\n"))
        assertFalse(SuggestionRow.showStart(true, Lang.RU, text, "Да "))
        // Пароль, адрес/почта — строка пустая; запрет подсказок в обычном тексте — подсказки есть (285).
        assertFalse(SuggestionRow.allowed(true, Lang.RU, text.copy(password = true)))
        assertFalse(SuggestionRow.allowed(true, Lang.RU, text.copy(plainText = false)))
        assertTrue(SuggestionRow.allowed(true, Lang.EN, text.copy(noSuggestions = true)))
        assertTrue(SuggestionRow.allowed(true, Lang.EN, text))
    }

    @Test
    fun clipboardStillFirst() {
        assertEquals(listOf("код 1234", "и", "что"), SuggestionRow.cells("код 1234", Suggester.fallback()))
    }
}
