package ru.voicelab.variants

import org.junit.Assert.*
import org.junit.Test

class DictationRulesTest {
    private val store = MemoryCorrectionStore()
    // На Android признак Emoji даёт ICU. Для JVM достаточно символов из примеров ниже.
    private fun reopen() = DictationRules(store) {
        it in setOf(0x2764, 0x1F44D, 0x1F3FD, 0x1F469, 0x1F467, 0x1F466)
    }
    private val rules = reopen()

    private fun save(from: String, to: String) = rules.save(requireNotNull(DictationRules.rule(from, to)))
    private fun say(text: String, prefix: String = "") = DictationComposer(prefix).run {
        update(listOf(text))
        finish(rules)
    }

    @Test fun explicitRulesOnly() {
        assertEquals("Привет запятая как дела", say("Привет запятая как дела").text)
        save("запятая", ",")
        val r = say("Привет ЗАПЯТАЯ как дела")
        assertEquals("Привет, как дела", r.text)
        assertEquals("Привет ЗАПЯТАЯ как дела", r.original)
        assertEquals(1, r.count)
    }

    @Test fun emojiRunIsCompactAndKeepsTheOriginalForUndo() {
        save("сердечко", "❤️")
        val composer = DictationComposer()
        composer.update(listOf("Сердечко,", "сердечко,", "сердечко."))
        val result = composer.finish(reopen())
        assertEquals("❤️❤️❤️", result.text)
        assertEquals("Сердечко, сердечко, сердечко.", result.original)
        assertEquals(3, result.count)
        assertEquals("❤️❤️❤️", say("Сердечко,сердечко , сердечко.").text)
    }

    @Test fun compactEmojiWithOrWithoutCommasAndSeparatePeriodToken() {
        save("сердечко", "❤️")
        for (words in listOf(
            listOf("Сердечко", "сердечко", "сердечко"),
            listOf("Сердечко,", "сердечко", "сердечко", "."),
            listOf("Сердечко сердечко, сердечко."),
        )) {
            val c = DictationComposer()
            c.update(words)
            assertEquals("❤️❤️❤️", c.finish(rules).text)
        }
        assertEquals("Люблю ❤️❤️❤️", say("Люблю сердечко сердечко сердечко.").text)
        assertEquals("❤️", say("Сердечко.").text)
    }

    @Test fun onlyDropFinalAutomaticPeriodAfterEmoji() {
        save("сердечко", "❤️")
        save("точка", ".")
        assertEquals("❤️❤️.", say("сердечко, сердечко точка.").text)
        assertEquals("❤️❤️. Ещё слово.", say("Сердечко, сердечко. Ещё слово.").text)
        assertEquals("❤️❤️!", say("сердечко сердечко!").text)
        assertEquals("❤️❤️...", say("сердечко сердечко...").text)
        assertEquals("❤️\n❤️", say("Сердечко\nсердечко.").text)
        assertEquals("❤️❤️ и кошка.", say("сердечко сердечко и кошка.").text)
    }

    @Test fun emojiSpacingAndPeriodTypedOnKeyboardArePreserved() {
        save("сердечко", "❤️")
        val c = DictationComposer()
        c.update(listOf("сердечко", "сердечко", "сердечко"), listOf(0.1, 1.0, 1.9))
        c.type(" ", 0.5)
        c.type(".", 2.2)
        assertEquals("❤️ ❤️❤️.", c.finish(rules).text)
    }

    @Test fun emojiRunsSupportPhrasesDifferentSymbolsAndJoinedEmoji() {
        save("сердечко", "❤")
        save("палец вверх", "👍🏽")
        save("семья", "👩‍👩‍👧‍👦")
        save("кнопка", "1️⃣")
        assertEquals("❤1️⃣❤", say("сердечко, кнопка, сердечко").text)
        assertEquals("Да, ❤👍🏽👩‍👩‍👧‍👦, спасибо!", say("Да, сердечко, палец вверх, семья, спасибо!").text)
        assertEquals("❤, слово, ❤", say("сердечко, слово, сердечко").text)
        assertEquals("❤,\n❤", say("сердечко,\nсердечко").text)
    }

    @Test fun explicitCommaTypedOrSpokenBetweenEmojiStays() {
        save("сердечко", "❤️")
        save("запятая", ",")
        assertEquals("❤️, ❤️", say("сердечко запятая сердечко").text)
        val c = DictationComposer()
        c.update(listOf("сердечко", "сердечко,", "сердечко"), listOf(0.1, 1.0, 1.9))
        c.type(",", 0.5)
        assertEquals("❤️, ❤️❤️", c.finish(rules).text)
        assertEquals("❤️, ❤️", say("сердечко", "❤️,").text)
    }

    @Test fun nonEmojiAndMixedTextKeepTheirCommas() {
        save("москва", "Москва")
        save("один", "1")
        save("спасибо", "Спасибо ❤️")
        save("сердечко", "❤️")
        assertEquals("Москва, Москва, 1, 1, ❤️, Спасибо ❤️, ❤️",
            say("москва, москва, один, один, сердечко, спасибо, сердечко.").text)
    }

    @Test fun matchesRepeatedWordsAndSkipsDuplicates() {
        save("запятая", ",")
        save("точка", ".")
        assertEquals("Да, нет, да.", say("Да, запятая нет запятая, да точка.").text)
        assertEquals("Один, два", say("Один запятая запятая два").text)
        assertEquals("Ещё, дальше", say("запятая дальше", "Ещё ").text)
    }

