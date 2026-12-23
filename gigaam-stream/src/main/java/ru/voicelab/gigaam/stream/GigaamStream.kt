package ru.voicelab.gigaam.stream

import android.content.Context
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.Closeable
import java.io.File

/*
 * Потоковая GigaAM-v4 RNNT e2e с hotwords — как адаптер стенда `gigaam-v4/rnnt-sherpa-stream`
 * (T42, app/asr/gigaam_sherpa_stream.py): sherpa-onnx форка ai-babai с патчем beam search,
 * OnlineRecognizer model_type gigaam_v4, modified_beam_search, bpe_vocab, hotwords, без детектора
 * конца фразы; аудио подаётся кусками по 640 мс. Нативный streaming (потоковый энкодер), не окна.
 *
 * Использование:
 *   val rec = GigaamRecognizer(modelDir, GigaamConfig(hotwords = listOf("GitLab", "merge request")))
 *   rec.warmUp()                                  // необязательно: первый расчёт медленнее
 *   val s = rec.start()
 *   s.acceptPcm(samples)                          // 16 кГц mono, сколько угодно раз
 *   s.partial().text                              // промежуточный текст
 *   val result = s.stop()                         // дорасшифровка хвоста → итог
 *   s.close(); rec.close()
 *
 * Потоки: распознаватель и его потоки — из одного рабочего потока (не UI). Несколько потоков
 * распознавания на одном распознавателе допустимы (по очереди).
 */

/** Параметры модели и формата звука. */
object GigaamModel {
    const val SAMPLE_RATE = 16000
    /** Кусок, которым звук подаётся в энкодер: 640 мс. */
    const val CHUNK_SAMPLES = SAMPLE_RATE * 640 / 1000
    /** Шаг отметок времени токенов (кадр энкодера 40 мс). */
    const val FRAME_S = 0.04

    const val ENCODER = "v4_rnnt_640ms_stream_step.int8.onnx"
    const val DECODER = "v4_rnnt_640ms_e2e_decoder.onnx"
    const val JOINER = "v4_rnnt_640ms_e2e_joint.onnx"
    const val TOKENS = "tokens.e2e.txt"
    const val BPE_VOCAB = "bpe.vocab"

    /** Файлы каталога модели. frontend.onnx в sherpa не используется, но входит в экспорт. */
    val FILES = listOf(ENCODER, "v4_rnnt_640ms_stream_frontend.onnx", DECODER, JOINER, TOKENS, BPE_VOCAB)

    /** Каких файлов модели нет в каталоге (пусто — всё на месте). */
    fun missingFiles(modelDir: File): List<String> = FILES.filter { !File(modelDir, it).isFile }

    /**
     * Копирует модель из assets приложения (assetDir/<файлы FILES>) в targetDir: один раз,
     * повторно — если размер файла другой. Возвращает targetDir. Долго (~250 МБ) — не из UI.
     */
    fun copyFromAssets(context: Context, assetDir: String, targetDir: File): File {
        targetDir.mkdirs()
        for (name in FILES) {
            val target = File(targetDir, name)
            val assetPath = "$assetDir/$name"
            val size = context.assets.openFd(assetPath).use { it.length }
            if (target.exists() && target.length() == size) continue
            val tmp = File(targetDir, "$name.tmp")
            context.assets.open(assetPath).use { input -> tmp.outputStream().use { input.copyTo(it, 1 shl 20) } }
            if (!tmp.renameTo(target)) error("не удалось записать $target")
        }
        return targetDir
    }
}

/**
 * Настройки распознавателя. Меняются только пересозданием [GigaamRecognizer].
 *
 * @param maxActivePaths ширина поиска modified beam search (4 — по умолчанию приложения; 6, 8 — медленнее).
 * @param hotwords фразы словаря как их пишет пользователь («GitLab», «merge request»); пусто — без словаря.
 * @param hotwordsScore сила словаря (0–10; 2.0 — по умолчанию стенда).
 * @param numThreads потоки onnxruntime (4 — по числу быстрых ядер телефона).
 */
