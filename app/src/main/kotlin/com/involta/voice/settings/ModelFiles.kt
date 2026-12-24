package com.involta.voice.settings

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Модели и словари: загруженные мастером (шаг «Загрузка модели и словарей», files/setup/<путь>
 * из assets/setup/files.txt) или, если сборка положила их в APK, — из assets. Путь один и тот же:
 * gigaam/…, sage/…, dict/…. Из files/setup берутся только проверенные файлы — с меткой sha256
 * (SetupDownloader); файлы без метки (305) получают её или удаляются в SetupFiles.prepareBlocking.
 */
object ModelFiles {
    /** Каталог загрузки мастера (тот же, что у SetupFiles). */
    fun dir(context: Context): File = File(context.filesDir, "setup")

    /** Загруженный и проверенный файл или null. */
    fun downloaded(context: Context, path: String): File? = SetupFiles.get(context).downloaded(path)

    private fun inApk(context: Context, path: String): Boolean =
        runCatching { context.assets.open(path).close(); true }.getOrDefault(false)

    /** Файл есть — загружен или в APK. */
    fun has(context: Context, path: String): Boolean = downloaded(context, path) != null || inApk(context, path)

    fun open(context: Context, path: String): InputStream =
        downloaded(context, path)?.inputStream() ?: context.assets.open(path)

    /**
     * Метка файла для «сменился ли»: скачанный — размер, время и sha256 метки (прежняя версия
     * годится, пока не скачана новая); в APK — «apk»; нет — null.
     */
    fun stamp(context: Context, path: String): String? {
        downloaded(context, path)?.let { f ->
            val mark = File(f.path + ".sha256").takeIf { it.isFile }?.readText()?.trim()
            return "${f.length()}:${f.lastModified()}:$mark"
        }
        return if (inApk(context, path)) "apk" else null
    }

    fun text(context: Context, path: String): String = open(context, path).use { String(it.readBytes(), Charsets.UTF_8) }

    /** Отображение в память, без копии в куче. */
    fun map(context: Context, path: String): ByteBuffer {
        downloaded(context, path)?.let { f ->
            return RandomAccessFile(f, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        }
        return context.assets.openFd(path).use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { ch -> ch.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length) }
        }
    }
}
