package com.involta.voice.edit

/**
 * Выделение диапазона горизонтальным/диагональным жестом со снапом к словам: от слова, с
 * которого начался жест ([anchor]), до слова под пальцем ([offset] — позиция в тексте).
 * Слова — пары [start, end). Палец между словами — до последнего слова, до которого дошёл.
 */
object RangeSnap {
    fun snap(words: List<Pair<Int, Int>>, anchor: Int, offset: Int): Pair<Int, Int> {
        val a = words[anchor]
        val target = when {
            offset >= a.second -> words.indexOfLast { it.first < offset }.coerceAtLeast(anchor)
            offset < a.first -> words.indexOfFirst { it.second > offset }.coerceAtMost(anchor)
            else -> anchor
        }
        val from = minOf(anchor, target)
        val to = maxOf(anchor, target)
        return words[from].first to words[to].second
    }
}
