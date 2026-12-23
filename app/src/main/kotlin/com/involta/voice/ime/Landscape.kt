package com.involta.voice.ime

import android.content.res.Resources
import com.involta.voice.keys.LandscapeMetrics

/** Альбомная клавиатура: экран шире, чем выше ([LandscapeMetrics]); в портрете — null. */
internal object Landscape {
    /** Размеры альбомной клавиатуры шириной [width] px; null — экран в портретной ориентации. */
    fun of(res: Resources, width: Int): LandscapeMetrics? {
        val dm = res.displayMetrics
        if (!LandscapeMetrics.landscape(dm.widthPixels, dm.heightPixels)) return null
        return LandscapeMetrics(width.toFloat(), minOf(dm.widthPixels, dm.heightPixels).toFloat(), dm.density)
    }

    /** Короткая сторона экрана в dp, если он в альбомной ориентации ([com.involta.voice.words.KeyRects.of]). */
    fun shortSideDp(res: Resources): Float? {
        val dm = res.displayMetrics
        if (!LandscapeMetrics.landscape(dm.widthPixels, dm.heightPixels)) return null
        return minOf(dm.widthPixels, dm.heightPixels) / dm.density
    }
}
