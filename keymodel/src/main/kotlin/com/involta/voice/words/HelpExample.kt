package com.involta.voice.words

import com.involta.voice.keys.LetterCase

/**
 * Пример для справки «Буквы по касаниям»: «набирац», седьмое касание — в зазоре между «й» и
 * «ц», чуть ближе к «ц». Список букв и их dp считает настоящий алгоритм ([TouchKeys]).
 */
object HelpExample {
    const val TYPED = "набирац"
    /** Номер касания (с 1), как в окне отладки. */
    const val NUMBER = 7

    /** Раскладка картинки: русские буквы без ряда цифр. */
    val layout = KeyLayout(case = LetterCase.LOWER, digitsRow = false)

    private val rects: KeyRects get() = KeyRects.of(layout.widthDp, layout.digitsRow)

    /** Точка касания, dp: в зазоре «й»–«ц», на 40 % зазора от «ц», по середине ряда. */
    val point: Pair<Float, Float> get() {
        val y = rects.of('й')!!; val c = rects.of('ц')!!
        return c.left - (c.left - y.right) * 0.4f to c.centerY
    }

    /** Касание седьмой буквы (остальные — по серединам клавиш). */
    fun touch(): Touch {
        val c = rects.of('ц')!!
        val (x, y) = point
        return Touch((x - c.centerX) / (c.right - c.left), (y - c.centerY) / (c.right - c.left), KeyHit(c.left, c.top, c.right, c.bottom, x, y))
    }

    /** Список букв этого касания: первая — попадание, дальше соседи (dp). */
    val keys: List<KeyCost> get() {
        val r = rects
        val touches = TYPED.mapIndexed { i, ch ->
            if (i == NUMBER - 1) touch() else r.of(ch)!!.let { k -> Touch(0f, 0f, KeyHit(k.left, k.top, k.right, k.bottom, k.centerX, k.centerY)) }
        }
        return TouchKeys(TYPED, touches, r).lists[NUMBER - 1]
    }

    /** Клавиша и ближайшая к точке точка её края (куда идёт красная линия). */
    data class Mark(val key: Char, val dp: Int, val rect: Rect, val edgeX: Float, val edgeY: Float, val hit: Boolean)

    fun marks(): List<Mark> {
        val (x, y) = point
        return keys.mapIndexed { i, k ->
            val r = rects.of(k.key)!!
            Mark(k.key, k.dp, r, x.coerceIn(r.left, r.right), y.coerceIn(r.top, r.bottom), hit = i == 0)
        }
    }

    /** «Строка в отладке: 7 → ц 2 · й 4 · …» — как список касания в окне отладки. */
    fun debugLine(): String = "Строка в отладке: $NUMBER → " + keys.joinToString(" · ") { "${it.key} ${it.dp}" }

    /** Пояснение под строкой, с теми же числами. */
    fun explanation(): String {
        val c = keys.first { it.key == 'ц' }.dp
        val y = keys.first { it.key == 'й' }.dp
        return "$NUMBER — номер касания. Палец ближе к «ц» ($c dp), но «й» почти так же близко ($y dp), " +
            "поэтому «набирай» стоит всего несколько dp и побеждает «набирац», которого нет в словаре."
    }

    /** Нижний край последнего ряда букв, dp: картинка — только ряды букв. */
    val lettersBottom: Float get() = rects.letters.maxOf { rects.of(it)!!.bottom } + KEY_PAD
    /** Поле над первым рядом и под последним, dp. */
    const val KEY_PAD = 6f
    val lettersTop: Float get() = rects.letters.minOf { rects.of(it)!!.top } - KEY_PAD
}
