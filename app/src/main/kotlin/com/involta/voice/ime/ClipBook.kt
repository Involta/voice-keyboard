package com.involta.voice.ime

import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import com.involta.voice.keys.ClipOffer

/**
 * Свежий скопированный текст для строки подсказок ([ClipOffer]): только в памяти, ничего не
 * сохраняется. Тексты, скопированные в поле пароля или помеченные как секретные, не
 * предлагаются. [onChange] — предложение появилось.
 */
class ClipBook(context: Context, private val isPasswordField: () -> Boolean, private val onChange: () -> Unit) {
    private val app = context.applicationContext
    private val cm = app.getSystemService(ClipboardManager::class.java)
    private val offer = ClipOffer()

    private val listener = ClipboardManager.OnPrimaryClipChangedListener { capture() }

    init {
        cm?.addPrimaryClipChangedListener(listener)
    }

    private fun capture() {
        val clip = runCatching { cm?.primaryClip }.getOrNull() ?: return
        if (isPasswordField()) return
        val extras = clip.description?.extras
        if (extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true) return
        if (clip.itemCount == 0) return
        val text = runCatching { clip.getItemAt(0).coerceToText(app)?.toString() }.getOrNull() ?: return
        offer.copied(text, SystemClock.elapsedRealtime())
        onChange()
    }

    /** Текст, который сейчас предлагается, или null. */
    fun current(): String? = offer.current(SystemClock.elapsedRealtime())

    fun dismiss() = offer.dismiss()

    fun close() {
        cm?.removePrimaryClipChangedListener(listener)
    }
}
