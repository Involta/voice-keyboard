package com.involta.voice.ime

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.involta.voice.keys.Lang
import com.involta.voice.words.KeyRects
import com.involta.voice.words.Suggester
import com.involta.voice.words.Suggestions
import com.involta.voice.words.Touch
import com.involta.voice.words.WordContext
import com.involta.voice.words.WordDict
import java.util.concurrent.ConcurrentHashMap

/**
 * Подсказки и автокоррекция клавиатуры: словарь языка раскладки (assets/dict/main_ru.dict,
 * main_en_us.dict — отображается в память при первом показе клавиатуры на этом языке) и подбор
 * слов — в своём фоновом потоке, итог — на главном. Личные слова «Словаря» — через [userWords]
 * (общие для языков), выученное — через [learned] по языку.
 */
class WordHelper(
    private val context: Context,
    private val userWords: () -> Collection<String>,
    private val learned: (Lang) -> com.involta.voice.words.Learned? = { null },
) {
    private val thread = HandlerThread("words").apply { start() }
    private val worker = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val suggesters = ConcurrentHashMap<Lang, Suggester>()
    private val decoders = ConcurrentHashMap<Lang, com.involta.voice.words.SwipeDecoder>()
    private val opening: MutableSet<Lang> = ConcurrentHashMap.newKeySet()

    /** Язык раскладки: подсказки — по его словарю. Смена языка забывает последний итог. */
    @Volatile var lang: Lang = Lang.RU
        set(value) { if (field != value) { field = value; last = null } }

    private val suggester: Suggester? get() = suggesters[lang]
    /** Номер последнего запроса: устаревшие ответы не показываются. */
    @Volatile private var request = 0
    /** Номер последнего свайп-ввода: старые итоги не показываются. */
    @Volatile private var swipeRequest = 0
    /** Последний итог и для какого контекста он посчитан. */
    @Volatile var last: Triple<WordContext, List<Touch?>?, Suggestions>? = null
        private set

    /** Клавиши на экране (dp): по ним касания превращаются в списки букв. */
    @Volatile var keys: KeyRects = KeyRects.PHONE

    /** Открыть словарь текущего языка в фоне (один раз на язык). Время открытия — в лог. */
    fun open() {
        val l = lang
        if (suggesters.containsKey(l) || !opening.add(l)) return
        worker.post {
            val t0 = SystemClock.elapsedRealtime()
            try {
                // Словарь загружен мастером (files/setup) или лежит в APK; нет — откроется при следующем open().
                val buf = com.involta.voice.settings.ModelFiles.map(context, DICTS.getValue(l))
                // Клавиши — только своей раскладки (пока размер неизвестен — телефон пользователя).
                val own = { keys.takeIf { it.lang == l } ?: if (l == Lang.EN) KeyRects.PHONE_EN else KeyRects.PHONE }
                val dict = WordDict(buf)
                suggesters[l] = Suggester(dict, keys = own, learned = { learned(l) }, lang = l, userWords = userWords)
                decoders[l] = com.involta.voice.words.SwipeDecoder(dict)
                Log.i(TAG, "dict ${l.tag} opened in ${SystemClock.elapsedRealtime() - t0} ms")
            } catch (e: Exception) {
                Log.e(TAG, "dict ${l.tag} open failed", e)
            } finally {
                opening.remove(l)
            }
        }
    }

    /** Подобрать подсказки для [ctx] в фоне; [show] — на главном потоке, если запрос ещё последний. */
    fun suggest(ctx: WordContext, touches: List<Touch?>?, show: (Suggestions) -> Unit) {
        val id = ++request
        worker.removeCallbacksAndMessages(TOKEN)
        worker.postAtTime({
            // Словарь ещё открывается: слово не начато — частые слова, чтобы строка не была пустой.
            val s = suggester ?: run {
                if (ctx.typed.isEmpty()) main.post { if (id == request) show(Suggester.fallback(lang)) }
                return@postAtTime
            }
            val t0 = SystemClock.elapsedRealtime()
            val r = runCatching { s.suggest(ctx.typed, ctx.previous, touches) }.getOrDefault(Suggestions.None)
            val ms = SystemClock.elapsedRealtime() - t0
            if (ms > 80) Log.i(TAG, "suggest took $ms ms (${ctx.typed.length} letters)")
            last = Triple(ctx, touches, r)
            main.post { if (id == request) show(r) }
        }, TOKEN, SystemClock.uptimeMillis())
    }

    /** Подсказки для [ctx] сразу (для автокоррекции при пробеле): готовый итог или расчёт на месте. */
    fun now(ctx: WordContext, touches: List<Touch?>?): Suggestions? {
        last?.let { (c, t, r) -> if (c == ctx && t == touches) return r }
        val s = suggester ?: return null
        return runCatching { s.suggest(ctx.typed, ctx.previous, touches) }.getOrNull()
    }

    /**
     * Разбор слова для отладки (в фоне, итог — на главном): те же числа, что у подсказок.
     * null — словарь ещё открывается.
     */
    fun explain(ctx: WordContext, touches: List<Touch?>?, show: (com.involta.voice.words.Explanation?) -> Unit) {
        worker.post {
            val s = suggester
            val r = if (s == null) null else runCatching { s.explain(ctx.typed, ctx.previous, touches) }.getOrNull()
            main.post { show(r) }
        }
    }

    /**
     * Свайп-ввод: слова к пути [points] (dp от левого верхнего угла поля клавиш) на раскладке
     * [rects] языка [lang]. Считается в фоне, [show] — на главном, если запрос ещё последний.
     * Словарь ещё не открыт — пусто.
     */
    fun swipe(points: List<com.involta.voice.words.SwipePoint>, lang: Lang, rects: KeyRects, show: (List<com.involta.voice.words.SwipeDecoder.Match>?) -> Unit) {
        val id = ++swipeRequest
        if (!decoders.containsKey(lang)) open()
        val words = userWords()
        worker.post {
            // Словарь языка ещё открывается: подождать немного, а не терять свайп.
            var decoder = decoders[lang]
            var waited = 0
            while (decoder == null && opening.contains(lang) && waited < DICT_WAIT_MS) {
                Thread.sleep(20)
                waited += 20
                decoder = decoders[lang]
            }
            if (decoder == null) {
                main.post { if (id == swipeRequest) show(null) }
                return@post
            }
            val t0 = SystemClock.elapsedRealtime()
            val r = runCatching { decoder.decode(points, rects, words) }.getOrDefault(emptyList())
            val ms = SystemClock.elapsedRealtime() - t0
            if (ms > 80) Log.i(TAG, "swipe ${points.size} pts -> ${r.firstOrNull()?.word} (${r.size}) in $ms ms")
            main.post { if (id == swipeRequest) show(r) }
        }
    }

    /** Отменить показ ждущих ответов. */
    fun cancel() { ++request; ++swipeRequest; worker.removeCallbacksAndMessages(TOKEN) }

    fun close() { thread.quitSafely() }

    companion object {
        private const val TAG = "VoiceKbdWords"
        /** Словари подсказок в assets по языкам. */
        val DICTS = mapOf(Lang.RU to "dict/main_ru.dict", Lang.EN to "dict/main_en_us.dict")
        private val TOKEN = Any()
        /** Сколько ждать открытия словаря, если свайп пришёл сразу после показа клавиатуры, мс. */
        const val DICT_WAIT_MS = 400L
    }
}
