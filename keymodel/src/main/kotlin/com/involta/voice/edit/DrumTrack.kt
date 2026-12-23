package com.involta.voice.edit

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Подвижный барабан (ТЗ II/02): исходная строка выбора стоит на позиции слова, весь барабан
 * едет за пальцем по вертикали. Строки сверху вниз — [originalRow] на месте слова, выше —
 * «Удалить»/«Заменить», ниже — варианты: палец вниз подводит к слову строки сверху, вверх — варианты.
 * Сдвиг барабана [offset] (вниз — плюс) не выводит список за свои концы.
 */
object DrumTrack {
    /** Сдвиг барабана при сдвиге пальца [dy] (от точки начала жеста) с усилением [gainUp]/[gainDown]. */
    fun offset(dy: Float, gainUp: Float, gainDown: Float, rowHeight: Float, originalRow: Int, count: Int): Float {
        val raw = dy * if (dy < 0f) gainUp else gainDown
        val max = originalRow * rowHeight
        val min = -(count - 1 - originalRow).coerceAtLeast(0) * rowHeight
        return raw.coerceIn(min, max)
    }

    /** Строка, ближайшая к позиции слова: сдвиг меньше половины строки (в любую сторону) — исходная. */
    fun selected(offset: Float, rowHeight: Float, originalRow: Int, count: Int): Int {
        val rows = (abs(offset) / rowHeight).roundToInt() * sign(offset).toInt()
        return (originalRow - rows).coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    /**
     * Край экрана: если до края (с запасом [edge]) пальцу не хватает хода [rows] строк, ход
     * усиливается — палец у края всё равно доводит до последней строки. [room] — расстояние
     * от пальца до края экрана в этом направлении.
     */
    fun gain(rows: Int, rowHeight: Float, room: Float, edge: Float): Float {
        val need = rows * rowHeight
        if (need <= 0f) return 1f
        val have = (room - edge).coerceAtLeast(rowHeight)
        return (need / have).coerceAtLeast(1f)
    }
}
