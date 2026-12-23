package com.involta.voice.ime

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import com.involta.voice.fix.FixText
import com.involta.voice.fix.LatestOnly

/**
 * Проверка предложения нейросетью в своём фоновом потоке: один запрос за раз, только последний
 * (новый ввод отменяет устаревший), пауза [DEBOUNCE_MS] после ввода. Итог — на главном потоке.
 */
class NeuralHelper(context: Context) {
    /** Итог: что проверялось, что вышло, сколько считалось. */
    data class Run(val input: FixText.Input, val output: String, val ms: Long)

    private val thread = HandlerThread("sage").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val sage = SageFixer(context)
    private val runner = LatestOnly<String, Pair<String, Long>> { text, job ->
        val t0 = SystemClock.elapsedRealtime()
        sage.correct(text) { job.cancelled }?.let { it to SystemClock.elapsedRealtime() - t0 }
    }
    /** Сколько грузилась модель, мс (−1 — ещё не загружена или не загрузилась). */
    @Volatile var loadMs: Long = -1
        private set
    @Volatile var loadFailed = false
        private set

    /**
     * Загрузить модель заранее (при открытии клавиатуры), в фоновом потоке: один раз на процесс.
     * Уже загружена или не загрузилась — ничего не делать; клавиатура работает и без неё.
     */
    fun warmUp() {
        worker.post {
            if (sage.loaded || loadFailed) return@post
            // Модель ещё не загружена мастером: не ошибка, попробовать при следующем открытии клавиатуры.
            if (!sage.available()) return@post
            val t0 = SystemClock.elapsedRealtime()
            if (sage.load()) loadMs = SystemClock.elapsedRealtime() - t0 else loadFailed = true
        }
    }

    /** Последний запрос (позиция входа в поле — у последнего). */
    @Volatile private var pending: FixText.Input? = null

    /** Проверить [input] (предложение до курсора); [show] — на главном, если запрос всё ещё последний. */
    fun check(input: FixText.Input, show: (Run) -> Unit) {
        val clipped = clip(input)
        pending = clipped
        if (!runner.submit(clipped.text)) {
            runner.resultFor(clipped.text)?.let { (out, ms) -> deliver(clipped.text, out, ms, show) }
            return
        }
        worker.removeCallbacksAndMessages(TOKEN)
        worker.postAtTime({
            val r = runner.runNext() ?: return@postAtTime
            deliver(r.first, r.second.first, r.second.second, show)
        }, TOKEN, SystemClock.uptimeMillis() + DEBOUNCE_MS)
    }

    /** Итог — на главный поток, если последний запрос — тот же текст (позиция — у последнего). */
    private fun deliver(text: String, out: String, ms: Long, show: (Run) -> Unit) {
        main.post { val p = pending; if (p != null && p.text == text) show(Run(p, out, ms)) }
    }

    /** Не больше [SageFixer.MAX_IN] токенов: лишние слова — с начала. Токенизатор — после загрузки. */
    private fun clip(input: FixText.Input): FixText.Input {
        val bpe = sage.bpe ?: return if (input.text.length > 200) FixText.clip(input, 200) { it.length } else input
        return FixText.clip(input, SageFixer.MAX_IN) { bpe.count(it) }
    }

    fun cancel() {
        pending = null
        runner.cancel()
        worker.removeCallbacksAndMessages(TOKEN)
    }

    /** Нехватка памяти: выгрузить модель (загрузится снова при следующем открытии клавиатуры). */
    fun trim() {
        cancel()
        worker.post { sage.unload(); loadMs = -1 }
    }

    fun close() {
        cancel()
        worker.post { sage.unload() }
        thread.quitSafely()
    }

    private companion object {
        const val DEBOUNCE_MS = 200L
        val TOKEN = Any()
    }
}
