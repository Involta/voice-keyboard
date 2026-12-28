package com.involta.voice.words

import com.involta.voice.keys.Lang
import com.involta.voice.keys.PadSwipe
import com.involta.voice.keys.Swipe
import com.involta.voice.keys.Tap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PadSwipeTest {
    private val d = 2.75f
    private val key = Tap.Type("а")

    @Test
    fun thresholdIs40dp() {
        assertEquals(Swipe.DOWN, PadSwipe.of(0f, 40f * d, d, key, false))
        assertEquals(Swipe.LEFT, PadSwipe.of(-40f * d, 0f, d, key, false))
        assertEquals(Swipe.NONE, PadSwipe.of(40f * d, 0f, d, key, false))   // возвращать нечего — вправо не жест: клавиша печатается
        // Короче — обычное нажатие.
        assertEquals(Swipe.NONE, PadSwipe.of(0f, 39f * d, d, key, false))
        assertEquals(Swipe.NONE, PadSwipe.of(-10f * d, 5f * d, d, key, false))
        assertEquals(Swipe.NONE, PadSwipe.of(39f * d, 0f, d, key, false))
        // Вверх — не свайп.
        assertEquals(Swipe.NONE, PadSwipe.of(0f, -60f * d, d, key, false))
    }

    @Test
    fun diagonalDoesNotCount() {
        assertEquals(Swipe.NONE, PadSwipe.of(-50f * d, 50f * d, d, key, false))
        assertEquals(Swipe.NONE, PadSwipe.of(-50f * d, 40f * d, d, key, false))
        assertEquals(Swipe.NONE, PadSwipe.of(50f * d, 40f * d, d, key, false))
        assertEquals(Swipe.NONE, PadSwipe.of(60f * d, 30f * d, d, key, false))
        assertEquals(Swipe.DOWN, PadSwipe.of(-30f * d, 50f * d, d, key, false))
    }

    @Test
    fun notFromSpaceEraseOrChooser() {
        assertEquals(Swipe.NONE, PadSwipe.of(-60f * d, 0f, d, Tap.Space, false))
        assertEquals(Swipe.NONE, PadSwipe.of(0f, 60f * d, d, Tap.Erase, false))
        assertEquals(Swipe.NONE, PadSwipe.of(0f, 60f * d, d, key, true))
        // Вправо и влево — так же: не с пробела и ⌫, не при выборе буквы долгим нажатием.
        for (dx in listOf(-60f * d, 60f * d)) {
            assertEquals(Swipe.NONE, PadSwipe.of(dx, 0f, d, Tap.Space, false))
            assertEquals(Swipe.NONE, PadSwipe.of(dx, 0f, d, Tap.Erase, false))
            assertEquals(Swipe.NONE, PadSwipe.of(dx, 0f, d, key, true))
        }
        assertEquals(Swipe.NONE, PadSwipe.of(60f * d, 0f, d, Tap.Enter, false))
        assertEquals(Swipe.LEFT, PadSwipe.of(-60f * d, 0f, d, Tap.Type("w"), false))
        assertEquals(Swipe.DOWN, PadSwipe.of(0f, 60f * d, d, Tap.Enter, false))
    }

    @Test
    fun digitsSwipeOnlyDown() {
        assertEquals(Swipe.NONE, PadSwipe.of(-60f * d, 0f, d, Tap.Type("5"), false))
        assertEquals(Swipe.NONE, PadSwipe.of(60f * d, 0f, d, Tap.Type("0"), false))
        assertEquals(Swipe.DOWN, PadSwipe.of(0f, 60f * d, d, Tap.Type("5"), false))
    }

    /** Сборка 337: вправо — вернуть отменённое, если есть что; не с цифр, пробела, ⌫ и не при выборе буквы. */
    @Test
    fun rightIsRedoOnlyWhenThereIsSomething() {
        fun right(start: Tap, chooser: Boolean = false, dx: Float = 60f) = PadSwipe.of(dx * d, 0f, d, start, chooser, redo = true)
        assertEquals(Swipe.RIGHT, right(key))
        assertEquals(Swipe.RIGHT, right(Tap.Type(","), dx = 40f))
        assertEquals(Swipe.NONE, right(key, dx = 39f))
        assertEquals(Swipe.NONE, right(Tap.Type("5")))
        assertEquals(Swipe.NONE, right(Tap.Space))
        assertEquals(Swipe.NONE, right(Tap.Erase))
        assertEquals(Swipe.NONE, right(Tap.Page(com.involta.voice.keys.Sheet.SYMBOLS, "123")))   // с неё ведут на знак
        assertEquals(Swipe.NONE, right(key, chooser = true))
        assertEquals(Swipe.LEFT, PadSwipe.of(-60f * d, 0f, d, key, false, redo = true))
        assertEquals(Swipe.DOWN, PadSwipe.of(0f, 60f * d, d, key, false, redo = true))
    }

    @Test
    fun swipeLeftRestoresTypedWithSeparator() {
        val text = SuggestionRow.Field(plainText = true, password = false, noSuggestions = false)
        val store = Learned()
        val learner = Learner { store }
        val c = AutoCorrection("Прмвет", "Привет", " ")
        learner.finished("Прмвет", "Привет", SuggestLog.How.AUTOCORRECT, Lang.RU, text)
        // С пробелом: «Ну Привет » → «Ну Прмвет|» — пробел удаляется, курсор сразу после слова.
        fun back(c: AutoCorrection, b: String) = CorrectionUndo.swipeBack(c, b)!!.let { (k, p) -> b.dropLast(k) + p }
        assertEquals("Ну Прмвет", back(c, "Ну Привет "))
        // Перенос и знак — разделитель остаётся.
        assertEquals("Ну Прмвет\n", back(c.copy(separator = "\n"), "Ну Привет\n"))
        assertEquals("Ну Прмвет,", back(c.copy(separator = ","), "Ну Привет,"))
        // Первая отмена свайпом — только счёт: не запрещено, слово не «моё».
        learner.undone("Прмвет", "Привет", separatorKept = true)
        assertFalse(store.forbidden("прмвет", "привет"))
        assertNull(store.pair("прмвет", ""))
        // Вторая — запрет и «моё» слово.
        learner.finished("Прмвет", "Привет", SuggestLog.How.AUTOCORRECT, Lang.RU, text)
        learner.undone("Прмвет", "Привет", separatorKept = true)
        assertTrue(store.forbidden("прмвет", "привет"))
        assertEquals(Learned.PICK, store.pair("прмвет", "")!!.count)
        // После ⌫ (разделитель стёрт) — как тап по исходному.
        assertEquals(6 to "Прмвет", CorrectionUndo.swipeBack(c, "Ну Привет"))
        // Нечего отменять: замены перед курсором уже нет.
        assertNull(CorrectionUndo.swipeBack(c, "Ну Привет дома "))
    }
}
