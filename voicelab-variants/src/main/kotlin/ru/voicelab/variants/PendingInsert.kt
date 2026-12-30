package ru.voicelab.variants

/**
 * Текст из окна редактора (отдельная Activity) ждёт, пока клавиатура снова получит исходное поле,
 * и отдаётся для вставки ровно один раз. Не вернулось поле за [timeoutMs] — текст отдаётся
 * в [expire], чтобы его не потерять (предложить скопировать).
 */
class PendingInsert(private val timeoutMs: Long = 3000) {
    /**
     * Поле приложения: пакет и EditorInfo.fieldId. [dictationEditor] — поле самого окна редактора
     * диктовки (помечено [EDITOR_MARK]): оно никогда не цель вставки и не совпадает ни с какой целью.
     * [inputType] — тип исходного поля (почта/ссылка), для правки текста в редакторе.
     */
    data class Field(
        val packageName: String?,
        val fieldId: Int,
        val dictationEditor: Boolean = false,
        val inputType: Int = 0,
    )

    /** Текст для вставки и нужно ли после вставки отправить поле («отправить» + пауза). */
    data class Insert(val text: String, val send: Boolean = false)

    private var target: Field? = null
    private var text: String? = null
    private var send = false
    private var deadline = 0L

    val isPending: Boolean get() = text != null

    /** Новый текст заменяет прежний, если тот ещё не вставлен. */
    fun put(target: Field, text: String, now: Long, send: Boolean = false) {
        this.target = target
        this.text = text
        this.send = send
        deadline = now + timeoutMs
    }

    /** Клавиатура получила поле (onStartInput): текст для вставки — один раз — или null. */
    fun onStartInput(field: Field, now: Long): String? = take(field, now)?.text

    /** То же с признаком отправки: текст, флаг send и сброс ожидания. */
    fun take(field: Field, now: Long): Insert? {
        val t = target ?: return null
        val s = text ?: return null
        if (now > deadline || !matches(t, field)) return null
        val out = Insert(s, send)
        clear()
        return out
    }

    /** Срок вышел, текст не вставлен: отдать его один раз (сохранить как черновик). */
    fun expire(now: Long): String? {
        val s = text ?: return null
        if (now < deadline) return null
        clear()
        return s
    }

    private fun clear() {
        target = null
        text = null
        send = false
    }

    companion object {
        /** Метка поля окна редактора в EditorInfo.privateImeOptions. */
        const val EDITOR_MARK = "com.involta.voice.dictationEditor"

        /** Поле — окно редактора диктовки: по метке в privateImeOptions (через запятую с другими). */
        fun isEditorField(privateImeOptions: String?): Boolean =
            privateImeOptions?.split(',')?.any { it.trim() == EDITOR_MARK } == true

        /**
         * То же поле: тот же пакет и тот же fieldId. Если у исходного поля fieldId нет
         * (0 или -1) — достаточно того же пакета.
         */
        fun matches(target: Field, field: Field): Boolean {
            // Окно редактора и поле в нашем же приложении — один пакет: различаем по пометке (сборка 302).
            if (target.dictationEditor || field.dictationEditor) return false
            if (target.packageName.isNullOrEmpty() || target.packageName != field.packageName) return false
            if (target.fieldId == 0 || target.fieldId == -1) return true
            return target.fieldId == field.fieldId
        }
    }
}
