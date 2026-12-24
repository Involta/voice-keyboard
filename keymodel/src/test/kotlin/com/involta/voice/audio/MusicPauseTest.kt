package com.involta.voice.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPauseTest {
    private class Fake(var grant: Boolean = true, var throwOnRequest: Boolean = false) : MusicPause.Focus {
        var requested = 0; var abandoned = 0
        override fun request(): Boolean { requested++; if (throwOnRequest) throw IllegalStateException("x"); return grant }
        override fun abandon() { abandoned++ }
    }

    private fun held(): Pair<MusicPause, Fake> {
        val f = Fake(); val m = MusicPause(true, f)
        assertTrue(m.take())
        return m to f
    }

    @Test
    fun defaultIsOff() = assertFalse(MusicPause.DEFAULT)

    /** Каждый конец записи из п. 2 — фокус отпущен ровно один раз. */
    @Test
    fun releasedOnceForEveryEnding() {
        for (reason in listOf("pause", "end of recording", "next", "back", "window closed", "app hidden",
            "mic not opened", "recording silenced", "model failed", "exception")) {
            val (m, f) = held()
            assertTrue(reason, m.release(reason))
            assertFalse(reason, m.release(reason))
            assertFalse(reason, m.release("other"))
            assertEquals(reason, 1, f.requested)
            assertEquals(reason, 1, f.abandoned)
            assertEquals(MusicPause.State.DONE, m.state)
        }
    }

    @Test
    fun doubleReleaseFromTwoPaths() {
        // Ошибка модели и конец записи приходят оба.
        val (m, f) = held()
        m.release("model failed"); m.release("end of recording")
        assertEquals(1, f.abandoned)
    }

    @Test
    fun offMakesNoRequests() {
        val f = Fake(); val m = MusicPause(false, f)
        assertFalse(m.take())
        assertFalse(m.release("end of recording"))
        assertEquals(0, f.requested); assertEquals(0, f.abandoned)
        assertEquals(MusicPause.State.DONE, m.state)
    }

    @Test
    fun deniedFocusNothingToRelease() {
        val f = Fake(grant = false); val m = MusicPause(true, f)
        assertFalse(m.take())
        assertEquals(MusicPause.State.DENIED, m.state)
        assertFalse(m.release("end of recording"))
        assertEquals(1, f.requested); assertEquals(0, f.abandoned)
    }

    @Test
    fun requestThrowsCountsAsDenied() {
        val f = Fake(throwOnRequest = true); val m = MusicPause(true, f)
        assertFalse(m.take())
        assertFalse(m.release("exception"))
        assertEquals(0, f.abandoned)
    }

    @Test
    fun requestOnlyOnce() {
        val (m, f) = held()
        assertTrue(m.take())
        assertEquals(1, f.requested)
    }

    /** Отмена (нет разрешения, «Назад» до старта записи) раньше запроса — запроса уже не будет. */
    @Test
    fun releaseBeforeTakeBlocksRequest() {
        val f = Fake(); val m = MusicPause(true, f)
        assertFalse(m.release("back"))
        assertFalse(m.take())
        assertEquals(0, f.requested); assertEquals(0, f.abandoned)
    }

    /** Продолжение после паузы — новый экземпляр, новый запрос. */
    @Test
    fun resumeIsNewRequest() {
        val f = Fake()
        val first = MusicPause(true, f); first.take(); first.release("pause")
        val second = MusicPause(true, f); second.take(); second.release("end of recording")
        assertEquals(2, f.requested); assertEquals(2, f.abandoned)
    }

    /** Фокус забрали во время записи — отпускаем всё равно один раз, в конце. */
    @Test
    fun lostDuringRecordingStillReleasedOnce() {
        val (m, f) = held()
        m.lost(-2)
        assertEquals(MusicPause.State.HELD, m.state)
        m.release("end of recording")
        assertEquals(1, f.abandoned)
    }

    @Test
    fun concurrentReleaseOnce() {
        repeat(200) {
            val (m, f) = held()
            val ts = (1..4).map { Thread { m.release("t$it") } }
            ts.forEach { it.start() }; ts.forEach { it.join() }
            assertEquals(1, f.abandoned)
        }
    }

    // ---- приложение (исходники app): настройка, строки, место в списке, запись ----
    private val app = java.io.File("../app/src/main")
    private fun src(path: String) = java.io.File(app, "kotlin/com/involta/voice/$path").readText()

    @Test
    fun prefsDefaultOffNoMigration() {
        val p = src("settings/KeyboardPrefs.kt")
        assertTrue(p.contains("getBoolean(K_MUSIC_PAUSE, com.involta.voice.audio.MusicPause.DEFAULT)"))
        // Значение не пишется само (у обновившихся тоже выключено): только в сеттере.
        assertEquals(1, Regex("putBoolean\\(K_MUSIC_PAUSE").findAll(p).count())
    }

    @Test
    fun settingAfterAutocorrect() {
        val s = src("settings/SettingsActivity.kt")
        val a = s.indexOf("R.string.settings_autocorrect)"); val m = s.indexOf("R.string.settings_music_pause)"); val l = s.indexOf("R.string.settings_suggest_log)")
        assertTrue("$a < $m < $l", a in 0 until m && m < l)
        assertTrue(s.substring(m - 200, m).contains("SwitchRow("))
    }

    @Test
    fun strings() {
        fun str(dir: String, name: String) = Regex("<string name=\"$name\">([^<]*)</string>").find(java.io.File(app, "res/$dir/strings.xml").readText())!!.groupValues[1]
        assertEquals("Музыка на паузу", str("values-ru", "settings_music_pause"))
        assertEquals("При голосовом вводе\\nмузыка ставится на паузу", str("values-ru", "settings_music_pause_hint"))
        assertEquals("Pause music", str("values", "settings_music_pause"))
        assertEquals("Pauses music during voice input", str("values", "settings_music_pause_hint"))
    }

    @Test
    fun recordingWiring() {
        val e = src("dictation/RuEngine.kt")
        assertTrue(e.indexOf("pauseMusic()") in 0 until e.indexOf("record.startRecording()"))
        for (r in listOf("mic not opened", "recording silenced", "model failed", "cancelled")) assertTrue(r, e.contains(r))
        val f = src("dictation/RuMusicFocus.kt")
        assertTrue(f.contains("AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE"))
        // Плеером не управляем.
        assertFalse(f.contains("KeyEvent") || f.contains("dispatchMediaKeyEvent") || e.contains("dispatchMediaKeyEvent"))
        assertFalse(java.io.File(app, "AndroidManifest.xml").readText().contains("MODIFY_AUDIO_SETTINGS"))
    }
}
