package com.involta.voice.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class SetupManifestTest {
    private fun root(): File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "dictionaries.lock").isFile }

    private val manifest by lazy { SetupManifest.parse(File(root(), "app/src/main/assets/setup/files.txt").readText()) }

    private fun lock(name: String): List<List<String>> = File(root(), name).readLines()
        .map { it.trim().split(Regex("\\s+")) }.filter { it.size >= 3 && it[0].matches(Regex("[0-9a-f]{64}")) }

    /** Каждый файл из lock-файлов сборки есть в манифесте с тем же sha256 — и ничего лишнего. */
    @Test
    fun matchesBuildLocks() {
        val expected = mutableMapOf<String, String>()
        lock("gigaam-models.lock").forEach { expected["gigaam/${it[2]}"] = it[0] }
        lock("sage-model.lock").forEach { expected["sage/${it[2]}"] = it[0] }
        lock("dictionaries.lock").forEach { expected[if (it[2] == "morph") "dict/morph/" else "dict/${it[2]}"] = it[0] }
        assertEquals(expected, manifest.entries.associate { it.asset to it.sha256 })
        // Размеры GigaAM записаны в lock — должны совпасть.
        for (l in lock("gigaam-models.lock")) assertEquals(l[2], l[1].toLong(), manifest.entries.first { it.asset == "gigaam/${l[2]}" }.size)
    }

    /** Размеры словарей — как у настоящих файлов (если каталог словарей есть на машине). */
    @Test
    fun dictSizesMatchFiles() {
        for ((asset, name) in listOf("dict/main_ru.dict" to "main_ru.dict", "dict/main_en_us.dict" to "main_en_us.dict", "dict/morph/" to "morph")) {
            val file = com.involta.voice.words.lockedDict(name) ?: continue
            assertEquals(asset, file.length(), manifest.entries.first { it.asset == asset }.size)
        }
    }

    /** Словарь форм — архив, распаковка как в сборке (copyDictionary). */
    @Test
    fun morphIsUnpacked() {
        val morph = manifest.entries.first { it.asset == "dict/morph/" }
        assertTrue(morph.isDir)
        assertEquals("pymorphy3_dicts_ru/data/", morph.unpack)
    }

    @Test
    fun totalIsAbout429Mb() {
        assertEquals("0 из 429 МБ", SetupFlow.sizeText(0, manifest.totalBytes))
    }

    private fun assetsUrl(name: String): String = File(root(), name).readLines()
        .map { it.trim() }.first { it.startsWith("assets_url") }.substringAfter("=").trim().trimEnd('/')

    /** Имя файла в релизе: 4-я колонка lock-строки, иначе имя файла пути (как lock_assets в build.sh). */
    private fun releaseName(l: List<String>): String {
        val path = if (l[1].matches(Regex("\\d+"))) l[2] else l[1]
        return l.getOrNull(3) ?: path.substringAfterLast('/')
    }

    /**
     * Адрес каждого файла (с 305 моделей и словарей в APK нет — их скачивает мастер) — assets_url
     * своего lock-файла + имя в релизе; sha256 — тот же, что в lock. Новый релиз (assets-v2) — правка
     * lock-файлов и files.txt вместе, иначе этот тест падает.
     */
    @Test
    fun urlsMatchLocks() {
        val expected = mutableMapOf<String, Pair<String, String>>()
        for ((lockName, asset) in listOf<Pair<String, (List<String>) -> String>>(
            "gigaam-models.lock" to { l -> "gigaam/${l[2]}" },
            "sage-model.lock" to { l -> "sage/${l[2]}" },
            "dictionaries.lock" to { l -> if (l[2] == "morph") "dict/morph/" else "dict/${l[2]}" },
        )) {
            val base = assetsUrl(lockName)
            assertTrue(base, base.startsWith("https://"))
            // Полный адрес в 4-й колонке — файл из другого релиза (main_ru-v27.dict в v1.2).
            for (l in lock(lockName)) expected[asset(l)] = l[0] to releaseName(l).let { if (it.startsWith("https://")) it else "$base/$it" }
        }
        assertEquals(expected, manifest.entries.associate { it.asset to (it.sha256 to it.url) })
        // Все адреса заданы: без загрузки шаг мастера не пройден.
        assertFalse(manifest.ready { false })
        assertTrue(manifest.ready { true })
        assertEquals(manifest.entries.size, manifest.downloadable { false }.size)
    }

    @Test
    fun readyLogic() {
        val m = SetupManifest.parse("""
            ${"a".repeat(64)} 10 a.bin https://example.org/a.bin -
            ${"b".repeat(64)} 20 b.bin - -
        """.trimIndent())
        assertTrue(m.ready { true })
        assertFalse(m.ready { false })
        assertTrue(m.ready { it.asset == "a.bin" })
        assertFalse(m.ready { it.asset == "b.bin" })
        assertEquals(listOf("a.bin"), m.downloadable { false }.map { it.asset })
        assertEquals(10L, m.presentBytes { it.asset == "a.bin" })
        assertEquals(30L, m.totalBytes)
    }

    @Test
    fun rejectsBadLines() {
        val sha = "c".repeat(64)
        for (bad in listOf(
            "$sha 10 a.bin -",                              // 4 поля
            "${"g".repeat(64)} 10 a.bin - -",               // не sha256
            "$sha 0 a.bin - -",                             // размер
            "$sha x a.bin - -",
            "$sha 10 ../a.bin - -",                         // выход из каталога
            "$sha 10 /a.bin - -",
            "$sha 10 a.bin http://example.org/a -",         // не https
            "$sha 10 dir/ - -",                             // каталог без распаковки
            "$sha 10 a.bin - prefix/",                      // распаковка у файла
            "$sha 10 a.bin - -\n$sha 10 a.bin - -",         // повтор
        )) try {
            SetupManifest.parse(bad)
            fail("принята строка: $bad")
        } catch (_: IllegalArgumentException) {
        }
        assertEquals(0, SetupManifest.parse("# только комментарий\n\n").entries.size)
    }
}
