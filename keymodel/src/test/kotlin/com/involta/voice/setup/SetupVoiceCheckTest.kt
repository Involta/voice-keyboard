package com.involta.voice.setup

import com.involta.voice.setup.SetupVoiceCheck.State
import com.involta.voice.setup.SetupVoiceCheck.active
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupVoiceCheckTest {
    @Test
    fun startRequiresMicPermission() {
        assertEquals(State.Idle, SetupVoiceCheck.onStart(micGranted = false))
        assertEquals(State.Listening(), SetupVoiceCheck.onStart(micGranted = true))
    }

    @Test
    fun fullDictationLifecycle() {
        var s: State = SetupVoiceCheck.onStart(micGranted = true)
        assertTrue(s.active)

        s = SetupVoiceCheck.onLoading(s, loading = true)
        assertEquals(State.Loading(0f), s)

        s = SetupVoiceCheck.onLevel(s, 1.5f)
        assertEquals(State.Loading(1f), s)

        s = SetupVoiceCheck.onLoading(s, loading = false)
        assertEquals(State.Listening(level = 1f, text = ""), s)

        s = SetupVoiceCheck.onPartial(s, "  привет мир ")
        assertEquals(State.Listening(level = 1f, text = "привет мир"), s)

        s = SetupVoiceCheck.onLevel(s, -0.2f)
        assertEquals(State.Listening(level = 0f, text = "привет мир"), s)

        s = SetupVoiceCheck.onFinal(s, " привет мир  ")
        assertEquals(State.Result("привет мир"), s)
        assertFalse(s.active)
    }

    @Test
    fun emptyFinalResultIsPreserved() {
        val s = SetupVoiceCheck.onFinal(State.Listening(), "   ")
        assertEquals(State.Result(""), s)
    }

    @Test
    fun staleCallbacksAfterCancelOrResultAreIgnored() {
        val idle = SetupVoiceCheck.onCancel()
        assertEquals(State.Idle, SetupVoiceCheck.onLoading(idle, true))
        assertEquals(State.Idle, SetupVoiceCheck.onLevel(idle, 0.7f))
        assertEquals(State.Idle, SetupVoiceCheck.onPartial(idle, "текст"))
        assertEquals(State.Idle, SetupVoiceCheck.onFinal(idle, "текст"))

        val done = State.Result("готово")
        assertEquals(done, SetupVoiceCheck.onPartial(done, "лишнее"))
        assertEquals(done, SetupVoiceCheck.onFinal(done, "лишнее"))
    }

    @Test
    fun errorReplacesAnyState() {
        assertEquals(State.Error("нет микрофона"), SetupVoiceCheck.onError("нет микрофона"))
    }
}
