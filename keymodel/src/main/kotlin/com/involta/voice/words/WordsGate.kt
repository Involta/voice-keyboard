package com.involta.voice.words

import com.involta.voice.keys.Sheet

/** Где работает исправление опечатки знаком или пробелом. */
object WordsGate {
    /**
     * Исправление слова перед разделителем: поле позволяет и автозамена включена — на любом листе.
     * Знак с «123» или «#+=» исправляет слово, набранное на листе букв, так же, как с листа букв.
     */
    @Suppress("UNUSED_PARAMETER")
    fun correction(fieldOk: Boolean, autocorrect: Boolean, sheet: Sheet): Boolean = fieldOk && autocorrect
}
