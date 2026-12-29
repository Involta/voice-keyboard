package com.involta.voice.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryTrimTest {
    @Test
    fun runningModerateKeepsBothModels() {
        val action = MemoryTrim.onTrim(MemoryTrim.RUNNING_MODERATE)
        assertFalse(action.unloadFixer)
        assertFalse(action.unloadVoice)
        assertFalse(action.any)
    }

    @Test
    fun runningLowUnloadsOnlyFixer() {
        val action = MemoryTrim.onTrim(MemoryTrim.RUNNING_LOW)
        assertTrue(action.unloadFixer)
        assertFalse(action.unloadVoice)
        assertTrue(action.any)
    }

    @Test
    fun uiHiddenKeepsVoiceModelWarm() {
        val action = MemoryTrim.onTrim(MemoryTrim.UI_HIDDEN)
        assertTrue(action.unloadFixer)
        assertFalse(action.unloadVoice)
    }

    @Test
    fun runningCriticalUnloadsBothModels() {
        assertEquals(
            MemoryTrim.Action(unloadFixer = true, unloadVoice = true),
            MemoryTrim.onTrim(MemoryTrim.RUNNING_CRITICAL),
        )
    }

    @Test
    fun backgroundLevelsUnloadBothModels() {
        for (level in listOf(MemoryTrim.BACKGROUND, MemoryTrim.MODERATE, MemoryTrim.COMPLETE)) {
            assertEquals(
                "level=$level",
                MemoryTrim.Action(unloadFixer = true, unloadVoice = true),
                MemoryTrim.onTrim(level),
            )
        }
    }

    @Test
    fun lowMemoryUnloadsBothModels() {
        assertEquals(
            MemoryTrim.Action(unloadFixer = true, unloadVoice = true),
            MemoryTrim.onLowMemory(),
        )
    }

    @Test
    fun boundaryLevelsBehaveConsistently() {
        assertFalse(MemoryTrim.onTrim(0).any)
        assertEquals(MemoryTrim.Action(true, false), MemoryTrim.onTrim(14))
        assertEquals(MemoryTrim.Action(true, false), MemoryTrim.onTrim(39))
        assertEquals(MemoryTrim.Action(true, true), MemoryTrim.onTrim(40))
    }
}
