package com.involta.voice.words

/** Что показывает окно отладки подсказок и точки на клавишах. */
object DebugWord {
    /**
     * Точки касаний на клавишах: буквы разбора, у которых есть касание. Разбор считается для
     * слова перед курсором с касаниями только его букв ([WordTouches.forWord]): стёрли букву —
     * её точки нет, стёрли слово, ушли курсором к другому слову — точек нет.
     */
    fun dots(x: Explanation?): List<Dot> =
        x?.letters?.mapIndexedNotNull { i, l -> l.touch?.let { Dot(i + 1, l.letter, it) } }.orEmpty()

    /** Точка касания: [number] — номер буквы в слове (как в таблице касаний окна отладки). */
    data class Dot(val number: Int, val letter: Char, val touch: Touch)

    /**
     * Слово не начато: разбор последнего законченного слова [inserted] показывается, только пока
     * курсор сразу после него (через пробел, знак или перенос). Стёрли его или ушли — пусто.
     */
    fun lastVisible(before: CharSequence, inserted: String): Boolean {
        if (inserted.isEmpty()) return false
        var end = before.length
        var stripped = 0
        while (end > 0 && stripped < MAX_TAIL && !isWordChar(before[end - 1])) { end--; stripped++ }
        if (stripped == 0 || end < inserted.length) return false
        if (before.substring(end - inserted.length, end) != inserted) return false
        return end == inserted.length || !isWordChar(before[end - inserted.length - 1])
    }

    private fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '-' || c == '\''

    /** Пробел, знак и пробел («кот. »), не больше. */
    private const val MAX_TAIL = 3
}
