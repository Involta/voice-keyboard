package com.involta.voice.dictation

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Отладка (только debug-сборка): открыть редактор диктовки на паузе с готовым текстом, без записи.
 * adb shell am start -n com.involta.voice/.dictation.DebugDraftActivity --es text "…"
 */
class DebugDraftActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RuDebugDraft.set(intent.getStringExtra("text") ?: "нажми на кнопка рядом с экраном")
        startActivity(Intent(this, RuEditorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
