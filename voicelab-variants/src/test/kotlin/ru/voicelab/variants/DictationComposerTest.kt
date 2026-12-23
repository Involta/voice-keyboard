package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationComposerTest {
    private fun w(s: String) = DictationComposer.split(s)

    @Test
    fun highlightsLastWord() {
        val c = DictationComposer()
        val v = c.update(w("привет как дела"))
        assertEquals("привет как дела", v.text)
        assertEquals("дела", v.text.substring(v.highlightStart, v.highlightEnd))
    }

    @Test
    fun backspaceRemovesWordAndItDoesNotReturn() {
        val c = DictationComposer()
        c.update(w("привет как дела"))
        var v = c.backspace()
        assertEquals("привет как", v.text)
        assertEquals("как", v.text.substring(v.highlightStart, v.highlightEnd))
        // Поток продолжает присылать стёртое слово — оно не возвращается.
        v = c.update(w("привет как дела"))
        assertEquals("привет как", v.text)
        // Новое слово после стирания появляется.
        v = c.update(w("привет как дела сегодня"))
        assertEquals("привет как сегодня", v.text)
    }

    @Test
    fun repeatedBackspaceRemovesPreviousWords() {
        val c = DictationComposer()
        c.update(w("раз два три"))
        c.backspace()
        val v = c.backspace()
        assertEquals("раз", v.text)
        assertEquals("", c.backspace().text)
        assertEquals("", c.backspace().text)
    }

    @Test
    fun revisedTailBeforeBoundaryIsIgnored() {
        val c = DictationComposer()
        c.update(w("один два"))
        c.backspace()
        // Гипотеза переписала стёртое слово — всё равно не показываем.
        assertEquals("один", c.update(w("один дважды")).text)
        // Гипотеза стала короче — ничего не ломается.
        assertEquals("один", c.update(w("один")).text)
    }

    @Test
    fun newlineKeepsModelCaseOfNextWord() {
        val c = DictationComposer()
        c.update(w("первая строка"))
        var v = c.newline()
        assertEquals("первая строка\n", v.text)
        assertEquals(-1, v.highlightStart)
        v = c.update(w("первая строка вторая строка"))
        assertEquals("первая строка\nвторая строка", v.text)
        assertEquals("строка", v.text.substring(v.highlightStart, v.highlightEnd))
    }

    @Test
    fun backspaceAfterNewlineRemovesNewline() {
        val c = DictationComposer()
        c.update(w("строка"))
        c.newline()
        assertEquals("строка", c.backspace().text)
    }

    @Test
    fun newlineAtStart() {
        val c = DictationComposer()
        assertEquals("\n", c.newline().text)
        assertEquals("\nпривет", c.update(w("привет")).text)
    }

    @Test
    fun wordAfterNewlineStaysLowercaseAfterBackspace() {
        val c = DictationComposer()
        c.newline()
        c.update(w("раз два"))
        assertEquals("\nраз", c.backspace().text)
    }

    private fun hl(v: DictationComposer.View) =
        if (v.highlightStart < 0) null else v.text.substring(v.highlightStart, v.highlightEnd)

    @Test
    fun backspaceWithoutHighlightErasesWordBeforeCursorAtEnd() {
        // Курсор в конце поля, диктовка ещё ничего не дала — подсветки нет.
        val c = DictationComposer("Привет как дела")
        var v = c.update(emptyList())
        assertEquals(null, hl(v))
        v = c.backspace()
        assertEquals("Привет как", v.text)
        assertEquals("как", hl(v))
    }

    @Test
    fun backspaceInMiddleErasesOnlyBeforeCursor() {
        // Диктовка в середине текста: composer знает только текст перед курсором.
        val c = DictationComposer("Раз два ")
        c.update(w("три"))
        var v = c.backspace()
        assertEquals("Раз два", v.text)
        assertEquals("два", hl(v))
        v = c.backspace()
        assertEquals("Раз", v.text)
        // Стёртое слово диктовки не возвращается из гипотезы.
        assertEquals("Раз", c.update(w("три")).text)
        assertEquals("Раз четыре", c.update(w("три четыре")).text)
    }

    @Test
    fun backspaceErasesNewlineBeforeCursorFirst() {
        val c = DictationComposer("Первая строка\n")
        var v = c.backspace()
        assertEquals("Первая строка", v.text)
        assertEquals("строка", hl(v))
        v = c.backspace()
        assertEquals("Первая", v.text)
    }

    @Test
    fun backspaceErasesWordWithPunctuationAndSpaceBefore() {
        val c = DictationComposer("Да, конечно, хорошо.")
        assertEquals("Да, конечно,", c.backspace().text)
        assertEquals("Да,", c.backspace().text)
        val v = c.backspace()
        assertEquals("", v.text)
        assertEquals(null, hl(v))
    }

    @Test
    fun backspaceOnEmptyDoesNothing() {
        val c = DictationComposer()
        assertEquals("", c.backspace().text)
        assertEquals("", c.backspace().text)
        assertEquals("слово", c.update(w("слово")).text)
    }

    @Test
    fun repeatedBackspaceWithoutHighlightWalksBack() {
        val c = DictationComposer("один два три четыре")
        c.update(emptyList())
        assertEquals("один два три", c.backspace().text)
        assertEquals("один два", c.backspace().text)
        assertEquals("один", c.backspace().text)
        assertEquals("", c.backspace().text)
        assertEquals("", c.backspace().text)
    }

    @Test
    fun fieldWordIsNotHighlightedBeforeBackspace() {
        val c = DictationComposer("старый текст")
        val v = c.update(emptyList())
        assertEquals("старый текст", v.text)
        assertEquals(null, hl(v))
        assertEquals("новое", hl(c.update(w("новое"))))
    }

    @Test
    fun lateWordBeforeBreakShowsStaysAbove() {
        val c = DictationComposer()
        c.update(w("первая"), listOf(0.5))
        // ↵ в 1.2 с: новая строка видна сразу, курсор на ней; перенос ждёт распознавания.
        assertEquals("первая\n", c.newline(1.2).text)
        assertTrue(c.breakWaiting)
        // «строка» сказана до нажатия, распозналась позже — допечатывается над переносом.
        assertEquals("первая строка\n", c.update(w("первая строка"), listOf(0.5, 1.1)).text)
        assertFalse(c.resolve(1.28))   // звук до нажатия + запас ещё не обработан
        assertFalse(c.resolve(1.92))   // первый шаг после нажатия: запомнили слова до него
        assertTrue(c.resolve(2.56))    // на следующем шаге те же — устоялись, перенос
        assertFalse(c.breakWaiting)
        assertEquals("первая строка\n", c.view().text)
        val v = c.update(w("первая строка вторая"), listOf(0.5, 1.1, 2.0))
        assertEquals("первая строка\nвторая", v.text)
        assertEquals("вторая", v.text.substring(v.highlightStart, v.highlightEnd))
    }

    @Test
    fun wordAfterBreakShownGoesBelowOldLineFrozen() {
        val c = DictationComposer()
        c.update(w("раз"), listOf(0.4))
        c.newline(1.0)
        assertFalse(c.resolve(1.4))
        assertTrue(c.resolve(2.0))
        assertEquals("раз\n", c.view().text)
        // Слово сказано до нажатия, но распозналось после появления переноса — уже на новой строке.
        assertEquals("раз\nдва", c.update(w("раз два"), listOf(0.4, 0.9)).text)
        // Гипотеза переписала слово над переносом — прошлая строка не меняется.
        assertEquals("раз\nдва", c.update(w("рас два"), listOf(0.4, 0.9)).text)
    }

    @Test
    fun wordsAfterPressMoveBelowWhenBreakShows() {
        val c = DictationComposer()
        c.update(w("раз"), listOf(0.4))
        c.newline(1.0)
        // Слово после нажатия распозналось, пока перенос ждёт: сразу под ним.
        assertEquals("раз\nдва", c.update(w("раз два"), listOf(0.4, 1.4)).text)
        c.resolve(1.4)
        c.resolve(2.0)
        assertEquals("раз\nдва", c.view().text)
    }

    @Test
    fun breakShowsAfterTimeoutEvenIfWordsKeepChanging() {
        val c = DictationComposer()
        c.update(w("раз"), listOf(0.4))
        c.newline(1.0)
        assertFalse(c.resolve(1.4))
        c.update(w("раз два"), listOf(0.4, 0.9))
        assertFalse(c.resolve(2.0))    // слова до нажатия изменились — ждём дальше
        c.update(w("раз дважды"), listOf(0.4, 0.9))
        assertTrue(c.resolve(2.6))     // 1,6 с после нажатия > таймаута 1,5 с
        assertEquals("раз дважды\n", c.view().text)
    }

    @Test
    fun wordFinishedBeforePressStaysAboveDespiteLateTimestamps() {
        // «один два три» — звук слов 0,2–0,6 / 0,8–1,2 / 1,4–1,8 с, ↵ в 2,0 с, потом «четыре пять шесть»
        // с 2,6 с. Метки модели запаздывают: начало на 0,3–0,5 с, конец «три» (2,3 с) — уже после нажатия.
        val c = DictationComposer()
        c.update(w("один два три"), listOf(0.5, 1.2, 1.9))
        c.newline(2.0)
        assertFalse(c.resolve(2.56))
        c.update(w("один два три четыре"), listOf(0.5, 1.2, 1.9, 3.1))
        assertTrue(c.resolve(3.2))
        assertEquals("один два три\nчетыре", c.view().text)
        assertEquals("один два три\nчетыре пять шесть",
            c.update(w("один два три четыре пять шесть"), listOf(0.5, 1.2, 1.9, 3.1, 3.6, 4.2)).text)
    }

    @Test
    fun wordStartedAfterPressGoesBelow() {
        val c = DictationComposer()
        c.update(w("раз"), listOf(0.6))
        // ↵ в 1,0 с, «два» начато в 1,1 с: метка начала 1,5 с — позже нажатия + запаса.
        c.newline(1.0)
        c.update(w("раз два"), listOf(0.6, 1.5))
        c.resolve(1.92)
        assertTrue(c.resolve(2.56))
        assertEquals("раз\nдва", c.view().text)
    }

    @Test
    fun newlineShowsAtOnceLateWordsGoAboveCursorBelow() {
        val c = DictationComposer()
        c.update(w("один два"), listOf(0.5, 1.2))
        val v = c.newline(2.0)
        assertEquals("один два\n", v.text)
        assertEquals(-1, v.highlightStart)          // курсор на пустой новой строке
        // «три» сказано до нажатия, распозналось после — на верхней строке, курсор остаётся внизу.
        assertEquals("один два три\n", c.update(w("один два три"), listOf(0.5, 1.2, 1.9)).text)
        assertEquals("один два три\nчетыре", c.update(w("один два три четыре"), listOf(0.5, 1.2, 1.9, 2.8)).text)
    }

    @Test
    fun typedCommaStaysAfterWordsSaidBeforeIt() {
        val c = DictationComposer()
        c.update(w("раз два"), listOf(0.4, 0.9))
        assertEquals("раз два,", c.type(",", 1.3).text)
        // «три» сказано до запятой, распозналось позже — перед ней; «четыре» после — за ней.
        assertEquals("раз два три,", c.update(w("раз два три"), listOf(0.4, 0.9, 1.2)).text)
        assertEquals("раз два три, четыре", c.update(w("раз два три четыре"), listOf(0.4, 0.9, 1.2, 1.9)).text)
        assertFalse(c.breakWaiting)                  // запятая не подсвечивает ↵
        assertFalse(c.resolve(1.92))
        assertTrue(c.resolve(2.56))
        // Текст до запятой закреплён: модель его больше не переписывает.
        assertEquals("раз два три, четыре пять",
            c.update(w("рас два при четыре пять"), listOf(0.4, 0.9, 1.2, 1.9, 2.4)).text)
    }

    @Test
    fun typedCommaThenNewline() {
        val c = DictationComposer()
        c.update(w("раз"), listOf(0.4))
        c.type(",", 1.0)
        assertEquals("раз,\n", c.newline(1.5).text)
        assertEquals("раз,\nдва", c.update(w("раз два"), listOf(0.4, 2.0)).text)
        c.resolveAll()
        assertEquals("раз,\nдва", c.view().text)
    }

    @Test
    fun commaInsertedInTheMiddleStaysInPlace() {
        val c = DictationComposer("Привет ")
        c.update(w("раз два три"), listOf(0.4, 0.9, 1.4))
        // Запятая после «раз» (позиция 10 в «Привет раз два три»).
        assertEquals("Привет раз, два три", c.insertAt(10, ",").text)
        assertEquals("Привет раз, два три четыре", c.update(w("раз два три четыре"), listOf(0.4, 0.9, 1.4, 2.0)).text)
        // В тексте до диктовки — тоже на месте.
        assertEquals("Привет! раз, два три четыре", c.insertAt(6, "!").text)
    }

    @Test
    fun backspaceCancelsWaitingComma() {
        val c = DictationComposer()
        c.update(w("раз"), listOf(0.4))
        c.type(",", 1.0)
        assertEquals("раз", c.backspace().text)
    }

    @Test
    fun backspaceCancelsWaitingBreak() {
        val c = DictationComposer()
        c.update(w("раз два"), listOf(0.4, 0.9))
        c.newline(1.0)
        // ⌫ отменяет ждущий перенос, слово не стирается.
        assertEquals("раз два", c.backspace().text)
        assertFalse(c.breakWaiting)
        c.resolve(5.0)
        assertEquals("раз два", c.view().text)
        assertEquals("раз", c.backspace().text)
    }

    @Test
    fun stopShowsWaitingBreak() {
        val c = DictationComposer()
        c.update(w("раз два"), listOf(0.4, 0.9))
        c.newline(1.0)
        c.resolveAll()
        assertEquals("раз два\nтри", c.update(w("раз два три"), listOf(0.4, 0.9, 1.6)).text)
        // ⌫ после появившегося переноса стирает слово, перенос остаётся.
        assertEquals("раз два\n", c.backspace().text)
        assertEquals("раз два", c.backspace().text)
    }

    @Test
    fun newWordTakesCaseOfErasedLowercase() {
        val c = DictationComposer()
        c.update(w("Привет как дела"))
        assertEquals("Привет как", c.backspace().text)
        // Модель написала «Твои» с заглавной — стёрто было «дела», значит со строчной.
        assertEquals("Привет как твои", c.update(w("Привет как дела Твои")).text)
        // Дальше слова как есть.
        assertEquals("Привет как твои Дела", c.update(w("Привет как дела Твои Дела")).text)
    }

    @Test
    fun newWordTakesCaseOfErasedCapital() {
        val c = DictationComposer()
        c.update(w("Привет"))
        assertEquals("", c.backspace().text)
        assertEquals("Здравствуй", c.update(w("Привет здравствуй")).text)
    }

    @Test
    fun severalBackspacesUseLastErasedWord() {
        val c = DictationComposer()
        c.update(w("Раз два три"))
        c.backspace()
        c.backspace()
        // Последним стёрто «два» — новое на его месте со строчной.
        assertEquals("Раз пять", c.update(w("Раз два три Пять")).text)
        c.backspace()
        c.backspace()
        // Стёрты «пять», потом «Раз» — новое с заглавной.
        assertEquals("Шесть", c.update(w("Раз два три Пять шесть")).text)
    }

    @Test
    fun allCapsWordsKeepTheirCase() {
        val c = DictationComposer()
        c.update(w("Скачай файл"))
        c.backspace()
        // Стёрто «файл», но APK остаётся заглавными.
        assertEquals("Скачай APK", c.update(w("Скачай файл APK")).text)
        val d = DictationComposer()
        d.update(w("Открой ПК"))
        d.backspace()
        // Стёрто «ПК» (аббревиатура) — регистр нового слова не меняется.
        assertEquals("Открой Ноутбук", d.update(w("Открой ПК Ноутбук")).text)
    }

    // Точка двойным пробелом во время записи: слово перед пробелами распознаётся позже нажатий.
    @Test
    fun doubleSpaceBeforeWordIsRecognizedGivesPeriod() {
        val c = DictationComposer()
        c.update(listOf("привет"), listOf(0.2))
        // «как» сказано, но ещё не распознано; два пробела в 1,0 и 1,2 с.
        c.type(" ", 1.0)
        assertEquals("привет. ", c.type(" ", 1.2).text)
        // Пришло «как» (начато до пробелов) и «дела» (после): точка между ними.
        c.update(listOf("привет", "как", "дела"), listOf(0.2, 0.6, 1.6))
        assertEquals("привет как. дела", c.view().text)
    }

    @Test
    fun doubleSpaceAfterCommittedSpace() {
        val c = DictationComposer()
        c.update(listOf("привет"), listOf(0.2))
        c.type(" ", 1.0)
        c.update(listOf("привет"), listOf(0.2)); c.resolve(1.4)
        c.update(listOf("привет"), listOf(0.2)); c.resolve(1.6)
        assertEquals("привет ", c.view().text)
        assertEquals("привет. ", c.type(" ", 1.7).text)
    }

    @Test
    fun doubleSpaceNotAfterPunctuationOrWithWordsBetween() {
        val c = DictationComposer()
        c.update(listOf("привет"), listOf(0.2))
        c.type(",", 1.0); c.type(" ", 1.1)
        assertEquals("привет,  ", c.type(" ", 1.2).text)
        val d = DictationComposer()
        d.update(listOf("раз"), listOf(0.2))
        d.type(" ", 1.0)
        d.update(listOf("раз", "два"), listOf(0.2, 1.5))
        assertEquals("раз два ", d.type(" ", 2.0).text)
    }
}
