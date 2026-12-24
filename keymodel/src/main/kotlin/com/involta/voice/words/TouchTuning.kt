package com.involta.voice.words

/**
 * Пороги касаний автозамены — два независимых набора: [PORTRAIT] и [LANDSCAPE]. Код решения один
 * ([Suggester], [TouchKeys], [RuTwoLetter], [EnTwoLetter], [SpaceFix]), числа берутся из набора
 * клавиатуры ([KeyRects.tuning]); правка одного набора не меняет решений другого. Какой набор —
 * решает [KeyRects.of]: альбомная клавиатура (известна короткая сторона экрана) — [LANDSCAPE].
 *
 * Расстояния в dp: от точки касания до клавиши — по горизонтали × [scaleX], по вертикали часть,
 * приходящаяся на зазоры между рядами, × [gapScaleY], заход внутрь клавиши: первые [inKeyEdgeDp] от
 * края × [inKeyScaleY], глубже × [deepScaleY] ([KeyRects.distance]). В портрете коэффициенты — 1:
 * расстояния как есть.
 */
data class TouchTuning(
    /** Имя набора — в окне отладки. */
    val name: String,
    val scaleX: Float,
    val gapScaleY: Float,
    val inKeyScaleY: Float,
    /** Заход в клавишу у края (dp от края), который считается с [inKeyScaleY]; глубже — [deepScaleY]. */
    val inKeyEdgeDp: Float,
    val deepScaleY: Float,
    /** [RuTwoLetter]: нужная клавиша в своём ряду / в соседнем, dp. */
    val ruTwoMax: Int,
    val ruTwoMaxRow: Int,
    val ruTwoMargin: Int,
    /** [EnTwoLetter]: то же для английской раскладки. */
    val enTwoMax: Int,
    val enTwoMaxRow: Int,
    val enTwoMargin: Int,
    /** [Suggester]: автозамена, кандидаты, дополнение, последняя соседняя. */
    val autoDp: Int,
    val autoDpLong: Int,
    val nearDp: Int,
    val completeDp: Int,
    val lastNeighbour: Int,
    /** [TouchKeys]: правки. */
    val edit: Int,
    val firstEdit: Int,
    val swap: Int,
    val farExtra: Int,
    val double: Int,
    val apostrophe: Int,
    /** [TouchKeys]: соседние клавиши, соседи в списке касания, цифра. */
    val adjacentDp: Float,
    val reachDp: Float,
    val digitDp: Int,
    /** [SpaceFix]: буква вместо пробела. */
    val spaceMax: Int,
    /** [SpaceWords]: буква вместо пробела у очень частых слов — русская и английская раскладка, замена буквы в части. */
    val ruSpaceWordsMax: Int = SpaceWords.RU_MAX_DP,
    val enSpaceWordsMax: Int = SpaceWords.EN_MAX_DP,
    val spaceSubDp: Int = SpaceWords.SUB_DP,
    val ruSpaceFarDp: Int = SpaceWords.RU_FAR_DP,
    val ruSpaceZoneDp: Int = SpaceZone.RU_DP,
    val enSpaceZoneDp: Int = SpaceZone.EN_DP,
    val enSpaceFarDp: Int = SpaceWords.EN_FAR_DP,
) {
    /** Набор для двухбуквенного правила языка: свой ряд, соседний, спорно. */
    fun twoMax(en: Boolean) = if (en) enTwoMax else ruTwoMax
    fun twoMaxRow(en: Boolean) = if (en) enTwoMaxRow else ruTwoMaxRow
    fun twoMargin(en: Boolean) = if (en) enTwoMargin else ruTwoMargin

    companion object {
        /** Портрет: ровно прежние значения (константы классов), коэффициенты 1. */
        val PORTRAIT = TouchTuning(
            name = "портрет",
            scaleX = 1f, gapScaleY = 1f, inKeyScaleY = 1f, inKeyEdgeDp = 0f, deepScaleY = 1f,
            ruTwoMax = RuTwoLetter.MAX_DP, ruTwoMaxRow = RuTwoLetter.MAX_DP_ROW, ruTwoMargin = RuTwoLetter.MARGIN,
            enTwoMax = EnTwoLetter.MAX_DP, enTwoMaxRow = EnTwoLetter.MAX_DP_ROW, enTwoMargin = EnTwoLetter.MARGIN,
            autoDp = Suggester.AUTO_DP, autoDpLong = Suggester.AUTO_DP_LONG, nearDp = Suggester.NEAR_DP,
            completeDp = Suggester.COMPLETE_DP, lastNeighbour = Suggester.LAST_NEIGHBOUR,
            edit = TouchKeys.EDIT, firstEdit = TouchKeys.FIRST_EDIT, swap = TouchKeys.SWAP, farExtra = TouchKeys.FAR_EXTRA,
            double = TouchKeys.DOUBLE, apostrophe = TouchKeys.APOSTROPHE,
            adjacentDp = TouchKeys.ADJACENT_DP, reachDp = TouchKeys.REACH_DP, digitDp = TouchKeys.DIGIT_DP,
            spaceMax = SpaceFix.MAX_DP,
        )

        /**
         * Альбом: пороги — как в портрете; коэффициенты — константы (сняты на экране 2400 × 1080,
         * 420 dpi: альбомная клавиатура против портретной того же экрана), из геометрии не считаются.
         * [scaleX] — шаг колонок портрета к альбому (как считалось до 267: горизонталь та же);
         * [gapScaleY] — зазор рядов портрета (11,6 dp) к альбому (8,5 dp); [inKeyScaleY] — 1: заход
         * в клавишу у края (до [inKeyEdgeDp] = 9 dp) — те же dp, что в портрете (раньше × 1,41 —
         * промах на 6 dp внутрь соседней клавиши выходил за [RuTwoLetter.MAX_DP_ROW]); глубже —
         * [deepScaleY]: середина клавиши (16 dp от края, в портрете 22,7) — как в портрете, иначе
         * касание в середину ближе к соседнему ряду, чем в портрете («wipl» → «WIPO», как в 251).
         */
        val LANDSCAPE = PORTRAIT.copy(
            name = "альбом",
            scaleX = 0.539f, gapScaleY = 1.37f, inKeyScaleY = 1f, inKeyEdgeDp = 9f, deepScaleY = 1.96f,
        )
    }
}
