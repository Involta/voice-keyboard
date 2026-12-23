package com.involta.voice.keys

/**
 * Размеры надписей клавиатуры шрифтом Involta (Involta 0.11 Optimized Regular, рисунок как есть) —
 * доли высоты клавиши [KeyMetrics.keyHeight]. Высоты знаков и базовые линии сняты со снимков iPhone
 * (E:/voicelab/design/ios27/hq, клавиша 119,2 px при ширине 1080); кегль = высота знака / его доля
 * кегля в Involta ([CAP], [X_HEIGHT]).
 */
object KeyText {
    /** Высота заглавной «H» и цифры «1» в Involta — доля кегля (2886 / 4096). */
    const val CAP = 0.70459f
    /** Высота строчной «x» в Involta — доля кегля (2156 / 4096). */
    const val X_HEIGHT = 0.52637f
    /** Высота клавиши на снимках iPhone, px. */
    const val IPHONE_KEY = 119.2f

    /** Заглавные буквы, цифры и знаки на клавишах: заглавная 42,8 px. */
    const val UPPER = 42.8f / IPHONE_KEY / CAP
    /** Строчные буквы: высота «x» 36,6 px (у iPhone строчные крупнее заглавных). */
    const val LOWER = 36.6f / IPHONE_KEY / X_HEIGHT
    /** Базовая линия букв, цифр и знаков — от верха клавиши. */
    const val BASELINE = 81.9f / IPHONE_KEY

    /** Переключатели листа в нижнем ряду («123», «ABC», «АБВ»): заглавная 37,7 px, база на 75. */
    const val PAGE_BOTTOM = 37.7f / IPHONE_KEY / CAP
    const val PAGE_BOTTOM_BASELINE = 75.0f / IPHONE_KEY
    /** Переключатели в третьем ряду листов знаков («#+=», «123»): 32,2 px, база на 76,5. */
    const val PAGE_ROW = 32.2f / IPHONE_KEY / CAP
    const val PAGE_ROW_BASELINE = 76.5f / IPHONE_KEY

    /** Язык на пробеле («РУ», «A»): заглавная 26,2 px, правый край рисунка в 15,9 px от края, база в 20 px от низа. */
    const val LANG = 26.2f / IPHONE_KEY / CAP
    const val LANG_RIGHT = 15.9f / IPHONE_KEY
    const val LANG_BOTTOM = 20.0f / IPHONE_KEY

    /** Цифры и знаки в ряду цифр (без подложки): заглавная 23,5 px из 65,5. */
    const val LETTER = 23.5f / 65.5f / CAP
    /** Клавиша из нескольких знаков. */
    const val MULTI = 0.413f
    /** Подсказки над клавишами: заглавная 19 px из 65,5. */
    const val SUGGESTION = 19f / 65.5f / CAP
    /** Разделители между подсказками — 37 px. */
    const val DIVIDER = 0.565f
    /** Значки Enter, кроме «новой строки» (отправить, поиск, готово, стрелки). */
    const val ENTER_ICON = 0.5f

    /** Кегль знака на клавише и в строке долгого нажатия: строчные — [LOWER], остальное — [UPPER]. */
    fun key(text: String): Float {
        val c = text.firstOrNull() ?: return UPPER
        return if (c.isLetter() && c.isLowerCase()) LOWER else UPPER
    }

    /** Кегль и базовая линия подписи переключателя листа: в нижнем ряду ([bottomRow]) или в третьем ряду знаков. */
    fun page(bottomRow: Boolean): Float = if (bottomRow) PAGE_BOTTOM else PAGE_ROW
    fun pageBaseline(bottomRow: Boolean): Float = if (bottomRow) PAGE_BOTTOM_BASELINE else PAGE_ROW_BASELINE

    /** Надпись занимает не больше этой доли ширины клавиши. */
    const val MAX_FILL = 0.85f

    /**
     * Кегль, при котором надпись шириной [width] (при кегле [size]) влезает в клавишу шириной
     * [box]: короткие — как задано, длинные — чуть мельче.
     */
    fun fit(size: Float, width: Float, box: Float): Float =
        if (width <= box * MAX_FILL || width <= 0f) size else size * box * MAX_FILL / width

    /** Подпись знака на клавише: кавычки — типографские, как у iPhone; вводится по-прежнему [text]. */
    fun display(text: String): String = when (text) {
        "\"" -> "\u201D"
        "'" -> "\u2019"
        else -> text
    }
}
