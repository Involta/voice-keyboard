package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedHotwordsTest {

    @Test
    fun twoConfirmationsAddWord() {
        val h = LearnedHotwords(MemoryCorrectionStore())
        assertFalse(h.confirm("Рома", "Роман"))
        assertEquals(emptyList<String>(), h.list)
        assertTrue(h.confirm("рома", "Роман"))
        assertEquals(listOf("Роман"), h.list)
        // Уже в списке — повторно не «добавляется».
        assertFalse(h.confirm("Рома", "Роман"))
        assertEquals(listOf("Роман"), h.list)
    }

    @Test
    fun differentPairsCountSeparately() {
        val h = LearnedHotwords(MemoryCorrectionStore())
        h.confirm("Рома", "Роман")
        h.confirm("Рома", "Ромашка")
        assertEquals(emptyList<String>(), h.list)
        assertEquals(1, h.count("Рома", "Роман"))
    }

    @Test
    fun undoResetsCounter() {
        val h = LearnedHotwords(MemoryCorrectionStore())
        h.confirm("Рома", "Роман")
        h.reset("Рома", "Роман")
        assertEquals(0, h.count("Рома", "Роман"))
        assertFalse(h.confirm("Рома", "Роман"))
        assertEquals(emptyList<String>(), h.list)
        assertTrue(h.confirm("Рома", "Роман"))
    }

    @Test
    fun limitDropsLeastRecentlyUsed() {
        val h = LearnedHotwords(MemoryCorrectionStore(), limit = 3)
        for (w in listOf("A1", "B2", "C3")) { h.confirm("x", w); h.confirm("x", w) }
        // A1 снова использовано — теперь дольше всех не использовалось B2.
        h.confirm("x", "A1")
        h.confirm("y", "D4"); assertTrue(h.confirm("y", "D4"))
        assertEquals(3, h.list.size)
        assertEquals(listOf("C3", "A1", "D4"), h.list)
    }

    @Test
    fun persistsThroughStore() {
        val store = MemoryCorrectionStore()
        LearnedHotwords(store).apply { confirm("гитлап", "GitLab"); confirm("гитлап", "GitLab"); confirm("джыра", "Jira") }
        val h = LearnedHotwords(store)
        assertEquals(listOf("GitLab"), h.list)
        assertEquals(1, h.count("джыра", "Jira"))
        assertTrue(h.confirm("джыра", "Jira"))
    }

    @Test
    fun mergeWithoutDuplicates() {
        assertEquals(listOf("Zoom", "Jira", "Роман"),
            LearnedHotwords.merge(listOf("Zoom", "Jira"), listOf("jira", "Роман", " zoom ")))
    }

    @Test
    fun addManualWordChecks() {
        val h = LearnedHotwords(MemoryCorrectionStore())
        assertEquals(LearnedHotwords.Add.EMPTY, h.add("   "))
        assertEquals(LearnedHotwords.Add.NOT_ONE_WORD, h.add("два слова"))
        assertEquals(LearnedHotwords.Add.OK, h.add(" Kubernetes "))
        assertEquals(LearnedHotwords.Add.EXISTS, h.add("kubernetes"))
        assertEquals(listOf("Kubernetes"), h.list)
        // Выученное слово — тоже «уже есть».
        h.confirm("рома", "Роман"); h.confirm("рома", "Роман")
        assertEquals(LearnedHotwords.Add.EXISTS, h.add("Роман"))
    }

    @Test
    fun manualWordsSurviveLearnedLimitAndHaveOwnLimit() {
        val h = LearnedHotwords(MemoryCorrectionStore(), limit = 2, manualLimit = 2)
        h.add("Альфа"); h.add("Бета")
        assertEquals(LearnedHotwords.Add.FULL, h.add("Гамма"))
        for (w in listOf("Один", "Два", "Три")) { h.confirm(w.lowercase() + "x", w); h.confirm(w.lowercase() + "x", w) }
        // Выученных не больше 2, ручные на месте.
        assertEquals(listOf("Два", "Три", "Альфа", "Бета"), h.list)
    }

    @Test
    fun dictionaryListsBothSortedAndRemoveDropsWord() {
        val store = MemoryCorrectionStore()
        val h = LearnedHotwords(store)
        h.add("Яндекс")
        h.confirm("гитлап", "GitLab"); h.confirm("гитлап", "GitLab")
        assertEquals(listOf("GitLab", "Яндекс"), h.dictionary)
        assertTrue(h.remove("gitlab"))
        assertTrue(h.remove("Яндекс"))
        assertEquals(emptyList<String>(), h.list)
        // Счётчик пары тоже сброшен: одно исправление слово не возвращает.
        assertFalse(h.confirm("гитлап", "GitLab"))
        assertFalse(h.remove("нет такого"))
    }

    @Test
    fun manualWordsPersist() {
        val store = MemoryCorrectionStore()
        LearnedHotwords(store).add("Kotlin")
        assertEquals(listOf("Kotlin"), LearnedHotwords(store).dictionary)
    }

    @Test
    fun allWordsMergeBuiltinLearnedManualSystemWithoutExcluded() {
        val store = MemoryCorrectionStore()
        val h = LearnedHotwords(store)
        h.add("Kubernetes")
        h.confirm("гитлап", "GitLab"); h.confirm("гитлап", "GitLab")
        val builtin = listOf("FUTO", "GitLab", "Zoom")
        val system = listOf("Иванов", "zoom")
        assertEquals(listOf("FUTO", "GitLab", "Zoom", "Kubernetes", "Иванов"), h.all(builtin, system))
        // Удаление встроенного и системного — исключение (сами списки не меняются), выученного — удаление.
        h.delete("zoom"); h.delete("Иванов"); h.delete("GitLab")
        assertEquals(listOf("FUTO", "Kubernetes"), h.all(builtin, system))
        assertTrue(h.isExcluded("ZOOM"))
        // Исключения сохраняются.
        assertEquals(listOf("FUTO", "Kubernetes"), LearnedHotwords(store).all(builtin, system))
    }

    @Test
    fun addingExcludedOrExistingWord() {
        val h = LearnedHotwords(MemoryCorrectionStore())
        val builtin = listOf("FUTO")
        assertEquals(LearnedHotwords.Add.EXISTS, h.add("futo", builtin))
        h.delete("FUTO")
        assertEquals(listOf<String>(), h.all(builtin, emptyList()))
        // Добавили исключённое встроенное — оно возвращается, без дубля в ручных.
        assertEquals(LearnedHotwords.Add.OK, h.add("FUTO", builtin))
        assertEquals(listOf("FUTO"), h.all(builtin, emptyList()))
        assertEquals(listOf<String>(), h.list)
    }
}
