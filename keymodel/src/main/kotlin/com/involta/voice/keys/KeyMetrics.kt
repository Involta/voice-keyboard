package com.involta.voice.keys

/**
 * Размеры клавиатуры от её ширины [width] (px), сняты по середине перепада яркости на краю
 * клавиш со скриншотов iPhone (ширина 924 px, пересчёт на 1080):
 * - край панели → клавиша — 17,97 px при ширине 1080;
 * - русская буква: 11 колонок, клавиша 80,15 px, зазор 16,24 px — 0,2026 ширины клавиши;
 * - высота клавиши — 119,1 px (1,486 её ширины), шаг рядов 149,6 px — зазор 0,2561 высоты;
 * - скругление клавиши — 7/26 её ширины, верхних углов панели — 6,5 % ширины;
 * - глобус и микрофон под клавишами: центр глобуса — по центру клавиши смайлика нижнего ряда
 *   листа «123» (там же, где смайлик был на листе букв); микрофон — с таким же отступом видимого края
 *   от правого края, какой у глобуса слева (центры разные: глобус шире микрофона); диаметр 6,94 % ширины,
 *   ряд значков в портрете центрируется над системной панелью ([iconStrip]).
 * Высота у всех листов одна (по русским буквам). Ряды знаков не растягиваются: стоят на местах
 * рядов букв, над ними — пустая полоса высотой ряда цифр ([rows]).
 */
class KeyMetrics(val width: Float) {
    val margin = width * MARGIN
    /** 11 клавиш и 10 зазоров между ними — от края до края. */
    val keyWidth = (width - 2 * margin) / (RU_COLUMNS + (RU_COLUMNS - 1) * GAP)
    val gapX = keyWidth * GAP
    val keyHeight = keyWidth * HEIGHT
    val gapY = keyHeight * ROW_GAP
    val rowPitch = keyHeight + gapY
    /** Плоский ряд цифр над буквами. */
    val flatRowPitch = rowPitch * FLAT_ROW
    val keyRadius = keyWidth * 7f / 26f
    val panelRadius = width * PANEL_RADIUS
    /** Полоса подсказок над клавишами. */
    val stripHeight = keyHeight * STRIP
    val iconDiameter = width * ICON
    /** Масштаб значков: высота клавиши к высоте, при которой сняты их формы ([ICON_KEY_HEIGHT]). */
    val iconScale = keyHeight / ICON_KEY_HEIGHT
    /** От центра глобуса до левого края его круга (с линией). */
    val globeHalf = GLOBE_LEFT * iconScale
    /** От центра микрофона до правого края его дуги (с линией). */
    val micHalf = MIC_RIGHT * iconScale
    /** Центр глобуса — где был смайлик нижнего ряда листа «123» ([emojiCenterX]). */
    val globeCenterX = emojiCenterX()
    /** Отступ видимого края значков от края клавиатуры: левый край глобуса (≈ 15,9 % ширины). */
    val iconEdge = globeCenterX - globeHalf
    /** Центр микрофона: его правый край — в [iconEdge] от правого края. */
    val micCenterX = width - iconEdge - micHalf
    val iconTopGap = keyHeight * ICON_TOP
    val iconBottomGap = keyHeight * ICON_BOTTOM

    /**
     * Центр глобуса по горизонтали: где был смайлик нижнего ряда листа «123» ([Sheets.GLOBE_COLUMN],
     * колонки листа шириной 10, первая начинается в [margin] − половина зазора). Смайлика на листах
     * больше нет, глобус на прежнем месте.
     */
    fun emojiCenterX(): Float = margin - gapX / 2f + Sheets.GLOBE_COLUMN * (width - 2 * margin + gapX) / 10f

    /** Ширина колонки листа [grid] (клавиша и зазор): русские буквы — 11 на ширину, остальное — шире. */
    fun unit(grid: Grid): Float = (width - 2 * margin + gapX) / grid.width

    /** Ряд по высоте: [top] и [height] — с половиной зазора над и под клавишей. */
    data class Row(val top: Float, val height: Float)

