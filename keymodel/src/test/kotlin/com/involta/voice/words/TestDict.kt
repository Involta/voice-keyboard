package com.involta.voice.words

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

/**
 * Маленький словарь формата v2: по символу на узел, адреса детей — 3 байта (при [wide] —
 * флаг широких адресов в заголовке и 4 байта). Следующих слов нет.
 */
internal fun buildTestDict(words: Map<String, Int>, wide: Boolean = false): WordDict {
    val a = if (wide) 4 else 3
    class T { val kids = sortedMapOf<Char, T>(); var freq = -1 }
    val root = T()
    for ((w, f) in words) { var t = root; for (c in w) t = t.kids.getOrPut(c) { T() }; t.freq = f }
    fun charBytes(c: Char): ByteArray = if (c.code in 0x20..0xFF) byteArrayOf(c.code.toByte())
        else byteArrayOf((c.code shr 16).toByte(), (c.code shr 8).toByte(), c.code.toByte())
    // Раскладка: массив, затем по порядку массивы детей каждого узла (рекурсивно).
    val out = ByteArrayOutputStream()
    fun nodeSize(c: Char, t: T) = 1 + charBytes(c).size + (if (t.freq >= 0) 1 else 0) + (if (t.kids.isEmpty()) 0 else a)
    fun arraySize(t: T): Int = 1 + t.kids.entries.sumOf { (c, k) -> nodeSize(c, k) }
    fun subtreeSize(t: T): Int = arraySize(t) + t.kids.values.filter { it.kids.isNotEmpty() }.sumOf { subtreeSize(it) }
    fun write(t: T, at: Int) {
        out.write(t.kids.size)
        var p = at + 1
        var next = at + arraySize(t)
        val childAt = HashMap<T, Int>()
        for ((c, k) in t.kids) {
            var flags = 0
            if (k.freq >= 0) flags = flags or 0x10
            if (k.kids.isNotEmpty()) flags = flags or 0xC0
            out.write(flags); p++
            val cb = charBytes(c); out.write(cb); p += cb.size
            if (k.freq >= 0) { out.write(k.freq); p++ }
            if (k.kids.isNotEmpty()) {
                childAt[k] = next
                val off = next - p
                if (wide) out.write(off shr 24)
                out.write(off shr 16); out.write(off shr 8); out.write(off); p += a
                next += subtreeSize(k)
            }
        }
        for (k in t.kids.values) if (k.kids.isNotEmpty()) write(k, childAt[k]!!)
    }
    val header = ByteBuffer.allocate(12).putInt(0x9BC13AFE.toInt()).putShort(202).putShort(if (wide) 0x4000 else 0).putInt(12).array()
    out.write(header)
    write(root, 12)
    return WordDict(ByteBuffer.wrap(out.toByteArray()))
}

/** Касание клавиши [c] на телефоне пользователя: сдвиг [dx], [dy] в dp от середины клавиши. */
internal fun touchOn(c: Char, dx: Float = 0f, dy: Float = 0f, rects: KeyRects = KeyRects.PHONE): Touch {
    val r = rects.of(TouchKeys.base(c.lowercaseChar()))!!
    val w = r.right - r.left
    return Touch(dx / w, dy / w, KeyHit(r.left, r.top, r.right, r.bottom, r.centerX + dx, r.centerY + dy))
}

/** Касания по серединам клавиш слова. */
internal fun centreTouches(word: String): List<Touch?> = word.map { touchOn(it) }

/**
 * Словарь из dictionaries.lock по имени в assets ([asset], «main_en_us.dict») в каталоге словарей
 * (VOICELAB_DICT_DIR или E:/voicelab/dictionaries); null — его нет на машине.
 */
internal fun lockedDict(asset: String): File? {
    val lock = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "dictionaries.lock") }.firstOrNull { it.isFile } ?: return null
    val path = lock.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { it.split(Regex("\\s+")) }.firstOrNull { it.size >= 3 && it[2] == asset }?.get(1) ?: return null
    return File(System.getenv("VOICELAB_DICT_DIR") ?: "E:/voicelab/dictionaries", path).takeIf { it.isFile }
}
