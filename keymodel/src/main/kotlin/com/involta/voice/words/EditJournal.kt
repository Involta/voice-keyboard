package com.involta.voice.words

/**
 * Журнал правок клавиатуры (сборка 337): свайп влево отменяет последний шаг, вправо — возвращает.
 * Только в памяти, не больше [limit] шагов; текст отсюда никуда не пишется.
 *
 * Шаг — «на месте [Step.start] было removed, стало inserted». Место считается от курсора: журнал сам
 * ведёт [caret] по своим правкам, а сообщения поля о курсоре ([selection]) лишь сверяет — при быстром
 * наборе они отстают. Перед каждым шагом текст поля ([Window]) сверяется с ожидаемым; не совпал —
 * журнал очищается, поле не трогается.
 */
class EditJournal(private val limit: Int = LIMIT) {
    enum class Kind {
        /** Набор: слово вместе со знаками и пробелами после него. */
        TYPED,
        /** ⌫ подряд. */
        ERASED,
        /** Автозамена (есть [Step.correction]). */
        AUTO,
        /** Подсказка, ✦, вставка, эмодзи, диктовка, точка двойным пробелом. */
        WHOLE,
        /** «Оставить как есть»: текст не меняется; бывает только в возвращаемых. */
        KEEP,
    }

    class Step internal constructor(
        val kind: Kind, start: Int, removed: String, inserted: String,
        /** Известный текст перед [start] (конец, до [CONTEXT] символов). */
        internal var context: String,
        /** Слово, оставленное свайпом, в тексте до этого шага. */
        internal var keptBefore: String?,
        val correction: AutoCorrection? = null,
        /** [Kind.KEEP]: на что заменил бы слово пробел. */
        internal val keepTo: String = "",
    ) {
        var start = start; internal set
        var removed = removed; internal set
        var inserted = inserted; internal set
        /** Номер слова в логе подсказок (автозамена); −1 — нет. */
        var logSeq = -1; internal set
        val end: Int get() = start + inserted.length
    }

    /** Часть текста поля: [text] начинается в позиции [offset], курсор — в [caret]. */
    class Window(val text: String, val offset: Int, val caret: Int) {
        /** Текст перед позицией [at]; null — она вне окна. */
        fun before(at: Int): String? = (at - offset).takeIf { it in 0..text.length }?.let { text.substring(0, it) }
    }

    /** Что сделать в поле: курсор — в [at], перед ним должно быть [expected]; стереть [erase], вставить [insert]. */
    class Change internal constructor(val step: Step, val undo: Boolean, val at: Int, val expected: String, val erase: Int, val insert: String) {
        /** Перед курсором [before] (просили на символ больше, чем [expected]) — то, что ждали. */
        fun fits(before: CharSequence): Boolean =
            same(if (at == expected.length) before else before.takeLast(expected.length), expected)
    }

    sealed class Left {
        /** Слово [word] оставлено как набрано (пробел поставил бы [to]). */
        data class Keep(val word: String, val to: String) : Left()
        data class Undo(val change: Change) : Left()
    }

    private val done = ArrayDeque<Step>()
    private val undone = ArrayDeque<Step>()

    /** Курсор после всех правок; −1 — неизвестен (спросить поле и сообщить в [place]). */
    var caret = -1
        private set
    /** Слово, оставленное свайпом влево (до замены или после): пробел или знак сразу после него его не заменяют. */
    var kept: String? = null
    /** Курсор переставили: следующая правка — новый шаг. */
    private var sealed = false
    /** Что точно стоит перед [caret]. */
    private var tail = ""
    /** Позиции, которые курсор прошёл с последнего сообщения поля, и когда. */
    private val passed = ArrayList<Pair<Int, Long>>()

    val canUndo: Boolean get() = done.isNotEmpty()
    val canRedo: Boolean get() = undone.isNotEmpty()
    /** Автозамена, после которой ничего не правили. */
    val lastCorrection: AutoCorrection? get() = done.lastOrNull()?.correction
    /** Слово, оставленное свайпом до пробела, и что поставил бы пробел; отметку сняли или слова нет — null. */
    val keptPair: Pair<String, String>?
        get() = undone.lastOrNull()?.takeIf { it.kind == Kind.KEEP }?.let { it.keptBefore!! to it.keepTo }

    /** Забыть шаги (текст поля — не тот, что ожидался). */
    fun clear() {
        done.clear()
        undone.clear()
        tail = ""
        sealed = true
    }

    /** Другое поле. */
    fun reset() {
        clear()
        caret = -1
        kept = null
        passed.clear()
    }

    // ---- курсор ----

    /** Курсор точно в [at] (спросили поле). */
    fun place(at: Int) {
        if (at != caret) { sealed = true; tail = "" }
        caret = at
        passed.clear()
    }

    /** Клавиатура сама переставила курсор в [at]; −1 — неизвестно куда. */
    fun move(at: Int, now: Long) {
        sealed = true
        tail = ""
        go(at, now)
    }

