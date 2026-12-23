package com.involta.voice.setup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SetupDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val data = ByteArray(300_000) { (it * 31 + 7).toByte() }
    private fun entry(bytes: ByteArray = data, asset: String = "m/model.bin", unpack: String? = null) =
        SetupManifest.Entry(sha(bytes), bytes.size.toLong(), asset, "https://example.org/$asset", unpack)

    /** Сервер: отдаёт [bytes] с нужного места; [cutAt] — обрыв связи на этом байте; [ranges] — умеет ли Range. */
    private class Server(val bytes: ByteArray, var cutAt: Int = -1, val ranges: Boolean = true) : SetupDownloader.Fetch {
        val offsets = mutableListOf<Long>()
        override fun open(url: String, offset: Long): SetupDownloader.Body {
            offsets += offset
            val from = if (ranges) offset.toInt() else 0
            val cut = cutAt
            val stream = object : InputStream() {
                var p = from
                override fun read(): Int = throw UnsupportedOperationException()
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (cut in 0..p) throw IOException("обрыв")
                    if (p >= bytes.size) return -1
                    val end = minOf(bytes.size, p + minOf(len, 10_000), if (cut >= 0) cut else Int.MAX_VALUE)
                    System.arraycopy(bytes, p, b, off, end - p)
                    return (end - p).also { p = end }
                }
            }
            return SetupDownloader.Body(stream, ranges && offset > 0)
        }
    }

    @Test
    fun downloadsAndVerifies() {
        val e = entry()
        val d = SetupDownloader(tmp.root, Server(data))
        var last = 0L
        assertEquals(SetupDownloader.Result.Done, d.run(listOf(e), progress = { last = it }))
        assertTrue(d.present(e))
        assertArrayEquals(data, d.target(e).readBytes())
        assertEquals(data.size.toLong(), last)
        assertFalse(java.io.File(tmp.root, "m/model.bin.part").exists())
    }

    /** Обрыв на середине — докачка с того же места (Range), файл целый. */
    @Test
    fun resumesAfterNetworkError() {
        val e = entry()
        val server = Server(data, cutAt = 123_456)
        val d = SetupDownloader(tmp.root, server)
        val r = d.run(listOf(e))
        assertTrue(r is SetupDownloader.Result.Failed)
        assertFalse(d.present(e))
        assertEquals(123_456L, d.partialBytes(listOf(e)))
        server.cutAt = -1
        var first = -1L
        assertEquals(SetupDownloader.Result.Done, d.run(listOf(e), progress = { if (first < 0) first = it }))
        assertEquals(123_456L, first)
        assertEquals(listOf(0L, 123_456L), server.offsets)
        assertArrayEquals(data, d.target(e).readBytes())
    }

    /** Сервер без Range отдаёт файл целиком — часть перезаписывается, а не дописывается. */
    @Test
    fun serverWithoutRanges() {
        val e = entry()
        val server = Server(data, cutAt = 50_000, ranges = false)
        val d = SetupDownloader(tmp.root, server)
        assertTrue(d.run(listOf(e)) is SetupDownloader.Result.Failed)
        server.cutAt = -1
        assertEquals(SetupDownloader.Result.Done, d.run(listOf(e)))
        assertArrayEquals(data, d.target(e).readBytes())
    }

    /** Пауза — `.part` остаётся, продолжение докачивает. */
    @Test
    fun pauseKeepsPart() {
        val e = entry()
        val server = Server(data)
        val d = SetupDownloader(tmp.root, server)
        var got = 0L
        assertEquals(SetupDownloader.Result.Paused, d.run(listOf(e), progress = { got = it }, cancelled = { got >= 100_000 }))
        assertFalse(d.present(e))
        assertTrue(d.partialBytes(listOf(e)) >= 100_000)
        assertEquals(SetupDownloader.Result.Done, d.run(listOf(e)))
        assertArrayEquals(data, d.target(e).readBytes())
    }

    /** Подменённый файл: sha256 не совпал — файла нет, часть удалена, ошибка. */
    @Test
    fun wrongShaRejected() {
        val e = entry().copy(sha256 = "0".repeat(64))
        val d = SetupDownloader(tmp.root, Server(data))
        val r = d.run(listOf(e))
        assertTrue(r is SetupDownloader.Result.Failed)
        assertTrue((r as SetupDownloader.Result.Failed).reason.contains("контрольная сумма"))
        assertFalse(d.present(e))
        assertEquals(0L, d.partialBytes(listOf(e)))
    }

    /** Сервер отдал больше, чем в манифесте — не принимается. */
    @Test
    fun tooLongRejected() {
        val e = entry(data.copyOf(1000))
        val d = SetupDownloader(tmp.root, Server(data))
        assertTrue(d.run(listOf(e)) is SetupDownloader.Result.Failed)
        assertFalse(d.present(e))
    }

    /** Уже загруженное не скачивается повторно. */
    @Test
    fun skipsPresent() {
        val e = entry()
        val server = Server(data)
        val d = SetupDownloader(tmp.root, server)
        d.run(listOf(e))
        d.run(listOf(e))
        assertEquals(1, server.offsets.size)
    }

    @Test
    fun noUrlFails() {
        val e = entry().copy(url = null)
        assertTrue(SetupDownloader(tmp.root, Server(data)).run(listOf(e)) is SetupDownloader.Result.Failed)
    }

    /** Каталог: из zip берутся файлы с префиксом, без префикса. */
    @Test
    fun unpacksZip() {
        val zip = ByteArrayOutputStream().also { bo ->
            ZipOutputStream(bo).use { z ->
                for ((n, t) in listOf("pkg/data/a.json" to "A", "pkg/data/sub/b.bin" to "B", "pkg/code.py" to "X")) {
                    z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry()
                }
            }
        }.toByteArray()
        val e = entry(zip, "dict/morph/", "pkg/data/")
        val d = SetupDownloader(tmp.root, Server(zip))
        assertEquals(SetupDownloader.Result.Done, d.run(listOf(e)))
        assertTrue(d.present(e))
        val dir = d.target(e)
        assertEquals("A", java.io.File(dir, "a.json").readText())
        assertEquals("B", java.io.File(dir, "sub/b.bin").readText())
        assertFalse(java.io.File(dir, "code.py").exists())
        assertFalse(java.io.File(tmp.root, "dict/morph.part").exists())
    }

    /** Путь «../» в архиве не выходит за каталог. */
    @Test
    fun zipSlipRejected() {
        val zip = ByteArrayOutputStream().also { bo ->
            ZipOutputStream(bo).use { z -> z.putNextEntry(ZipEntry("pkg/data/../../../evil.txt")); z.write(1); z.closeEntry() }
        }.toByteArray()
        val e = entry(zip, "dict/morph/", "pkg/data/")
        val d = SetupDownloader(tmp.root, Server(zip))
        assertTrue(d.run(listOf(e)) is SetupDownloader.Result.Failed)
        assertFalse(java.io.File(tmp.root.parentFile, "evil.txt").exists())
        assertFalse(d.present(e))
    }
    // ---- Сборка 306: метки sha256 и перенос копии модели из прежних сборок ----

    private val other = ByteArray(120_000) { (it * 17 + 3).toByte() }

    /** После загрузки рядом лежит метка с sha256 файла. */
    @Test
    fun writesMark() {
        val e = entry()
        val d = SetupDownloader(tmp.root, Server(data))
        d.run(listOf(e))
        assertEquals(e.sha256, d.mark(e).readText())
    }

    /** Сменился sha256 в files.txt — качается заново только этот файл, остальные не трогаются. */
    @Test
    fun changedHashRedownloadsOnlyThatFile() {
        val a = entry()
        val b = entry(other, "m/other.bin")
        val serverA = Server(data)
        val serverB = Server(other)
        SetupDownloader(tmp.root, serverA).run(listOf(a))
        SetupDownloader(tmp.root, serverB).run(listOf(b))
        val newA = ByteArray(200_000) { (it * 5 + 1).toByte() }
        val a2 = entry(newA, "m/model.bin")
        val d = SetupDownloader(tmp.root, Server(newA))
        assertFalse(d.present(a2))
        assertTrue(d.usable(a2))       // прежней версией можно пользоваться до замены
        assertTrue(d.present(b))
        val server = Server(newA)
        assertEquals(SetupDownloader.Result.Done, SetupDownloader(tmp.root, server).run(listOf(a2, b)))
        assertEquals(listOf(0L), server.offsets)
        assertTrue(d.present(a2))
        assertArrayEquals(newA, d.target(a2).readBytes())
        assertEquals(1, serverB.offsets.size)
    }

    /** Всё на месте и с метками — ничего не качается. */
    @Test
    fun allPresentNothingDownloaded() {
        val a = entry()
        val b = entry(other, "m/other.bin")
        SetupDownloader(tmp.root, Server(data)).run(listOf(a))
        SetupDownloader(tmp.root, Server(other)).run(listOf(b))
        val never = SetupDownloader.Fetch { _, _ -> throw AssertionError("загрузки быть не должно") }
        assertEquals(SetupDownloader.Result.Done, SetupDownloader(tmp.root, never).run(listOf(a, b)))
    }

    /** Файлы 305 без меток: верный — получает метку, неверный — удаляется, каталог (архив) — удаляется. */
    @Test
    fun adoptsUnmarkedFiles() {
        val good = entry()
        val bad = entry(other, "m/other.bin")
        val dir = entry(other, "m/morph/", unpack = "data/")
        val d = SetupDownloader(tmp.root, Server(data))
        d.target(good).apply { parentFile.mkdirs(); writeBytes(data) }
        d.target(bad).writeBytes(data)
        java.io.File(d.target(dir), "words.dawg").apply { parentFile.mkdirs(); writeBytes(data) }
        assertFalse(d.present(good))
        d.adoptUnmarked(listOf(good, bad, dir))
        assertTrue(d.present(good))
        assertFalse(d.target(bad).exists())
        assertFalse(d.target(dir).exists())
    }

    /** Копия модели из сборок с моделью в APK: верные файлы переносятся (не копируются), неверные и лишние — удаляются. */
    @Test
    fun migratesOldModelCopy() {
        val step = entry(data, "gigaam/step.onnx")
        val joint = entry(other, "gigaam/joint.onnx")
        val old = tmp.newFolder("gigaam-old")
        java.io.File(old, "step.onnx").writeBytes(data)
        java.io.File(old, "joint.onnx").writeBytes(data)      // испорчен
        java.io.File(old, "step.onnx.tmp").writeBytes(data)   // недокопированный
        val d = SetupDownloader(java.io.File(tmp.root, "setup"), Server(other))
        d.migrate(old, "gigaam", listOf(step, joint))
        assertFalse(old.exists())
        assertTrue(d.present(step))
        assertArrayEquals(data, d.target(step).readBytes())
        assertFalse(d.target(joint).exists())
        // Недостающий файл качается, перенесённый — нет.
        val server = Server(other)
        assertEquals(SetupDownloader.Result.Done, SetupDownloader(java.io.File(tmp.root, "setup"), server).run(listOf(step, joint)))
        assertEquals(1, server.offsets.size)
        assertTrue(d.present(joint))
    }

    /** Перенос, когда этот файл уже скачан: копия просто удаляется. */
    @Test
    fun migrateWhenAlreadyDownloaded() {
        val step = entry(data, "gigaam/step.onnx")
        val d = SetupDownloader(java.io.File(tmp.root, "setup"), Server(data))
        d.run(listOf(step))
        val old = tmp.newFolder("gigaam-old")
        java.io.File(old, "step.onnx").writeBytes(data)
        d.migrate(old, "gigaam", listOf(step))
        assertFalse(old.exists())
        assertTrue(d.present(step))
    }
}
