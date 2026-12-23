package com.involta.voice.keys

/**
 * Альбомная клавиатура (экран шире, чем выше): размеры — по клавиатуре iPhone в горизонтальном
 * режиме (pt iPhone ≈ dp), утверждённый макет — вариант A, с рядом цифр. Портретная ([KeyMetrics])
 * не меняется.
 * - поле клавиш — 692,5 pt из 852 по центру ([SIDE] по бокам), горизонтальные размеры — доли поля:
 *   зазор 6 pt, английские буквы 64 pt со сдвигом второго ряда 35 pt, ⇧ и ⌫ — 85 pt; русские —
 *   11 одинаковых клавиш в каждом ряду (⇧ и ⌫ шириной с букву);
 * - нижний ряд: ✱ 64, «,» 63, пробел — остаток, «.» 63, ↵ 133;
 * - по высоте — dp: клавиша 32, зазор рядов 8,5; ряд цифр — с шагом ряда букв;
 * - строки подсказок нет, как в портрете (вариант В1, сборка 258): сверху — до знаков первого ряда
 *   столько же, сколько в портрете ([top]); строки плашки ✦ нет (сборка 264): от низа ряда пробела
 *   до низа — как в портрете от низа плашки ✦ ([bottomHeight]);
 * - глобус и микрофон — по центру левого и правого полей, на высоте ряда ⇧ … ⌫ (второго снизу, 264);
 * - знаки, значки, скругления — тех же размеров в dp, что в портрете ([portrait]: ширина портретной
 *   клавиатуры — короткая сторона экрана).
 *
 * [width] — ширина клавиатуры, [shortSide] — короткая сторона экрана (обе в px), [dp] — px в dp.
 * Остальные листы (знаки) — по своим долям ([Grid]) на ширине поля, нижний ряд — как у букв.
 */
class LandscapeMetrics(val width: Float, shortSide: Float, val dp: Float) {
    /** Портретная клавиатура этого экрана: по ней — кегли, значки, скругления. */
    val portrait = KeyMetrics(shortSide)

    /** Поле сбоку в сборке 260 (масштаб 100 %): от него — место глобуса и микрофона. */
    private val side260 = width * SIDE
    /** Ширина поля клавиш: [SCALE] от поля 260, по центру экрана. */
    val field = (width - 2 * side260) * SCALE
    /** Поле слева и справа от клавиш. */
    val side = (width - field) / 2f
    /** pt iPhone в px: поле клавиш — [FIELD_PT]. */
    val pt = field / FIELD_PT
    val gapX = GAP_PT * pt
    val keyHeight = KEY_DP * dp * SCALE
    val gapY = ROW_GAP_DP * dp * SCALE
    val rowPitch = keyHeight + gapY

    /**
     * От верха панели до верха первой клавиши: как в 260 (середина первого ряда — где в портрете),
     * в масштабе [SCALE].
     */
    val top = (portrait.gapY + (portrait.keyHeight - KEY_DP * dp) / 2f) * SCALE

    /** Высота клавиши, от которой считаются кегли ([KeyText]): портретная, в масштабе [SCALE]. */
    val glyphHeight = portrait.keyHeight * SCALE
    val iconScale = portrait.iconScale * SCALE
    val keyRadius = portrait.keyRadius * SCALE
    val panelRadius = portrait.panelRadius
    val iconDiameter = portrait.iconDiameter * SCALE
    /** Глобус и микрофон — как в 260 (по центру поля 260) относительно края клавиш, в масштабе: к центру вместе с клавишами. */
    val globeCenterX = side - side260 / 2f * SCALE
    val micCenterX = width - globeCenterX


    /** Ширина английской буквы и шаг колонок: 10 букв первого ряда — ровно на ширину поля. */
    val enPitch = (field + gapX) / 10f
    val enKey = enPitch - gapX

    /** Рядов на листе: ряд цифр и 4 ряда. */
    fun rowCount(digitsRow: Boolean): Int = (if (digitsRow) 1 else 0) + 4

    /** От верха первой клавиши до низа последней. */
    fun rowsHeight(digitsRow: Boolean): Float = rowCount(digitsRow) * rowPitch - gapY

    /** Низ нижнего ряда клавиш. */
    fun rowsBottom(digitsRow: Boolean): Float = top + rowsHeight(digitsRow)

    /**
     * От низа нижнего ряда до низа поля клавиш — как в портрете ([KeyMetrics.padHeight]): полоса
     * глобуса и микрофона портрета (в ней плашка ✦); [bottomInset] — уже занято снизу системой.
     */
    fun bottomHeight(bottomInset: Float = 0f): Float {
        // Портрет: середина глобуса — d/2 + хвост над низом; плашка ✦ — от середины глобуса на
        // [FIX_DY], высотой [FIX_HEIGHT] клавиши. От низа плашки до низа — столько же здесь.
        val tail = maxOf(portrait.iconBottomGap - bottomInset, portrait.keyHeight * 0.15f)
        val fixBottom = FIX_DY * portrait.iconScale + portrait.keyHeight * FIX_HEIGHT / 2f
        return (portrait.iconDiameter / 2f + tail - fixBottom).coerceAtLeast(0f)
    }

    /** Высота поля клавиш (строки подсказок нет); [bottomInset] — уже занято снизу системой. */
    fun padHeight(digitsRow: Boolean, bottomInset: Float = 0f): Float = rowsBottom(digitsRow) + bottomHeight(bottomInset)

    /** Середина нижнего ряда по высоте. */
    fun bottomRowCenterY(digitsRow: Boolean): Float = top + (rowCount(digitsRow) - 1) * rowPitch + keyHeight / 2f

