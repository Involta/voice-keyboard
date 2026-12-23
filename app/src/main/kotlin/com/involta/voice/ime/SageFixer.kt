package com.involta.voice.ime

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.involta.voice.fix.ByteBpe
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Нейросеть исправления ошибок SAGE (ai-forever/sage-fredt5-distilled-95m, MIT) на ONNX Runtime:
 * энкодер и декодер с KV-кэшем (assets/sage/, int8), жадное декодирование. Грузится лениво при
 * первом запросе, [unload] — при нехватке памяти. Не загрузилась — [correct] отдаёт null.
 * Вызывать из одного фонового потока. Текст в лог не пишется — только длины и время.
 */
class SageFixer(private val context: Context) {
    private var env: OrtEnvironment? = null
    private var encoder: OrtSession? = null
    private var decoder: OrtSession? = null
    var bpe: ByteBpe? = null
        private set
    private var failed = false

    val loaded: Boolean get() = decoder != null

    /** Загрузить модель (один раз; после ошибки больше не пытаться). */
    fun load(): Boolean {
        if (decoder != null) return true
        if (failed) return false
        // Модель ещё не загружена мастером — не ошибка: попробовать снова, когда появится.
        if (!available()) return false
        val t0 = SystemClock.elapsedRealtime()
        return try {
            val e = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }
            val tokens = com.involta.voice.settings.ModelFiles.open(context, "sage/tokens.txt").bufferedReader().use { it.readLines() }
            val merges = com.involta.voice.settings.ModelFiles.open(context, "sage/merges.txt").bufferedReader().use { it.readLines() }
            bpe = ByteBpe(tokens, merges)
            encoder = e.createSession(asset("sage/encoder.int8.onnx"), opts)
            decoder = e.createSession(asset("sage/decoder.int8.onnx"), opts)
            env = e
            Log.i(TAG, "model loaded in ${SystemClock.elapsedRealtime() - t0} ms")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "model load failed", t)
            failed = true
            unload()
            false
        }
    }

    /** Файл модели (загрузка мастера или assets) — отображением в память (без копии в куче). */
    private fun asset(name: String): ByteBuffer = com.involta.voice.settings.ModelFiles.map(context, name)

    /** Все файлы модели на телефоне (загружены мастером или в APK). */
    fun available(): Boolean = FILES.all { com.involta.voice.settings.ModelFiles.has(context, it) }

    fun unload() {
        runCatching { encoder?.close() }
        runCatching { decoder?.close() }
        encoder = null
        decoder = null
        bpe = null
        if (decoder == null) Log.i(TAG, "model unloaded")
    }

    /**
     * Исправленный текст [text] (жадно, токен за токеном); [cancelled] — запрос устарел: бросить.
     * null — модели нет или отменено.
     */
    fun correct(text: String, cancelled: () -> Boolean): String? {
        if (!load()) return null
        val e = env ?: return null
        val enc = encoder ?: return null
        val dec = decoder ?: return null
        val tok = bpe ?: return null
        val ids = tok.encode(text)
        val n = ids.size.toLong()
        val maxSteps = (ids.size * 3 / 2 + 5).coerceAtMost(MAX_OUT)
        val inputIds = OnnxTensor.createTensor(e, java.nio.LongBuffer.wrap(LongArray(ids.size) { ids[it].toLong() }), longArrayOf(1, n))
        val mask = OnnxTensor.createTensor(e, java.nio.LongBuffer.wrap(LongArray(ids.size) { 1L }), longArrayOf(1, n))
        val opened = ArrayList<AutoCloseable>()
        opened += inputIds; opened += mask
        try {
            val encOut = enc.run(mapOf("input_ids" to inputIds, "attention_mask" to mask))
            opened += encOut
            val hidden = encOut.get(0) as OnnxTensor
            // Пустой кэш для первого шага.
            val empty = OnnxTensor.createTensor(e, ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder()).asFloatBuffer(), longArrayOf(1, HEADS, 0, HEAD_DIM))
            opened += empty
            val pastNames = dec.inputNames.filter { it.startsWith("past_key_values.") }
            val past = HashMap<String, OnnxTensor>()
            for (p in pastNames) past[p] = empty
            var previous: OrtSession.Result? = null
            var first: OrtSession.Result? = null
            var token = ByteBpe.PAD.toLong()
            val out = ArrayList<Int>()
            for (step in 0 until maxSteps) {
                if (cancelled()) return null
                val stepIds = OnnxTensor.createTensor(e, java.nio.LongBuffer.wrap(longArrayOf(token)), longArrayOf(1, 1))
                val branch = OnnxTensor.createTensor(e, booleanArrayOf(step > 0))
                val feed = HashMap<String, OnnxTensor>(past)
                feed["input_ids"] = stepIds
                feed["encoder_attention_mask"] = mask
                feed["encoder_hidden_states"] = hidden
                feed["use_cache_branch"] = branch
                val r = dec.run(feed)
                stepIds.close(); branch.close()
                val logits = (r.get("logits").get() as OnnxTensor).floatBuffer
                // Последняя позиция (шаг — один токен): argmax по словарю.
                val vocab = logits.remaining()
                var best = 0
                var bestV = Float.NEGATIVE_INFINITY
                for (i in 0 until vocab) { val v = logits.get(i); if (v > bestV) { bestV = v; best = i } }
                // Кэш: свой (decoder) — с каждого шага, кросс-внимание (encoder) — с первого.
                for ((name, value) in r) {
                    if (!name.startsWith("present.")) continue
                    val key = "past_key_values." + name.removePrefix("present.")
                    if (step > 0 && ".encoder." in name) continue
                    past[key] = value as OnnxTensor
                }
                if (step == 0) first = r else previous?.close()
                if (step > 0) previous = r
                if (best == ByteBpe.EOS) break
                out += best
                token = best.toLong()
            }
            previous?.close()
            first?.close()
            return tok.decode(out.toIntArray())
        } catch (t: Throwable) {
            Log.e(TAG, "inference failed (${text.length} chars)", t)
            return null
        } finally {
            opened.asReversed().forEach { runCatching { it.close() } }
        }
    }

    companion object {
        private const val TAG = "VoiceKbdSage"
        /** Файлы модели: assets/sage/ или загрузка мастера files/setup/sage/. */
        val FILES = listOf("sage/encoder.int8.onnx", "sage/decoder.int8.onnx", "sage/tokens.txt", "sage/merges.txt")
        /** Вход модели — не больше стольких токенов (с <LM>). */
        const val MAX_IN = 64
        private const val MAX_OUT = 100
        private const val HEADS = 6L
        private const val HEAD_DIM = 64L
    }
}
