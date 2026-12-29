package com.involta.voice.setup

/**
 * Состояние быстрой проверки голоса на финальном шаге мастера ([SetupStep.DONE]).
 */
object SetupVoiceCheck {
    sealed class State {
        data object Idle : State()
        data class Loading(val level: Float = 0f) : State()
        data class Listening(val level: Float = 0f, val text: String = "") : State()
        data class Result(val text: String) : State()
        data class Error(val message: String) : State()
    }

    val State.active: Boolean
        get() = this is State.Loading || this is State.Listening

    fun onStart(micGranted: Boolean): State =
        if (micGranted) State.Listening() else State.Idle

    fun onLoading(state: State, loading: Boolean): State = when {
        !state.active -> state
        loading -> State.Loading(level = currentLevel(state))
        state is State.Loading -> State.Listening(level = state.level)
        else -> state
    }

    fun onLevel(state: State, level: Float): State {
        val clamped = level.coerceIn(0f, 1f)
        return when (state) {
            is State.Loading -> state.copy(level = clamped)
            is State.Listening -> state.copy(level = clamped)
            else -> state
        }
    }

    fun onPartial(state: State, text: String): State = when (state) {
        is State.Loading -> State.Listening(level = state.level, text = text.trim())
        is State.Listening -> state.copy(text = text.trim())
        else -> state
    }

    fun onFinal(state: State, text: String): State =
        if (state.active) State.Result(text.trim()) else state

    fun onError(message: String): State = State.Error(message)

    fun onCancel(): State = State.Idle

    private fun currentLevel(state: State): Float = when (state) {
        is State.Loading -> state.level
        is State.Listening -> state.level
        else -> 0f
    }
}
