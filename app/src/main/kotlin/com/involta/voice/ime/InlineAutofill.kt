package com.involta.voice.ime

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Size
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi

/**
 * Inline-подсказки автозаполнения (Android 11+, issue #10). Клавиатура просит у сервиса
 * автозаполнения (Google Autofill) подсказки логина, пароля, почты и показывает их в своей полосе
 * над клавишами ([InlineSuggestionsRow]). Системное окно Autofill UI тогда не всплывает и не
 * забирает фокус у приложения: в Атласе из-за него клавиатура сразу пряталась.
 */
@RequiresApi(Build.VERSION_CODES.R)
internal object InlineAutofill {
    /** Сколько подсказок просить и показывать: логин и пароль (или почта). */
    const val MAX_SUGGESTIONS = 2

    /**
     * Запрос подсказок: плашки высотой [CHIP_DP] dp, шириной от [MIN_WIDTH_DP] dp. Первая
     * подсказка может занять почти всю ширину экрана, следующие — по половине (ряд прокручивается,
     * если не влезли). Стиль плашек — цвета клавиатуры ([palette]).
     */
    fun request(context: Context, extras: Bundle, palette: Palette): InlineSuggestionsRequest {
        val dm = context.resources.displayMetrics
        val d = dm.density
        val height = (CHIP_DP * d).toInt()
        val minWidth = (MIN_WIDTH_DP * d).toInt()
        val margin = 16f * d
        val wide = (dm.widthPixels - 2 * margin).toInt().coerceAtLeast(minWidth)
        val half = ((dm.widthPixels - 2 * margin - 8f * d) / 2).toInt().coerceAtLeast(minWidth)
        val style = UiVersions.newStylesBuilder().addStyle(
            InlineSuggestionUi.newStyleBuilder()
                .setChipStyle(ViewStyle.Builder().setBackgroundColor(palette.key).build())
                .setTitleStyle(TextViewStyle.Builder().setTextColor(palette.label).setTextSize(14f).build())
                .setSubtitleStyle(TextViewStyle.Builder().setTextColor(palette.hint).setTextSize(12f).build())
                .build()
        ).build()
        fun spec(maxWidth: Int): InlinePresentationSpec =
            InlinePresentationSpec.Builder(Size(minWidth, height), Size(maxWidth, height)).setStyle(style).build()
        return InlineSuggestionsRequest.Builder(listOf(spec(wide), spec(half)))
            .setMaxSuggestionCount(MAX_SUGGESTIONS)
            .setExtras(extras)
            .build()
    }

    private const val CHIP_DP = 44f
    private const val MIN_WIDTH_DP = 96f
}
