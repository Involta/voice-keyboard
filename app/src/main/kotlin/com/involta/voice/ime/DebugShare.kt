package com.involta.voice.ime

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.involta.voice.BuildConfig
import com.involta.voice.dictation.RuDictationState
import com.involta.voice.settings.KeyboardPrefs
import com.involta.voice.settings.ModelFiles
import com.involta.voice.settings.userUnlocked
import com.involta.voice.words.DebugExport
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * «Поделиться» в окне отладки и на экране слова в логе: файл JSON об одном слове ([DebugExport]) в
 * cacheDir/debug-export и системное меню. Само приложение ничего никуда не отправляет.
 */
object DebugShare {
    private const val TAG = "VoiceKbdShare"
    private const val DIR = "debug-export"
    /** Файл уже готовится: второе касание не открывает второе меню. */
    private val busy = AtomicBoolean(false)

    fun share(context: Context, word: DebugExport.Word) {
        val app = context.applicationContext
        if (!app.userUnlocked() || !busy.compareAndSet(false, true)) return
        val screen = context.resources.displayMetrics
        val (w, h, density) = Triple(screen.widthPixels, screen.heightPixels, screen.density)
        val main = Handler(Looper.getMainLooper())
        Thread({
            val file = runCatching { write(app, word, w, h, density) }.onFailure { Log.e(TAG, "export failed", it) }.getOrNull()
            main.post {
                busy.set(false)
                val shown = file != null && runCatching { open(app, file) }.onFailure { Log.e(TAG, "share failed", it) }.isSuccess
                if (!shown) Toast.makeText(app, com.involta.voice.R.string.debug_share_failed, Toast.LENGTH_SHORT).show()
            }
        }, "debug-export").start()
    }

    private fun write(app: Context, word: DebugExport.Word, w: Int, h: Int, density: Float): File {
        val x = word.explanation
        val dict = WordHelper.DICTS[word.lang]
        val own = RuDictationState.peek()?.allWords()
        val pack = app.packageManager.getPackageInfo(app.packageName, 0)
        val now = System.currentTimeMillis()
        val text = DebugExport.json(word,
            DebugExport.Info(pack.versionName, BuildConfig.VERSION_CODE, dict, dict?.let { sha256(app, it) },
                "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE, Build.VERSION.SDK_INT, w, h, density),
            DebugExport.Settings(KeyboardPrefs(app).autocorrect, DebugExport.contains(own, x.typed),
                x.decision.autocorrect?.let { DebugExport.contains(own, it) },
                LearnedStore.of(app, word.lang)?.let { DebugExport.Fixes.of(it, x.typed) }), now)
        val dir = File(app.cacheDir, DIR)
        dir.listFiles()?.forEach { it.delete() }
        dir.mkdirs()
        return File(dir, DebugExport.fileName(x.typed, now)).apply { writeText(text) }
    }

    /** Метка sha256 словаря: у скачанного — из файла рядом, у словаря в APK — считается. */
    private fun sha256(app: Context, path: String): String? = runCatching {
        ModelFiles.downloaded(app, path)?.let { f -> File(f.path + ".sha256").takeIf { it.isFile }?.readText()?.trim()?.let { return@runCatching it } }
        val md = MessageDigest.getInstance("SHA-256")
        ModelFiles.open(app, path).use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        md.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private fun open(app: Context, file: File) {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.debugexport", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(file.name, uri)
        // Из клавиатуры (служба) — только новой задачей.
        app.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }
}
