package com.involta.voice.memory

/**
 * Решение, какие модели выгружать при нехватке памяти (ComponentCallbacks2).
 *
 * Числовые значения уровней совпадают с константами Android SDK, чтобы логика оставалась
 * в JVM-модуле и покрывалась модульными тестами.
 */
object MemoryTrim {
    const val RUNNING_MODERATE = 5
    const val RUNNING_LOW = 10
    const val RUNNING_CRITICAL = 15
    const val UI_HIDDEN = 20
    const val BACKGROUND = 40
    const val MODERATE = 60
    const val COMPLETE = 80

    data class Action(
        val unloadFixer: Boolean,
        val unloadVoice: Boolean,
    ) {
        val any: Boolean get() = unloadFixer || unloadVoice
    }

    /**
     * На [RUNNING_LOW] и [UI_HIDDEN] выгружается только корректор (SAGE): клавиатура могла
     * просто скрыться, а повторная загрузка GigaAM занимает несколько секунд.
     * На [RUNNING_CRITICAL] и фоновых уровнях ([BACKGROUND] и выше) выгружаются обе модели.
     */
    fun onTrim(level: Int): Action = when {
        level >= BACKGROUND || level == RUNNING_CRITICAL ->
            Action(unloadFixer = true, unloadVoice = true)
        level >= RUNNING_LOW ->
            Action(unloadFixer = true, unloadVoice = false)
        else ->
            Action(unloadFixer = false, unloadVoice = false)
    }

    fun onLowMemory(): Action = Action(unloadFixer = true, unloadVoice = true)
}
