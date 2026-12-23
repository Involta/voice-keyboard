package com.involta.voice.keys

/** Настройки, от которых зависит вид листа. */
data class GridOptions(
    val digitsRow: Boolean = true,
)

/**
 * Построение листов клавиш (раскладка и пропорции — как у клавиатуры iPhone):
 * - буквы: [ряд цифр плоский], три ряда букв, внизу звёздочка (открывает «123»), «,», пробел, «.», Enter;
 * - «123»: [тот же ряд цифр плоский], [ ] { } # % ^ * + =, - / : ; ( ) ₽ & @ ", _ < > ? ! ' и ⌫,
 *   нижний ряд как на буквах с «АБВ». Других листов знаков нет.
 * Ширина листа — в долях клавиши: русские буквы — 11, остальное — 10.
 */
object Sheets {
    private const val DIGITS = "1234567890"

    private val ruLetters = listOf("йцукенгшщзх", "фывапролджэ", "ячсмитьбю")
    private val enLetters = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

    /**
     * Варианты по долгому нажатию (строка над клавишей, как у iPhone). Список по памяти, без снимков
     * iPhone — поправить по снимкам. Буквы — строчными, регистр — текущий.
     */
    private val longPress: Map<String, List<String>> = mapOf(
        "е" to "ё", "ь" to "ъ",
        "a" to "à á â ä æ ã å ā", "e" to "è é ê ë ē ė ę", "i" to "ì í î ï ī į",
        "o" to "ò ó ô ö õ ø ō œ", "u" to "ù ú û ü ū", "c" to "ç ć č", "n" to "ñ ń",
        "s" to "ß ś š", "y" to "ÿ", "z" to "ž ź ż", "l" to "ł",
        "-" to "– — •", "/" to "\\", "&" to "§", "." to "…", "?" to "¿", "!" to "¡",
        "'" to "‘ ’ `", "\"" to "„ “ ” « »", "%" to "‰", "*" to "°",
        "₽" to "$ € £ ¥ ₩ ₹", "$" to "€ £ ¥ ₩ ₹", "=" to "≈ ≠",
    ).mapValues { it.value.split(' ') } +
        // «_» на месте прежнего смайлика: долгое нажатие открывает эмодзи.
        ("_" to listOf(MORE_EMOJI))

    private val symbols = listOf("-/:;()₽&@\"")
    /** Ряд клавиш «123» под плоским рядом цифр (на месте клавиш 1–0). */
    private const val BRACKETS = "[]{}#%^*+="
    /** ⇧ и ⌫ английской раскладки, в колонках листа шириной 10: (120,75 + зазор 16,24) / колонка 106,03. */
    private const val EN_SIDE = 1.292f

    /** Третий ряд клавиш «123»: «_» на месте переключателя, пять широких знаков, ⌫. */
    private const val PUNCT_FIRST = "_"
    private const val PUNCT = "<>?!'"

    /**
     * Где был смайлик нижнего ряда листа «123» (как у iPhone, px на ширине 1080: «АБВ» 115,25,
     * смайлик 116,05, пробел 513,55, Enter 249,25 — каждая с зазором 16,24): центр — в колонках
     * листа шириной 10. Смайлика больше нет, по этому месту стоит глобус.
     */
    const val GLOBE_COLUMN: Float = (131.49f + 132.29f / 2f) / (131.49f + 132.29f + 529.79f + 265.49f) * 10f

    /**
     * Нижний ряд листа букв (по макету, px на ширине 1080): звёздочка 115,25, «,» 99,8,
     * пробел 447,3, «.» 99,8, Enter 215,8 — каждая с зазором 16,24.
     */
    private val lettersBottomShares = listOf(131.49f, 116f, 463.57f, 116f, 232f)

    /**
     * Третий ряд «123» (px на ширине 1080, с зазором 16,24): «_» 120,75, отступ 38,05, пять знаков
     * по 132,3, отступ 38,05, ⌫ 120,75. Отступ — сверх обычного зазора.
     */
    private const val PUNCT_SIDE = 120.75f + 16.24f
    private const val PUNCT_GAP = 38.05f - 16.24f
    private const val PUNCT_KEY = 132.3f + 16.24f

    fun build(sheet: Sheet, lang: Lang, options: GridOptions = GridOptions()): Grid = when (sheet) {
        Sheet.LETTERS -> letters(lang, options)
        Sheet.SYMBOLS -> symbols(lang, options)
    }

