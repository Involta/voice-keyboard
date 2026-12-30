package com.involta.voice.dictation

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import android.inputmethodservice.InputMethodService
import android.widget.EditText
import ru.voicelab.variants.PendingInsert
import java.lang.ref.WeakReference

/**
 * Редактор и запись в отдельной полноэкранной Activity: окно приложения само рисует фон под
 * статус-баром и полосой жестов и задаёт цвет значков (окно клавиатуры на Android 15+ этого не
 * может). Внутри — тот же [RuDictationEditor]; после «Стоп» внизу наша же клавиатура в поле
 * черновика. «Далее» закрывает окно, а текст вставляет клавиатура, когда исходное поле снова
 * получит ввод ([RuInsertBridge]).
 */
class RuEditorActivity : ComponentActivity() {
    companion object {
        private var current: WeakReference<RuEditorActivity>? = null
        /** Мик нажали заново, пока окно редактора ещё висит в фоне: пересоздать с новой записью. */
        @Volatile private var reopenRequested = false

        /** Открыть окно для поля [target] (мик клавиатуры); запись начинается сразу. */
        fun open(context: Context, target: PendingInsert.Field) {
            RuInsertBridge.openedFor = target
            reopenRequested = true
            val intent = Intent(context, RuEditorActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            context.startActivity(intent)
            Log.i("VoiceKbdRu", "editor activity: open for ${target.packageName}")
        }

        /**
         * Мик клавиатуры, когда она открыта в поле нашего окна: продолжить диктовку здесь же.
         * true — окно открыто и мик обработан.
         */
        fun keyboardMic(field: PendingInsert.Field): Boolean {
            if (!field.dictationEditor) return false
            val a = current?.get()
            // Поле окна редактора без живого окна: открывать диктовку «для него» нельзя — мик ничего не делает.
            if (a == null || a.isFinishing || a.isDestroyed) return true
            a.editor?.onKeyboardMic()
            return true
        }
    }

    private var editor: RuDictationEditor? = null
    private var target: PendingInsert.Field? = null
    private var closing = false
    /** Пришли из фона/recents: черновик остался в этом же окне. */
    private var fromBackground = false
    /** За сессию окно побывало в фоне: под ним мог оказаться рабочий стол (recents), вернуть поле. */
    private var wentBackground = false
    private val micDenied = mutableStateOf(false)
    private var micCallback: ((Boolean) -> Unit)? = null
    /** Между onResume и onPause: окно на переднем плане (фокус звука на Android 15). */
    @Volatile private var resumedNow = false

    private val micLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Log.i("VoiceKbdRu", "editor activity: mic permission ${if (granted) "granted" else "denied"}")
        micCallback?.invoke(granted)
        micCallback = null
    }

