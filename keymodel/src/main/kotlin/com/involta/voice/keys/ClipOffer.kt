package com.involta.voice.keys

/**
 * Свежий скопированный текст — первой подсказкой над клавишами. Показывается
 * [SHOW_MS] после копирования, пока его не вставили тапом и пока в поле не начали набирать
 * (после этого строка снова для слов). Новое копирование показывает новый текст заново.
 * Пустой текст и текст только из пробелов не предлагаются. Хранится только в памяти.
 */
class ClipOffer(private val showMs: Long = SHOW_MS) {
    private var text: String? = null
    private var copiedAt = 0L

    fun copied(text: String, now: Long) {
        if (text.isBlank()) return
        this.text = text
        copiedAt = now
    }

    /** Текст для подсказки или null. */
    fun current(now: Long): String? {
        val t = text ?: return null
        if (now - copiedAt > showMs || now < copiedAt) { text = null; return null }
        return t
    }

    /** Вставили тапом, начали набирать или поле пароля — больше не предлагать. */
    fun dismiss() { text = null }

    companion object {
        /** Две минуты: успеть перейти в другое приложение и вставить. */
        const val SHOW_MS = 120_000L
        /** Длинный текст в подсказке — начало, одной строкой. */
        const val PREVIEW_CHARS = 40

        fun preview(text: String): String {
            val line = text.trim().replace(Regex("\\s+"), " ")
            return if (line.length <= PREVIEW_CHARS) line else line.take(PREVIEW_CHARS).trimEnd() + "…"
        }
    }
}
