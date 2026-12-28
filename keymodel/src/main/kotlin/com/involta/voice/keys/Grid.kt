package com.involta.voice.keys

/** Языки раскладки. */
/** [short] — подпись языка на пробеле, заглавными: «РУ», у английского «A». */
enum class Lang(val tag: String, val title: String, val lettersLabel: String, val short: String) {
    RU("ru", "Русский", "АБВ", "РУ"),
    EN("en", "English", "ABC", "A");

    companion object {
        fun ofTag(tag: String?): Lang? = entries.firstOrNull { it.tag == tag }
    }
}

/** Какой лист клавиш показан: буквы или «123» (цифры и знаки). */
enum class Sheet { LETTERS, SYMBOLS }

/** Что делает клавиша. */
sealed class Tap {
    /**
     * Ввести текст; [more] — варианты по долгому нажатию (строка над клавишей, выбор пальцем, ввод
     * при отпускании, как у iPhone).
     */
    data class Type(
        val text: String,
        val more: List<String> = emptyList(),
    ) : Tap() {
        /** Долгое нажатие на «0» ряда цифр — окно отладки (вместо свайпа вправо); короткое печатает «0». */
        val holdDebug: Boolean get() = text == "0"
        /** Цифра верхнего ряда: палец вбок ведёт курсор ([DigitDrag]). */
        val digit: Boolean get() = text.length == 1 && text[0] in '0'..'9'
    }
    /** Переключатель листа; [star] — вместо подписи значок-звёздочка (лист букв). */
    data class Page(val to: Sheet, val label: String, val star: Boolean = false) : Tap()
    data object Shift : Tap()
    data object Erase : Tap()
    data object Enter : Tap()
    data object Space : Tap()
    data object Globe : Tap()
    /** Смайлик: панель эмодзи. */
    data object Emoji : Tap()
    /** Пустое место в ряду (отступ). */
    data object Blank : Tap()
}

/**
 * Клавиша и её ширина в долях обычной клавиши. [flat] — без подложки (только символ на фоне
 * клавиатуры), как ряд цифр над буквами.
 */
data class Cell(
    val tap: Tap,
    val span: Float = 1f,
    val flat: Boolean = false,
    /** Серая (служебная) плашка и для клавиши с текстом: + − * % на цифровой панели. */
    val service: Boolean = false,
    /** Своя подпись вместо обычной (пробел цифровой панели — «␣»). */
    val label: String? = null,
)

/** Лист клавиш: ряды сверху вниз. */
class Grid(val sheet: Sheet, val lang: Lang, val lines: List<List<Cell>>) {
    /** Все ряды одной ширины (в долях клавиши) — клавиши разных рядов совпадают по размеру. */
    val width: Float = lines.maxOf { row -> row.sumOf { it.span.toDouble() }.toFloat() }

    /** Ряд целиком из плоских клавиш (ряд цифр) — он ниже обычного. */
    fun isFlatRow(row: Int): Boolean = lines[row].isNotEmpty() && lines[row].all { it.flat }
}