    private fun keys(chars: String): List<Cell> =
        chars.map { c -> c.toString().let { Cell(Tap.Type(it, more = longPress[it].orEmpty())) } }

    private fun letters(lang: Lang, options: GridOptions): Grid {
        val rows = if (lang == Lang.RU) ruLetters else enLetters
        val wide = rows[0].length.toFloat()
        val lines = mutableListOf<List<Cell>>()
        if (options.digitsRow) lines += digitsRow(wide)
        lines += keys(rows[0])
        val middle = keys(rows[1])
        val pad = (wide - middle.size) / 2f
        lines += if (pad > 0f) listOf(Cell(Tap.Blank, pad)) + middle + Cell(Tap.Blank, pad) else middle
        val third = keys(rows[2])
        lines += if (wide - third.size >= 3f) {
            // Английская: ⇧ и ⌫ шире (118,5 px при ширине 1080, как крайние клавиши третьего ряда
            // листа «123»), между ними и буквами — отступ; буквы на тех же местах.
            val side = EN_SIDE
            val gap = (wide - third.size - 2 * side) / 2f
            listOf(Cell(Tap.Shift, side), Cell(Tap.Blank, gap)) + third + listOf(Cell(Tap.Blank, gap), Cell(Tap.Erase, side))
        } else {
            // Русская: все 11 колонок одинаковые.
            val side = (wide - third.size) / 2f
            listOf(Cell(Tap.Shift, side)) + third + Cell(Tap.Erase, side)
        }
        lines += bottom(wide, Tap.Page(Sheet.SYMBOLS, "123", star = true))
        return Grid(Sheet.LETTERS, lang, lines)
    }

    /** Ряд цифр — плоский: цифры без подложек на фоне клавиатуры, равномерно на всю ширину листа. */
    private fun digitsRow(wide: Float): List<Cell> = keys(DIGITS).map { it.copy(span = wide / DIGITS.length, flat = true) }

    /**
     * Лист «123»: плоский ряд цифр (как на буквах), [ ] { } # % ^ * + =, - / : ; ( ) ₽ & @ ",
     * _ < > ? ! ' и ⌫, нижний ряд как на буквах с «АБВ». Без ряда цифр (настройка) на месте
     * скобок — цифры клавишами, чтобы цифры были.
     */
    private fun symbols(lang: Lang, options: GridOptions): Grid {
        val wide = DIGITS.length.toFloat()
        val top = if (options.digitsRow) listOf(digitsRow(wide), keys(BRACKETS)) else listOf(keys(DIGITS))
        val lines = top + listOf(
            keys(symbols[0]),
            punctRow(wide),
            bottom(wide, Tap.Page(Sheet.LETTERS, lang.lettersLabel)),
        )
        return Grid(Sheet.SYMBOLS, lang, lines)
    }

    /** «_», пять широких знаков < > ? ! ' и ⌫; по краям — отступы до знаков. */
    private fun punctRow(wide: Float): List<Cell> {
        val k = wide / (2 * PUNCT_SIDE + 2 * PUNCT_GAP + PUNCT.length * PUNCT_KEY)
        val key = PUNCT_KEY * k
        val side = PUNCT_SIDE * k
        val gap = PUNCT_GAP * k
        return keys(PUNCT_FIRST).map { it.copy(span = side) } + Cell(Tap.Blank, gap) +
            keys(PUNCT).map { it.copy(span = key) } +
            listOf(Cell(Tap.Blank, gap), Cell(Tap.Erase, side))
    }

    /**
     * Нижний ряд обоих листов: переключатель [page] (звёздочка на буквах, «АБВ» на «123»), запятая,
     * пробел, точка, Enter (доли [lettersBottomShares]). Запятая и точка — без вариантов.
     */
    private fun bottom(wide: Float, page: Tap.Page): List<Cell> {
        val k = wide / lettersBottomShares.sum()
        return listOf(
            Cell(page, lettersBottomShares[0] * k),
            Cell(Tap.Type(","), lettersBottomShares[1] * k),
            Cell(Tap.Space, lettersBottomShares[2] * k),
            Cell(Tap.Type("."), lettersBottomShares[3] * k),
            Cell(Tap.Enter, lettersBottomShares[4] * k),
        )
    }
}
