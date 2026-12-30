package com.involta.voice.dictation

import com.involta.voice.R
import com.involta.voice.audio.MusicPause
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.voicelab.gigaam.stream.GigaamConfig
import ru.voicelab.gigaam.stream.GigaamModel
import ru.voicelab.gigaam.stream.GigaamRecognizer
import ru.voicelab.gigaam.stream.GigaamWord
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.sqrt

private const val TAG = "VoiceKbdRu"
/** Лог «Музыка на паузу»: запрос и отпускание аудиофокуса. */
private const val MUSIC_TAG = "VoiceKbdMusic"

/** Параметры русского движка (утверждены по итогам веб-стенда). */
object RuEngineConfig {
    /** Словарь терминов: файл мастера (с 323 не в APK), путь — как в assets/setup/files.txt. */
    const val TERMS_ASSET = "dict/terms.txt"
    @Volatile private var termsFile: ru.voicelab.variants.TermsFile? = null

    private fun termsFile(context: Context): ru.voicelab.variants.TermsFile = termsFile ?: synchronized(this) {
        termsFile ?: context.applicationContext.let { app ->
            ru.voicelab.variants.TermsFile(
                stamp = { com.involta.voice.settings.ModelFiles.stamp(app, TERMS_ASSET) },
                read = { com.involta.voice.settings.ModelFiles.text(app, TERMS_ASSET) },
            )
        }.also { termsFile = it }
    }

    /**
     * Словарь терминов (он же hotwords и варианты барабана). Файла ещё нет — пустой; появился или
     * сменился — подхватывается без перезапуска (проверка метки не чаще раза в 2 с).
     */
    fun terms(context: Context): ru.voicelab.variants.TermDictionary = termsFile(context).get()

    /**
     * Загрузка мастера закончилась: файл терминов мог появиться или смениться. Сменился — новый
     * словарь сразу, а модель перезагружается с новыми hotwords.
     */
    fun termsDownloaded(context: Context) {
        val f = termsFile(context)
        f.invalidate()
        if (!f.refresh()) return
        Log.i(TAG, "terms file changed: ${f.get().terms.size} terms")
        RuDictationState.peek()?.engine?.requestReload()
    }
    /** Параметры распознавателя; hotwords — термины словаря и личный список (см. [RuEngine.hotwordsProvider]). */
    fun config(hotwords: List<String>) = GigaamConfig(
        maxActivePaths = 3,
        hotwords = hotwords,
        hotwordsScore = 2.0f,
        numThreads = 4,
    )

    /** Каталог модели в assets APK (кладётся при сборке, см. build.gradle). */
    const val ASSET_DIR = "gigaam"

    /** Каталог модели на телефоне: копия из assets (sherpa-onnx читает файлы по пути). */
    const val LOCAL_DIR = "gigaam-v4-rnnt-stream-640ms-0.1.0"

    /** Слово считается окончательным, если закончилось раньше чем столько секунд до конца поданного звука. */
    const val STABLE_LAG_S = 1.3
}

/**
 * Загруженная модель GigaAM (одна на процесс клавиатуры). Все вызовы распознавателя — из одного
 * рабочего потока [dispatcher], как требует библиотека.
 */
