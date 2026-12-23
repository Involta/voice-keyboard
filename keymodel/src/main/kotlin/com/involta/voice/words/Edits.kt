package com.involta.voice.words

/**
 * Какие правки превращают набранное слово в кандидата — по той же таблице Дамерау—Левенштейна и
 * тем же ценам ([TouchKeys]), что и поиск близких слов в словаре. Только для показа:
 * «ь→т» — набрано ь, имелось в виду т; «+а» — буква пропущена; «−а» — лишняя; «ер↔ре» — перестановка.
 */
object Edits {
    data class Result(val cost: Int, val steps: List<String>) {
        val label: String get() = steps.joinToString(", ")
    }

    fun describe(typed: String, word: String, model: TouchKeys = TouchKeys(typed)): Result {
        val path = path(typed, word, model)
        return Result(path.cost, path.steps.mapNotNull { it.label })
    }

    /**
     * Какой буквой кандидата [word] стала каждая набранная буква [typed] (по тому же пути правок,
     * что [describe]): та же или замена; null — набранная буква лишняя и убрана.
     */
    fun aligned(typed: String, word: String, model: TouchKeys = TouchKeys(typed)): List<Char?> {
        val out = arrayOfNulls<Char>(typed.length)
        for (s in path(typed, word, model).steps) for ((j, c) in s.map) out[j] = c
        return out.toList()
    }

    /** Шаг пути: [label] — подпись правки (null — буква та же); [map] — набранная буква → буква кандидата. */
    private class Step(val label: String?, val map: List<Pair<Int, Char>>)

    private class Path(val cost: Int, val steps: List<Step>)

    private fun path(typed: String, word: String, model: TouchKeys): Path {
        val t = typed.lowercase()
        val w = word.lowercase()
        val e = model.tuning.edit
        // d[i][j]: первые i букв кандидата против первых j набранных.
        val d = Array(w.length + 1) { IntArray(t.length + 1) }
        val f = model.tuning.firstEdit
        for (j in 0..t.length) d[0][j] = j * f
        for (i in 1..w.length) {
            d[i][0] = i * f
            for (j in 1..t.length) {
                var v = minOf(d[i][j - 1] + model.extra(j - 1), d[i - 1][j] + e, d[i - 1][j - 1] + model.substitution(j - 1, w[i - 1]))
                if (i > 1 && j > 1 && t[j - 1] == w[i - 2] && t[j - 2] == w[i - 1]) v = minOf(v, d[i - 2][j - 2] + model.tuning.swap)
                d[i][j] = v
            }
        }
        val steps = ArrayList<Step>()
        var i = w.length
        var j = t.length
        while (i > 0 || j > 0) {
            val here = d[i][j]
            when {
                i > 0 && j > 0 && here == d[i - 1][j - 1] + model.substitution(j - 1, w[i - 1]) -> {
                    steps.add(Step(if (t[j - 1] != w[i - 1]) "${t[j - 1]}→${w[i - 1]}" else null, listOf(j - 1 to w[i - 1])))
                    i--; j--
                }
                i > 1 && j > 1 && t[j - 1] == w[i - 2] && t[j - 2] == w[i - 1] && here == d[i - 2][j - 2] + model.tuning.swap -> {
                    steps.add(Step("${t[j - 2]}${t[j - 1]}↔${w[i - 2]}${w[i - 1]}", listOf(j - 2 to w[i - 2], j - 1 to w[i - 1])))
                    i -= 2; j -= 2
                }
                i > 0 && here == d[i - 1][j] + (if (j == 0) f else e) -> { steps.add(Step("+${w[i - 1]}", emptyList())); i-- }
                else -> {
                    // Лишняя буква на далёкой клавише — дороже: пометка «далёкая лишняя +8».
                    val far = j > 0 && i > 0 && model.farExtra(j - 1)
                    steps.add(Step("−${t[j - 1]}" + if (far) " далёкая лишняя +${model.tuning.farExtra - model.tuning.edit}" else "", emptyList())); j--
                }
            }
        }
        return Path(d[w.length][t.length], steps.reversed())
    }
}
