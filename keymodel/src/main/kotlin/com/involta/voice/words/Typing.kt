package com.involta.voice.words

import com.involta.voice.keys.Lang
import kotlin.math.roundToInt

/**
 * Касание клавиши: сдвиг точки от центра нажатой клавиши в ширинах клавиши (вправо и вниз —
 * плюс) и [hit] — клавиша и точка в dp от левого верхнего угла клавиатуры. Живёт только пока
 * набирается слово (и в логе автозамен).
 */
data class Touch(val dx: Float, val dy: Float, val hit: KeyHit? = null)

/**
 * Нарисованная клавиша (без зазоров) и точка касания в dp от левого верхнего угла клавиатуры.
 */
data class KeyHit(val left: Float, val top: Float, val right: Float, val bottom: Float, val x: Float, val y: Float)

/** Буква из списка касания и её цена — расстояние в dp от точки касания до клавиши. */
data class KeyCost(val key: Char, val dp: Int)

/**
 * Цифра — возможный промах по букве под ней из ряда цифр, в любом месте слова: внутри
 * («интер4сно» → «интересно», сборка 169), в начале («4акой» → «какой», 311), в конце
 * («коне1» → «конец», 312) и две отдельные цифры («с3оль3о» → «сколько», 312). Остальное в
 * слове — только буквы. Не опечатка:
 * - в начале или в конце у цифры меньше [MIN_AFTER] букв («2й», «3д», «мп3», «т2»);
 * - цифры подряд («10й», «covid19», «2025г»), три цифры и больше;
 * - дефис и другие знаки в слове («3-х», «5-й»);
 * - две цифры, а букв меньше [MIN_LETTERS_TWO] («3а4б»).
 */
object DigitTypo {
    /** Сколько букв должно быть рядом с одной цифрой в начале или в конце слова. */
    const val MIN_AFTER = 3

    /** Сколько цифр-опечаток в слове может быть. */
    const val MAX_DIGITS = 2

    /** Сколько букв должно быть в слове с двумя цифрами. */
    const val MIN_LETTERS_TWO = 4

    /** Цифры в слове — промах (одна или две, по правилам выше). */
    fun fixable(word: String): Boolean = inside(word) || first(word) || last(word) || two(word)

    /** Одна цифра в начале, за ней только буквы, не меньше [MIN_AFTER]: «4акой», не «2й», «3-х», «10й». */
    fun first(word: String): Boolean =
        word.length > MIN_AFTER && word[0].isDigit() && word.drop(1).all { it.isLetter() }

    /** Одна цифра в конце, перед ней только буквы, не меньше [MIN_AFTER]: «коне1», не «мп3», «covid19». */
    fun last(word: String): Boolean =
        word.length > MIN_AFTER && word.last().isDigit() && word.dropLast(1).all { it.isLetter() }

    /**
     * Две цифры, не подряд, в любом месте, остальное — буквы, их не меньше [MIN_LETTERS_TWO]:
     * «с3оль3о», «3о3да»; не «10й», «2025г», «3а4б». У цифры в начале или в конце — не меньше
     * одной буквы с другой стороны, как и у одной цифры внутри.
     */
    fun two(word: String): Boolean {
        val digits = word.indices.filter { word[it].isDigit() }
        if (digits.size != MAX_DIGITS || digits[1] - digits[0] < 2) return false
        if (!word.withIndex().all { (j, c) -> j in digits || c.isLetter() }) return false
        return word.length - MAX_DIGITS >= MIN_LETTERS_TWO
    }

    fun inside(word: String): Boolean {
        val digits = word.indices.filter { word[it].isDigit() }
        if (digits.size != 1) return false
        val i = digits[0]
        return i > 0 && i < word.length - 1 && word.withIndex().all { (j, c) -> j == i || c.isLetter() }
    }
}

/**
 * Модель набора одного слова по касаниям. Каждое касание даёт упорядоченный список букв:
 * первая — клавиша, в которую попал палец (вне всех клавиш — с ближайшей границей), дальше —
 * соседние по расстоянию в dp от точки касания до их прямоугольника ([KeyRects]), до
 * [NEIGHBOURS] ближайших не дальше [REACH_DP]. Без касания — как будто касание в середине
 * нажатой клавиши. Цифра из ряда цифр — список ближайших букв под ней.
 *
 * Цена прочтения набранной буквы как другой — dp из списка; буквы не из списка — нельзя
 * ([NO]). Пропуск, лишняя буква и перестановка — [EDIT] dp.
 */