    /**
     * Ряды листа [grid] сверху вниз. Высота рядов клавиш — как у букв; лист, у которого рядов
     * меньше, прижат вниз, над ним — пустая полоса (сейчас все листы одной высоты). Так
     * ряды «Й», «Ф», «Я» и нижний на всех листах на одних и тех же местах.
     */
    fun rows(grid: Grid, digitsRow: Boolean): List<Row> {
        val total = rowsHeight(digitsRow)
        val heights = grid.lines.indices.map { if (grid.isFlatRow(it)) flatRowPitch else rowPitch }
        var top = gapY / 2f + (total - heights.sum()).coerceAtLeast(0f)
        return heights.map { h -> Row(top, h).also { top += h } }
    }

    /** Высота всех рядов (ряд цифр и 4 ряда). */
    fun rowsHeight(digitsRow: Boolean): Float = (if (digitsRow) flatRowPitch else 0f) + 4 * rowPitch

    /** Высота поля клавиш (без полосы подсказок): ряд цифр, 4 ряда, полоса глобуса; [bottomInset] — уже занято снизу системой. */
    fun padHeight(digitsRow: Boolean, bottomInset: Float = 0f): Float =
        gapY / 2f + rowsHeight(digitsRow) + iconsHeight(bottomInset)

    /** Базовая высота полосы до учёта минимального размера касания. */
    fun iconsHeight(bottomInset: Float = 0f): Float =
        iconTopGap - gapY / 2f + iconDiameter + maxOf(iconBottomGap - bottomInset, keyHeight * 0.15f)

    /** Касания заканчиваются на [bottom]. Оставшееся до [padHeight] место занимает система. */
    data class IconStrip(val top: Float, val bottom: Int, val padHeight: Int, private val width: Float) {
        val centerY = (top + bottom) / 2f

        /** Правые 3/8 полосы. Видимая плашка подсказки внутри неё имеет приоритет. */
        fun hitsMic(x: Float, y: Float): Boolean =
            y >= top && y < bottom && x >= width * 5f / 8f && x < width
    }

    /** Рамка уже отвела [bottomInset] пикселей. Добавляем только недостающую часть [systemBottom]. */
    fun iconStrip(digitsRow: Boolean, bottomInset: Float, density: Float, systemBottom: Float = 0f): IconStrip {
        val inset = maxOf(bottomInset, systemBottom)
        val top = gapY / 2f + rowsHeight(digitsRow)
        val minBottom = kotlin.math.ceil(top + MIN_ICON_STRIP_DP * density).toInt()
        val bottom = maxOf(padHeight(digitsRow, inset).toInt(), minBottom)
        return IconStrip(top, bottom, bottom + (inset - bottomInset).toInt(), width)
    }

    companion object {
        private const val MIN_ICON_STRIP_DP = 56f
        const val RU_COLUMNS = 11
        const val MARGIN = 17.97f / 1080f
        const val GAP = 16.24f / 80.15f
        const val HEIGHT = 119.1f / 80.15f
        const val ROW_GAP = 30.5f / 119.1f
        const val FLAT_ROW = 0.78f
        const val PANEL_RADIUS = 0.065f
        const val STRIP = 0.95f
        /** Глобус и микрофон — 41 px. */
        const val ICON = 0.0694f
        /** Высота клавиши, при которой сняты формы значков (px экрана шириной 1080). */
        const val ICON_KEY_HEIGHT = 119.2f
        /** Глобус: от центра значка до левого края круга с линией (круг r 34,76 со сдвигом 0,23, линия 4,08). */
        const val GLOBE_LEFT = 34.76f - 0.23f + 4.08f / 2f
        /** Микрофон: от центра значка до правого края дуги с линией (дуга до 23,04, линия 4,5). */
        const val MIC_RIGHT = 23.04f + 4.5f / 2f
        const val ICON_TOP = 0.44f
        const val ICON_BOTTOM = 0.63f
    }
}

/**
 * Как у iPhone: введён знак на листе «?123» или «#+=», затем пробел — назад к буквам. В полях
 * для цифр (лист знаков — стартовый) не возвращается.
 */
class SymbolReturn {
    private var typedSymbol = false

    fun typed(sheet: Sheet) { typedSymbol = sheet != Sheet.LETTERS }

    /** Пробел на листе [sheet]: true — вернуться к буквам. */
    fun space(sheet: Sheet, numericField: Boolean): Boolean {
        val back = typedSymbol && sheet != Sheet.LETTERS && !numericField
        typedSymbol = false
        return back
    }

    fun reset() { typedSymbol = false }
}
