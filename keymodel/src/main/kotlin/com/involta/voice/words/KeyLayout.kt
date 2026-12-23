package com.involta.voice.words

import com.involta.voice.keys.GridOptions
import com.involta.voice.keys.Lang
import com.involta.voice.keys.LetterCase
import com.involta.voice.keys.Sheet
import com.involta.voice.keys.Sheets
import com.involta.voice.keys.Tap

/**
 * Раскладка, на которой набиралось слово: язык, лист (буквы или знаки), регистр, ряд цифр и
 * ширина поля клавиш в dp. Пишется в лог подсказок — по ней рисуется клавиатура с точками касаний.
 */
data class KeyLayout(
    val lang: Lang = Lang.RU,
    val sheet: Sheet = Sheet.LETTERS,
    val case: LetterCase = LetterCase.LOWER,
    val digitsRow: Boolean = true,
    val widthDp: Float = KeyRects.PHONE_WIDTH_DP,
    /** Короткая сторона экрана, dp, — клавиатура была альбомной ([com.involta.voice.keys.LandscapeMetrics]); null — портретная. */
    val shortSideDp: Float? = null,
) {
    /** Клавиша на картинке: прямоугольник в dp, подпись, [flat] — без подложки (ряд цифр). */
    data class Key(val rect: Rect, val label: String, val flat: Boolean, val icon: Boolean)

    /** Клавиши как на настоящей клавиатуре (та же разметка, что у поля клавиш). */
    fun keys(): List<Key> {
        val grid = Sheets.build(sheet, lang, GridOptions(digitsRow = digitsRow))
        val placed = if (shortSideDp == null) KeyRects.place(grid, widthDp, digitsRow) else KeyRects.placeLandscape(grid, widthDp, shortSideDp, digitsRow)
        return placed.map { (cell, rect) ->
            val (label, icon) = when (val t = cell.tap) {
                is Tap.Type -> (cell.label ?: t.text).let { if (case != LetterCase.LOWER && sheet == Sheet.LETTERS) it.uppercase() else it } to false
                is Tap.Page -> if (t.star) "✱" to true else t.label to false
                Tap.Shift -> (if (case == LetterCase.UPPER_LOCKED) "⇪" else "⇧") to true
                Tap.Erase -> "⌫" to true
                Tap.Enter -> "↵" to true
                Tap.Space -> lang.title to false
                Tap.Globe -> "🌐" to true
                Tap.Emoji -> "☺" to true
                Tap.Blank -> "" to false
            }
            Key(rect, label, cell.flat, icon)
        }
    }

    /** Высота поля клавиш в dp. */
    val heightDp: Float get() = if (shortSideDp == null) KeyRects.height(widthDp, digitsRow)
        else com.involta.voice.keys.LandscapeMetrics(widthDp, shortSideDp, 1f).padHeight(digitsRow)

    companion object {
        /** Регистр, в котором набрано слово [typed]: все заглавные — Caps Lock, первая — Shift. */
        fun caseOf(typed: String): LetterCase {
            val letters = typed.filter { it.isLetter() }
            return when {
                letters.length > 1 && letters.all { it.isUpperCase() } -> LetterCase.UPPER_LOCKED
                letters.firstOrNull()?.isUpperCase() == true -> LetterCase.UPPER_ONCE
                else -> LetterCase.LOWER
            }
        }
    }
}
