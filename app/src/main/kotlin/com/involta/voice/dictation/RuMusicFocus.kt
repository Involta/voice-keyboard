package com.involta.voice.dictation

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.involta.voice.audio.MusicPause

/**
 * «Музыка на паузу» (сборка 322): временный аудиофокус на запись — плеер ставит музыку на паузу
 * (не приглушает). Плеером не управляем: ни media-кнопок, ни запуска музыки после записи — когда
 * фокус отпущен, плеер сам решает, продолжать ли. Логика «взять / отпустить один раз» — в [MusicPause].
 */
class RuMusicFocus(context: Context) : MusicPause.Focus {
    private val am = context.getSystemService(AudioManager::class.java)
    /** Изменения фокуса во время записи (забрал звонок и т. п.): только в лог. */
    var onChange: (Int) -> Unit = {}

    private val request: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build())
        .setAcceptsDelayedFocusGain(false)
        .setOnAudioFocusChangeListener({ onChange(it) }, Handler(Looper.getMainLooper()))
        .build()

    override fun request(): Boolean = am?.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    override fun abandon() { am?.abandonAudioFocusRequest(request) }

    /** Плеер ещё играет (пауза по фокусу приходит не сразу). */
    val musicActive: Boolean get() = am?.isMusicActive == true
}
