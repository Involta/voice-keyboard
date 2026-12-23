package com.involta.voice.morph

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Читалка словаря-автомата DAWG в формате dawgdic (двойной массив), как он лежит в файлах
 * словаря pymorphy: uint32 число ячеек, затем ячейки по uint32 (little-endian); дальше в файле
 * «guide» — он не нужен, перебор продолжений делается обходом по известному алфавиту.
 *
 * Ячейка: биты 0–7 — метка (байт ключа), бит 8 — у узла есть конец ключа, бит 9 — смещение
 * сдвинуто на 8 бит, биты 10–30 — смещение детей, бит 31 — ячейка-лист (там значение).
 * Переход по байту b из узла i: j = i xor offset(i) xor b; переход есть, если метка j равна b.
 */
class Dawg(buffer: ByteBuffer) {
    private val buf: ByteBuffer = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    private val size: Int = buf.getInt(0)

    init {
        require(size > 0 && 4L + 4L * size <= buf.limit()) { "DAWG: размер $size не помещается в файл" }
    }

    private fun unit(i: Int): Int = buf.getInt(4 + 4 * i)

    /** Узел после байта [label] из узла [index]; -1 — перехода нет. */
    fun follow(index: Int, label: Int): Int {
        val u = unit(index)
        val next = index xor offset(u) xor label
        if (next < 0 || next >= size) return -1
        return if (unit(next) and (IS_LEAF or 0xFF) == label) next else -1
    }

    /** Узел после всех байтов [bytes] от [index]; -1 — нет. */
    fun follow(index: Int, bytes: ByteArray): Int {
        var i = index
        for (b in bytes) {
            i = follow(i, b.toInt() and 0xFF)
            if (i < 0) return -1
        }
        return i
    }

    /** В узле [index] кончается ключ. */
    fun hasLeaf(index: Int): Boolean = unit(index) and HAS_LEAF != 0

    companion object {
        const val ROOT = 0
        private const val IS_LEAF = 1 shl 31
        private const val HAS_LEAF = 1 shl 8
        private const val EXTENSION = 1 shl 9

        private fun offset(u: Int): Int = (u ushr 10) shl ((u and EXTENSION) ushr 6)
    }
}