data class GigaamConfig(
    val maxActivePaths: Int = 4,
    val hotwords: List<String> = emptyList(),
    val hotwordsScore: Float = 2.0f,
    val numThreads: Int = 4,
)

/**
 * Слово результата: текст, время конца в записи, с (по отметке последнего токена + кадр), и время
 * начала (по отметке первого токена). Отметки модели запаздывают относительно звука: начало — на
 * ~0,2 с, конец — на 0,3–1 с; начало заметно устойчивее.
 */
data class GigaamWord(val text: String, val endS: Double, val startS: Double = endS)

/** Результат: текст (слова через пробел) и слова с временем. Альтернатив (n-best) модель не отдаёт. */
data class GigaamResult(val text: String, val words: List<GigaamWord>)

/**
 * Строки словаря для sherpa-onnx (как hotword_lines адаптера стенда): фраза с одиночными пробелами
 * и её вариант в нижнем регистре, без повторов. Слово с «:» — ошибка (синтаксис sherpa-onnx).
 */
fun gigaamHotwordLines(phrases: List<String>): List<String> {
    val lines = LinkedHashSet<String>()
    for (raw in phrases) {
        if (raw.isBlank()) continue
        val phrase = raw.trim().split(Regex("\\s+")).joinToString(" ")
        require(phrase.split(" ").none { it.startsWith(":") }) {
            "слово с «:» во фразе «$phrase» (синтаксис sherpa-onnx)"
        }
        lines.add(phrase)
        lines.add(phrase.lowercase())
    }
    return lines.toList()
}

/** Загруженная модель с настройками. Загрузка — секунды, держать одну на приложение. */
class GigaamRecognizer(modelDir: File, val config: GigaamConfig = GigaamConfig()) : Closeable {
    private val recognizer: OnlineRecognizer

    init {
        val missing = GigaamModel.missingFiles(modelDir)
        require(missing.isEmpty()) { "в $modelDir нет файлов модели: ${missing.joinToString()}" }
        val lines = gigaamHotwordLines(config.hotwords)
        // sherpa-onnx читает словарь из файла при создании распознавателя — файл временный.
        val hotwordsFile = if (lines.isEmpty()) null else File.createTempFile("gigaam-hotwords", ".txt").apply {
            writeText(lines.joinToString("") { "$it\n" }, Charsets.UTF_8)
        }
        try {
            recognizer = OnlineRecognizer(
                null,
                OnlineRecognizerConfig(
                    modelConfig = OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = File(modelDir, GigaamModel.ENCODER).absolutePath,
                            decoder = File(modelDir, GigaamModel.DECODER).absolutePath,
                            joiner = File(modelDir, GigaamModel.JOINER).absolutePath,
                        ),
                        tokens = File(modelDir, GigaamModel.TOKENS).absolutePath,
                        numThreads = config.numThreads,
                        provider = "cpu",
                        modelType = "gigaam_v4",
                        modelingUnit = "bpe",
                        bpeVocab = File(modelDir, GigaamModel.BPE_VOCAB).absolutePath,
                    ),
                    enableEndpoint = false,
                    decodingMethod = "modified_beam_search",
                    maxActivePaths = config.maxActivePaths,
                    hotwordsFile = hotwordsFile?.absolutePath ?: "",
                    hotwordsScore = config.hotwordsScore,
                ),
            )
        } finally {
            hotwordsFile?.delete()
        }
    }

    /** Новый поток распознавания (одна диктовка). */
    fun start(): GigaamStream = GigaamStream(recognizer)

    /** Прогрев: секунда тишины через поток — первый расчёт onnxruntime медленнее следующих. */
    fun warmUp() {
        start().use { s ->
            s.acceptPcm(FloatArray(GigaamModel.SAMPLE_RATE))
            s.stop()
        }
    }

    /** Распознать запись целиком (тот же потоковый путь). */
    fun transcribe(samples: FloatArray): GigaamResult = start().use { s ->
        s.acceptPcm(samples)
        s.stop()
    }

    override fun close() = recognizer.release()
}

