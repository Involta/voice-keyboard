package com.involta.voice.setup

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Загрузка файлов из [SetupManifest] в каталог [dir] с докачкой (`.part`, заголовок Range) и
 * проверкой sha256. Проверенный файл (каталог — для архива) получает метку `<путь>.sha256` с его
 * sha256 (у каталога — sha256 архива). Скачан = есть файл и метка с тем же sha256, что в
 * files.txt: сменился хеш в files.txt — файл качается заново, остальные не трогаются (сборка 306).
 */
class SetupDownloader(private val dir: File, private val fetch: Fetch = HttpFetch) {
    /** Открыть [url] с байта [offset]; [Body.resumed] — сервер отдал продолжение, а не файл целиком. */
    fun interface Fetch {
        fun open(url: String, offset: Long): Body
    }

    class Body(val stream: InputStream, val resumed: Boolean)

    sealed interface Result {
        data object Done : Result
        data object Paused : Result
        data class Failed(val reason: String) : Result
    }

    /** Где лежит загруженный файл (каталог — для путей с `/` на конце). */
    fun target(e: SetupManifest.Entry): File = File(dir, e.asset.trimEnd('/'))

    /** Метка проверенного файла: его sha256 (для каталога — sha256 архива). */
    fun mark(e: SetupManifest.Entry): File = File(dir, e.asset.trimEnd('/') + ".sha256")

    private fun exists(e: SetupManifest.Entry): Boolean = target(e).let { if (e.isDir) it.isDirectory else it.isFile }

    private fun markText(e: SetupManifest.Entry): String? =
        mark(e).takeIf { it.isFile }?.let { runCatching { it.readText().trim() }.getOrNull() }

    /** Скачан и проверен именно этот файл (sha256 метки = sha256 из files.txt). */
    fun present(e: SetupManifest.Entry): Boolean = exists(e) && markText(e) == e.sha256

    /** Файл есть и проверен — пусть и прежней версии (до загрузки новой им можно пользоваться). */
    fun usable(e: SetupManifest.Entry): Boolean = exists(e) && markText(e) != null

    private fun writeMark(e: SetupManifest.Entry) {
        val m = mark(e)
        val tmp = File(m.path + ".tmp")
        tmp.writeText(e.sha256)
        m.delete()
        if (!tmp.renameTo(m)) throw IOException("не удалось записать метку ${m.name}")
    }

    /**
     * Файлы, скачанные до меток (сборка 305), — один раз: sha256 совпал — метка ставится; не совпал —
     * файл удаляется. Каталог (архив) так не проверить — удаляется и скачается заново.
     */
    fun adoptUnmarked(entries: List<SetupManifest.Entry>) {
        for (e in entries) {
            val t = target(e)
            if (!t.exists() || mark(e).isFile) continue
            if (!e.isDir && t.isFile && sha256(t) == e.sha256) writeMark(e) else t.deleteRecursively()
        }
    }

    /**
     * Файл модели из прежних сборок (модель лежала в APK и копировалась на телефон): sha256 совпал —
     * переносится на место загрузки (переименованием, без копирования) с меткой; не совпал или такой
     * уже скачан — удаляется. true — файл теперь на месте.
     */
    fun adopt(e: SetupManifest.Entry, file: File): Boolean {
        if (e.isDir || !file.isFile) return false
        if (present(e)) { file.delete(); return true }
        if (file.length() != e.size || sha256(file) != e.sha256) { file.delete(); return false }
        val t = target(e)
        t.parentFile?.mkdirs()
        mark(e).delete()
        t.delete()
        if (!file.renameTo(t)) { file.delete(); return false }
        writeMark(e)
        return true
    }

    /**
     * Каталог копии модели [old] из прежних сборок: каждый файл — в «[assetDir]/<имя>» файлов
     * [entries] через [adopt]; лишние файлы и сам каталог удаляются.
     */
    fun migrate(old: File, assetDir: String, entries: List<SetupManifest.Entry>) {
        if (!old.isDirectory) return
        val byAsset = entries.associateBy { it.asset }
        for (f in old.listFiles().orEmpty()) {
            val e = byAsset["${assetDir.trimEnd('/')}/${f.name}"]
            if (e != null && f.isFile) adopt(e, f) else f.deleteRecursively()
        }
        old.deleteRecursively()
    }

