package com.involta.voice.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/** Сборка 323: словарь терминов — не в APK, а файл мастера (dict/terms.txt) из релиза v1.2. */
class TermsOutOfApkTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "dictionaries.lock").isFile }
    private val source = File(root, "tools/dict/terms_dictionary-v1.txt")
    private fun sha(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    @Test fun notInModuleResources() {
        assertFalse(File(root, "voicelab-variants/src/main/resources/ru/voicelab/variants/terms.txt").exists())
        val res = File(root, "voicelab-variants/src/main/resources")
        assertTrue(!res.exists() || res.walkTopDown().none { it.isFile && it.name.startsWith("terms") })
        assertFalse(File(root, "app/src/main/assets/dict/terms.txt").exists())
    }

    @Test fun sourceMatchesLockAndManifest() {
        val line = File(root, "dictionaries.lock").readLines().map { it.trim().split(Regex("\\s+")) }.first { it.getOrNull(2) == "terms.txt" }
        assertEquals("terms/terms_dictionary-v1.txt", line[1])
        assertEquals(line[0], sha(source))
        assertFalse("LF", source.readText().contains('\r'))
        val e = SetupManifest.parse(File(root, "app/src/main/assets/setup/files.txt").readText()).entries.first { it.asset == "dict/terms.txt" }
        assertEquals(line[0], e.sha256)
        assertEquals(source.length(), e.size)
        assertEquals("https://github.com/Involta/voice-keyboard/releases/download/v1.2/terms_dictionary-v1.txt", e.url)
        assertTrue(File(root, ".gitattributes").readText().contains("tools/dict/terms_dictionary-*.txt text eol=lf"))
    }

    /** Приложение берёт термины только из файла мастера, через RuEngineConfig.terms(). */
    @Test fun appReadsTermsFromDownloadedFile() {
        val app = File(root, "app/src/main/kotlin")
        val all = app.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.name to it.readText() }.toList()
        assertTrue(all.none { (_, t) -> t.contains("TermDictionary.default") || t.contains("RuEngineConfig.TERMS") || t.contains("RuEngineConfig.HOTWORDS") })
        val engine = all.first { it.first == "RuEngine.kt" }.second
        assertTrue(engine.contains("const val TERMS_ASSET = \"dict/terms.txt\""))
        assertTrue(engine.contains("ModelFiles.text(app, TERMS_ASSET)"))
        assertTrue(all.first { it.first == "SetupFiles.kt" }.second.contains("RuEngineConfig.termsDownloaded(context)"))
    }
}
