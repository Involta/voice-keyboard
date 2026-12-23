package com.involta.voice.edit

/**
 * Курсор при работе с барабаном (слово [start, end) в тексте черновика):
 * - тап на слово — курсор сразу в конец слова ([open]);
 * - выбран вариант — после нового слова ([option]);
 * - «Удалить» — на месте удалённого слова, без двойных пробелов ([delete]);
 * - закрыт без выбора — в конце нажатого слова ([closed]).
 * Продолжение диктовки идёт с этого места, как при ручном переносе курсора.
 */
object DrumCursor {
    fun open(wordEnd: Int): Int = wordEnd

    fun option(start: Int, replacement: String): Int = start + replacement.length

    fun closed(wordEnd: Int): Int = wordEnd

    /** Что удалить вместе со словом и где курсор после удаления. */
    data class Deletion(val from: Int, val to: Int, val cursor: Int)

    /** Слово удаляется с одним соседним пробелом (после него, у последнего слова — перед ним). */
    fun delete(text: CharSequence, start: Int, end: Int): Deletion {
        var from = start
        var to = end
        if (to < text.length && text[to] == ' ') to++
        else if (from > 0 && text[from - 1] == ' ') from--
        return Deletion(from, to, from)
    }
}
