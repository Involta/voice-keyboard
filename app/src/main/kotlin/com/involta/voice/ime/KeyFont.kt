package com.involta.voice.ime

import android.content.Context
import android.graphics.Typeface
import android.util.Log
import com.involta.voice.Volki

/**
 * Шрифт надписей клавиатуры: Involta Volki Regular с запасным Inter Regular ([Volki.typeface]) — знаки меню
 * долгого нажатия (à ñ ß ł …) и прочие знаки, которых нет в Volki. Размеры — [com.involta.voice.keys.KeyText].
 */
object KeyFont {
    const val VOLKI = "fonts/InvoltaVolki-Regular.ttf"
    const val INTER = Volki.INTER

    /** Знаки подписей клавиш и меню долгого нажатия, которых нет в Volki (сверяет KeyFontCoverageTest). */
    const val INTER_CHARS = "àáâäæãåāèéêëēėęìíîïīįòóôöõøōœùúûüūçćčñńßśšÿžźżł" +
        "ÀÁÂÄÆÃÅĀÈÉÊËĒĖĘÌÍÎÏĪĮÒÓÔÖÕØŌŒÙÚÛÜŪÇĆČÑŃŚŠŸŽŹŻŁ" +
        "¿¡`„₩§"

    @Volatile private var inter: Typeface? = null

    /** Шрифт клавиш: Volki с запасным Inter. */
    fun get(context: Context): Typeface = Volki.typeface(context)

    /**
     * Шрифт для подписи [text]. Обычно [get]; только если запасной Inter не подключился
     * ([Volki.withInter]), подпись со знаком не из Volki рисуется самим Inter.
     */
    fun forText(context: Context, text: CharSequence): Typeface {
        val base = get(context)
        if (Volki.withInter || text.none { it in INTER_CHARS }) return base
        return inter ?: synchronized(this) {
            inter ?: runCatching { Typeface.createFromAsset(context.applicationContext.assets, INTER) }
                .onFailure { Log.w("KeyFont", "no $INTER", it) }
                .getOrElse { base }
                .also { inter = it }
        }
    }
}
