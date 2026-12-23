package com.involta.voice.keys

/**
 * Нижняя строка панели эмодзи: ABC, прокручиваемая полоса разделов, ⌫. ABC и ⌫ отодвинуты от
 * краёв экрана на [EDGE_DP], чтобы не попадать под системные кнопки клавиатуры Android (стрелка ˅
 * слева, переключатель клавиатур справа); разделы — между ними, листаются. Всё в dp, без привязки
 * к ширине экрана.
 */
object EmojiBar {
    /** Видимый край ABC и ⌫ — не ближе к краю экрана, dp. */
    const val EDGE_DP = 62f
    /** Поле внутри ⌫: плашка рисуется на столько уже вида с каждой стороны, dp. */
    const val ERASE_INSET_DP = 3f
    /** Ширина вида ⌫, dp. */
    const val ERASE_WIDTH_DP = 64f

    /** Отступ ABC от левого края (плашка во весь вид), dp. */
    const val ABC_LEFT_MARGIN_DP = EDGE_DP
    /** Отступ вида ⌫ от правого края: с полем плашки видимый край — ровно [EDGE_DP], dp. */
    const val ERASE_RIGHT_MARGIN_DP = EDGE_DP - ERASE_INSET_DP

    /** Видимые края на ширине [widthDp]: левый край ABC и правый край плашки ⌫, dp. */
    fun abcLeft(): Float = ABC_LEFT_MARGIN_DP
    fun eraseRight(widthDp: Float): Float = widthDp - ERASE_RIGHT_MARGIN_DP - ERASE_INSET_DP
}
