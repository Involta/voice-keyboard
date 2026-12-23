package com.involta.voice.edit

/**
 * Рамка линзы барабана (ТЗ II/02: «размытие только под линзой») — px в координатах поля.
 * Линза — прямоугольник всех строк барабана; он едет за пальцем на [DrumTrack.offset].
 * Под линзой тот же текст редактора, размытый: слой с запасом [margin] со всех сторон
 * (чтобы размытие у краёв не светлело), текст в нём сдвинут так, что стоит на своём месте.
 */
object DrumLens {
    /** Верх линзы: строка исходного слова ([originalRow]) — на верху строки слова [wordTop]. */
    fun top(wordTop: Float, originalRow: Int, rowHeight: Float, offset: Float): Float =
        wordTop - originalRow * rowHeight + offset

    fun height(count: Int, rowHeight: Float): Float = count * rowHeight

    /**
     * Сдвиг начала раскладки текста в слое размытия, у которого левый верхний угол — на
     * ([lensX] − [margin], [lensTop] − [margin]). [textX], [textY] — начало раскладки в поле
     * (отступ поля минус прокрутка).
     */
    fun textShiftX(textX: Float, lensX: Float, margin: Float): Float = textX - lensX + margin

    fun textShiftY(textY: Float, lensTop: Float, margin: Float): Float = textY - lensTop + margin
}
