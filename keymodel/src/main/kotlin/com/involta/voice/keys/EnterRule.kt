package com.involta.voice.keys

/** Что делает Enter в текущем поле. */
enum class EnterKind { NEW_LINE, SEND, GO, SEARCH, NEXT, PREVIOUS, DONE }

data class EnterAction(val kind: EnterKind, val actionId: Int)

/**
 * Enter по EditorInfo.imeOptions. Числа — из документации Android (EditorInfo / InputType),
 * чтобы правило проверялось обычными JVM-тестами.
 */
object EnterRule {
    private const val ACTION_MASK = 0x000000ff
    private const val FLAG_NO_ENTER_ACTION = 0x40000000
    private const val ACTION_GO = 2
    private const val ACTION_SEARCH = 3
    private const val ACTION_SEND = 4
    private const val ACTION_NEXT = 5
    private const val ACTION_DONE = 6
    private const val ACTION_PREVIOUS = 7

    private const val CLASS_MASK = 0x0000000f
    private const val CLASS_TEXT = 0x00000001
    private const val FLAG_MULTI_LINE = 0x00020000

    fun of(imeOptions: Int, inputType: Int): EnterAction {
        val id = imeOptions and ACTION_MASK
        if (imeOptions and FLAG_NO_ENTER_ACTION != 0) return EnterAction(EnterKind.NEW_LINE, id)
        val kind = when (id) {
            ACTION_GO -> EnterKind.GO
            ACTION_SEARCH -> EnterKind.SEARCH
            ACTION_SEND -> EnterKind.SEND
            ACTION_NEXT -> EnterKind.NEXT
            ACTION_DONE -> EnterKind.DONE
            ACTION_PREVIOUS -> EnterKind.PREVIOUS
            else -> EnterKind.NEW_LINE
        }
        return EnterAction(kind, id)
    }

    /** Многострочное текстовое поле: перенос строки вводится символом. */
    fun isMultiLine(inputType: Int): Boolean =
        inputType and CLASS_MASK == CLASS_TEXT && inputType and FLAG_MULTI_LINE != 0

    /** Поле пароля: текст из него не попадает в историю буфера обмена. */
    fun isPassword(inputType: Int): Boolean {
        val variation = inputType and 0x00000ff0
        return when (inputType and CLASS_MASK) {
            CLASS_TEXT -> variation == 0x80 || variation == 0x90 || variation == 0xe0
            0x2 -> variation == 0x10
            else -> false
        }
    }

    /** С какого листа начинать: цифровые поля — сразу с цифр. */
    fun startSheet(inputType: Int): Sheet = when (inputType and CLASS_MASK) {
        0x2, 0x3, 0x4 -> Sheet.SYMBOLS // NUMBER, PHONE, DATETIME
        else -> Sheet.LETTERS
    }
}