    /** Ряд глобуса и микрофона: ⇧ … ⌫, второй снизу (на всех листах; сборка 264). */
    fun iconRow(digitsRow: Boolean): Int = rowCount(digitsRow) - 2

    /** Середина ряда глобуса и микрофона по высоте. */
    fun iconCenterY(digitsRow: Boolean): Float = top + iconRow(digitsRow) * rowPitch + keyHeight / 2f


    /** Клавиша листа: [row] — ряд листа, прямоугольник — нарисованная клавиша (без зазоров), px. */
    data class Key(val cell: Cell, val row: Int, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /**
     * Все клавиши листа [grid], кроме пустых мест. Ряды прижаты вниз (лист с меньшим числом рядов —
     * пустая полоса сверху), первая клавиша — в [top] от верха поля.
     */
    fun place(grid: Grid, digitsRow: Boolean): List<Key> {
        val offset = (rowCount(digitsRow) - grid.lines.size).coerceAtLeast(0)
        val out = ArrayList<Key>()
        var letterRow = 0
        grid.lines.forEachIndexed { r, line ->
            val top = this.top + (r + offset) * rowPitch
            val xs = when {
                r == grid.lines.size - 1 && isBottom(line) -> bottom(line)
                grid.sheet == Sheet.LETTERS && grid.lang == Lang.EN && !grid.isFlatRow(r) -> english(line, letterRow++)
                else -> even(grid, line)
            }
            for ((cell, x) in xs) out.add(Key(cell, r, side + x.first, top, side + x.second, top + keyHeight))
        }
        return out
    }

    private fun isBottom(line: List<Cell>) = line.size == BOTTOM_PT.size && line[2].tap == Tap.Space

    /** Нижний ряд: ✱ (или «АБВ»), «,», пробел — остаток, «.», ↵. */
    private fun bottom(line: List<Cell>): List<Pair<Cell, Pair<Float, Float>>> {
        val fixed = BOTTOM_PT.filter { it > 0f }.sum() * pt
        val space = field - fixed - (line.size - 1) * gapX
        var x = 0f
        return line.mapIndexed { i, cell ->
            val w = if (BOTTOM_PT[i] > 0f) BOTTOM_PT[i] * pt else space
            (cell to (x to x + w)).also { x += w + gapX }
        }
    }

    /** Английские буквы: 10 по ширине поля, второй и третий ряд сдвинуты на [EN_SHIFT_PT]; ⇧ и ⌫ — по краям. */
    private fun english(line: List<Cell>, row: Int): List<Pair<Cell, Pair<Float, Float>>> {
        val cells = line.filter { it.tap != Tap.Blank }
        val shift = EN_SHIFT_PT * pt
        val side = EN_SIDE_PT * pt
        return when (row) {
            0 -> cells.mapIndexed { i, c -> c to (i * enPitch to i * enPitch + enKey) }
            1 -> cells.mapIndexed { i, c -> c to (shift + i * enPitch to shift + i * enPitch + enKey) }
            else -> cells.mapIndexed { i, c ->
                when (c.tap) {
                    Tap.Shift -> c to (0f to side)
                    Tap.Erase -> c to (field - side to field)
                    else -> {
                        // Буквы — под колонками второго ряда, со сдвигом на одну колонку (⇧ слева).
                        val x = shift + i * enPitch
                        c to (x to x + enKey)
                    }
                }
            }
        }
    }

    /** По долям листа: колонка — (поле + зазор) / ширина листа, клавиша — колонка без зазора. */
    private fun even(grid: Grid, line: List<Cell>): List<Pair<Cell, Pair<Float, Float>>> {
        val unit = (field + gapX) / grid.width
        var x = -gapX / 2f
        val out = ArrayList<Pair<Cell, Pair<Float, Float>>>()
        for (cell in line) {
            val w = cell.span * unit
            if (cell.tap != Tap.Blank) out.add(cell to (x + gapX / 2f to x + w - gapX / 2f))
            x += w
        }
        return out
    }

    companion object {
        /**
         * Масштаб содержимого альбомной от 260: 263 — 100 % (в 261 — 80 %, в 262 — 90 %) (клавиши, зазоры, знаки, значки, ✦,
         * отступ сверху); отступ под плашкой ✦ до низа — прежний.
         */
        const val SCALE = 1f
        /** Плашка ✦ портрета: высота — доля высоты клавиши; сдвиг от середины глобуса (px при клавише 119,2). */
        const val FIX_HEIGHT = 0.78f
        const val FIX_DY = -3.3f
        /** Поле по бокам: 80 pt из 852. */
        const val SIDE = 80f / 852f
        /** Поле клавиш в pt. */
        const val FIELD_PT = 692.5f
        const val GAP_PT = 6f
        const val EN_SHIFT_PT = 35f
        const val EN_SIDE_PT = 85f
        /** Нижний ряд, pt: 0 — пробел (остаток). */
        val BOTTOM_PT = floatArrayOf(64f, 63f, 0f, 63f, 133f)
        const val KEY_DP = 32f
        const val ROW_GAP_DP = 8.5f

        /** Экран шире, чем выше, — альбомная клавиатура. */
        fun landscape(screenWidth: Int, screenHeight: Int): Boolean = screenWidth > screenHeight

        /**
         * Окно клавиатуры — под вырезом камеры (на всю ширину): только в альбомной. В портрете —
         * режим системы, иначе отступ полосы навигации другой и клавиатура съезжает (258: на 6 px).
         */
        fun underCutout(screenWidth: Int, screenHeight: Int): Boolean = landscape(screenWidth, screenHeight)
    }
}
