package com.involta.voice.settings

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import com.involta.voice.setup.SetupDownloader
import com.involta.voice.setup.SetupManifest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Загрузка файлов моделей и словарей — отдельный процесс `:download`, единственный, которому манифест
 * разрешает интернет (Android 11+). Клавиатура, голос и нейросеть (ONNX Runtime) работают в основном
 * процессе, без сети; здесь ONNX не загружается. Управляет [SetupFiles]: START — какие файлы качать,
 * PAUSE — остановиться (докачка — следующим START); в ответ — PROGRESS и один RESULT.
 */
class SetupService : Service() {
    private var cancel = AtomicBoolean()
    private var worker: Thread? = null

    private val messenger = Messenger(Handler(Looper.getMainLooper()) { m ->
        when (m.what) {
            START -> start(m.data.getStringArrayList(KEY_ASSETS).orEmpty().toSet(), m.replyTo)
            PAUSE -> cancel.set(true)
        }
        true
    })

    override fun onBind(intent: Intent): IBinder = messenger.binder

    /** Основной процесс отключился или завершён — не качать без присмотра; скачанная часть остаётся. */
    override fun onUnbind(intent: Intent): Boolean {
        cancel.set(true)
        return false
    }

    private fun start(assets: Set<String>, client: Messenger) {
        val previous = worker
        cancel.set(true)
        val mine = AtomicBoolean()
        cancel = mine
        worker = Thread({
            // Прежняя загрузка дописывает тот же .part — дождаться её остановки.
            previous?.join()
            var posted = -1L
            val result = try {
                val manifest = SetupManifest.parse(this.assets.open("setup/files.txt").bufferedReader().use { it.readText() })
                SetupDownloader(ModelFiles.dir(this)).run(manifest.entries.filter { it.asset in assets }, progress = { n ->
                    // Не чаще чем раз на мегабайт.
                    if (n - posted >= 1_000_000 || n < posted) { posted = n; send(client, PROGRESS, mine) { putLong(KEY_DONE, n) } }
                }, cancelled = { mine.get() })
            } catch (x: Exception) {
                // Например, нет разрешения на интернет.
                SetupDownloader.Result.Failed(x.message ?: x.javaClass.simpleName)
            }
            send(client, RESULT, mine) {
                putInt(KEY_RESULT, when (result) {
                    SetupDownloader.Result.Done -> DONE
                    SetupDownloader.Result.Paused -> PAUSED
                    is SetupDownloader.Result.Failed -> FAILED
                })
                putString(KEY_ERROR, (result as? SetupDownloader.Result.Failed)?.reason)
            }
        }, "setup-download").also { it.start() }
    }

    private fun send(client: Messenger, what: Int, cancel: AtomicBoolean, fill: Bundle.() -> Unit) {
        try {
            client.send(Message.obtain(null, what).apply { data = Bundle().apply(fill) })
        } catch (x: RemoteException) {
            cancel.set(true)
        }
    }

    companion object {
        const val START = 1
        const val PAUSE = 2
        const val PROGRESS = 3
        const val RESULT = 4
        const val KEY_ASSETS = "assets"
        const val KEY_DONE = "done"
        const val KEY_RESULT = "result"
        const val KEY_ERROR = "error"
        const val DONE = 0
        const val PAUSED = 1
        const val FAILED = 2
    }
}