class RuEngine(context: Context) {
    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "gigaam-ru").apply { priority = Thread.MAX_PRIORITY }
    }
    val dispatcher = executor.asCoroutineDispatcher()

    @Volatile private var recognizer: GigaamRecognizer? = null

    /** Полный список hotwords для следующей загрузки модели. */
    @Volatile var hotwordsProvider: () -> List<String> = { RuEngineConfig.terms(appContext).hotwords }

    /** Модель, загружается при первом вызове (~3 с, первый раз ещё копирование ~250 МБ). Только из [dispatcher]. */
    fun recognizerBlocking(): GigaamRecognizer {
        recognizer?.let { return it }
        // Сборка для эмулятора (x86_64): движка под этот процессор нет — не копировать модель и не грузить.
        if (!com.involta.voice.BuildConfig.VOICE_ENGINE) throw IllegalStateException(appContext.getString(R.string.error_no_engine_emulator))
        val t0 = SystemClock.elapsedRealtime()
        // Модель загружена мастером (files/setup/gigaam, файлы с меткой sha256) — грузится оттуда, без
        // копии. Копия из сборок с моделью в APK сначала переносится туда (SetupFiles.prepareBlocking:
        // один раз, совпавшие по sha256 файлы — переименованием). Иначе — из APK, если она там есть.
        val setup = com.involta.voice.settings.SetupFiles.get(appContext)
        setup.prepareBlocking()
        val downloaded = File(com.involta.voice.settings.ModelFiles.dir(appContext), RuEngineConfig.ASSET_DIR)
        val copy = File(appContext.noBackupFilesDir, RuEngineConfig.LOCAL_DIR)
        val dir = when {
            GigaamModel.FILES.all { setup.downloaded("${RuEngineConfig.ASSET_DIR}/$it") != null } -> downloaded
            com.involta.voice.settings.ModelFiles.has(appContext, "${RuEngineConfig.ASSET_DIR}/${GigaamModel.ENCODER}") ->
                GigaamModel.copyFromAssets(appContext, RuEngineConfig.ASSET_DIR, copy)
            else -> throw IllegalStateException(appContext.getString(R.string.error_model_not_downloaded))
        }
        val t1 = SystemClock.elapsedRealtime()
        val hotwords = hotwordsProvider()
        val rec = GigaamRecognizer(dir, RuEngineConfig.config(hotwords))
        val t2 = SystemClock.elapsedRealtime()
        rec.warmUp()
        val t3 = SystemClock.elapsedRealtime()
        // Время загрузки с полным списком hotwords — понадобится при ~1000 терминах.
        Log.i(TAG, "model ready: copy ${t1 - t0} ms, load ${t2 - t1} ms, warm-up ${t3 - t2} ms, hotwords ${hotwords.size}")
        recognizer = rec
        return rec
    }

    // Перезагрузка с новым списком hotwords: в фоне, только между диктовками. Диктовка, начатая
    // во время перезагрузки, ждёт её в очереди того же потока (звук копится), без ошибок.
    private var reloadWhenIdle = false

    /** Список hotwords изменился. */
    fun requestReload() {
        try {
            executor.execute {
                if (activeStreams == 0) reloadNow() else reloadWhenIdle = true
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {}
    }

    private fun reloadNow() {
        reloadWhenIdle = false
        if (shutdownWhenIdle || closeWhenIdle) return
        // Модель ещё не загружена — новый список подхватится при первой загрузке.
        val old = recognizer ?: return
        Log.i(TAG, "hotwords changed: reloading model")
        old.close()
        recognizer = null
        try { recognizerBlocking() } catch (e: Throwable) { Log.e(TAG, "model reload failed", e) }
    }

    val isLoaded: Boolean get() = recognizer != null

    // Диктовка ждёт звук, отпустив рабочий поток (корутина), — закрыть распознаватель в это время
    // значит уронить процесс в нативном коде. Поэтому закрытие откладывается до конца диктовок.
    private var activeStreams = 0
    private var closeWhenIdle = false
    @Volatile private var shutdownWhenIdle = false

    /** Начало диктовки. Только из [dispatcher]. */
    fun acquire() { activeStreams++ }

    /** Конец диктовки (поток распознавания закрыт). Только из [dispatcher]. */
    fun release() {
        activeStreams--
        if (activeStreams == 0 && closeWhenIdle) closeNow()
        else if (activeStreams == 0 && reloadWhenIdle) {
            // После текущей задачи потока (диктовка успеет закрыться).
            try { executor.execute { if (activeStreams == 0 && reloadWhenIdle) reloadNow() } }
            catch (_: java.util.concurrent.RejectedExecutionException) {}
        }
    }

    private fun closeNow() {
        closeWhenIdle = false
        recognizer?.close()
        recognizer = null
        if (shutdownWhenIdle) executor.shutdown()
    }

    suspend fun preload() = withContext(dispatcher) { recognizerBlocking() }

    @Volatile private var preloadQueued = false

    /**
     * Загрузить модель в фоне (при старте клавиатуры), не дожидаясь микрофона. Одна загрузка:
     * диктовка, начатая раньше её конца, ждёт в очереди того же потока и получает ту же модель.
     * Модель уже загружена или загрузка уже в очереди — ничего не делает.
     */
    fun preloadInBackground() {
        if (recognizer != null || preloadQueued || shutdownWhenIdle) return
        preloadQueued = true
        try {
            executor.execute {
                try {
                    if (!shutdownWhenIdle) recognizerBlocking()
                } catch (e: Throwable) {
                    Log.e(TAG, "model preload failed", e)
                } finally {
                    preloadQueued = false
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            preloadQueued = false
        }
    }

    /** Выгрузить модель (после текущей диктовки). Повторная загрузка — при следующей диктовке. */
    suspend fun unload() = withContext(dispatcher) {
        closeWhenIdle = true
        if (activeStreams == 0) closeNow()
    }

    fun close() {
        executor.execute {
            closeWhenIdle = true
            shutdownWhenIdle = true
            if (activeStreams == 0) closeNow()
        }
    }
}

/** Промежуточный или итоговый текст: окончательная часть (чёрная) и хвост, который ещё может поменяться (серый). */
data class RuDraftText(
    val stable: String,
    val tail: String,
    /** Слова гипотезы и начало каждого по меткам модели, секунды от начала записи (для ↵ по времени). */
    val words: List<String> = emptyList(),
    val starts: List<Double> = emptyList(),
    /** Конец каждого слова по меткам модели, секунды от начала записи. */
    val ends: List<Double> = emptyList(),
    /** Длина записи, секунды. */
    val durationS: Double = 0.0,
    /** Середины пауз между словами (тишина не короче порога), секунды от начала записи. */
    val pauses: List<Double> = emptyList(),
) {
    val full: String get() = listOf(stable, tail).filter { it.isNotEmpty() }.joinToString(" ")

    companion object {
        val Empty = RuDraftText("", "")

        fun of(words: List<GigaamWord>, audioS: Double, final: Boolean, pauses: List<Double> = emptyList()): RuDraftText {
            val texts = words.map { it.text }
            val starts = words.map { it.startS }
            val ends = words.map { it.endS }
            if (final) return RuDraftText(texts.joinToString(" "), "", texts, starts, ends, audioS, pauses)
            val k = words.indexOfFirst { it.endS > audioS - RuEngineConfig.STABLE_LAG_S }.let { if (it < 0) words.size else it }
            return RuDraftText(
                words.subList(0, k).joinToString(" ") { it.text },
                words.subList(k, words.size).joinToString(" ") { it.text },
                texts, starts, ends, audioS, pauses,
            )
        }
    }
}

interface RuDictationListener {
    /** Главный поток. Модель ещё грузится (звук копится). */
    fun onLoading(loading: Boolean)
    /** Главный поток. Уровень звука 0..1 (для волны), ~10 раз в секунду. */
    fun onLevel(level: Float)
    /** Главный поток. Сколько сейчас длится тишина, мс (0 — только что была речь). */
    fun onSilence(ms: Long) {}
    /** Главный поток. Новый промежуточный текст. */
    fun onPartial(text: RuDraftText)
    /** Главный поток. Распознан звук до [seconds] от начала записи (после каждого куска модели). */
    fun onDecoded(seconds: Double) {}
    /** Главный поток. Итог после [RuDictation.stop]. */
    fun onFinal(text: RuDraftText)
    /** Главный поток. Ошибка (нет микрофона, модель не загрузилась). */
    fun onError(message: String)
}

/**
 * Одна диктовка: запись с микрофона (16 кГц mono) → поток GigaAM. Звук держится только в памяти
 * до подачи в модель и нигде не сохраняется.
 */
class RuDictation(
    private val context: Context,
    private val engine: RuEngine,
    private val scope: CoroutineScope,
    private val listener: RuDictationListener,
    /** Окно диктовки на экране (Activity в resumed): на Android 15 фокус дают только приложению на переднем плане. */
    private val shown: () -> Boolean = { true },
) {
    private val musicFocus = RuMusicFocus(context)
    /** «Музыка на паузу» на эту запись: фокус берётся перед стартом микрофона и отпускается один раз. */
    private val music = MusicPause(com.involta.voice.settings.KeyboardPrefs(context).musicPause, musicFocus) { Log.i(MUSIC_TAG, it) }
        .also { m -> musicFocus.onChange = { m.lost(it) } }
    private val chunks = Channel<ShortArray>(Channel.UNLIMITED)
    private var recordJob: Job? = null
    private var decodeJob: Job? = null
    @Volatile private var recording = false
    @Volatile private var cancelled = false
    private var startedAt = 0L
    /** Сколько звука записано, в отсчётах: момент нажатия ↵ в шкале времени слов. */
    @Volatile private var recordedSamples = 0L
    /** Когда прочитан последний кусок с микрофона (elapsedRealtime, мс). */
    @Volatile private var recordedAtMs = 0L
    /** Была ли речь: на тишине модель выдаёт случайные слова — их не показываем и не вставляем. */
    private val gate = ru.voicelab.variants.SpeechGate(GigaamModel.SAMPLE_RATE)
    /** Тихий микрофон подтягивается к целевому уровню; громкий не меняется. */
    private val autoGain = ru.voicelab.variants.AutoGain()
    /** Середины пауз (секунды от начала записи): границы фраз для сниппетов. */
    private val pauseMidpoints = java.util.Collections.synchronizedList(ArrayList<Double>())
    private var silenceStartSamples = -1L

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        startedAt = SystemClock.elapsedRealtime()
        recording = true
        recordJob = scope.launch(Dispatchers.IO) {
            val rate = GigaamModel.SAMPLE_RATE
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf, rate * 2),
                )
            } catch (e: Exception) {
                music.release("mic not opened")
                post { listener.onError(context.getString(R.string.error_mic_unavailable_reason, e.message)) }
                chunks.close()
                return@launch
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                music.release("mic not opened")
                record.release()
                post { listener.onError(context.getString(R.string.error_mic_unavailable)) }
                chunks.close()
                return@launch
            }
            try {
                pauseMusic()
                record.startRecording()
                val step = rate / 10 // 100 мс
                var chunkCount = 0
                var silencedReported = false
                val speechWindow = ru.voicelab.variants.SpeechLevelWindow()
                while (recording && isActive) {
                    // Android глушит запись (нули), если система не считает клавиатуру видимой.
                    if (!silencedReported && ++chunkCount == 5 &&
                        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q &&
                        record.activeRecordingConfiguration?.isClientSilenced == true) {
                        silencedReported = true
                        Log.w(TAG, "recording silenced by system")
                        music.release("recording silenced")
                        post { listener.onError(context.getString(R.string.error_mic_silenced)) }
                    }
                    val buf = ShortArray(step)
                    var n = 0
                    while (n < step && recording) {
                        val r = record.read(buf, n, step - n)
                        if (r <= 0) break
                        n += r
                    }
                    if (n <= 0) break
                    val chunk = if (n == step) buf else buf.copyOf(n)
                    val fromSamples = recordedSamples
                    gate.accept(chunk)
                    recordedSamples += chunk.size
                    recordedAtMs = SystemClock.elapsedRealtime()
                    var sum = 0.0
                    for (i in 0 until n) sum += chunk[i].toDouble() * chunk[i]
                    val rms = sqrt(sum / n) / 32768.0
                    val level = (rms * 12).coerceIn(0.0, 1.0).toFloat()
                    // Речь/тишина по окну 2 с: порог подстраивается под шум комнаты и громкость речи,
                    // чтобы пауза ловилась и в шумной комнате, и при тихой речи.
                    val speechChunk = speechWindow.add(level)
                    if (speechChunk) {
                        if (silenceStartSamples >= 0) {
                            val silenceSamples = fromSamples - silenceStartSamples
                            // Пауза: тишина между речью; для сниппетов важна середина паузы.
                            if (silenceSamples.toDouble() / rate >= PAUSE_DETECT_S) {
                                pauseMidpoints.add((silenceStartSamples + fromSamples) / 2.0 / rate)
                            }
                            silenceStartSamples = -1L
                        }
                    } else if (silenceStartSamples < 0) {
                        silenceStartSamples = fromSamples
                    }
                    val silenceMs = if (silenceStartSamples >= 0) {
                        ((fromSamples + chunk.size - silenceStartSamples).toDouble() / rate * 1000).toLong()
                    } else 0L
                    // Автоусиление тихой речи — только в модель; гейт и уровень считаются по исходному звуку.
                    autoGain.apply(chunk)
                    chunks.trySend(chunk)
                    post { listener.onLevel(level); listener.onSilence(silenceMs) }
                }
            } finally {
                try { record.stop() } catch (_: Exception) {}
                record.release()
                music.release(if (cancelled) "cancelled" else "recording ended")
                chunks.close()
            }
        }

        decodeJob = scope.launch(engine.dispatcher) {
            val rec = try {
                if (!engine.isLoaded) post { listener.onLoading(true) }
                engine.recognizerBlocking()
            } catch (e: Throwable) {
                Log.e(TAG, "model load failed", e)
                music.release("model failed")
                post { listener.onLoading(false); listener.onError(context.getString(R.string.error_model_failed, e.message)) }
                for (c in chunks) { /* слить звук */ }
                return@launch
            }
            post { listener.onLoading(false) }
            engine.acquire()
            val stream = try { rec.start() } catch (e: Throwable) { engine.release(); throw e }
            try {
                var samples = 0L
                var firstLogged = false
                var lastText = ""
                for (chunk in chunks) {
                    if (cancelled) continue
                    samples += chunk.size
                    // Пока речи не было, слова на экран не выводятся (звук в модель идёт как обычно).
                    val fed = stream.acceptPcm16(chunk)
                    if (fed) {
                        val decodedS = (samples / GigaamModel.CHUNK_SAMPLES * GigaamModel.CHUNK_SAMPLES).toDouble() / GigaamModel.SAMPLE_RATE
                        post { listener.onDecoded(decodedS) }
                    }
                    if (fed && gate.speechDetected) {
                        val r = stream.partial()
                        if (r.text != lastText) {
                            lastText = r.text
                            if (!firstLogged && r.text.isNotEmpty()) {
                                firstLogged = true
                                Log.i(TAG, "first text after ${SystemClock.elapsedRealtime() - startedAt} ms from mic tap")
                            }
                            val d = RuDraftText.of(r.words, samples.toDouble() / GigaamModel.SAMPLE_RATE,
                                final = false, pauses = pauseMidpoints.toList())
                            post { listener.onPartial(d) }
                        }
                    }
                }
                if (!cancelled) {
                    val t0 = SystemClock.elapsedRealtime()
                    val r = stream.stop()
                    val speech = gate.speechDetected
                    Log.i(TAG, "final in ${SystemClock.elapsedRealtime() - t0} ms, audio ${samples / 16} ms, " +
                        "words ${r.words.size}, loud ${gate.loudMs} ms, speech $speech")
                    // Речи не было — итог (вместе с хвостом) отбрасывается.
                    val text = if (speech) RuDraftText.of(r.words, samples.toDouble() / GigaamModel.SAMPLE_RATE,
                        final = true, pauses = pauseMidpoints.toList()) else RuDraftText.Empty
                    post { listener.onFinal(text) }
                }
            } finally {
                stream.close()
                engine.release()
            }
        }
    }

    /**
     * Перед стартом микрофона: дождаться, пока окно на экране (до 1 с), взять фокус и дать плееру
     * встать на паузу (до 0,5 с), чтобы музыка не попала в начало записи. Выключено — сразу.
     */
    private suspend fun pauseMusic() {
        if (!music.enabled) { music.take(); return }
        var waited = 0
        while (!shown() && waited < 1000 && recording) { delay(10); waited += 10 }
        if (!recording) return
        if (waited > 0) Log.i(MUSIC_TAG, "music pause: waited $waited ms for the window (shown=${shown()})")
        if (!music.take()) return
        var paused = 0
        while (musicFocus.musicActive && paused < 500 && recording) { delay(20); paused += 20 }
        Log.i(MUSIC_TAG, "music pause: music active=${musicFocus.musicActive} after $paused ms, start recording")
    }

    /** Остановить запись; итог придёт в [RuDictationListener.onFinal]. */
    fun stop() {
        recording = false
    }

    /** Остановить без итога (окно закрыто). */
    fun cancel() {
        cancelled = true
        recording = false
    }

    /**
     * Сколько звука снято микрофоном к этому моменту, секунды от начала записи: прочитанное плюс
     * время с последнего чтения (кусок 100 мс ещё копится) — момент нажатия ↵ в шкале слов.
     */
    val recordedS: Double get() {
        val read = recordedSamples.toDouble() / GigaamModel.SAMPLE_RATE
        if (recordedAtMs == 0L || !recording) return read
        val since = (SystemClock.elapsedRealtime() - recordedAtMs).coerceIn(0L, 100L) / 1000.0
        return read + since
    }

    val elapsedMs: Long get() = if (startedAt == 0L) 0 else SystemClock.elapsedRealtime() - startedAt

    private fun post(block: () -> Unit) {
        scope.launch(Dispatchers.Main) { if (!cancelled) block() }
    }

    private companion object {
        /** Тишина между словами не короче этого — пауза-граница фразы, секунды. */
        const val PAUSE_DETECT_S = 0.5
    }
}