class TouchKeys private constructor(
    private val letters: String,
    /** Списки букв по каждому набранному символу. */
    val lists: List<List<KeyCost>>,
    /** Касание вне всех клавиш (зазор, сбоку, выше, ниже). */
    val miss: List<Boolean>,
    /** Клавиатура — для цены лишней буквы ([extra]). */
    private val rects: KeyRects = KeyRects.PHONE,
    /**
     * Цена прочтения буквы как пробела: расстояние в dp от точки касания до клавиши пробела (у
     * нижнего края буквы над пробелом — дёшево, из середины — дорого); [NO] — касания нет или это не буква.
     */
    val space: List<Int> = List(letters.length) { NO },
    /** Где касание буквы над пробелом ([SpaceZone]): нижняя половина — мог быть пробел, верхняя — буква (отладка). */
    val zone: List<SpaceZone.Where> = List(letters.length) { SpaceZone.Where.NONE },
) {
    /**
     * Цена лишней буквы [j]: повтор соседней буквы (двойное нажатие) или клавиша рядом с
     * клавишей соседней буквы (задел соседнюю) — [EDIT]; далёкая клавиша («ц» в «пятнца») — [FAR_EXTRA].
     */
    fun extra(j: Int): Int = if (farExtra(j)) tuning.farExtra else tuning.edit

    /** [b] — соседняя клавиша того же ряда, что [a] (сборка 332: промах на всю соседнюю клавишу). */
    fun rowNeighbour(a: Char, b: Char): Boolean {
        val p = rects.of(base(a)) ?: return false; val q = rects.of(base(b)) ?: return false
        if (p === q || kotlin.math.abs(p.centerY - q.centerY) > 1f) return false
        // Между ними нет другой клавиши ряда: зазор не больше порога соседства.
        return rects.gap(p, q) <= tuning.adjacentDp
    }

    /** Набор порогов клавиатуры ([KeyRects.tuning]). */
    val tuning: TouchTuning get() = rects.tuning

    /**
     * Цена пропущенного символа [c] (в слове словаря есть, набрано не было; [before] — буква слова
     * перед ним). В английской раскладке апостроф — [APOSTROPHE]: его нет на листе букв, «dont»
     * набирают без него; вторая из двойных букв — [DOUBLE] («helo» → «hello», не «help»). Иначе — [EDIT].
     */
    fun insertion(c: Char, before: Char? = null): Int = when {
        rects.lang != Lang.EN -> tuning.edit
        c == '\'' -> tuning.apostrophe
        c == before -> tuning.double
        else -> tuning.edit
    }

    /** Лишняя буква [j] — далёкая: не повтор и не рядом ни с одной из соседних букв. */
    fun farExtra(j: Int): Boolean {
        val c = letters[j]
        val key = rects.of(base(c)) ?: return false
        for (o in listOf(j - 1, j + 1)) {
            val n = letters.getOrNull(o) ?: continue
            if (n == c) return false
            val other = rects.of(base(n)) ?: return false
            if (rects.gap(key, other) <= tuning.adjacentDp) return false
        }
        return true
    }

    private class Builder(private val rects: KeyRects) {
        fun build(typed: String, touches: List<Touch?>?): TouchKeys {
            val letters = typed.lowercase()
            // Касания — только если они есть для всего слова.
            val all = touches?.takeIf { it.size == letters.length }
            // Цифра-опечатка в любом месте слова (до двух) — буквы под ней (сборки 169, 311, 312);
            // и в коротком слове: русском («5у», «н5», сборка 314) и английском («5o», «no5», 315).
            val digitInside = DigitTypo.fixable(letters) ||
                rects.lang == Lang.RU && (ShortDigit.applies(letters) || ShortDigit.appliesTwo(letters)) ||
                rects.lang == Lang.EN && (EnShortDigit.applies(letters) || EnShortDigit.appliesTwo(letters))
            val l = ArrayList<List<KeyCost>>(letters.length)
            val m = ArrayList<Boolean>(letters.length)
            // Пробел — только по настоящей точке касания буквы и только в нижней половине букв над
            // пробелом (сборка 331, [SpaceZone]): там цена одинаковая, выше середины — это буква.
            val z = letters.indices.map { j ->
                val hit = all?.getOrNull(j)?.hit
                if (hit == null || rects.space == null || !letters[j].isLetter()) NO to SpaceZone.Where.NONE
                else if (!SpaceZone.on) rects.distance(rects.space, hit.x, hit.y).roundToInt() to SpaceZone.Where.NONE
                else SpaceZone.of(rects, hit.x, hit.y)
            }
            val s = z.map { it.first }
            for ((j, t) in letters.withIndex()) {
                val hit = all?.getOrNull(j)?.hit
                val own = rects.of(base(t))
                val p: Pair<Float, Float>? = if (hit != null) hit.x to hit.y else own?.let { it.centerX to it.centerY }
                if (p == null) { l.add(listOf(KeyCost(t, 0))); m.add(false); continue }
                l.add(when {
                    t.isDigit() -> if (digitInside) below(p) else listOf(KeyCost(t, 0))
                    t.isLetter() && own != null -> around(t, p)
                    else -> listOf(KeyCost(t, 0))
                })
                m.add(hit != null && rects.keys.values.none { it.contains(p.first, p.second) })
            }
            return TouchKeys(letters, l, m, rects, s, z.map { it.second })
        }

        /** Буквы вокруг точки [p]: ближайшая первой, набранная [t] — всегда в списке. */
        private fun around(t: Char, p: Pair<Float, Float>): List<KeyCost> {
            val byDistance = rects.letters.map { k -> k to rects.distance(rects.of(k)!!, p.first, p.second) }
                .sortedWith(compareBy<Pair<Char, Float>> { it.second }.thenBy { if (it.first == base(t)) 0 else 1 })
            val out = ArrayList<KeyCost>()
            for ((k, d) in byDistance) {
                if (out.size > NEIGHBOURS || (out.isNotEmpty() && d > rects.tuning.reachDp)) break
                out.add(KeyCost(k, d.roundToInt()))
            }
            if (out.none { it.key == base(t) }) byDistance.firstOrNull { it.first == base(t) }?.let { out.add(KeyCost(it.first, it.second.roundToInt())) }
            return out
        }

        /** Цифра: буквы под точкой касания, ближайшая — [DIGIT_DP], остальные — плюс разница расстояний. */
        private fun below(p: Pair<Float, Float>): List<KeyCost> {
            val byDistance = rects.letters.map { k -> k to rects.distance(rects.of(k)!!, p.first, p.second) }.sortedBy { it.second }
            val near = byDistance.first().second
            return byDistance.take(NEIGHBOURS).filter { it.second - near <= rects.tuning.reachDp }
                .map { (k, d) -> KeyCost(k, rects.tuning.digitDp + (d - near).roundToInt()) }
        }
    }

    /** Цена: набранный символ [j] — на самом деле [c]; [NO] — буквы нет в списке касания. */
    fun substitution(j: Int, c: Char): Int {
        val want = c.lowercaseChar()
        val t = letters[j]
        val cost = lists[j].firstOrNull { it.key == base(want) }?.dp ?: return if (want == t) 0 else NO
        // Ё на клавише Е, Ъ — на Ь: другой вариант той же клавиши — чуть дороже.
        return cost + if (want != base(want) && want != t || want == base(want) && t != base(t)) VARIANT else 0
    }

    /** Цена самого набранного слова: сумма dp набранных букв (касание мимо клавиши — не 0). */
    val typedCost: Int get() = letters.indices.sumOf { substitution(it, letters[it]).coerceAtMost(NO) }

    companion object {
        /** Списки букв слова [typed] по касаниям [touches] на клавишах [rects]. */
        operator fun invoke(typed: String, touches: List<Touch?>? = null, rects: KeyRects = KeyRects.PHONE): TouchKeys =
            Builder(rects).build(typed, touches)

        /** Готовые списки (разбор из окна отладки или лога). */
        fun of(typed: String, lists: List<List<KeyCost>>): TouchKeys =
            TouchKeys(typed.lowercase(), lists, lists.map { false })

        /**
         * Пропуск, лишняя буква, перестановка соседних — дороже соседней клавиши даже из середины
         * нажатой (20 dp на телефоне): «привеь» — «привет», а не «привесь».
         */
        const val EDIT = 22
        /** Лишняя или пропущенная первая буква — редкость: «шоб» — не «об», «превет» — не «ревет». */
        const val FIRST_EDIT = 2 * EDIT
        /**
         * Перестановка соседних букв («рабоат») — частая ошибка: чуть дешевле пропуска и лишней
         * буквы, чтобы при прочих равных побеждала она («работа», а не «работ»).
         */
        const val SWAP = EDIT - 1
        /** Е/Ё, Ь/Ъ — одна клавиша. */
        const val VARIANT = 1
        /** Пропущенный апостроф в английской раскладке («dont» → «don't»), dp. */
        const val APOSTROPHE = 3
        /** Пропущенная вторая из двойных букв в английской раскладке («helo», «tomorow»), dp. */
        const val DOUBLE = 12
        /** Буквы нет в списке касания: такое прочтение не рассматривается. */
        const val NO = 1000
        /** Лишняя буква на далёкой клавише: дороже обычной правки («пятнца» — не «пятна»). */
        const val FAR_EXTRA = 30
        /** Клавиши рядом: зазор между прямоугольниками не больше, dp (в ряду ~6, по вертикали и диагонали ~11–12,6; через клавишу — 60+). */
        const val ADJACENT_DP = 14f
        /** Соседей в списке после первой клавиши. */
        const val NEIGHBOURS = 4
        /** Соседи не дальше этого от точки касания, dp. */
        const val REACH_DP = 40f
        /** Цифра — заведомо не та буква: ближайшая буква под ней стоит столько, dp. */
        const val DIGIT_DP = 3

        /** Клавиша буквы: Ё — на Е, Ъ — на Ь. */
        fun base(c: Char): Char = when (c) { 'ё' -> 'е'; 'ъ' -> 'ь'; else -> c }
    }
}