    private fun part(e: SetupManifest.Entry): File = File(dir, e.asset.trimEnd('/') + ".part")

    /** Байт уже скачано в незаконченных файлах (для прогресса после перезапуска). */
    fun partialBytes(entries: List<SetupManifest.Entry>): Long =
        entries.sumOf { e -> part(e).takeIf { it.isFile }?.length()?.coerceAtMost(e.size) ?: 0L }

    /**
     * Скачать [todo] по очереди. [progress] получает байты, скачанные в этом вызове (вместе с
     * докачанными частями). [cancelled] проверяется между кусками: true — [Result.Paused],
     * `.part` остаётся для докачки.
     */
    fun run(
        todo: List<SetupManifest.Entry>,
        progress: (Long) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): Result {
        var done = partialBytes(todo.filterNot(::present))
        progress(done)
        for (e in todo) {
            if (present(e)) continue
            val url = e.url ?: return Result.Failed("нет адреса для ${e.asset}")
            if (cancelled()) return Result.Paused
            val part = part(e)
            part.parentFile?.mkdirs()
            try {
                if (part.length() > e.size) { done -= e.size; part.delete() }
                if (part.length() < e.size) {
                    val offset = part.length()
                    val body = fetch.open(url, offset)
                    val append = offset > 0 && body.resumed
                    if (!append) done -= offset
                    body.stream.use { input ->
                        java.io.FileOutputStream(part, append).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (cancelled()) return Result.Paused
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                progress(done)
                                if (part.length() > e.size) break
                            }
                        }
                    }
                }
            } catch (x: IOException) {
                return Result.Failed("${e.asset}: ${x.message ?: x.javaClass.simpleName}")
            }
            if (part.length() != e.size || sha256(part) != e.sha256) {
                // Испорченный файл не докачивается — со следующей попытки заново.
                done -= part.length()
                part.delete()
                progress(done)
                return Result.Failed("${e.asset}: не совпала контрольная сумма")
            }
            val target = target(e)
            try {
                // Прежняя версия (метка с другим sha256) заменяется; метка — после замены.
                mark(e).delete()
                if (e.isDir) unpack(part, e.unpack!!, target) else {
                    target.delete()
                    if (!part.renameTo(target)) throw IOException("не удалось сохранить")
                }
                writeMark(e)
            } catch (x: IOException) {
                return Result.Failed("${e.asset}: ${x.message}")
            }
        }
        return Result.Done
    }

    /** Файлы zip с префиксом [prefix] — в каталог [target] (сначала во временный, затем переименование). */
    private fun unpack(zip: File, prefix: String, target: File) {
        val tmp = File(target.path + ".tmp")
        tmp.deleteRecursively()
        tmp.mkdirs()
        val root = tmp.canonicalPath + File.separator
        var count = 0
        ZipFile(zip).use { z ->
            for (entry in z.entries()) {
                if (entry.isDirectory || !entry.name.startsWith(prefix)) continue
                val out = File(tmp, entry.name.removePrefix(prefix))
                if (!out.canonicalPath.startsWith(root)) throw IOException("недопустимый путь в архиве: ${entry.name}")
                out.parentFile?.mkdirs()
                z.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                count++
            }
        }
        if (count == 0) throw IOException("в архиве нет файлов $prefix")
        target.deleteRecursively()
        if (!tmp.renameTo(target)) throw IOException("не удалось сохранить")
        zip.delete()
    }

    companion object {
        fun sha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(256 * 1024)
                while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** HTTPS с докачкой: Range с [offset]; 206 — продолжение, 200 — файл целиком. */
object HttpFetch : SetupDownloader.Fetch {
    override fun open(url: String, offset: Long): SetupDownloader.Body {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.instanceFollowRedirects = true
        if (offset > 0) c.setRequestProperty("Range", "bytes=$offset-")
        return when (val code = c.responseCode) {
            HttpURLConnection.HTTP_PARTIAL -> SetupDownloader.Body(c.inputStream, true)
            HttpURLConnection.HTTP_OK -> SetupDownloader.Body(c.inputStream, false)
            else -> { c.disconnect(); throw IOException("HTTP $code") }
        }
    }
}