    /**
     * Поле сообщило выделение. Место, которое курсор прошёл при наборе, — запоздалое сообщение; иначе
     * курсор переставили.
     */
    fun selection(start: Int, end: Int, now: Long) {
        if (start == end) {
            if (start == caret) { passed.clear(); return }
            val i = passed.indexOfFirst { it.first == start && now - it.second <= LATE_MS }
            if (i >= 0) { passed.subList(0, i + 1).clear(); return }
        }
        sealed = true
        tail = ""
        passed.clear()
        caret = minOf(start, end).coerceAtLeast(-1)
    }

    private fun go(at: Int, now: Long) {
        // Сначала — где курсор был: сообщение и об этом месте может ещё идти.
        if (caret >= 0) passed.add(caret to now)
        while (passed.size > PASSED) passed.removeAt(0)
        caret = at
    }

    // ---- запись (до правки поля; [caret] известен) ----

    /** Введено [text] на место выделенного [selected]: буквы и знаки клавиатуры. */
    fun typed(text: String, selected: String, now: Long) {
        if (text.isEmpty()) return
        val last = done.lastOrNull()
        val joins = last != null && last.kind == Kind.TYPED && !sealed && selected.isEmpty() && last.end == caret &&
            (!wordChar(text.first()) || wordChar(last.inserted.last()))
        if (joins) {
            last!!.inserted += text
            undone.clear()
            advance(text, now)
        } else add(Step(Kind.TYPED, caret, selected, text, tail, kept), text, now)
    }

    /** Вставлено [text] целиком (эмодзи, буфер, диктовка) на место [selected]. */
    fun inserted(text: String, selected: String, now: Long) {
        if (text.isEmpty()) return
        add(Step(Kind.WHOLE, caret, selected, text, tail, kept), text, now)
    }

    /** Перед курсором [removed] заменено на [text]; [correction] — автозамена. */
    fun replaced(removed: String, text: String, now: Long, correction: AutoCorrection? = null) {
        val context = tail.dropLast(removed.length)
        val start = caret - removed.length
        // Отменённая автозамена оставляет слово как набрано.
        val before = correction?.original ?: kept
        add(Step(if (correction != null) Kind.AUTO else Kind.WHOLE, start, removed, text, context, before, correction), text, now)
    }

    /**
     * Автозамена разделителем. Пробел: «прмвет» → «привет » (отмена его убирает). Знак и перенос
     * сначала дописываются к набранному («прмвет,»), затем замена: после отмены они остаются.
     */
    fun corrected(c: AutoCorrection, now: Long) {
        if (c.separator == " ") replaced(c.original, c.corrected + " ", now, c)
        else {
            typed(c.separator, "", now)
            replaced(c.original + c.separator, c.corrected + c.separator, now, c)
        }
    }

    /** Слово в [start] (не у курсора) заменено; курсор после правки — в [caretAfter]. */
    fun replacedAt(start: Int, removed: String, text: String, caretAfter: Int, now: Long) {
        tail = ""
        add(Step(Kind.WHOLE, start, removed, text, "", kept), text, now)
        move(caretAfter, now)
    }

    /**
     * Текст поля поменяли без клавиатуры (редактор: диктовка, барабан, меню «Вставить»): было [old],
     * стало [new], курсор — в [caretAfter]. Отдельный шаг — изменившаяся середина; то же самое — не шаг.
     */
    fun changed(old: String, new: String, caretAfter: Int, now: Long) {
        if (old == new) return
        val most = minOf(old.length, new.length)
        var a = 0
        while (a < most && old[a] == new[a]) a++
        // Не разрезать символ из двух кодов (эмодзи).
        if (a > 0 && old[a - 1].isHighSurrogate()) a--
        var z = 0
        while (z < most - a && old[old.length - 1 - z] == new[new.length - 1 - z]) z++
        if (z > 0 && old[old.length - z].isLowSurrogate()) z--
        kept = null
        add(Step(Kind.WHOLE, a, old.substring(a, old.length - z), new.substring(a, new.length - z), new.substring(0, a).takeLast(CONTEXT), null), new.substring(a, new.length - z), now)
        move(caretAfter, now)
    }

    /** Начать замену выделения с нового шага и запомнить границу истории. */
    fun beginReplacement(): Step? {
        sealed = true
        return done.lastOrNull()
    }

    /** Проверенная редактором ручная замена, в том числе несколько слов, отменяется целиком. */
    fun finishReplacement(previous: Step?, before: String, after: String, cursor: Int, now: Long) {
        while (done.isNotEmpty() && done.last() !== previous) done.removeLast()
        if (before == after) {
            move(cursor, now)
            return
        }
        changed(before, after, cursor, now)
    }

    /** Курсор неизвестен (поле получили заново), шаги остаются. */
    fun lost() {
        sealed = true
        tail = ""
        caret = -1
        passed.clear()
    }

