package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VariantEngineTest {

    private fun engine(store: CorrectionStore = MemoryCorrectionStore()) =
        VariantEngine(repoTerms(), PersonalCorrections(store))

    @Test fun hotwordsFromTermsFile() {
        val hotwords = repoTerms().hotwords
        assertEquals(
            listOf("Zoom", "Figma", "Telegram", "Ozon", "М.Видео", "merge request", "staging",
                "GitLab", "Jira", "dashboard", "Google Docs"),
            hotwords.take(11)
        )
        assertTrue(hotwords.size >= 950)
        assertTrue("FUTO" in hotwords)
        assertEquals(hotwords.size, hotwords.map { it.lowercase() }.distinct().size)
    }

    @Test fun zomToZoom() {
        val v = engine().variants(listOf("ЗОМ"), 0)
        assertEquals("Zoom", v.first().text)
        assertEquals(VariantKind.TERM, v.first().kind)
    }

    @Test fun jiraVariants() {
        assertEquals("Jira", engine().variants(listOf("джира"), 0).first().text)
        assertEquals("Jira", engine().variants(listOf("ДжР"), 0).first().text)
    }

    @Test fun mergeRequestPhrase() {
        val words = listOf("открой", "мердж", "реквест")
        val fromFirst = engine().variants(words, 1).first()
        assertEquals(Variant("merge request", 1, 2, VariantKind.TERM), fromFirst)
        val fromSecond = engine().variants(words, 2).first()
        assertEquals(Variant("merge request", 1, 2, VariantKind.TERM), fromSecond)
    }

    @Test fun otherTerms() {
        val e = engine()
        assertEquals("GitLab", e.variants(listOf("гитлаб"), 0).first().text)
        assertEquals("staging", e.variants(listOf("стейджинг"), 0).first().text)
        assertEquals("dashboard", e.variants(listOf("дашборд"), 0).first().text)
        assertEquals("Ozon", e.variants(listOf("озон"), 0).first().text)
        assertEquals("Figma", e.variants(listOf("фигма"), 0).first().text)
        assertEquals("Telegram", e.variants(listOf("телеграм"), 0).first().text)
        assertEquals(Variant("Google Docs", 0, 1, VariantKind.TERM), e.variants(listOf("гугл", "докс"), 0).first())
        assertEquals(Variant("М.Видео", 0, 1, VariantKind.TERM), e.variants(listOf("эм", "видео"), 1).first())
    }

    @Test fun noCaseToggle() {
        assertTrue(engine().variants(listOf("романом"), 0).none { it.text == "Романом" })
    }

    @Test fun personalCorrectionFirstAfterOneUse() {
        val store = MemoryCorrectionStore()
        val e = engine(store)
        e.personal.remember("Рома", "Роман")
        val v = e.variants(listOf("Рома"), 0)
        assertEquals(Variant("Роман", 0, 0, VariantKind.PERSONAL), v.first())
        // Сохранено и читается заново (как после перезапуска клавиатуры).
        assertEquals("Роман", engine(store).variants(listOf("рома"), 0).first().text)
    }

    @Test fun undoRemovesOnlyTheLastVoteForTheChosenVariant() {
        val store = MemoryCorrectionStore()
        val personal = PersonalCorrections(store)
        personal.remember("Рома", "Роман")
        personal.remember("Рома", "Роме")
        personal.remember("Рома", "Роме")
        assertEquals("Роме", personal.lookup("рома").first())
        personal.undoChoice("Рома", "Роме")
        assertEquals(listOf("Роман", "Роме"), PersonalCorrections(store).lookup("рома"))
        personal.undoChoice("Рома", "Роме")
        assertEquals(listOf("Роман"), PersonalCorrections(store).lookup("рома"))
    }

    @Test fun orderAndLimit() {
        val e = engine()
        e.personal.remember("зум", "зумер")
        val v = e.variants(listOf("зум"), 0)
        assertEquals(listOf(VariantKind.PERSONAL, VariantKind.TERM), v.map { it.kind })
        assertTrue(v.size <= 5)
        repeat(8) { e.personal.remember("тест", "вариант$it") }
        assertEquals(5, e.variants(listOf("тест"), 0).size)
    }

    @Test fun noVariantsForPlainWordExceptCase() {
        val v = engine().variants(listOf("123"), 0)
        assertTrue(v.isEmpty())
    }
}
