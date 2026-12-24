package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Сборка 323: обновление 321/322 → 323. Хранилище voicelab_hotwords (строки P/W/M/X) не меняется;
 * слова пользователя — на месте и без файла терминов, и с новым; удалённые не возвращаются;
 * совпало с термином — одно слово, в написании пользователя; термин на барабане работает.
 */
class TermsUpgradeTest {
    /** Данные в формате 321: пары, выученные, ручные, исключённые. */
    private val data321 = listOf(
        "P\tзум\tZoom\t1",
        "P\tкубер\tKubernetes\t2",
        "W\tKubernetes\t3",
        "W\tИванов\t5",
        "M\tгоргаз",            // ручное, совпадает с термином 323 «горгаз»
        "M\tDOMCLICK",          // ручное, совпадает с «Domclick» — другое написание
        "M\tСабина",
        "X\tzoom",              // удалённое встроенное
        "X\tfigma",
    ).joinToString("\n", postfix = "\n")

    private class CountingStore(var data: String?) : CorrectionStore {
        var saves = 0
        override fun load(): String? = data
        override fun save(data: String) { saves++; this.data = data }
    }

    private val terms = repoTerms()

    @Test fun userWordsSurviveWithNewTermsFile() {
        val store = CountingStore(data321)
        val h = LearnedHotwords(store)
        val all = h.all(terms.hotwords, listOf("Петров"))
        for (w in listOf("Kubernetes", "Иванов", "горгаз", "DOMCLICK", "Сабина", "Петров")) assertTrue(w, w in all)
        // Удалённые встроенные не вернулись.
        assertFalse(all.any { it.equals("Zoom", true) || it.equals("Figma", true) })
        // Совпадение с термином — одно слово, в написании пользователя.
        assertEquals(1, all.count { it.equals("domclick", true) })
        assertTrue("DOMCLICK" in all && "Domclick" !in all)
        assertEquals(1, all.count { it.equals("горгаз", true) })
        // Порядок встроенного сохранён (написание — пользователя).
        assertTrue(all.indexOf("DOMCLICK") < all.indexOf("Сабина"))
        // Ничего не переписано: хранилище не тронуто.
        assertEquals(0, store.saves)
        assertEquals(data321, store.data)
    }

    @Test fun userWordsWithoutTermsFile() {
        val store = CountingStore(data321)
        val all = LearnedHotwords(store).all(TermDictionary.EMPTY.hotwords, emptyList())
        assertEquals(listOf("Kubernetes", "Иванов", "горгаз", "DOMCLICK", "Сабина"), all)
        assertEquals(0, store.saves)
    }

    @Test fun termsFileAppearsLater() {
        val store = CountingStore(data321)
        val h = LearnedHotwords(store)
        var dict = TermDictionary.EMPTY
        val before = h.all(dict.hotwords, emptyList())
        dict = terms
        val after = h.all(dict.hotwords, emptyList())
        assertTrue(after.containsAll(before))
        assertTrue("Kotlin" in after && "Zoom" !in after)
        assertEquals(data321, store.data)
    }

    /** Термин на барабане работает, хотя слово пользователя пишется иначе. */
    @Test fun drumStillOffersTerm() {
        val e = VariantEngine(terms, PersonalCorrections(MemoryCorrectionStore()))
        assertTrue(e.variants(listOf("дом", "клик"), 0).any { it.text == "Domclick" && it.kind == VariantKind.TERM })
    }

    /** Строки P/W/M/X после обычной правки пишутся в том же формате (формат не менялся). */
    @Test fun formatUnchangedOnSave() {
        val store = CountingStore(data321)
        val h = LearnedHotwords(store)
        h.confirm("рома", "Роман")
        val lines = store.data!!.lines().filter { it.isNotEmpty() }
        assertTrue(lines.all { it.substringBefore('\t') in setOf("P", "W", "M", "X") })
        for (l in data321.lines().filter { it.startsWith("M") || it.startsWith("X") || it.startsWith("W") }) assertTrue(l, l in lines)
    }
}
