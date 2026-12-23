package com.involta.voice.keys

/** Регистр букв. */
enum class LetterCase { LOWER, UPPER_ONCE, UPPER_LOCKED }

/**
 * Shift: тап — заглавная для одной буквы, второй тап в пределах [doubleTapMs] после предыдущего —
 * Caps Lock из любого незафиксированного регистра (и когда первый тап снял автозаглавную), тап при
 * Caps Lock — строчные (следующий быстрый тап снова не включает его). Автозаглавная (начало
 * предложения) не трогает Caps Lock.
 */
class ShiftLatch(private val doubleTapMs: Long = 350) {
    var case: LetterCase = LetterCase.LOWER
        private set
    private var lastTapAt: Long? = null

    fun tap(now: Long): LetterCase {
        val quick = lastTapAt?.let { now - it in 0..doubleTapMs } == true
        val wasLocked = case == LetterCase.UPPER_LOCKED
        case = when {
            wasLocked -> LetterCase.LOWER
            quick -> LetterCase.UPPER_LOCKED
            case == LetterCase.LOWER -> LetterCase.UPPER_ONCE
            else -> LetterCase.LOWER
        }
        // Caps Lock выключен — следующий тап считается первым (без повторного включения).
        lastTapAt = if (wasLocked) null else now
        return case
    }

    /** Введена буква: одиночная заглавная снимается; буква между тапами — не двойной тап. */
    fun consumed() {
        if (case == LetterCase.UPPER_ONCE) case = LetterCase.LOWER
        lastTapAt = null
    }

    /** Поле просит заглавную (или нет) в позиции курсора. */
    fun suggest(upper: Boolean) {
        if (case == LetterCase.UPPER_LOCKED) return
        case = if (upper) LetterCase.UPPER_ONCE else LetterCase.LOWER
        lastTapAt = null
    }

    fun reset() {
        case = LetterCase.LOWER
        lastTapAt = null
    }

    /** Подпись/ввод буквы в текущем регистре. */
    fun apply(text: String): String = if (case == LetterCase.LOWER) text else upper(text)

    companion object {
        /** Заглавная форма; знак без заглавной в один символ (ß → SS) остаётся как есть. */
        fun upper(text: String): String = text.uppercase().takeIf { it.length == text.length } ?: text
    }
}