    private val host = object : RuEditorHost {
        override val context: Context get() = this@RuEditorActivity
        override val scope: CoroutineScope get() = lifecycleScope
        override val isActivity: Boolean get() = true
        override val shown: Boolean get() = resumedNow

        override fun requestMic(onResult: (Boolean) -> Unit) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                onResult(true)
                return
            }
            micCallback = onResult
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }

        override fun takeMicResult(): RuMicPermission.Result? = null

        override fun onMicDenied() {
            micDenied.value = true
        }

        override fun attachInput(editText: EditText): Boolean = true
        override fun detachInput() {}

        override fun setKeyboardVisible(editText: EditText, visible: Boolean) {
            val imm = getSystemService(InputMethodManager::class.java)
            // При записи касание поля не должно поднимать клавиатуру.
            editText.showSoftInputOnFocus = visible
            if (visible) {
                editText.requestFocus()
                editText.post { imm?.showSoftInput(editText, 0) }
            } else {
                imm?.hideSoftInputFromWindow(editText.windowToken, 0)
                window.decorView.post { imm?.hideSoftInputFromWindow(editText.windowToken, 0) }
            }
        }

        override val targetInputType: Int get() = target?.inputType ?: 0

        override fun deliver(text: String, send: Boolean): Boolean {
            val t = target
            if (t == null) {
                RuInsertBridge.dropDraft(text, "no target")
                return true
            }
            RuInsertBridge.put(this@RuEditorActivity, t, text, send)
            return true
        }

        override fun closeEditor() {
            close()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overridePendingTransition(0, 0)
        reopenRequested = false
        current = WeakReference(this)
        target = RuInsertBridge.openedFor
        RuColors.applyKeyboardTheme(this)
        Log.i("VoiceKbdRu", "editor activity: theme dark=${RuColors.dark}")
        setupWindow()

        val ed = RuDictationEditor(host, RuDictationState.get(this))
        editor = ed

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (micDenied.value) { micDenied.value = false; close(); return }
                ed.onSystemBack()
            }
        })

        setContent {
            Box(Modifier.fillMaxSize().background(RuColors.Background)) {
                // Под барами — фон окна по теме; содержимое — между ними и над клавиатурой. В
                // альбомной с клавиатурой не помещается — обрезается, а не уходит под статус-бар.
                val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                    android.content.res.Configuration.ORIENTATION_LANDSCAPE
                Box(Modifier.fillMaxSize().safeDrawingPadding().then(if (landscape) Modifier.clipToBounds() else Modifier)) {
                    ed.Content()
                }
                if (micDenied.value) {
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x66000000))) {
                        RuMicDeniedDialogContent(
                            this@RuEditorActivity,
                            dismiss = { micDenied.value = false; close() },
                            openSettings = {
                                micDenied.value = false
                                RuMicPermission.openSettings(this@RuEditorActivity)
                                close()
                            },
                        )
                    }
                }
            }
        }
        Log.i("VoiceKbdRu", "editor activity: created (sdk ${Build.VERSION.SDK_INT})")
    }

    /**
     * Окно от края до края в цвет темы клавиатуры: в белой — тёмные значки статус-бара и полосы
     * навигации, в тёмной — светлые.
     */
    private fun setupWindow() {
        val w = window
        WindowCompat.setDecorFitsSystemWindows(w, false)
        @Suppress("DEPRECATION")
        run {
            w.statusBarColor = Color.TRANSPARENT
            w.navigationBarColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            w.navigationBarDividerColor = Color.TRANSPARENT
            w.attributes = w.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            w.isNavigationBarContrastEnforced = false
            w.isStatusBarContrastEnforced = false
        }
        w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(RuColors.Background.toArgb()))
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(w, w.decorView).apply {
            isAppearanceLightStatusBars = !RuColors.dark
            isAppearanceLightNavigationBars = !RuColors.dark
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Ночной режим телефона переключился, пока окно открыто (тема «Системная»).
        RuColors.applyKeyboardTheme(this)
        setupWindow()
    }

    private fun close() {
        if (closing) return
        closing = true
        returnToTargetIfNeeded()
        finish()
    }

    /**
     * После ухода в recents/домой под окном редактора может лежать рабочий стол, а не поле,
     * из которого открыли диктовку. Возвращаем приложение-цель на передний план.
     */
    private fun returnToTargetIfNeeded() {
        if (!wentBackground) return
        val pkg = target?.packageName ?: return
        if (pkg == packageName) return
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
        Log.i("VoiceKbdRu", "editor activity: return to $pkg after background")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val next = RuInsertBridge.openedFor
        val sameField = next != null && target != null && PendingInsert.matches(target!!, next)
        // Вернулись в это же поле, пока окно висело в фоне: сохранить черновик и продолжить.
        if (sameField && (fromBackground || reopenRequested)) {
            target = next
            reopenRequested = false
            return
        }
        RuInsertBridge.openedFor?.let { target = it }
        // Мик нажали в другом поле (или окно было без черновика): начать новую диктовку.
        if (fromBackground || reopenRequested) {
            fromBackground = false
            recreate()
        }
    }

    override fun onResume() {
        super.onResume()
        val back = fromBackground
        fromBackground = false
        resumedNow = true
        if (back) editor?.onAppForeground()
    }

    override fun onPause() {
        resumedNow = false
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // Ушли в recents/домой/другое приложение: запись ставится на паузу, черновик остаётся
        // в этом же окне и не теряется при возврате.
        if (!isFinishing && !isChangingConfigurations) {
            fromBackground = true
            wentBackground = true
            editor?.onAppBackground()
        }
    }

    override fun onDestroy() {
        editor?.dispose()
        editor = null
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }
}

/**
 * Вставка текста из окна редактора: клавиатура вставляет его один раз, когда снова получает
 * исходное поле (onStartInput). Не вернулось за 3 с — текст не вставляется и не сохраняется.
 */
object RuInsertBridge {
    private const val TIMEOUT_MS = 3000L
    private val pending = PendingInsert(TIMEOUT_MS)
    private val main = Handler(Looper.getMainLooper())

    /** Поле, из которого открыто окно редактора. */
    @Volatile var openedFor: PendingInsert.Field? = null

    fun fieldOf(info: EditorInfo?): PendingInsert.Field =
        PendingInsert.Field(info?.packageName, info?.fieldId ?: 0,
            PendingInsert.isEditorField(info?.privateImeOptions), info?.inputType ?: 0)

    fun put(context: Context, target: PendingInsert.Field, text: String, send: Boolean = false) {
        main.post {
            pending.put(target, text, SystemClock.elapsedRealtime(), send)
            Log.i("VoiceKbdRu", "insert: waiting for ${target.packageName} (${text.length} chars, send=$send)")
            main.postDelayed({
                pending.expire(SystemClock.elapsedRealtime())?.let { dropDraft(it, "field did not return") }
            }, TIMEOUT_MS + 50)
        }
    }

    /** Клавиатура получила поле: вставить ожидающий текст (один раз), если это исходное поле. */
    fun onStartInput(ime: InputMethodService, info: EditorInfo?) {
        if (!pending.isPending) return
        // Поле окна редактора (метка) не совпадает ни с какой целью — текст ждёт исходное поле.
        val ins = pending.take(fieldOf(info), SystemClock.elapsedRealtime()) ?: return
        val text = ins.text
        // После того как клавиатура разберёт новое поле — иначе она может сбросить вставку.
        main.post {
            val ic = ime.currentInputConnection
            if (ic == null) {
                dropDraft(text, "no input connection")
                return@post
            }
            val ok = commitDraftText(ic, text) { (ime as? com.involta.voice.ime.VoiceIme)?.dictated(ic, it) }
            if (ins.send && ok) (ime as? com.involta.voice.ime.VoiceIme)?.sendDictated(ic, info)
            // Только длина и приложение — текст в лог не пишем.
            Log.i("VoiceKbdRu", "commitText once: ${text.length} chars into ${info?.packageName}, ok=$ok, send=${ins.send}")
        }
    }

    /** Текст не вставлен: черновиков нет, он не сохраняется (в лог — только длина). */
    fun dropDraft(text: String, why: String) {
        Log.i("VoiceKbdRu", "insert: not inserted, dropped ($why, ${text.length} chars)")
    }
}
