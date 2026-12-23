package com.involta.voice.ime

import android.content.Context

/**
 * Цвета клавиатуры. [backdrop] — серая панель, [key] — все клавиши (и служебные, как у iPhone),
 * [icon] — глобус и микрофон под клавишами, подсказки.
 */
data class Palette(
    val backdrop: Int,
    val key: Int,
    val keyPressed: Int,
    val serviceKey: Int,
    val label: Int,
    val hint: Int,
    val accent: Int,
    val onAccent: Int,
    val dark: Boolean,
    val icon: Int = hint,
    /** Подпись языка на пробеле: светлее подсказок (на белой клавише — как у iPhone, #C7C7C9). */
    val spaceLang: Int = hint,
) {
    companion object {
        val Night = Palette(
            backdrop = 0xFF1F2023.toInt(),
            key = 0xFF46474C.toInt(),
            keyPressed = 0xFF5E5F65.toInt(),
            serviceKey = 0xFF22262D.toInt(),
            label = 0xFFF2F3F5.toInt(),
            hint = 0xFF9EA3AD.toInt(),
            accent = 0xFFB9CBFF.toInt(),
            onAccent = 0xFF102A5C.toInt(),
            dark = true,
            // Тот же контраст к клавише, что #C7C7C9 к белой (~1,7).
            spaceLang = 0xFF68696E.toInt(),
        )
        val Day = Palette(
            backdrop = 0xFFE3E4E8.toInt(),
            key = 0xFFFFFFFF.toInt(),
            keyPressed = 0xFFC4C7CD.toInt(),
            serviceKey = 0xFFCDD2DA.toInt(),
            label = 0xFF000000.toInt(),
            hint = 0xFF6C717A.toInt(),
            accent = 0xFF3390EC.toInt(),
            onAccent = 0xFFFFFFFF.toInt(),
            dark = false,
            // Глобус и микрофон — как у iPhone.
            icon = 0xFF6E6E73.toInt(),
            spaceLang = 0xFFC7C7C9.toInt(),
        )

        val Black = Palette(
            backdrop = 0xFF000000.toInt(),
            key = 0xFF2C2C2F.toInt(),
            keyPressed = 0xFF48484D.toInt(),
            serviceKey = 0xFF121315.toInt(),
            label = 0xFFFFFFFF.toInt(),
            hint = 0xFF8E9299.toInt(),
            accent = 0xFFB9CBFF.toInt(),
            onAccent = 0xFF102A5C.toInt(),
            dark = true,
            spaceLang = 0xFF4E4E52.toInt(),
        )

        fun of(choice: com.involta.voice.settings.ThemeChoice, context: Context): Palette = when (choice) {
            com.involta.voice.settings.ThemeChoice.SYSTEM -> system(context)
            com.involta.voice.settings.ThemeChoice.BLACK -> Black
            com.involta.voice.settings.ThemeChoice.WHITE -> Day
        }

        fun system(context: Context): Palette =
            if (com.involta.voice.settings.ThemeChoice.SYSTEM.isDark(context)) Night else Day
    }
}
