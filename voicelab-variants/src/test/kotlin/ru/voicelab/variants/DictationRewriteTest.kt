package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DictationRewriteTest {
    private val passport = Snippet(
        "паспортные данные",
        "ПАСПОРТ: серия 4000 номер 123456, выдан 15.12.2020, место рождения: Ленинград",
    )
    private val options = DictationRewrite.Options(snippetsEnabled = true, snippets = listOf(passport))

    @Test
    fun snippetWholeRecording() {
        val timing = Snippets.Timing(listOf("паспортные", "данные"), listOf(0.2, 0.9), listOf(0.8, 1.4), 1.8)
        assertEquals(passport.text, DictationRewrite.rewrite("паспортные данные", timing, options))
    }

    @Test
    fun snippetOnlyAsSeparatePhrase() {
        // Пауза после фразы (середина 2.0 между 1.4 и 2.6) — сниппет срабатывает.
        val timing = Snippets.Timing(
            listOf("мои", "данные", "паспортные", "данные", "готовы"),
            listOf(0.1, 0.5, 1.0, 1.4, 2.6),
            listOf(0.4, 0.9, 1.3, 1.8, 3.0),
            3.2,
            pauses = listOf(2.1),
        )
        // «Мои» и «данные» — до паузы? Нет: пауза только одна, после фразы «мои данные паспортные данные» —
        // значит это одна фраза, сниппет не срабатывает.
        assertEquals("мои данные паспортные данные готовы", DictationRewrite.rewrite("мои данные паспортные данные готовы", timing, options))
    }

    @Test
    fun snippetBetweenPauses() {
        val timing = Snippets.Timing(
            listOf("мои", "данные", "паспортные", "данные", "готовы"),
            listOf(0.1, 0.5, 1.6, 2.0, 3.1),
            listOf(0.4, 0.9, 1.9, 2.4, 3.5),
            3.7,
            pauses = listOf(1.2, 2.75),
        )
        assertEquals("мои данные " + passport.text + " готовы", DictationRewrite.rewrite("мои данные паспортные данные готовы", timing, options))
    }

    @Test
    fun snippetInsideSentenceWithoutPausesDoesNotFire() {
        val timing = Snippets.Timing(
            listOf("вот", "мои", "паспортные", "данные", "здесь"),
            listOf(0.1, 0.4, 0.8, 1.2, 1.7),
            listOf(0.3, 0.7, 1.1, 1.6, 2.0),
            2.2,
        )
        assertEquals("вот мои паспортные данные здесь", DictationRewrite.rewrite("вот мои паспортные данные здесь", timing, options))
    }

    @Test
    fun snippetTextKeptVerbatimWithNumbersOn() {
        val opts = options.copy(numbers = true)
        val timing = Snippets.Timing(listOf("паспортные", "данные"), listOf(0.2, 0.9), listOf(0.8, 1.4), 1.8)
        assertEquals(passport.text, DictationRewrite.rewrite("паспортные данные", timing, opts))
    }

    @Test
    fun numbersAndDatesAndSums() {
        val opts = DictationRewrite.Options(numbers = true)
        val result = DictationRewrite.rewrite("пятнадцатое декабря две тысячи двадцать шестого", null, opts)
        assertEquals("15.12.2026", result)
        assertEquals("пять тысяч рублей", DictationRewrite.rewrite("пять тысяч рублей", null, DictationRewrite.Options()))
        assertEquals("5 000 рублей", DictationRewrite.rewrite("пять тысяч рублей", null, opts))
    }

    @Test
    fun addressModeAndSnippet() {
        val address = DictationRewrite.Options(address = AddressKind.EMAIL)
        assertEquals("dench47@mail.ru", DictationRewrite.rewrite("денч сорок семь собака мэйл ру", null, address))
        val mailSnippet = Snippet("моя почта", "dench47@mail.ru")
        val opts = DictationRewrite.Options(address = AddressKind.EMAIL, snippetsEnabled = true, snippets = listOf(mailSnippet))
        val timing = Snippets.Timing(listOf("моя", "почта"), listOf(0.2, 0.6), listOf(0.5, 0.9), 1.2)
        assertEquals("dench47@mail.ru", DictationRewrite.rewrite("моя почта", timing, opts))
    }

    @Test
    fun stripSendCommand() {
        assertEquals("привет как дела", DictationRewrite.stripTrailingCommand("привет как дела отправить"))
        assertEquals("привет", DictationRewrite.stripTrailingCommand("привет, отправить"))
        assertEquals("", DictationRewrite.stripTrailingCommand("отправить"))
        assertEquals("", DictationRewrite.stripTrailingCommand("Отправить!"))
        assertNull(DictationRewrite.stripTrailingCommand("отправить жену в магазин"))
        assertNull(DictationRewrite.stripTrailingCommand("привет"))
    }

    @Test
    fun denisLiveSnippetsTest() {
        val sn = listOf(Snippet("ИНН", "0000 0000 0000"), Snippet("паспорт", "мда589\nриполл976\nомегтл"))
        val o = DictationRewrite.Options(snippetsEnabled = true, snippets = sn, numbers = false)
        val t1 = Snippets.Timing(listOf("Паспорт."), listOf(0.68), listOf(1.36), 2.0)
        assertEquals("мда589\nриполл976\nомегтл.", DictationRewrite.rewrite("Паспорт.", t1, o))
        val t2 = Snippets.Timing(listOf("ИНН."), listOf(0.3), listOf(1.3), 2.0)
        assertEquals("0000 0000 0000.", DictationRewrite.rewrite("ИНН.", t2, o))
    }

    @Test
    fun customSendWord() {
        assertEquals("привет", DictationRewrite.stripTrailingCommand("привет пиу", "пиу"))
        assertEquals("привет", DictationRewrite.stripTrailingCommand("привет, ПИУ!", "пиу"))
        assertNull(DictationRewrite.stripTrailingCommand("привет отправить", "пиу"))
        assertEquals("привет", DictationRewrite.stripTrailingCommand("привет send now", "send now"))
        assertEquals(2, DictationRewrite.matchesCommandSuffix(listOf("привет", "send", "now"), "send now"))
        assertEquals(1, DictationRewrite.matchesCommandSuffix(listOf("привет", "пиу."), "пиу"))
        assertEquals(0, DictationRewrite.matchesCommandSuffix(listOf("привет", "отправить"), "пиу"))
    }
}
