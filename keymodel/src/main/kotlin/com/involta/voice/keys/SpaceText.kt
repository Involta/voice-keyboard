package com.involta.voice.keys

/**
 * Подписи пробела (сборка 260, вариант А): метка языка («РУ», «A») — всегда справа внизу, и при
 * слове автозамены тоже. Слово — тем же кеглем: по центру пробела, если так не налезает на метку;
 * иначе — по центру места от левого края до метки (с зазором) и обрезано «…».
 */
object SpaceText {
    /** Слово [text] (уже обрезанное или целое) с серединой в [centerX]; [left]..[right] — его ширина. */
    data class Word(val text: String, val centerX: Float, val left: Float, val right: Float, val cut: Boolean)

    /**
     * Где и какое слово [word] на пробеле [spaceLeft]..[spaceRight], метка языка начинается в
     * [labelLeft] (null — метки нет: до правого края). [pad] — отступ от краёв пробела, [gap] — зазор
     * до метки, [measure] — ширина строки тем шрифтом, которым слово рисуется.
     */
    fun word(word: String, spaceLeft: Float, spaceRight: Float, labelLeft: Float?, pad: Float, gap: Float, measure: (String) -> Float): Word {
        val start = spaceLeft + pad
        val limit = labelLeft?.let { it - gap } ?: (spaceRight - pad)
        val w = measure(word)
        val center = (spaceLeft + spaceRight) / 2f
        if (center - w / 2f >= start && center + w / 2f <= limit) return Word(word, center, center - w / 2f, center + w / 2f, false)
        val avail = (limit - start).coerceAtLeast(0f)
        val shown = if (w <= avail) word else ellipsize(word, avail, measure)
        val sw = measure(shown)
        val c = (start + limit) / 2f
        return Word(shown, c, c - sw / 2f, c + sw / 2f, shown != word)
    }

    /** Самое длинное начало [word] с «…», которое помещается в [width]. */
    fun ellipsize(word: String, width: Float, measure: (String) -> Float): String {
        if (measure(word) <= width) return word
        for (n in word.length - 1 downTo 1) {
            val s = word.take(n).trimEnd() + ELLIPSIS
            if (measure(s) <= width) return s
        }
        return ELLIPSIS
    }

    const val ELLIPSIS = "…"
}
