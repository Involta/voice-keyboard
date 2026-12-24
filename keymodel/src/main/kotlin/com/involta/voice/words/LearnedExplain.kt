package com.involta.voice.words

/**
 * Окно «почему это здесь» на экране «Исправления» (сборка 270): заголовок — слово или
 * пара, текст — что клавиатура запомнила и что из этого следует. Числа — из записи [Learned.Item].
 */
object LearnedExplain {
    /** Заголовок окна: «набрал → итог» или своё слово. */
    fun title(item: Learned.Item): String = if (item.own) item.typedText else "${item.typedText} → ${item.wordText}"

    /** Заголовок строки: у заблокированного слова — только слово (знак «запрещено» рисует экран), иначе как [title]. */
    fun title(row: Learned.Row): String = if (row.blocked) row.item.typedText else title(row.item)

    fun kind(row: Learned.Row): Kind = if (row.blocked) Kind.BLOCKED else kind(row.item)

    fun text(row: Learned.Row): String = if (row.blocked)
        "Вы дважды отменили исправление слова «${row.item.typedText}». Клавиатура его больше не исправляет. Чтобы снова исправляла, удалите строку свайпом влево."
        else text(row.item)

    /** Какой текст показать в окне (сами тексты в приложении — в ресурсах, сборка 293). */
    enum class Kind { OWN_DONE, OWN_PROGRESS, FORBIDDEN, UNDONE, ACCEPTED_DONE, ACCEPTED_PROGRESS, BLOCKED }

    fun kind(item: Learned.Item): Kind = when {
        item.own && item.count >= Learned.MIN_COUNT -> Kind.OWN_DONE
        item.own -> Kind.OWN_PROGRESS
        item.forbidden -> Kind.FORBIDDEN
        item.undos > 0 -> Kind.UNDONE
        item.count >= Learned.MIN_COUNT -> Kind.ACCEPTED_DONE
        else -> Kind.ACCEPTED_PROGRESS
    }

    /** Текст окна по-русски (образец для ресурсов приложения и тестов). */
    fun text(item: Learned.Item): String {
        val t = "«${item.typedText}»"
        val w = "«${item.wordText}»"
        return when (kind(item)) {
            Kind.OWN_DONE ->
                "Вы ${times(item.count)} написали $t без исправления. Теперь клавиатура считает его вашим словом и не исправляет."
            Kind.OWN_PROGRESS ->
                "Вы ${times(item.count)} написали $t без исправления. Ещё ${times(Learned.MIN_COUNT - item.count)} — и клавиатура перестанет его исправлять."
            Kind.BLOCKED, Kind.FORBIDDEN ->
                "Вы дважды отменили исправление $t на $w. Теперь клавиатура так не исправляет."
            Kind.UNDONE ->
                "Вы отменили исправление $t на $w. Если отмените ещё раз, клавиатура перестанет так исправлять."
            Kind.ACCEPTED_DONE ->
                "Вы ${times(item.count)} согласились с исправлением $t на $w. Теперь клавиатура предлагает его охотнее."
            Kind.ACCEPTED_PROGRESS ->
                "Вы ${times(item.count)} согласились с исправлением $t на $w. После ${Learned.MIN_COUNT} раз клавиатура будет предлагать его охотнее."
        }
    }

    /** «1 раз», «2 раза», «5 раз», «11 раз», «21 раз», «22 раза». */
    fun times(n: Int): String {
        val d = n % 100
        val word = when {
            d in 11..14 -> "раз"
            n % 10 in 2..4 -> "раза"
            else -> "раз"
        }
        return "$n $word"
    }
}