/**
 * Касания символов набираемого слова (только в памяти): буквы, цифры, дефис и апостроф. Любой
 * другой знак, пробел, перенос или уход курсора — сброс. Используются, только если набранное
 * перед курсором совпадает с этими символами.
 */
class WordTouches {
    private val letters = StringBuilder()
    private val touches = ArrayList<Touch?>()
    /** Недавно законченные слова и их касания (новые в конце): курсор вернулся к слову, стёрли до него. */
    private val history = ArrayDeque<Pair<String, List<Touch?>>>()

    /** Введён [text]; [touch] — касание клавиши (null — не касанием: долгое нажатие и т. п.). */
    fun typed(text: String, touch: Touch?) {
        val c = text.singleOrNull()
        if (c != null && (c.isLetterOrDigit() || c == '-' || c == '\'')) { letters.append(c.lowercaseChar()); touches.add(touch) }
        else clear()
    }

    /** ⌫: последний символ убран. */
    fun erased() {
        if (letters.isEmpty()) return
        letters.setLength(letters.length - 1)
        touches.removeAt(touches.size - 1)
    }

    fun clear() {
        if (letters.isNotEmpty()) {
            history.addLast(letters.toString() to touches.toList())
            while (history.size > HISTORY) history.removeFirst()
        }
        letters.setLength(0)
        touches.clear()
    }

