package com.involta.voice.dictation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log

/**
 * Доступ к микрофону. Системный запрос делает само окно редактора ([RuEditorActivity]); если
 * система больше не спрашивает, окно показывает наш диалог «Нет доступа к микрофону…» с
 * кнопкой «Перейти в настройки».
 */
object RuMicPermission {
    enum class Result { Granted, Denied, DeniedForever }

    fun has(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun openSettings(context: Context) {
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        Log.i("VoiceKbdRu", "mic permission: open settings")
    }
}
