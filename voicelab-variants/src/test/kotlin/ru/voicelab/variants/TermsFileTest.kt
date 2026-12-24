package ru.voicelab.variants

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Сборка 323: словарь терминов — скачиваемый файл ([TermsFile]). */
class TermsFileTest {
    private class Disk {
        var text: String? = null
        var version = 0
        var reads = 0
        fun stamp(): String? = text?.let { "v$version" }
        fun read(): String? { reads++; return text }
    }

    private var clock = 0L
    private fun file(d: Disk) = TermsFile(d::stamp, d::read, now = { clock }, recheckMs = 2000)

    @Test fun noFileIsEmpty() {
        val d = Disk(); val f = file(d)
        assertTrue(f.get().terms.isEmpty())
        assertEquals(0, d.reads)
    }

    @Test fun fileAppearsAfterStart() {
        val d = Disk(); val f = file(d)
        assertTrue(f.get().hotwords.isEmpty())
        d.text = "Zoom: зум\nFigma: фигма\n"; d.version = 1
        clock += 500
        assertTrue(f.get().hotwords.isEmpty())          // ещё не перепроверяли
        clock += 2000
        assertEquals(listOf("Zoom", "Figma"), f.get().hotwords)
    }

    @Test fun invalidateAfterDownloadPicksUpAtOnce() {
        val d = Disk(); val f = file(d)
        f.get()
        d.text = "Zoom: зум\n"; d.version = 1
        f.invalidate()
        assertTrue(f.refresh())
        assertEquals(listOf("Zoom"), f.get().hotwords)
        assertFalse(f.refresh())                       // та же метка — не перечитывается
    }

    @Test fun readOnlyWhenStampChanges() {
        val d = Disk().apply { text = "Zoom: зум\n"; version = 1 }; val f = file(d)
        val first = f.get()
        repeat(1000) { clock += 10; f.get() }
        assertEquals(1, d.reads)
        assertSame(first, f.get())
    }

    /** Старый файл работает, пока не скачан новый; новый — подхватывается. */
    @Test fun oldFileUsableUntilNew() {
        val d = Disk().apply { text = "Zoom: зум\n"; version = 1 }; val f = file(d)
        assertEquals(listOf("Zoom"), f.get().hotwords)
        clock += 5000
        assertEquals(listOf("Zoom"), f.get().hotwords)
        d.text = "Zoom: зум\nгоргаз: горгаз\n"; d.version = 2
        f.invalidate()
        assertEquals(listOf("Zoom", "горгаз"), f.get().hotwords)
    }

    @Test fun crlfAndBomParse() {
        val d = Disk().apply { text = "\uFEFF# комментарий\r\nZoom: зум, зом\r\n\r\nгоргаз: горгаз\r\n"; version = 1 }
        val t = file(d).get()
        assertEquals(listOf("Zoom", "горгаз"), t.hotwords)
        assertEquals(listOf("зум", "зом"), t.terms[0].heard)
        assertEquals("Zoom", t.match("зум").first().text)
    }

    @Test fun repoFileWithBomAndCrlfSameAsLf() {
        val lf = repoTermsFile().readText(Charsets.UTF_8)
        assertFalse("в файле должен быть LF", lf.contains('\r'))
        val a = TermDictionary.parse(lf); val b = TermDictionary.parse("\uFEFF" + lf.replace("\n", "\r\n"))
        assertEquals(a.terms, b.terms)
        assertTrue(a.hotwords.size >= 950)
    }

    @Test fun brokenReadIsEmptyNoCrash() {
        val f = TermsFile({ "v1" }, { throw java.io.IOException("нет доступа") }, now = { clock })
        assertTrue(f.get().terms.isEmpty())
        val g = TermsFile({ throw IllegalStateException("x") }, { "Zoom: зум" }, now = { clock })
        assertTrue(g.get().terms.isEmpty())
    }

    /** Барабан берёт словарь на момент вызова: файл появился — термин сразу в вариантах. */
    @Test fun variantEngineSeesNewFile() {
        val d = Disk(); val f = file(d)
        val e = VariantEngine({ f.get() }, PersonalCorrections(MemoryCorrectionStore()))
        assertTrue(e.variants(listOf("зум"), 0).none { it.kind == VariantKind.TERM })
        d.text = "Zoom: зум\n"; d.version = 1; f.invalidate()
        assertEquals("Zoom", e.variants(listOf("зум"), 0).first { it.kind == VariantKind.TERM }.text)
    }
}