    /** Другое поле: забыть и набираемое слово, и недавние. */
    fun reset() {
        letters.setLength(0)
        touches.clear()
        history.clear()
    }

    /** Касания начала слова [prefix] из недавних слов (самое новое, что с него начинается); нет — null. */
    private fun remembered(prefix: String): List<Touch?>? =
        history.lastOrNull { it.first.startsWith(prefix) }?.second?.subList(0, prefix.length)


    /** Касания для слова [typed] перед курсором; null — слово набрано не здесь или иначе. */
    fun forWord(typed: String): List<Touch?>? {
        if (typed.isEmpty()) return null
        // Дефис и апостроф в начале слова WordContext отбрасывает: касания — с того же места.
        val s = letters.toString()
        val t = typed.lowercase()
        if (s.endsWith(t)) {
            val from = s.length - t.length
            if (from > 0 && s.substring(0, from).any { it != '-' && it != '\'' }) return null
            return touches.subList(from, touches.size).toList()
        }
        // Начало слова набрано раньше (стёрли до него и дописали, вернулись курсором): касания
        // начала — из недавних слов, конца — текущие; чего нет — без точки.
        if (t.endsWith(s)) {
            val head = t.substring(0, t.length - s.length)
            val old = remembered(head) ?: List(head.length) { null }
            return (old + touches).takeIf { r -> r.any { it != null } }
        }
        return null
    }

    private companion object {
        /** Сколько законченных слов помнить. */
        const val HISTORY = 32
    }
}