    /** ⌫: стёрто [removed] перед курсором, [before] — текст перед ним до стирания. */
    fun erased(removed: String, before: String, now: Long) {
        if (removed.isEmpty()) return
        val context = before.dropLast(removed.length).takeLast(CONTEXT)
        val last = done.lastOrNull()
        if (last != null && last.kind == Kind.ERASED && !sealed && last.start == caret) {
            last.start -= removed.length
            last.removed = removed + last.removed
            last.context = context
            undone.clear()
        } else push(Step(Kind.ERASED, caret - removed.length, removed, "", context, kept))
        tail = context
        go(caret - removed.length, now)
    }

    /** ⌫ по выделенному [selected]. */
    fun erasedSelection(selected: String, now: Long) {
        if (selected.isEmpty()) return
        push(Step(Kind.ERASED, caret, selected, "", tail, kept))
        go(caret, now)
    }

    /** Последняя автозамена — слово номер [seq] в логе подсказок. */
    fun mark(seq: Int) { done.lastOrNull()?.takeIf { it.kind == Kind.AUTO }?.logSeq = seq }

    private fun add(s: Step, text: String, now: Long) {
        push(s)
        caret = s.start
        tail = s.context
        advance(text, now)
    }

    private fun push(s: Step) {
        done.addLast(s)
        while (done.size > limit) done.removeFirst()
        undone.clear()
        sealed = false
    }

    private fun advance(text: String, now: Long) {
        tail = (tail + text).takeLast(CONTEXT)
        go(caret + text.length, now)
    }

    // ---- отмена и возврат ----

    /** Сколько символов перед курсором нужно, чтобы сверить ближайший шаг (поле без полного текста). */
    val reach: Int get() = maxOf(done.lastOrNull()?.inserted?.length ?: 0, undone.lastOrNull()?.removed?.length ?: 0) + CONTEXT

    /**
     * Свайп влево. Слово у курсора, которое пробел заменил бы ([replacement] — на что), сначала
     * остаётся как набрано; иначе — отмена последнего шага: выполнить её в поле и сообщить [applied]
     * или [clear]. Нечего отменять или текст не тот — null.
     */
    fun left(w: Window, replacement: (WordContext) -> String?): Left? {
        val last = done.lastOrNull()
        // Курсор увели от последней правки — отмена ведёт к ней, а не к слову под курсором.
        if (last == null || last.end == w.caret) {
            var to = ""
            val before = w.before(w.caret)?.takeLast(WORD) ?: ""
            val act = SwipeUndo.of(last?.correction, before, kept) { c -> replacement(c)?.also { to = it } != null }
            if (act is SwipeUndo.Keep) {
                undone.addLast(Step(Kind.KEEP, w.caret, "", "", before.takeLast(CONTEXT), act.word, keepTo = to))
                place(w.caret)
                kept = act.word
                return Left.Keep(act.word, to)
            }
        }
        return plan(last ?: return null, w, undo = true)?.let { Left.Undo(it) }
    }

    /** Свайп вправо: вернуть отменённое; дальше — как в [left]. */
    fun right(w: Window): Change? = undone.lastOrNull()?.let { plan(it, w, undo = false) }

    private fun plan(s: Step, w: Window, undo: Boolean): Change? {
        val now = if (undo) s.inserted else s.removed
        val at = s.start + now.length
        val expected = s.context + now
        val before = w.before(at)
        if (before == null || !same(before.takeLast(expected.length), expected)) { clear(); return null }
        return Change(s, undo, at, before.takeLast(now.length + CONTEXT), now.length, if (undo) s.removed else s.inserted)
    }

    /** [c] выполнено в поле. */
    fun applied(c: Change, now: Long) {
        val s = c.step
        if (c.undo) { done.removeLast(); undone.addLast(s) } else {
            undone.removeLast()
            if (s.kind != Kind.KEEP) done.addLast(s)
        }
        s.context = c.expected.dropLast(c.erase).takeLast(CONTEXT)
        kept = undone.lastOrNull()?.keptBefore
        // Отсюда набор продолжает шаг, на котором остановились.
        sealed = false
        tail = (s.context + c.insert).takeLast(CONTEXT)
        go(c.at - c.erase + c.insert.length, now)
    }

    companion object {
        const val LIMIT = 100
        private const val CONTEXT = 32
        /** Столько символов перед курсором берётся для слова (как в подсказках). */
        private const val WORD = 64
        /** Сообщение о курсоре позже этого — уже не запоздалое, мс. */
        private const val LATE_MS = 1000L
        private const val PASSED = 64

        private fun wordChar(c: Char) = c.isLetterOrDigit() || c == '-' || c == '\''

        /** Тот же текст; неразрывный пробел (веб-редакторы ставят его в конце строки) — как обычный. */
        fun same(a: CharSequence, b: CharSequence): Boolean =
            a.length == b.length && a.indices.all { a[it] == b[it] || space(a[it]) && space(b[it]) }

        private fun space(c: Char) = c == ' ' || c == '\u00A0'
    }
}
