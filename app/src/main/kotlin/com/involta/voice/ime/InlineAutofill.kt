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
    /**
     * Сколько подсказок просить и показывать. Меньше 3 Google Autofill inline не отдаёт (при 2
     * отвечает пустым списком и показывает своё окно Autofill UI), 5 — как у Gboard.
     */
    const val MAX_SUGGESTIONS = 5

    /**
     * Запрос подсказок: одна ячейка-плашка высотой [CHIP_DP] dp, шириной от [MIN_WIDTH_DP] до
     * [MAX_WIDTH_DP] dp (размеры — как у Gboard: 34x44 и 240x44 dp). Стиль плашек — цвета
     * клавиатуры ([palette]).
     */
    fun request(context: Context, extras: Bundle, palette: Palette): InlineSuggestionsRequest {
        val d = context.resources.displayMetrics.density
        val height = (CHIP_DP * d).toInt()
        val minWidth = (MIN_WIDTH_DP * d).toInt()
        val maxWidth = (MAX_WIDTH_DP * d).toInt()
        val style = UiVersions.newStylesBuilder().addStyle(
            InlineSuggestionUi.newStyleBuilder()
                .setChipStyle(ViewStyle.Builder().setBackgroundColor(palette.key).build())
                .setTitleStyle(TextViewStyle.Builder().setTextColor(palette.label).setTextSize(14f).build())
                .setSubtitleStyle(TextViewStyle.Builder().setTextColor(palette.hint).setTextSize(12f).build())
                .build()
        ).build()
        val spec = InlinePresentationSpec.Builder(Size(minWidth, height), Size(maxWidth, height))
            .setStyle(style)
            .build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(MAX_SUGGESTIONS)
            .setExtras(extras)
            .build()
    }

    private const val CHIP_DP = 44f
    private const val MIN_WIDTH_DP = 34f
    private const val MAX_WIDTH_DP = 240f
}
