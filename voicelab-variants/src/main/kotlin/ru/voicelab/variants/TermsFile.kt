package ru.voicelab.variants

/**
 * Словарь терминов из файла, который скачивает мастер (сборка 323: в APK его нет). Файла нет —
 * пустой словарь, без ошибок; файл появился или сменился (новая версия) — подхватывается без
 * перезапуска: метка файла [stamp] проверяется не чаще раза в [recheckMs] мс (или сразу после
 * [invalidate]), сам файл читается только когда метка сменилась — не на каждое нажатие.
 * Прежняя версия файла работает, пока не скачана новая (метку даёт тот, кто знает, что файл
 * проверен: в приложении — ModelFiles, «usable»).
 */
class TermsFile(
    /** Метка файла (размер, время, sha); null — файла нет. */
    private val stamp: () -> String?,
    /** Текст файла; null или исключение — как нет файла. */
    private val read: () -> String?,
    private val now: () -> Long = System::currentTimeMillis,
    private val recheckMs: Long = 2000,
) {
    @Volatile private var dict: TermDictionary = TermDictionary.EMPTY
    @Volatile private var current: String? = null
    @Volatile private var checkedAt = 0L
    @Volatile private var fresh = false

    /** Словарь сейчас (пустой, если файла нет). */
    fun get(): TermDictionary {
        if (!fresh || now() - checkedAt >= recheckMs) refresh()
        return dict
    }

    /** Проверить файл сейчас. true — словарь сменился (появился, обновился или пропал). */
    @Synchronized fun refresh(): Boolean {
        val s = runCatching { stamp() }.getOrNull()
        checkedAt = now()
        if (fresh && s == current) return false
        val wasEmpty = !fresh || current == null
        val text = if (s == null) null else runCatching { read() }.getOrNull()
        val next = text?.let { runCatching { TermDictionary.parse(it) }.getOrNull() }
        dict = next ?: TermDictionary.EMPTY
        current = if (next == null) null else s
        fresh = true
        return !(wasEmpty && next == null)
    }

    /** Файл мог смениться (загрузка закончилась): следующий [get] проверит его сразу. */
    fun invalidate() { fresh = false }
}