/**
 * Поток одной диктовки. PCM копится и подаётся в модель кусками по 640 мс; хвост короче куска
 * распознаётся в [stop].
 */
class GigaamStream internal constructor(private val recognizer: OnlineRecognizer) : Closeable {
    private val stream: OnlineStream = recognizer.createStream()
    private var buf = FloatArray(0)
    private var stopped = false
    private var closed = false

    private fun decodeReady() {
        while (recognizer.isReady(stream)) recognizer.decode(stream)
    }

    /**
     * Звук 16 кГц mono, float в [-1, 1]. Возвращает true, если в модель подан хотя бы один кусок
     * 640 мс (промежуточный текст мог измениться).
     */
    fun acceptPcm(samples: FloatArray): Boolean {
        check(!stopped) { "поток уже остановлен" }
        buf += samples
        var fed = false
        var pos = 0
        while (buf.size - pos >= GigaamModel.CHUNK_SAMPLES) {
            stream.acceptWaveform(buf.copyOfRange(pos, pos + GigaamModel.CHUNK_SAMPLES), GigaamModel.SAMPLE_RATE)
            pos += GigaamModel.CHUNK_SAMPLES
            decodeReady()
            fed = true
        }
        if (pos > 0) buf = buf.copyOfRange(pos, buf.size)
        return fed
    }

    /** То же для 16-битного PCM (как отдаёт AudioRecord): первые count сэмплов. */
    fun acceptPcm16(samples: ShortArray, count: Int = samples.size): Boolean =
        acceptPcm(FloatArray(count) { samples[it] / 32768f })

    /** Текущий (промежуточный) результат; после [stop] — итог. */
    fun partial(): GigaamResult {
        val r = recognizer.getResult(stream)
        val text = r.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return GigaamResult(text, wordsOf(r.tokens, r.timestamps))
    }

    /** Конец звука: дорасшифровка хвоста. Возвращает итог (как [finalResult]). */
    fun stop(): GigaamResult {
        if (!stopped) {
            if (buf.isNotEmpty()) stream.acceptWaveform(buf, GigaamModel.SAMPLE_RATE)
            buf = FloatArray(0)
            stream.inputFinished()
            decodeReady()
            stopped = true
        }
        return partial()
    }

    /** Итог после [stop]. */
    fun finalResult(): GigaamResult {
        check(stopped) { "сначала stop()" }
        return partial()
    }

    override fun close() {
        if (closed) return
        closed = true
        stream.release()
    }
}

/**
 * Кусок начинает слово: «▁» (SentencePiece) или пробел — sherpa-onnx отдаёт токены уже с пробелом
 * вместо «▁»; отдельный " " тоже начинает слово.
 */
private fun startsWord(piece: String): Boolean = piece.startsWith("▁") || piece.firstOrNull()?.isWhitespace() == true

/**
 * Слова из токенов BPE и их отметок времени (с); без отметки — конец предыдущего куска. Текст
 * слова — без пробелов по краям, пустые слова не создаются (как words_of стенда, app/word_latency.py).
 */
internal fun wordsOf(tokens: Array<String>, timestamps: FloatArray): List<GigaamWord> {
    val words = ArrayList<GigaamWord>()
    val text = StringBuilder()
    var end = 0.0
    var start = 0.0
    for (i in tokens.indices) {
        val piece = tokens[i]
        val at = if (i < timestamps.size) timestamps[i].toDouble() else end
        val ts = if (i < timestamps.size) at + GigaamModel.FRAME_S else end
        if (startsWord(piece) && text.isNotBlank()) {
            words.add(GigaamWord(text.toString().trim(), end, start))
            text.setLength(0)
        }
        if (text.isBlank()) start = at
        text.append(piece.replace("▁", " "))
        end = ts
    }
    if (text.isNotBlank()) words.add(GigaamWord(text.toString().trim(), end, start))
    return words
}
