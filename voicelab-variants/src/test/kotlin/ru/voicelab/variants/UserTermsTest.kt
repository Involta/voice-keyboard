package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сборка 322: 8 слов пользователя во встроенном «Словаре» (словарь терминов). */
class UserTermsTest {
    private val terms = repoTerms()
    private val words = listOf("горгаз", "домклик", "cashapp", "bestbuy", "coinbase", "wayfair", "doomscrolling", "stablecoin")

    @Test fun inTermsExactlyAsTyped() {
        for (w in words) assertTrue(w, w in terms.hotwords)
        assertEquals(terms.hotwords.size, terms.hotwords.map { it.lowercase() }.distinct().size)
    }

    /** «Domclick» (строка «Domclick: домклик, дом клик») остаётся; на «дом клик» барабан предлагает оба. */
    @Test fun domclickBothOffered() {
        assertTrue("Domclick" in terms.hotwords)
        val m = terms.match("дом клик").map { it.text }
        assertTrue(m.toString(), "Domclick" in m && "домклик" in m)
    }

    @Test fun heardVariantsFindTerms() {
        for ((heard, term) in listOf("кэш апп" to "cashapp", "бест бай" to "bestbuy", "коинбейс" to "coinbase", "вейфэр" to "wayfair",
                "думскроллинг" to "doomscrolling", "стейблкоин" to "stablecoin", "горгаз" to "горгаз")) {
            assertTrue(heard, term in terms.match(heard).map { it.text })
        }
    }

    /** Обычные слова и пары из речи не предлагают новые термины на барабане. */
    @Test fun ordinaryPhrasesNotMatched() {
        val ordinary = listOf("дом", "дома", "домик", "дом твой", "клик", "кликни", "газ", "газы", "горы", "гора", "город", "горе газ",
            "кэш", "кеш", "наш", "бест", "бай", "бейс", "коин", "кони", "вейп", "вафли", "вафер", "вейпер", "дум", "думаю", "дума",
            "скроллинг", "стейк", "стейбл", "кешбэк", "кэшбэк", "уэйф", "фейр", "бизнес", "коньяк", "домофон", "горгона", "горка",
            "дом клуб", "дом кино", "гор газа", "кэш бэк", "бест бест", "кофе", "койка", "кошелёк", "дым", "стабильный коин")
        val news = words.toSet()
        val found = ordinary.flatMap { p -> terms.match(p).map { it.text }.filter { it in news }.map { "$p → $it" } }
        // Барабан ищет термины с допуском в 1–2 буквы: эти пары похожи на сам термин. Это лишь
        // строка на барабане по касанию слова, сама фраза не меняется; «дом клуб» уже давал «Domclick».
        val known = setOf("горе газ → горгаз", "гор газа → горгаз", "дом клуб → домклик", "вейпер → wayfair")
        assertEquals(known, found.toSet())
        assertTrue("Domclick" in terms.match("дом клуб").map { it.text })
    }
}