    @Test fun spokenMarkReplacesRecognizedPeriodButLeavesManualText() {
        save("вопросительный знак", "?")
        save("запятая", ",")
        assertEquals("Как дела? Привет,", say("Как дела вопросительный знак. Привет запятая.").text)
        val c = DictationComposer()
        c.update(listOf("Как", "дела", "вопросительный", "знак"))
        c.type("...", 1.0)
        assertEquals("Как дела?...", c.finish(rules).text)
    }

    @Test fun shorterMatchSurvivesPartialPhraseAndDeletion() {
        save("эм", "M")
        save("эм си пи", "MCP")
        assertEquals("M си и MCP", say("эм си и эм си пи").text)
        rules.delete(requireNotNull(rules.lookup("эм си пи")))
        assertEquals("M си пи", say("эм си пи").text)
    }

    @Test fun longestPhraseWinsAndResultsAreNeverRescanned() {
        save("чат", "чаты")
        save("чат джи пи ти", "ChatGPT")
        save("ChatGPT", "другое")
        save("Эм Си Пи", "MCP")
        assertEquals("ChatGPT и MCP, чаты", say("Чат джи  пи ти и эм си пи, чат").text)
        assertEquals("чатик чат-бот", say("чатик чат-бот").text)
        assertEquals("эм, си пи\nэм\nси пи", say("эм, си пи\nэм\nси пи").text)
    }

    @Test fun saveEditRenameDeleteAndRestart() {
        save("эм си пи", "MCP")
        val reopened = reopen()
        val first = requireNotNull(reopened.lookup(" ЭМ  си ПИ "))
        assertEquals("MCP", first.target)
        reopened.save(requireNotNull(DictationRules.rule("ЭМ СИ ПИ", "МСП")))
        assertEquals(1, reopened.list.size)
        val other = requireNotNull(DictationRules.rule("хоум ассистент", "Home Assistant"))
        reopened.save(other, reopened.list.single())
        assertNull(reopen().lookup(first.source))
        assertEquals(other, reopen().list.single())
        reopened.delete(other)
        assertTrue(reopen().list.isEmpty())
    }

    @Test fun emptyRemovalOrSelfReplacementCannotBeSaved() {
        assertNull(DictationRules.rule("", ","))
        assertNull(DictationRules.rule("слово", " "))
        assertNull(DictationRules.rule("слово", "слово"))
        assertNull(DictationRules.rule("одно\nдва", "три"))
        assertNull(DictationRules.rule("а", "1\n2"))
        assertNotNull(DictationRules.rule("мск", "МСК"))
    }

    @Test fun resumeDoesNotRewriteOldText() {
        save("запятая", ",")
        save("привет мир", "фраза")
        assertEquals("запятая привет мир, да", say("мир запятая да", "запятая привет").text)
        assertEquals("запятая", say("", "запятая").text)
    }

    @Test fun typedWordsAndEditsDoNotBecomeDictation() {
        save("слово", "другое")
        val c = DictationComposer("слово")
        c.update(listOf("слово", "слово"))
        c.insertAt(6, "слово ")
        assertEquals("слово слово другое другое", c.finish(rules).text)
        c.replaceText("слово слово новое слово")
        assertEquals("слово слово новое другое", c.finish(rules).text)
        val typed = DictationComposer()
        typed.type("слово", 1.0)
        assertEquals("слово", typed.finish(rules).text)
    }

    @Test fun timedBreakDoesNotConnectPhrasesOrLosePriorSpeech() {
        save("первый", "1")
        save("первый второй", "12")
        save("второй", "2")
        val c = DictationComposer()
        c.update(listOf("первый", "второй"), listOf(0.3, 1.6))
        c.newline(0.8)
        assertEquals("1\n2", c.finish(rules).text)
    }

    @Test fun erasedAndInterimWordsDoNotLeakIntoResult() {
        save("точка", ".")
        val c = DictationComposer()
        c.update(listOf("Вот", "точка"))
        c.update(listOf("Вот", "строка"))
        assertEquals("Вот строка", c.finish(rules).text)
        c.backspace()
        c.update(listOf("Вот", "строка", "точка"))
        assertEquals("Вот.", c.finish(rules).text)
    }

    @Test fun manuallyInsertedSpaceSplitsAnOtherwiseMatchingPhrase() {
        save("альфа бета", "АБ")
        val c = DictationComposer()
        c.update(listOf("альфа", "бета"), listOf(0.1, 1.2))
        c.type(" ", 0.55)
        assertEquals("альфа бета", c.finish(rules).text)
    }

    @Test fun editingInsideWordProtectsTheNewText() {
        save("слово", "текст")
        val c = DictationComposer()
        c.update(listOf("слво", "слово"))
        c.insertAt(2, "о")
        assertEquals("слово текст", c.finish(rules).text)
    }

    @Test fun storageIsSeparateFromPersonalCorrections() {
        val suggestions = PersonalCorrections(MemoryCorrectionStore())
        suggestions.remember("запятая", "запятые")
        assertEquals("запятая", say("запятая").text)
        save("запятая", ",")
        assertEquals(",", say("запятая").text)
        assertEquals(listOf("запятые"), suggestions.lookup("запятая"))
    }
}
