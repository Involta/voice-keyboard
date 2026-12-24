package com.involta.voice.audio

/**
 * «Музыка на паузу» (сборка 322): на время одной записи диктовки — временный аудиофокус, чтобы
 * плеер встал на паузу (не приглушение). Один экземпляр — одна запись: фокус берётся не больше
 * одного раза и отпускается ровно один раз, в каком бы порядке ни пришли конец записи, отмена,
 * ошибка или исключение. Продолжение диктовки после паузы — новый экземпляр и новый запрос.
 *
 * Без Android: сам запрос и отпускание — в [Focus] (AudioManager в приложении).
 */
class MusicPause(
    /** Настройка «Музыка на паузу»; выключена — никаких запросов. */
    val enabled: Boolean,
    private val focus: Focus,
    private val log: (String) -> Unit = {},
) {
    interface Focus {
        /** Запросить временный фокус; true — дали. */
        fun request(): Boolean
        /** Отпустить фокус. */
        fun abandon()
    }

    enum class State {
        /** Ещё не запрашивали. */
        IDLE,
        /** Фокус дали: держим до [release]. */
        HELD,
        /** Не дали: диктовка идёт без паузы, отпускать нечего. */
        DENIED,
        /** Выключено в настройках: запросов нет. */
        OFF,
        /** Запись закончилась: больше ни запросов, ни отпусканий. */
        DONE,
    }

    var state: State = State.IDLE
        private set

    /** Сколько раз фокус запрошен и отпущен (для проверки «ровно один раз»). */
    var requests = 0
        private set
    var abandons = 0
        private set

    /**
     * Перед началом записи. true — фокус у нас (музыка встанет на паузу). Запись закончилась
     * раньше (отмена до старта) или запрос уже был — ничего не делает.
     */
    @Synchronized
    fun take(): Boolean {
        if (state != State.IDLE) return state == State.HELD
        if (!enabled) { state = State.OFF; return false }
        requests++
        val granted = try { focus.request() } catch (e: Exception) { log("music pause: request failed: ${e.message}"); false }
        state = if (granted) State.HELD else State.DENIED
        log(if (granted) "music pause: focus requested, granted" else "music pause: focus requested, denied — dictation goes on")
        return granted
    }

    /**
     * Запись закончилась по любой причине ([reason] — в лог). Фокус отпускается, если был взят;
     * повторный вызов ничего не делает. После этого [take] не запрашивает.
     */
    @Synchronized
    fun release(reason: String): Boolean {
        val held = state == State.HELD
        if (state == State.DONE) return false
        state = State.DONE
        if (!held) return false
        abandons++
        try { focus.abandon() } catch (e: Exception) { log("music pause: abandon failed: ${e.message}") }
        log("music pause: focus abandoned ($reason)")
        return true
    }

    /** Система забрала фокус во время записи: диктовка идёт как обычно, отпустим в [release]. */
    fun lost(change: Int) = log("music pause: focus change $change during recording")

    companion object {
        /** По умолчанию выключено — и у новых, и у обновившихся. */
        const val DEFAULT = false
    }
}
