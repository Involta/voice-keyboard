package com.involta.voice.ime

import android.content.Context
import com.involta.voice.settings.userUnlocked
import com.involta.voice.words.SuggestLog
import java.io.File

/**
 * Лог подсказок (только автозамены) на телефоне: файл в памяти приложения (files/debug/suggest-log.jsonl),
 * кольцо [SuggestLog.CAPACITY] слов. До разблокировки после перезагрузки не пишется.
 * Смотрится на экране настроек «Лог подсказок»; из телефона никуда не уходит.
 */
object SuggestLogStore {
    private val log = SuggestLog()
    private var loaded = false
    /** Строк в файле (файл переписывается из кольца, когда их заметно больше ёмкости). */
    private var fileLines = 0

    private fun file(context: Context) = File(context.applicationContext.filesDir, "debug/suggest-log.jsonl")

    @Synchronized
    private fun load(context: Context): Boolean {
        if (!context.userUnlocked()) return false
        if (loaded) return true
        val f = file(context)
        var dropped = false
        if (f.isFile) runCatching {
            f.useLines { lines -> lines.filter { it.isNotBlank() }.forEach { if (log.add(it)) fileLines++ else dropped = true } }
        }
        loaded = true
        // Записи прежних версий без автозамены — выкинуть и из файла.
        if (dropped) rewrite(context)
        return true
    }

    /** Слово закончено: в лог уходит предыдущее (последнее ждёт возможной отмены). */
    @Synchronized
    fun finish(context: Context, entry: SuggestLog.Entry) {
        if (!load(context)) return
        log.finish(entry)?.let { write(context, it) }
    }

    @Synchronized
    fun undone() = log.undone()

    /** Ждущее слово — в файл (клавиатура скрыта, перед «Поделиться»). */
    @Synchronized
    fun flush(context: Context) {
        if (!load(context)) return
        log.flush()?.let { write(context, it) }
    }

    private fun write(context: Context, line: String) {
        val f = file(context)
        runCatching {
            f.parentFile?.mkdirs()
            if (fileLines >= log.capacity + REWRITE_SLACK) {
                f.writeText(log.lines().joinToString("\n", postfix = "\n"))
                fileLines = log.size
            } else {
                f.appendText(line + "\n")
                fileLines++
            }
        }
    }

    @Synchronized
    fun size(context: Context): Int = if (load(context)) log.size else 0

    /** Строки лога, старые первыми (ждущее последнее слово — тоже). */
    @Synchronized
    fun lines(context: Context): List<String> {
        flush(context)
        return if (load(context)) log.lines() else emptyList()
    }

    /** Удалить одну запись (строку [line]) — и из файла. */
    @Synchronized
    fun remove(context: Context, line: String) {
        if (!load(context)) return
        flush(context)
        if (log.remove(line)) rewrite(context)
    }

    /** Очистить весь лог (и файл). */
    @Synchronized
    fun clear(context: Context) {
        log.clear()
        fileLines = 0
        file(context).delete()
    }

    private fun rewrite(context: Context) {
        val f = file(context)
        runCatching {
            f.parentFile?.mkdirs()
            f.writeText(if (log.size == 0) "" else log.lines().joinToString("\n", postfix = "\n"))
            fileLines = log.size
        }
    }

    private const val REWRITE_SLACK = 200
}
