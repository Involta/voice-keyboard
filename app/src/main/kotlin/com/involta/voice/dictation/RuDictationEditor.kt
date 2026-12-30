package com.involta.voice.dictation

import androidx.compose.ui.res.stringResource
import com.involta.voice.edit.DrumCursor
import com.involta.voice.edit.WordGesture.Kind as GestureKind

import android.content.Context
import android.graphics.Typeface
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.MutableLongState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import android.widget.EditText
import com.involta.voice.R
import ru.voicelab.variants.DictationComposer
import java.io.File

/** Цвета редактора: светлая или тёмная схема по теме клавиатуры из настроек. */
internal object RuColors {
    var Background by mutableStateOf(Color(0xFFFFFFFF))
    var Text by mutableStateOf(Color(0xFF000000))
    var Tail by mutableStateOf(Color(0xFF9AA0A6))
    var Hint by mutableStateOf(Color(0xFFA0A4A8))
    var Button by mutableStateOf(Color(0xFFF1F2F4))
    var ButtonIcon by mutableStateOf(Color(0xFF1C1C1E))
    var Disabled by mutableStateOf(Color(0xFFC4C6C9))
    var Blue by mutableStateOf(Color(0xFF3390EC))
    var OnBlue by mutableStateOf(Color.White)
    val Red = Color(0xFFE53935)
    var Wave by mutableStateOf(Color(0xFF3390EC))

    /** Светлая схема окна редактора. */
    fun useLight() {
            Background = Color.White
            Text = Color(0xFF000000)
            Tail = Color(0xFF9AA0A6)
            Hint = Color(0xFFA0A4A8)
            Button = Color(0xFFF1F2F4)
            ButtonIcon = Color(0xFF1C1C1E)
            Disabled = Color(0xFFC4C6C9)
            Blue = Color(0xFF3390EC)
            OnBlue = Color.White
            Wave = Color(0xFF3390EC)
            dark = false
    }

    /**
     * Тёмная схема окна редактора. «Чёрная» — чёрный фон, как у клавиатуры с этой темой;
     * «Системная» ночью — тёмно-серый, как системная тёмная клавиатура.
     */
    fun useDark(system: Boolean = false) {
            Background = if (system) Color(0xFF14171D) else Color(0xFF000000)
            Text = Color(0xFFF2F3F5)
            Tail = Color(0xFF7C828C)
            Hint = Color(0xFF6C717A)
            Button = if (system) Color(0xFF2B2F37) else Color(0xFF1D1E21)
            ButtonIcon = Color(0xFFE8EAED)
            Disabled = Color(0xFF45474C)
            Blue = Color(0xFF4A9EF0)
            OnBlue = Color.White
            Wave = Color(0xFF4A9EF0)
            dark = true
    }

    /** Тёмная ли схема выставлена. */
    var dark by mutableStateOf(false)
        private set

    /** Схема по теме клавиатуры из настроек. */
    fun applyKeyboardTheme(context: Context) {
        val theme = com.involta.voice.settings.KeyboardPrefs(context).theme
        if (theme.isDark(context)) useDark(system = theme == com.involta.voice.settings.ThemeChoice.SYSTEM) else useLight()
    }
}

/** Шрифт экрана диктовки — Involta Volki ([com.involta.voice.Volki]), как во всём приложении. */
internal object RuFonts {
    @Volatile private var app: Context? = null

    fun init(context: Context) { app = context.applicationContext }

    // Системного шрифта нет и здесь: init — в конструкторе RuDictationEditor, до первой отрисовки.
    val typeface: Typeface
        get() = com.involta.voice.Volki.typeface(checkNotNull(app) { "RuFonts.init" })
    val family: FontFamily
        get() = com.involta.voice.Volki.family(checkNotNull(app) { "RuFonts.init" })
}

/** Состояние русской диктовки между открытиями окна: модель и черновик, который не удалось вставить. */
class RuDictationState private constructor(context: Context) {
    val engine = RuEngine(context)

    /** Варианты для барабана: личные исправления (на телефоне), термины. */
    val variants = ru.voicelab.variants.VariantEngine(
        { RuEngineConfig.terms(context) },
        ru.voicelab.variants.PersonalCorrections(PrefsCorrectionStore(context))
    )

    /** Личный список hotwords: исправление подтверждено 2 раза → слово в списке (до 200). */
    val learned = ru.voicelab.variants.LearnedHotwords(PrefsCorrectionStore(context, "voicelab_hotwords"))

    private val appContext = context.applicationContext

    /**
     * Слова личного словаря Android (UserDictionary, «Личный словарь» в настройках системы).
     * Читать его может только выбранная клавиатура; нет доступа — пусто. Только чтение.
     */
    fun systemWords(): List<String> = runCatching {
        appContext.contentResolver.query(
            android.provider.UserDictionary.Words.CONTENT_URI,
            arrayOf(android.provider.UserDictionary.Words.WORD), null, null, null
        )?.use { c ->
            val out = ArrayList<String>(c.count)
            while (c.moveToNext()) c.getString(0)?.trim()?.takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) }?.let(out::add)
            out
        }.orEmpty()
    }.getOrDefault(emptyList())

    /** Последний прочитанный личный словарь Android (для подсказок клавиатуры, без запроса на каждую букву). */
    @Volatile var systemCache: List<String> = emptyList()
        private set

    /** Перечитать личный словарь Android (не на главном потоке). */
    fun refreshSystemWords(): List<String> = systemWords().also { systemCache = it }

    /** Все слова «Словаря»: встроенные, выученные, ручные и системные, без исключённых. */
    fun allWords(system: List<String> = systemCache): List<String> = learned.all(RuEngineConfig.terms(appContext).hotwords, system)

    /** Формы слов для барабана (словарь форм); null — ещё грузится или не открылся. */
    @Volatile var endings: com.involta.voice.morph.Endings? = null
        private set
    @Volatile private var endingsLoading = false

    /** Загрузить словарь форм в фоне (один раз). */
    fun loadEndings() {
        if (endings != null || endingsLoading) return
        endingsLoading = true
        Thread({
            endings = RuMorphLoader.load(appContext)
            endingsLoading = false
        }, "morph").start()
    }

    init {
        // Hotwords движка: весь «Словарь» (встроенные, выученные, ручные, системные), без исключённых.
        engine.hotwordsProvider = { allWords(refreshSystemWords()) }
    }

    fun close() {
        engine.close()
        synchronized(Companion) { if (shared === this) shared = null }
    }

    companion object {
        @Volatile private var shared: RuDictationState? = null

        /** Состояние, если уже создано (без создания). */
        fun peek(): RuDictationState? = shared

        /** Одно состояние на процесс: клавиатура и окно редактора (Activity) делят модель и словари. */
        fun get(context: Context): RuDictationState = shared ?: synchronized(this) {
            shared ?: RuDictationState(context.applicationContext).also { shared = it }
        }
    }
}

/**
 * Где живёт редактор: окно внутри клавиатуры ([RuDictationWindow], старый вариант за флагом)
 * или отдельная полноэкранная Activity ([RuEditorActivity]).
 */
interface RuEditorHost {
    val context: Context
    val scope: kotlinx.coroutines.CoroutineScope
    /** Отдельное окно приложения: у поля свой фокус окна и обычная клавиатура. */
    val isActivity: Boolean
    /** Запросить доступ к микрофону; итог — в [onResult] (true — разрешён). */
    fun requestMic(onResult: (Boolean) -> Unit)
    /** Итог запроса, сделанного до открытия редактора (только клавиатура). */
    fun takeMicResult(): RuMicPermission.Result?
    /** Доступа нет: диалог «Нет доступа к микрофону…». */
    fun onMicDenied()
    /** Ввод клавиатуры — в поле черновика. false — не удалось. */
    fun attachInput(editText: EditText): Boolean
    fun detachInput()
    fun setKeyboardVisible(editText: EditText, visible: Boolean)
    /** «Далее»: вставить один раз. false — поле сменилось, текст не вставлен. [send] — отправить поле после вставки. */
    fun deliver(text: String, send: Boolean = false): Boolean
    /** Тип исходного поля (EditorInfo.inputType): почта/ссылка правятся по-особому. */
    val targetInputType: Int get() = 0
    /** Закрыть редактор (без вставки или после неё). */
    fun closeEditor()
    /** Окно редактора на экране (для «Музыка на паузу»: фокус дают приложению на переднем плане). */
    val shown: Boolean get() = true
}

/** Вставка черновика в поле ровно один раз, с пробелом перед ним при необходимости; [onInsert] — что вставляется, до вставки. */
fun commitDraftText(ic: android.view.inputmethod.InputConnection, text: String, onInsert: (String) -> Unit = {}): Boolean {
    ic.beginBatchEdit()
    ic.finishComposingText()
    val before = ic.getTextBeforeCursor(1, 0)
    val needSpace = !before.isNullOrEmpty() && !before.last().isWhitespace() &&
            text.first().let { it.isLetterOrDigit() || it == '«' || it == '(' || it == '"' }
    val whole = if (needSpace) " $text" else text
    onInsert(whole)
    val ok = ic.commitText(whole, 1)
    ic.endBatchEdit()
    return ok
}

private enum class Phase { Recording, Finishing, Editing }

/** Шрифт текста диктовки: в начале и после одного уменьшения (текст занял половину поля), sp. */
/** Кандидатов в барабане не больше (ТЗ: 3–5): лучшие варианты, затем формы слова. */
private const val MAX_DRUM_CANDIDATES = 5

/** Край экрана для хода барабана, dp: ближе к краю палец не обязан доходить. */
private const val DRUM_EDGE_DP = 48f

private const val BIG_TEXT_SP = com.involta.voice.edit.FitText.MAX_SP

/** Полупериод мигания курсора после «Стоп», мс. */
private const val CURSOR_BLINK_MS = 500L

/**
 * Полноэкранный редактор диктовки (макет «как полноэкранный редактор Telegram»): во время записи
 * текст идёт в черновик (окончательная часть чёрная, хвост серый), вместо клавиатуры — волна;
 * после «Стоп» внизу клавиатура, и ввод идёт в черновик. «Далее» вставляет черновик в
 * исходное поле один раз (commitText), сообщение не отправляется.
 */
class RuDictationEditor(
    private val host: RuEditorHost,
    private val state: RuDictationState,
) : RuDictationListener {
    private val context = host.context

    init { RuFonts.init(context) }

    private val phase = mutableStateOf(Phase.Recording)
    private val loading = mutableStateOf(false)
    /** ↵ нажат, перенос ждёт, пока распознается сказанное до нажатия: кнопка подсвечена. */
    private val breakWaiting = mutableStateOf(false)
    private val levels = mutableStateListOf<Float>()
    private val prefs = com.involta.voice.settings.KeyboardPrefs(context)
    private val noiseMeter = ru.voicelab.variants.NoiseMeter()
    private val noiseHint = mutableStateOf<ru.voicelab.variants.NoiseMeter.Hint?>(null)
    /** «Отправить» + пауза сработали: после итога вставить текст и отправить поле. */
    private var autoSend = false
    /** «Далее» (или автоотправка) просит после вставки отправить поле. */
    private var sendOnInsert = false
    /** Последний промежуточный текст модели: по нему живьём подставляются сниппеты. */
    private var lastPartial: RuDraftText? = null
    /** После последней речи уже прошла пауза: последняя фраза считается законченной. */
    private var liveTailClosed = false
    /** Последний показанный сниппет (диапазон кодовой фразы в тексте диктовки) — его можно отменить. */
    private class ActiveSnippet(val sourceStart: Int, val sourceEnd: Int)
    private var activeSnippet: ActiveSnippet? = null
    /** Где этот сниппет показан в поле (для тапа по выделенному). */
    private var activeSnippetOut: IntRange? = null
    /** Вхождения, отменённые жестом: остаются кодовой фразой и в живом тексте, и в итоге. */
    private val suppressedSnippets = mutableListOf<IntRange>()

    /** Сниппет в тексте редактора: диапазон [start, end) и исходная кодовая фраза. */
    private class EditSnippet(var start: Int, var end: Int, val code: String)
    private var editSnippets = mutableListOf<EditSnippet>()
    private var nextEditSnippets: List<EditSnippet> = emptyList()

    /** Правка текста в редакторе: сдвигаем/растягиваем диапазоны сниппетов, не даём им устареть. */
    private fun adjustEditSnippets(start: Int, before: Int, count: Int) {
        if (editSnippets.isEmpty()) return
        val delta = count - before
        val changeEnd = start + before
        val it = editSnippets.iterator()
        while (it.hasNext()) {
            val sn = it.next()
            when {
                changeEnd <= sn.start -> { sn.start += delta; sn.end += delta }
                start >= sn.end -> {}
                else -> {
                    val p = (start - sn.start).coerceAtLeast(0)
                    val q = (sn.end - changeEnd).coerceAtLeast(0)
                    val newStart = minOf(sn.start, start)
                    val newEnd = newStart + p + count + q
                    if (newEnd <= newStart) it.remove() else { sn.start = newStart; sn.end = newEnd }
                }
            }
        }
    }
    @Volatile private var lastLevelNanos = 0L
    private val error = mutableStateOf<String?>(null)
    // Дозапись: текст до и после курсора, между ними — новая диктовка.
    private var prefix = ""
    private var suffix = ""
    private val keyboardVisible = mutableStateOf(false)
    private val elapsedMs = mutableLongStateOf(0)
    private val empty = mutableStateOf(true)

    /** Отмена свайпами по клавиатуре: перед ней — завершить «Заменить» и снять счёт отменяемого исправления. */
    private val draftUndo = DraftUndo({ phase.value != Phase.Editing }) { undo ->
        closeDrum()
        finishPendingReplace()
        if (undo) onUndoCorrection()
    }.also { DraftUndo.current = it }
    /** Правка идёт от клавиатуры (InputConnection): в журнал её записала она сама. */
    private var fromKeyboard = 0
    private inline fun <T> keyboardEdit(edit: () -> T): T {
        fromKeyboard++
        try { return edit() } finally { fromKeyboard-- }
    }
    /** Что стояло на месте правки. */
    private var replacedText: String? = null
    /** Текст до правки не с клавиатуры. */
    private var textBefore: String? = null
    /** Черновик до записи: вся диктовка — один шаг отмены. */
    private var draftBefore = ""
    private var applyingText = false
    private var inputOverridden = false
    private var inserted = false
    private var discarded = false
    private var insertAfterFinal = false

    /** Поле редактора: после переноса строки клавиатура не ставит заглавную (в начале поля и после точки — как обычно). */
    private val editText: EditText = object : EditText(context) {
        override fun performLongClick(): Boolean {
            fieldLongPressed = true
            return super.performLongClick()
        }

        // Курсор переехал или поле прокрутилось за ним: строка с курсором — целиком.
        override fun bringPointIntoView(offset: Int): Boolean {
            val moved = super.bringPointIntoView(offset)
            keepCursorLine()
            return moved
        }

        override fun onCreateInputConnection(outAttrs: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection? {
            val ic = super.onCreateInputConnection(outAttrs) ?: return null
            // Метка поля окна редактора: клавиатура не вставляет в него текст «Далее» и не берёт его
            // исходным полем (тестовое поле приложения — тот же пакет, сборка 302).
            val mark = ru.voicelab.variants.PendingInsert.EDITOR_MARK
            outAttrs.privateImeOptions = outAttrs.privateImeOptions?.takeIf { it.isNotEmpty() }?.let { "$it,$mark" } ?: mark
            return object : android.view.inputmethod.InputConnectionWrapper(ic, true) {
                // Точка двойным пробелом во время записи: клавиатура стирает пробел и пишет «. ».
                // Здесь пробел — метка по моменту нажатия, а слово перед ним ещё распознаётся;
                // стирание закрепило бы текст не там. Вместо этого второй пробел идёт в
                // DictationComposer как есть, и тот ставит точку в метку первого.
                private var batch = 0
                private var spaceErase = false
                override fun beginBatchEdit(): Boolean { batch++; return super.beginBatchEdit() }
                override fun endBatchEdit(): Boolean {
                    if (batch > 0) batch--
                    if (batch == 0 && spaceErase) { spaceErase = false; keyboardEdit { super.deleteSurroundingText(1, 0) } }
                    return super.endBatchEdit()
                }
                override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                    if (batch > 0 && beforeLength == 1 && afterLength == 0 && phase.value == Phase.Recording &&
                        getTextBeforeCursor(1, 0)?.toString() == " " && getSelectedText(0).isNullOrEmpty()) {
                        spaceErase = true
                        return true
                    }
                    return keyboardEdit { super.deleteSurroundingText(beforeLength, afterLength) }
                }
                override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                    if (spaceErase && text?.toString() == ". ") {
                        spaceErase = false
                        return keyboardEdit { super.commitText(" ", newCursorPosition) }
                    }
                    if (spaceErase) { spaceErase = false; keyboardEdit { super.deleteSurroundingText(1, 0) } }
                    return keyboardEdit { super.commitText(text, newCursorPosition) }
                }
                override fun getCursorCapsMode(reqModes: Int): Int {
                    val mode = super.getCursorCapsMode(reqModes)
                    if (mode == 0) return 0
                    val before = getTextBeforeCursor(64, 0)?.trimEnd(' ', '\t') ?: return mode
                    return if (before.endsWith('\n')) 0 else mode
                }
            }
        }
    }.apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        background = null
        setPadding(0, 0, 0, 0)
        gravity = Gravity.TOP or Gravity.START
        typeface = RuFonts.typeface
        setTextSize(TypedValue.COMPLEX_UNIT_SP, BIG_TEXT_SP)
        setLineSpacing(0f, 1.15f)
        setTextColor(RuColors.Text.toArgbInt())
        setHintTextColor(RuColors.Hint.toArgbInt())
        highlightColor = RuColors.Blue.copy(alpha = 0.35f).toArgbInt()
        hint = context.getString(R.string.dictation_speak)
        isVerticalScrollBarEnabled = true
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                replacedText = if (!applyingText) s?.subSequence(start, start + count)?.toString() else null
                textBefore = if (!applyingText && fromKeyboard == 0 && phase.value == Phase.Editing) s?.toString() else null
            }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                // Клавиатура только подсветила слово (подсказка ✦): текст тот же — не правка.
                if (replacedText != null && replacedText == s?.subSequence(start, start + count)?.toString()) return
                if (!applyingText && phase.value == Phase.Editing) adjustEditSnippets(start, before, count)
                if (!applyingText && phase.value == Phase.Recording) typedWhileRecording(s?.toString().orEmpty(), start, before, count)
            }
            override fun afterTextChanged(s: Editable?) {
                empty.value = s.isNullOrEmpty()
                editText.post { fitTextSize() }
                restartCursorBlink()
                // Меню «Вставить» и «Вырезать», внешняя клавиатура — тоже отменяются.
                textBefore?.let { recordChange(it, s.toString(), selectionEnd) }
                textBefore = null
            }
        })
        // Поле измерено или сменило высоту (клавиатура) — подогнать по настоящей высоте;
        // строка с курсором — снова целиком.
        addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) post { fitTextSize(); keepCursorLine() }
        }
        setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_UP) restartCursorBlink()
            onDraftTouch(ev)
        }
    }

    /**
     * Строка с курсором видна целиком, и верхняя видимая строка не обрезана: прокрутка — по верху
     * строки (если так курсор не уходит вниз; иначе — по верху следующей строки). Только в альбомной
     * (поле там низкое); портрет — как было.
     */
    private fun keepCursorLine() {
        if (context.resources.configuration.orientation != android.content.res.Configuration.ORIENTATION_LANDSCAPE) return
        if (flinging()) return
        val t = editText
        val l = t.layout ?: return
        val sel = t.selectionEnd
        if (sel < 0) return
        val area = t.height - t.totalPaddingTop - t.totalPaddingBottom
        if (area <= 0) return
        val line = l.getLineForOffset(sel)
        val top = l.getLineTop(line)
        val bottom = l.getLineBottom(line)
        var y = t.scrollY
        if (bottom - y > area) y = bottom - area
        if (top < y) y = top
        val first = l.getLineForVertical(y.coerceAtLeast(0))
        val firstTop = l.getLineTop(first)
        if (firstTop < y) y = if (bottom - firstTop <= area) firstTop else minOf(l.getLineTop(first + 1), top)
        y = y.coerceAtLeast(0)
        if (y != t.scrollY) t.scrollTo(t.scrollX, y)
    }

    // ---- размер шрифта ----
    // Диктовка начинается с 24 sp; размер — самый крупный до 18 sp, при котором весь текст
    // помещается в видимую часть поля (FitText). Уменьшается плавно, по 1 sp; в этом окне
    // редактора обратно не растёт; не влезает и при 18 — прокрутка.
    private var textSp = BIG_TEXT_SP
    private var textAnim: android.animation.ValueAnimator? = null

    /** Помещается ли текст при [sp]: раскладка строится заранее, поле не перерисовывается. */
    private fun fitsAt(sp: Float, text: CharSequence, width: Int, area: Int): Boolean {
        val paint = android.text.TextPaint(editText.paint)
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
        val layout = android.text.StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setLineSpacing(editText.lineSpacingExtra, editText.lineSpacingMultiplier)
            .setIncludePad(editText.includeFontPadding)
            .build()
        return layout.height <= area
    }

    private fun fitTextSize() {
        // Только во время записи: на паузе открывается клавиатура, поле становится ниже —
        // размер при этом заморожен (как и при вводе, правках и барабане).
        if (phase.value != Phase.Recording) return
        if (textAnim?.isRunning == true) return
        val layout = editText.layout ?: return
        // Поле ещё не измерено — ждём настоящей высоты.
        val area = editText.height - editText.compoundPaddingTop - editText.compoundPaddingBottom
        val width = editText.width - editText.compoundPaddingLeft - editText.compoundPaddingRight
        if (area <= 0 || width <= 0) return
        // Помещается при текущем размере — ничего не меняем (обратно не растёт).
        if (layout.height <= area || textSp <= com.involta.voice.edit.FitText.MIN_SP) return
        val text = editText.text?.toString() ?: return
        val target = com.involta.voice.edit.FitText.size(textSp, recording = true) { fitsAt(it, text, width, area) }
        if (target >= textSp) return
        val from = textSp
        textSp = target
        textAnim = android.animation.ValueAnimator.ofFloat(from, target).apply {
            duration = (120L * (from - target).toLong()).coerceIn(150L, 400L)
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                // За время анимации текст мог прибавиться — проверить ещё раз.
                override fun onAnimationEnd(animation: android.animation.Animator) { editText.post { fitTextSize() } }
            })
            start()
        }
    }

    // ---- курсор ----
    // У окна IME нет фокуса окна, поэтому стандартное мигание EditText не работает. Своё:
    // во время записи курсор виден постоянно (не мигает) в конце текста — там, где появится
    // следующее слово; после «Стоп» мигает раз в 500 мс; касание, ввод и перемещение курсора
    // показывают его сразу и начинают отсчёт заново. В Activity поле мигает само: при записи
    // курсор показывается заново чаще полупериода, чтобы не гас.
    private val cursorHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var cursorOn = true
    private var cursorRunning = false
    private val cursorTick = object : Runnable {
        override fun run() {
            if (phase.value == Phase.Editing) {
                if (host.isActivity) {
                    if (!editText.isCursorVisible) editText.isCursorVisible = true
                } else {
                    cursorOn = !cursorOn
                    editText.isCursorVisible = cursorOn
                }
            } else {
                showCursorNow()
            }
            cursorHandler.postDelayed(this, if (phase.value != Phase.Editing) CURSOR_BLINK_MS / 2 else CURSOR_BLINK_MS)
        }
    }

    /** setCursorVisible(true) заново отсчитывает время показа у EditText — курсор рисуется видимым. */
    private fun showCursorNow() {
        cursorOn = true
        editText.isCursorVisible = false
        editText.isCursorVisible = true
    }

    private fun restartCursorBlink() {
        if (!cursorRunning) return
        cursorHandler.removeCallbacks(cursorTick)
        showCursorNow()
        cursorHandler.postDelayed(cursorTick, CURSOR_BLINK_MS)
    }

    private fun startCursorBlink() {
        cursorRunning = true
        restartCursorBlink()
    }

    private fun stopCursorBlink() {
        cursorRunning = false
        cursorHandler.removeCallbacks(cursorTick)
    }

    // ---- барабан ----

    private val drum = mutableStateOf<DrumState?>(null)
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    /** Касание текста мимо слов на паузе: тап, прокрутка (её ведёт EditText), остановка инерции. */
    private val touchKind = com.involta.voice.edit.TouchKind(touchSlop.toFloat())
    /** Касание слова, выделения или полосы прокрутки: тап, барабан, диапазон, прокрутка полосой. */
    private val wordGesture = com.involta.voice.edit.WordGesture(
        com.involta.voice.edit.WordGesture.NEUTRAL_DP * context.resources.displayMetrics.density)

    // Инерционная прокрутка текста после сдвига пальцем (у EditText своей нет).
    private val flinger = android.widget.OverScroller(context)
    private var velocity: android.view.VelocityTracker? = null
    private val minFling = android.view.ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val maxFling = android.view.ViewConfiguration.get(context).scaledMaximumFlingVelocity
    /** Касание остановило инерцию: жест наш, EditText его не получает, текст двигаем сами. */
    private var catching = false
    private var catchY = 0f
    private val flingStep = object : Runnable {
        override fun run() {
            if (!flinger.computeScrollOffset()) return
            editText.scrollTo(editText.scrollX, flinger.currY)
            editText.postOnAnimation(this)
        }
    }

    private fun maxScrollY(): Int {
        val layout = editText.layout ?: return 0
        return (layout.height + editText.totalPaddingTop + editText.totalPaddingBottom - editText.height).coerceAtLeast(0)
    }

    private fun flinging() = !flinger.isFinished

    private fun stopFling() {
        flinger.forceFinished(true)
        editText.removeCallbacks(flingStep)
    }

    private fun startFling(vy: Float) {
        if (kotlin.math.abs(vy) < minFling) return
        val max = maxScrollY()
        if (max <= 0) return
        flinger.fling(0, editText.scrollY, 0, -vy.toInt(), 0, 0, 0, max)
        editText.postOnAnimation(flingStep)
    }

    private fun trackVelocity(ev: MotionEvent) {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) { velocity?.recycle(); velocity = android.view.VelocityTracker.obtain() }
        velocity?.addMovement(ev)
    }

    /** Скорость по вертикали в конце жеста; трекер освобождается. */
    private fun releaseVelocity(): Float {
        val v = velocity ?: return 0f
        v.computeCurrentVelocity(1000, maxFling.toFloat())
        val vy = v.yVelocity
        v.recycle(); velocity = null
        return vy
    }


    /** Позиция вставки диктовки: во время записи курсор стоит здесь, тапы его не двигают. */
    private var liveCursor = 0
    private var scrollY0 = 0f
    /** Жесты вместо кнопок ⌫ и ↵ (настройка; читается при открытии редактора). */
    private val gestures = com.involta.voice.settings.KeyboardPrefs(context).dictationGestures
    private var swipeX0 = 0f
    private var swipeY0 = 0f

    /** Запись: касание текст только прокручивает, курсор и выделение не меняются. */
    private fun onRecordingTouch(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { scrollY0 = ev.y; swipeX0 = ev.x; swipeY0 = ev.y }
            MotionEvent.ACTION_UP -> if (phase.value == Phase.Recording) {
                val dx = ev.x - swipeX0
                val dy = ev.y - swipeY0
                val min = 56f * context.resources.displayMetrics.density
                val swipe = com.involta.voice.keys.Swipe.of(dx, dy, min)
                // Обратное шифрование: тап по подсвеченному сниппету или свайп вправо по тексту.
                if (activeSnippet != null) {
                    val tap = kotlin.math.abs(dx) <= touchSlop && kotlin.math.abs(dy) <= touchSlop
                    val offset = if (tap) editText.getOffsetForPosition(ev.x, ev.y) else -1
                    if ((tap && activeSnippetOut?.contains(offset) == true) ||
                        swipe == com.involta.voice.keys.Swipe.RIGHT) {
                        undoLastSnippet()
                        return true
                    }
                }
                if (gestures) {
                    // Свайп влево — как ⌫, вниз — как ↵.
                    when (swipe) {
                        com.involta.voice.keys.Swipe.LEFT -> eraseWord()
                        com.involta.voice.keys.Swipe.DOWN -> newLine()
                        // Вправо здесь жеста нет (вправо по клавишам — окно отладки).
                        com.involta.voice.keys.Swipe.RIGHT, com.involta.voice.keys.Swipe.NONE -> {}
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                // С жестами палец вниз — перенос строки, текст им не прокручивается.
                if (gestures && ev.y > scrollY0) { scrollY0 = ev.y; return true }
                val layout = editText.layout
                if (layout != null) {
                    val max = (layout.height + editText.totalPaddingTop + editText.totalPaddingBottom - editText.height).coerceAtLeast(0)
                    val y = (editText.scrollY + (scrollY0 - ev.y).toInt()).coerceIn(0, max)
                    editText.scrollTo(editText.scrollX, y)
                }
                scrollY0 = ev.y
            }
        }
        return true
    }

    /** Жест начат на слове, выделении или полосе прокрутки: ведём его сами до отпускания. */
    private var wordTouch = false
    /** Слова под жестом: [touchFrom, touchTo] (на выделении — все его слова), [touchWord] — под пальцем. */
    private var touchFrom = -1
    private var touchTo = -1
    private var touchWord = -1
    private var touchSpans: List<WordSpan> = emptyList()
    private var barScrollY0 = 0
    private var drumLastSel = -1

    /**
     * Касание текста мимо слов (рядом со словом, после конца строки, в пустом месте): тап и ход
     * пальцем вбок ведём сами — курсор ставим и двигаем мы, системный перенос курсора EditText
     * (со своей ручкой и вторым курсором) не включается. Вертикаль (прокрутка) и удержание
     * (меню «Вставить») — у EditText, как раньше.
     */
    private var textTouch = false
    /** Курсор едет за пальцем (касание мимо слов, ход вбок). */
    private var cursorDrag = false
    /** EditText отработал долгое нажатие за это касание (меню, выделение) — отпускание его. */
    private var fieldLongPressed = false
    private val textGesture = com.involta.voice.edit.WordGesture(touchSlop * 0.75f)

    /** Жест у EditText забираем: отменить у него касание (без отпускания: курсор он не ставит). */
    private fun cancelField(ev: MotionEvent) {
        val c = MotionEvent.obtain(ev)
        c.action = MotionEvent.ACTION_CANCEL
        editText.onTouchEvent(c)
        c.recycle()
    }

    /** Позиция курсора под пальцем: строка по высоте, ближайшая граница знаков ([com.involta.voice.edit.CursorHit]). */
    private fun cursorAt(x: Float, y: Float): Int {
        val layout = editText.layout ?: return -1
        val text = editText.text ?: return -1
        if (layout.lineCount == 0) return 0
        val hit = com.involta.voice.edit.CursorHit
        val line = hit.line((0 until layout.lineCount).map { layout.getLineBottom(it).toFloat() },
            y - editText.totalPaddingTop + editText.scrollY)
        val start = layout.getLineStart(line)
        val end = hit.lineEnd(text, start, layout.getLineEnd(line), line == layout.lineCount - 1)
        val xs = (start..end).map { layout.getPrimaryHorizontal(it) }
        return hit.offset(start, xs, x - editText.totalPaddingLeft + editText.scrollX)
    }

    private fun onCursorDrag(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> cursorAt(ev.x, ev.y).let { if (it >= 0) placeCursor(it) }
            MotionEvent.ACTION_UP -> {
                cursorDrag = false
                textTouch = false
                velocity?.recycle(); velocity = null
                cursorAt(ev.x, ev.y).let { if (it >= 0) placeCursor(it) }
                if (needKeyboard()) setKeyboardVisible(true)
            }
            MotionEvent.ACTION_CANCEL -> {
                cursorDrag = false
                textTouch = false
                velocity?.recycle(); velocity = null
            }
        }
        return true
    }

    private fun onDraftTouch(ev: MotionEvent): Boolean {
        if (phase.value != Phase.Editing) return onRecordingTouch(ev)
        if (wordTouch) return onWordTouch(ev)
        if (cursorDrag) return onCursorDrag(ev)
        trackVelocity(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val wasFlinging = flinging()
                stopFling()
                touchKind.down(ev.x, ev.y, ev.eventTime, wasFlinging)
                catching = wasFlinging
                catchY = ev.y
                finishPendingReplace()
                if (!wasFlinging && startWordTouch(ev)) {
                    velocity?.recycle(); velocity = null
                    return true
                }
                // Мимо слов: тап и ход вбок — наши; прокрутку и удержание пока видит и EditText.
                textTouch = !wasFlinging
                fieldLongPressed = false
                if (textTouch) textGesture.down(ev.x, ev.y, com.involta.voice.edit.WordGesture.Target.TEXT)
                // Касание во время инерции только останавливает её; жест забираем себе.
                // Иначе касание идёт в EditText: прокрутка, курсор, удержание — как у обычного поля.
                return catching
            }
            MotionEvent.ACTION_MOVE -> {
                if (textTouch && !fieldLongPressed && textGesture.move(ev.x, ev.y) == GestureKind.CURSOR) {
                    // Ход вбок — курсор за пальцем; у EditText касание отменяем, пока он не начал свой перенос.
                    cancelField(ev)
                    cursorDrag = true
                    editText.parent?.requestDisallowInterceptTouchEvent(true)
                    return onCursorDrag(ev)
                }
                touchKind.move(ev.x, ev.y)
                if (catching) {
                    // Остановили инерцию и повели дальше — двигаем текст сами.
                    val y = (editText.scrollY + (catchY - ev.y).toInt()).coerceIn(0, maxScrollY())
                    editText.scrollTo(editText.scrollX, y)
                    catchY = ev.y
                }
                return catching
            }
            MotionEvent.ACTION_UP -> {
                val vy = releaseVelocity()
                val ours = catching
                catching = false
                when (touchKind.up(ev.x, ev.y, ev.eventTime)) {
                    com.involta.voice.edit.TouchKind.Kind.SCROLL -> startFling(vy)
                    com.involta.voice.edit.TouchKind.Kind.STOP_FLING -> if (touchKind.scrolling) startFling(vy)
                    com.involta.voice.edit.TouchKind.Kind.HOLD, com.involta.voice.edit.TouchKind.Kind.TAP -> {
                        // Тап мимо слова (и удержание, на которое EditText не ответил) — курсор ставим
                        // сами: в точку касания, без системной ручки. Клавиатура — поверх нижней части.
                        val tap = textTouch && !fieldLongPressed && textGesture.up(ev.x, ev.y).let { it == GestureKind.TAP || it == GestureKind.NONE }
                        textTouch = false
                        if (tap) {
                            cancelField(ev)
                            cursorAt(ev.x, ev.y).let { if (it >= 0) placeCursor(it) }
                            if (needKeyboard()) setKeyboardVisible(true)
                            return true
                        }
                        if (needKeyboard()) setKeyboardVisible(true)
                    }
                }
                textTouch = false
                return ours
            }
            MotionEvent.ACTION_CANCEL -> {
                velocity?.recycle(); velocity = null
                textTouch = false
                val ours = catching
                catching = false
                return ours
            }
        }
        return catching
    }

    /**
     * Касание слова, выделения или полосы прокрутки справа (ТЗ II/02). Жест наш с касания: EditText
     * его не получает. Вид решает [com.involta.voice.edit.WordGesture] на выходе из нейтральной зоны:
     * тап — курсор в точку касания; вертикаль — барабан за пальцем, отпускание применяет строку на
     * месте слова; горизонталь/диагональ — выделение со снапом к словам, ввод заменяет выделение.
     */
    private fun startWordTouch(ev: MotionEvent): Boolean {
        val dens = context.resources.displayMetrics.density
        val bar = ev.x >= editText.width - com.involta.voice.edit.WordGesture.SCROLLBAR_DP * dens && maxScrollY() > 0
        val target = if (bar) com.involta.voice.edit.WordGesture.Target.SCROLLBAR else {
            val word = wordAt(ev.x, ev.y)
            if (word < 0) return false
            val text = editText.text ?: return false
            val spans = findWords(text)
            val selFrom = minOf(editText.selectionStart, editText.selectionEnd)
            val selTo = maxOf(editText.selectionStart, editText.selectionEnd)
            touchSpans = spans
            touchWord = word
            touchFrom = word
            touchTo = word
            // Касание по выделению — барабан для всего выделения.
            if (selFrom < selTo && spans[word].start >= selFrom && spans[word].end <= selTo) {
                val inside = spans.indices.filter { spans[it].start >= selFrom && spans[it].end <= selTo }
                touchFrom = inside.first()
                touchTo = inside.last()
            }
            com.involta.voice.edit.WordGesture.Target.WORD
        }
        wordGesture.down(ev.x, ev.y, target)
        wordTouch = true
        barScrollY0 = editText.scrollY
        editText.parent?.requestDisallowInterceptTouchEvent(true)
        return true
    }

    private fun onWordTouch(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> when (wordGesture.move(ev.x, ev.y)) {
                GestureKind.DRUM -> {
                    if (drum.value == null) openDrum(ev.rawY)
                    dragDrum(ev.y)
                }
                GestureKind.RANGE -> selectRange(ev.x, ev.y)
                GestureKind.SCROLL -> scrollByBar(ev.y)
                // CURSOR и FIELD — только у касания мимо слов (textGesture).
                GestureKind.NONE, GestureKind.TAP, GestureKind.CURSOR, GestureKind.FIELD -> {}
            }
            MotionEvent.ACTION_UP -> {
                wordTouch = false
                when (wordGesture.up(ev.x, ev.y)) {
                    GestureKind.TAP -> tapAt(ev.x, ev.y)
                    // Барабан не успел показаться (жест решился на самом отпускании) — ничего не применяем.
                    GestureKind.DRUM -> if (drum.value != null) { dragDrum(ev.y); releaseDrum() }
                    GestureKind.RANGE -> { selectRange(ev.x, ev.y); rangeSelected() }
                    GestureKind.SCROLL, GestureKind.NONE, GestureKind.CURSOR, GestureKind.FIELD -> {}
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                wordTouch = false
                wordGesture.up(ev.x, ev.y)
                closeDrum()
            }
        }
        return true
    }

    /** Короткий тап по слову: курсор в точку касания, клавиатура поверх нижней части. */
    private fun tapAt(x: Float, y: Float) {
        placeCursor(editText.getOffsetForPosition(x, y))
        if (needKeyboard()) setKeyboardVisible(true)
    }

    /** Полоса справа: ход пальца по высоте поля — ход по всей длине текста. */
    private fun scrollByBar(y: Float) {
        val layout = editText.layout ?: return
        val content = layout.height + editText.totalPaddingTop + editText.totalPaddingBottom
        val ratio = content.toFloat() / editText.height.coerceAtLeast(1)
        val to = (barScrollY0 + (y - wordGesture.anchorY) * ratio).toInt().coerceIn(0, maxScrollY())
        editText.scrollTo(editText.scrollX, to)
    }

    /** Горизонтальный/диагональный жест: выделение от слова касания до слова под пальцем, целыми словами. */
    private fun selectRange(x: Float, y: Float) {
        val len = editText.text?.length ?: return
        if (touchWord !in touchSpans.indices) return
        val words = touchSpans.map { it.start to it.end }
        val (from, to) = com.involta.voice.edit.RangeSnap.snap(words, touchWord, editText.getOffsetForPosition(x, y))
        if (to > len) return
        editText.setSelection(from, to)
    }

    /** Диапазон выделен: открыть клавиатуру; что напечатают вместо него — запомнить, как у «Заменить». */
    private fun rangeSelected() {
        val text = editText.text?.toString() ?: return
        val from = minOf(editText.selectionStart, editText.selectionEnd)
        val to = maxOf(editText.selectionStart, editText.selectionEnd)
        if (from < 0 || from >= to) return
        pendingReplace = PendingReplace(from, text.substring(from, to), text.length)
        if (needKeyboard()) setKeyboardVisible(true)
        android.util.Log.i("VoiceKbdRu", "range: selected")
    }

    /** Барабан едет за пальцем; строка на месте слова сменилась — тик. */
    private fun dragDrum(y: Float) {
        val d = drum.value ?: return
        d.drag(y - wordGesture.anchorY)
        val sel = d.selected
        if (sel != drumLastSel) {
            if (drumLastSel >= 0) editText.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            drumLastSel = sel
        }
    }

    /** Отпускание: строка, совмещённая с позицией слова, применяется; исходная — без изменения. */
    private fun releaseDrum() {
        val d = drum.value ?: return
        drum.value = null
        val i = d.selected
        if (i == d.originalRow) android.util.Log.i("VoiceKbdRu", "drum: kept")
        else applyDrum(d, i)
    }

    /** Убрать барабан без применения. */
    private fun closeDrum() {
        drum.value = null
    }

    /**
     * Курсор в черновике на [pos] (в пределах текста). Курсор показывается заново: setCursorVisible
     * у EditText заодно убирает его системную ручку, и она не остаётся на старом месте.
     */
    private fun placeCursor(pos: Int) {
        val len = editText.text?.length ?: return
        editText.setSelection(pos.coerceIn(0, len))
        if (cursorRunning) restartCursorBlink() else showCursorNow()
    }

    /** «Заменить» / выделенный диапазон: слово выделено, ввод с клавиатуры заменяет его; итог запоминается. */
    private class PendingReplace(val start: Int, val original: String, val lengthBefore: Int)
    private var pendingReplace: PendingReplace? = null

    /** То, что пользователь напечатал вместо выделенного, запоминается как исправление. */
    private fun finishPendingReplace() {
        val p = pendingReplace ?: return
        pendingReplace = null
        val text = editText.text?.toString() ?: return
        val newLen = p.original.length + (text.length - p.lengthBefore)
        if (newLen <= 0 || p.start + newLen > text.length) return
        val replacement = text.substring(p.start, p.start + newLen).trim()
        // Пары длиннее трёх слов (длинный диапазон) не запоминаются.
        if (replacement.isEmpty() || replacement == p.original || replacement.split(' ').size > 3 || p.original.split(' ').size > 3) return
        state.variants.personal.remember(p.original, replacement)
        confirmCorrection(p.original, replacement)
        android.util.Log.i("VoiceKbdRu", "drum: replacement remembered (${state.variants.personal.size} total)")
    }

    /** Высота экрана в px: край экрана для хода барабана. */
    @Suppress("DEPRECATION")
    private fun screenHeight(): Int {
        val wm = context.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager
        if (android.os.Build.VERSION.SDK_INT >= 30) return wm.currentWindowMetrics.bounds.height()
        val m = android.util.DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(m)
        return m.heightPixels
    }

    /** Индекс слова под пальцем или -1. */
    private fun wordAt(x: Float, y: Float): Int {
        val layout = editText.layout ?: return -1
        val text = editText.text ?: return -1
        val ly = (y - editText.totalPaddingTop + editText.scrollY).toInt()
        if (ly < 0 || ly > layout.height) return -1
        val line = layout.getLineForVertical(ly)
        val lx = x - editText.totalPaddingLeft + editText.scrollX
        val offset = layout.getOffsetForHorizontal(line, lx)
        val spans = findWords(text)
        val slack = 12 * context.resources.displayMetrics.density
        return spans.indexOfFirst { s ->
            if (offset < s.start || offset > s.end) return@indexOfFirst false
            if (layout.getLineForOffset(s.start) != line) return@indexOfFirst false
            val left = layout.getPrimaryHorizontal(s.start)
            val right = if (layout.getLineForOffset(s.end) == line) layout.getPrimaryHorizontal(s.end) else layout.getLineRight(line)
            lx >= left - slack && lx <= right + slack
        }
    }

    /**
     * Формы слова [index] из словаря форм — после вариантов барабана [base]: сначала согласованная
     * с соседним словом, дальше по частоте; без дублей (е/ё — одна буква) и устаревших форм.
     */
    private fun forms(words: List<String>, index: Int, base: List<ru.voicelab.variants.Variant>): List<ru.voicelab.variants.Variant> {
        val endings = state.endings ?: return emptyList()
        val menu = runCatching { endings.menu(words[index], words.getOrNull(index - 1), words.getOrNull(index + 1)) }.getOrNull()
            ?: return emptyList()
        fun key(w: String) = w.lowercase().replace('ё', 'е')
        val taken = HashSet<String>()
        taken.add(key(words[index]))
        for (v in base) taken.add(key(v.text))
        return menu.options.map { it.word }.filter { taken.add(key(it)) }.take(MAX_DRUM_CANDIDATES)
            .map { ru.voicelab.variants.Variant(it, index, index, ru.voicelab.variants.VariantKind.FORM) }
    }

    /**
     * Барабан для слов [touchFrom]..[touchTo] (ТЗ II/02, «матовый монолит»): строка исходного слова
     * стоит ровно на его месте (та же базовая линия, шрифт и размер), строки — на шаге строк
     * текста; выше «Удалить» и «Заменить», ниже до [MAX_DRUM_CANDIDATES] вариантов (у диапазона из
     * нескольких слов вариантов нет). [rawY] — палец на экране: от него — усиление хода у края.
     */
    private fun openDrum(rawY: Float) {
        val layout = editText.layout ?: return
        val text = editText.text?.toString() ?: return
        val spans = findWords(text)
        if (touchFrom !in spans.indices || touchTo !in spans.indices || spans != touchSpans) return
        val words = spans.map { text.substring(it.start, it.end) }
        val start = spans[touchFrom].start
        val end = spans[touchTo].end
        val original = text.substring(start, end)
        val variants = if (touchFrom == touchTo) {
            val base = state.variants.variants(words, touchFrom)
            (base + forms(words, touchFrom, base)).take(MAX_DRUM_CANDIDATES)
        } else emptyList()
        // Слово из раскрытого сниппета: в барабане есть отдельная строка «Вернуть код: ...».
        val snippetRevert = if (touchFrom == touchTo) {
            val ws = spans[touchFrom]
            editSnippets.firstOrNull { ws.start >= it.start && ws.end <= it.end }
                ?.let { DrumRow.SnippetRevert(it.start, it.end, it.code) }
        } else null
        val line = layout.getLineForOffset(start)
        val lineTop = (layout.getLineTop(line) + editText.totalPaddingTop - editText.scrollY).toFloat()
        // Шаг строк барабана = шаг строк текста (у последней строки межстрочный интервал может
        // не добавляться — тогда берём шаг обычной строки).
        val ownH = layout.getLineBottom(line) - layout.getLineTop(line)
        val rowH = (if (line == layout.lineCount - 1 && layout.lineCount > 1)
            layout.getLineBottom(0) - layout.getLineTop(0) else ownH).toFloat()
        val baseline = (layout.getLineBaseline(line) - layout.getLineTop(line)).toFloat()
        val left = layout.getPrimaryHorizontal(start) + editText.totalPaddingLeft - editText.scrollX
        val rows = DrumState.rows(original, variants, snippetRevert)
        val density = context.resources.displayMetrics.density
        val pad = DRUM_PAD.value * density
        val paint = editText.paint
        val widest = rows.maxOf { r -> paint.measureText(DrumState.label(r, context)) }
        val areaW = editText.width.toFloat()
        val w = (widest + 2 * pad + 2).coerceAtMost(areaW)
        val originalRow = rows.indexOfFirst { it is DrumRow.Original }
        val edge = DRUM_EDGE_DP * density
        val screen = screenHeight().toFloat()
        val d = DrumState(
            touchFrom, touchTo, spans, original, rows, rowH, baseline, editText.textSize,
            lensX = (left - pad).coerceAtMost(areaW - w).coerceAtLeast(0f),
            lensTop = lineTop, lensW = w,
            gainUp = com.involta.voice.edit.DrumTrack.gain(rows.size - 1 - originalRow, rowH, rawY, edge),
            gainDown = com.involta.voice.edit.DrumTrack.gain(originalRow, rowH, screen - rawY, edge),
            textLayout = layout,
            textX = (editText.totalPaddingLeft - editText.scrollX).toFloat(),
            textY = (editText.totalPaddingTop - editText.scrollY).toFloat(),
        )
        drumLastSel = -1
        drum.value = d
        editText.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        android.util.Log.i("VoiceKbdRu", "drum: open, words ${touchTo - touchFrom + 1}, variants ${variants.size} (${variants.joinToString { it.kind.name.lowercase() }})")
    }

    private fun applyDrum(d: DrumState, index: Int) {
        val e = editText.text ?: return
        val text = e.toString()
        val start = d.spans[d.fromWord].start
        val end = d.spans[d.toWord].end
        // Текст мог измениться — проверим, что слова на месте.
        if (end > text.length || text.substring(start, end) != d.original) return
        when (val row = d.rows[index]) {
            is DrumRow.Original -> android.util.Log.i("VoiceKbdRu", "drum: kept")
            is DrumRow.SnippetRevert -> {
                // Обратное шифрование всего сниппета: заменяем его диапазон кодовой фразой.
                val idx = editSnippets.indexOfFirst { it.start == row.start && it.end == row.end }
                if (idx >= 0) editSnippets.removeAt(idx)
                if (row.start >= 0 && row.end <= text.length && row.start < row.end) {
                    replaceDraft(row.start, row.end, row.code)
                }
                android.util.Log.i("VoiceKbdRu", "drum: snippet reverted")
            }
            is DrumRow.Option -> {
                val v = row.variant
                val from = d.spans[v.fromWord].start
                val to = d.spans[v.toWord].end
                val original = text.substring(from, to)
                replaceDraft(from, to, v.text)
                state.variants.personal.remember(original, v.text)
                confirmCorrection(original, v.text)
                // В лог — только вид варианта; термин из словаря, не текст пользователя.
                val what = if (v.kind == ru.voicelab.variants.VariantKind.TERM) " term=${v.text}" else ""
                android.util.Log.i("VoiceKbdRu", "drum: applied ${v.kind.name.lowercase()}$what, words ${v.toWord - v.fromWord + 1}")
            }
            DrumRow.Delete -> {
                // Удалить диапазон; курсор — на его месте (replaceDraft ставит его в начало удалённого).
                val del = DrumCursor.delete(text, start, end)
                replaceDraft(del.from, del.to, "")
                android.util.Log.i("VoiceKbdRu", "drum: delete, words ${d.toWord - d.fromWord + 1}")
            }
            DrumRow.Replace -> {
                // Выделить исходное, открыть клавиатуру: ввод заменяет выделение.
                pendingReplace = PendingReplace(start, d.original, text.length)
                editText.requestFocus()
                editText.setSelection(start, end)
                if (needKeyboard()) setKeyboardVisible(true)
                android.util.Log.i("VoiceKbdRu", "drum: replace (word selected)")
            }
        }
    }

    /** Правка не с клавиатуры — шагом в журнал отмены. */
    private fun recordChange(old: String, new: String, cursor: Int) =
        draftUndo.journal.changed(old, new, cursor.coerceAtLeast(0), SystemClock.uptimeMillis())

    /** Отдельный шаг: свайп влево отменяет выбор на барабане целиком. */
    private fun replaceDraft(start: Int, end: Int, replacement: String) {
        val e = editText.text ?: return
        val old = e.toString()
        applyingText = true
        e.replace(start, end, replacement)
        editText.setSelection((start + replacement.length).coerceAtMost(e.length))
        applyingText = false
        adjustEditSnippets(start, end - start, replacement.length)
        recordChange(old, e.toString(), editText.selectionEnd)
        empty.value = e.isEmpty()
    }

    // ---- «исправил 2 раза → в hotwords» ----

    /** Исправление и текст черновика сразу после него: отмена из этого состояния отменяет именно его. */
    private class AppliedCorrection(val textAfter: String, val original: String, val replacement: String)
    private val appliedCorrections = ArrayList<AppliedCorrection>()

    private fun confirmCorrection(original: String, replacement: String) {
        appliedCorrections.add(AppliedCorrection(editText.text?.toString().orEmpty(), original, replacement))
        if (appliedCorrections.size > 50) appliedCorrections.removeAt(0)
        if (state.learned.confirm(original, replacement)) {
            android.util.Log.i("VoiceKbdRu", "hotwords: learned word added (${state.learned.list.size} personal)")
            state.engine.requestReload()
        }
    }

    /** Отмена: если отменяется исправление — счётчик его пары сбрасывается. */
    private fun onUndoCorrection() {
        val current = editText.text?.toString() ?: return
        val i = appliedCorrections.indexOfLast { it.textAfter == current }
        if (i < 0) return
        val c = appliedCorrections.removeAt(i)
        state.learned.reset(c.original, c.replacement)
        android.util.Log.i("VoiceKbdRu", "hotwords: correction undone, counter reset")
    }

    private fun needKeyboard() = !keyboardVisible.value || host.isActivity

    private var dictation = RuDictation(context, state.engine, host.scope, this) { host.shown }
    /** Текст текущей диктовки: ⌫ и ↵ во время записи. */
    private var composer = DictationComposer()

    // ---- разрешение на микрофон ----

    /** Нет доступа: всегда сначала системный запрос; отказ (или система не спрашивает) — наш диалог. */
    private fun requestMic() {
        host.requestMic { granted ->
            if (granted) resumeDictation()
            // «Запретить» — наш диалог «Нет доступа к микрофону…».
            else host.onMicDenied()
        }
    }

    init {
        state.loadEndings()
        val debugDraft = RuDebugDraft.take(context)
        // Черновиков нет: новая диктовка всегда с пустого поля.
        if (debugDraft != null) {
            enterEditing(debugDraft)
        } else if (!dictation.hasPermission()) {
            enterEditing(prefix)
            when (host.takeMicResult()) {
                RuMicPermission.Result.Denied, RuMicPermission.Result.DeniedForever -> {
                    host.scope.launch { host.onMicDenied() }
                }
                else -> requestMic()
            }
        } else {
            host.takeMicResult()
            dictation.start()
        }
    }

    // ---- RuDictationListener ----

    override fun onLoading(loading: Boolean) {
        this.loading.value = loading
        if (phase.value == Phase.Recording) editText.hint = context.getString(if (loading) R.string.dictation_loading else R.string.dictation_speak)
    }

    override fun onLevel(level: Float) {
        if (phase.value != Phase.Recording) return
        lastLevelNanos = System.nanoTime()
        levels.add(level)
        while (levels.size > 64) levels.removeAt(0)
        noiseMeter.add(level)
        val h = noiseMeter.hint
        if (noiseHint.value != h) noiseHint.value = h
    }

    /**
     * Тишина по звуку (из RuDictation, с адаптивным порогом): после паузы 0.5 с последняя фраза
     * считается законченной и сниппет подставляется живьём; после 1.8 с — «отправить».
     */
    override fun onSilence(ms: Long) {
        if (phase.value != Phase.Recording) return
        if (ms == 0L) {
            // Заговорили снова: последняя фраза снова «открыта». Не перерисовываем сразу:
            // дождёмся нового partial, иначе уже заменённый сниппет мигнёт сырым кодом.
            liveTailClosed = false
            return
        }
        if (!liveTailClosed && ms >= SNIPPET_PAUSE_MS) {
            liveTailClosed = true
            if (prefs.snippetsEnabled) renderLive(composer.view())
        }
        if (prefs.dictationSend && !autoSend && ms >= SEND_PAUSE_MS) checkVoiceSend()
    }

    /** «Отправить» + длинная пауза: последнее слово — команда, дальше тишина. Без паузы — обычный текст. */
    private fun checkVoiceSend() {
        val text = composer.view().text
        val stripped = ru.voicelab.variants.DictationRewrite.stripTrailingCommand(text, prefs.dictationSendWord) ?: return
        if (stripped.isBlank()) return
        autoSend = true
        insertAfterFinal = true
        android.util.Log.i("VoiceKbdRu", "send: command and pause, stopping dictation")
        stopDictation()
    }

    override fun onPartial(text: RuDraftText) {
        if (phase.value == Phase.Editing) return
        lastPartial = text
        renderLive(update(text))
    }

    override fun onDecoded(seconds: Double) {
        if (phase.value != Phase.Recording) return
        if (composer.resolve(seconds)) {
            renderLive(composer.view())
            android.util.Log.i("VoiceKbdRu", "dictation: new line shown")
        }
    }

    private fun update(text: RuDraftText): DictationComposer.View =
        if (text.words.isNotEmpty()) composer.update(text.words, text.starts)
        else composer.update(DictationComposer.split(text.full))

    /**
     * Текст диктовки во время записи: подсвечено только последнее (распознаваемое) слово,
     * курсор — сразу после него. Завершённые фразы-коды сниппетов показываются уже заменёнными.
     */
    private fun renderLive(v: DictationComposer.View) {
        breakWaiting.value = composer.breakWaiting
        // Текст перед курсором (поле до диктовки + диктовка) — целиком из composer: ⌫ стирает и в нём.
        val shown = liveView(v)
        val out = SpannableStringBuilder(shown.text)
        val base = 0
        if (shown.highlightStart >= 0) {
            val d = context.resources.displayMetrics.density
            out.setSpan(
                WordHighlightSpan(RuColors.Blue.copy(alpha = 0.18f).toArgbInt(), 6 * d, 3 * d, 2 * d),
                base + shown.highlightStart, base + shown.highlightEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        val cursor = out.length
        liveCursor = cursor
        liveSep = shown.text != prefix && shown.text.isNotEmpty() && suffix.isNotEmpty() && !suffix.first().isWhitespace() && !shown.text.last().isWhitespace()
        if (liveSep) out.append(' ')
        out.append(suffix)
        setDraft(out, cursor)
    }

    /** Живая замена сниппетов в уже показанном тексте: только завершённые фразы, текст модели не меняется. */
    private fun liveView(v: DictationComposer.View): DictationComposer.View {
        activeSnippet = null
        activeSnippetOut = null
        if (!prefs.snippetsEnabled) return v
        val p = lastPartial ?: return v
        if (p.words.isEmpty() || p.starts.size != p.words.size) return v
        val snippets = com.involta.voice.settings.SnippetStore.all(context)
        if (snippets.isEmpty()) return v
        val msg = v.text
        val hasPrefix = msg.startsWith(prefix)
        val head = if (hasPrefix) prefix else ""
        val body = if (hasPrefix) msg.substring(prefix.length) else msg
        val tailClosed = liveTailClosed || ru.voicelab.variants.Snippets.endsSentence(p.words.last())
        val timing = ru.voicelab.variants.Snippets.Timing(
            p.words, p.starts, p.ends, p.durationS, p.pauses, tailClosed,
        )
        val options = ru.voicelab.variants.DictationRewrite.Options(
            address = null, snippetsEnabled = true, snippets = snippets, numbers = false,
            suppressed = suppressedSnippets.toList(),
        )
        val res = ru.voicelab.variants.DictationRewrite.rewriteDetailed(body, timing, options)
        if (res.applied.isEmpty()) return v
        val text = head + res.text
        val base = head.length
        val last = res.applied.lastOrNull()
        // Только что появился сниппет в конце: подсвечиваем его целиком, а не последнее слово.
        if (last != null && res.text.substring(last.outEnd).isBlank()) {
            activeSnippet = ActiveSnippet(last.sourceStart, last.sourceEnd)
            activeSnippetOut = (base + last.outStart)..(base + last.outEnd)
            return v.copy(text = text, highlightStart = base + last.outStart, highlightEnd = base + last.outEnd)
        }
        if (v.highlightStart < 0 || text.isEmpty() || text.last().isWhitespace()) {
            return v.copy(text = text, highlightStart = -1, highlightEnd = -1)
        }
        var start = text.length
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        return v.copy(text = text, highlightStart = start, highlightEnd = text.length)
    }

    /**
     * Обратное шифрование: вернуть кодовую фразу вместо последнего показанного сниппета.
     * Отменённое вхождение больше не заменяется ни в живом тексте, ни при остановке.
     */
    private fun undoLastSnippet(): Boolean {
        val a = activeSnippet ?: return false
        if (a.sourceEnd <= a.sourceStart) return false
        suppressedSnippets.add(a.sourceStart..(a.sourceEnd - 1))
        activeSnippet = null
        activeSnippetOut = null
        android.util.Log.i("VoiceKbdRu", "snippet undone")
        editText.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        renderLive(composer.view())
        return true
    }

    /** Пробел между текстом диктовки и текстом поля после курсора (добавлен при показе, не в [suffix]). */
    private var liveSep = false

    /**
     * Ввод с клавиатуры во время записи. Знак в конце диктовки (у курсора) — метка по моменту
     * нажатия: сказанное до — перед ним, после — за ним; сам знак стоит на месте. В середине
     * текста — остаётся там, где поставлен. Правка после курсора — в текст поля после курсора.
     * Текст поля заново выставляется на следующем шаге главного потока.
     */
    private fun typedWhileRecording(text: String, start: Int, before: Int, count: Int) {
        val sepLen = if (liveSep) 1 else 0
        val inserted = if (before == 0 && count > 0) text.substring(start, start + count) else null
        when {
            inserted != null && start == liveCursor -> {
                composer.type(inserted, dictation.recordedS)
                android.util.Log.i("VoiceKbdRu", "dictation: typed mark")
            }
            start >= liveCursor -> {
                // После курсора (в тексте поля после диктовки).
                suffix = text.substring((liveCursor + sepLen).coerceAtMost(text.length))
            }
            inserted != null -> composer.insertAt(start, inserted)
            else -> {
                // Стёрли или заменили перед курсором: текст до курсора закрепляется как есть.
                val end = (liveCursor - before + count).coerceIn(0, text.length)
                composer.replaceText(text.substring(0, end))
            }
        }
        editText.post { if (phase.value == Phase.Recording) renderLive(composer.view()) }
    }

    /** ⌫ во время записи: стереть подсвеченное слово, запись продолжается. */
    private fun eraseWord() {
        if (phase.value != Phase.Recording) return
        renderLive(composer.backspace())
        android.util.Log.i("VoiceKbdRu", "dictation: erase word")
    }

    /**
     * ↵ во время записи: новая строка видна сразу, курсор на ней. Слова, сказанные до нажатия,
     * допечатываются над ней, пока она не закрепится (кнопка пока подсвечена); следующее слово —
     * как его выдала модель.
     */
    private fun newLine() {
        if (phase.value != Phase.Recording) return
        renderLive(composer.newline(dictation.recordedS))
        android.util.Log.i("VoiceKbdRu", "dictation: new line")
    }

    override fun onFinal(text: RuDraftText) {
        // Итог целиком, потом ждущие переносы — по времени в нём.
        update(text)
        composer.resolveAll()
        breakWaiting.value = false
        val outcome = rewriteDictated(composer.view().text, text)
        val rewritten = outcome.text
        nextEditSnippets = outcome.snippets
        val sb = StringBuilder(rewritten)
        val cursor = sb.length
        if (rewritten != prefix && rewritten.isNotEmpty() && suffix.isNotEmpty() && !suffix.first().isWhitespace() && !rewritten.last().isWhitespace()) sb.append(' ')
        sb.append(suffix)
        // Текста нет и нажали «Далее» — редактор просто закрывается; на паузе остаётся открытым.
        if (sb.isBlank() && insertAfterFinal) {
            android.util.Log.i("VoiceKbdRu", "final: empty draft, closing editor")
            nextEditSnippets = emptyList()
            autoSend = false
            sendOnInsert = false
            discard()
            return
        }
        val send = autoSend
        autoSend = false
        enterEditing(sb.toString(), cursor)
        if (resumeAfterBackground && host.shown) {
            resumeAfterBackground = false
            android.util.Log.i("VoiceKbdRu", "final: resume dictation after background")
            resumeDictation()
            return
        }
        if (insertAfterFinal) insert(send = send)
    }

    private class RewriteOutcome(val text: String, val snippets: List<EditSnippet>)

    /**
     * Итоговая правка надиктованного перед показом: снять «отправить» (автоотправка), затем
     * сниппеты, адрес почты/ссылки, числа и даты. Текст поля до диктовки и после курсора не трогается.
     * Возвращает и диапазоны раскрытых сниппетов для обратного шифрования в редакторе.
     */
    private fun rewriteDictated(beforeCursor: String, final: RuDraftText): RewriteOutcome {
        val hasPrefix = beforeCursor.startsWith(prefix)
        val head = if (hasPrefix) prefix else ""
        var body = if (hasPrefix) beforeCursor.substring(prefix.length) else beforeCursor
        var words = final.words
        var starts = final.starts
        var ends = final.ends
        if (autoSend) {
            val command = prefs.dictationSendWord
            val stripped = ru.voicelab.variants.DictationRewrite.stripTrailingCommand(body, command)
            if (stripped != null) {
                body = stripped
                val n = ru.voicelab.variants.DictationRewrite.matchesCommandSuffix(words, command)
                if (n > 0) {
                    val oldCount = words.size
                    words = words.dropLast(n)
                    if (starts.size == oldCount) starts = starts.dropLast(n)
                    if (ends.size == oldCount) ends = ends.dropLast(n)
                }
            }
        }
        val timing = if (words.isNotEmpty() && starts.size == words.size) {
            ru.voicelab.variants.Snippets.Timing(words, starts, ends, final.durationS, final.pauses)
        } else null
        val snippetsEnabled = prefs.snippetsEnabled
        val options = ru.voicelab.variants.DictationRewrite.Options(
            address = ru.voicelab.variants.AddressKind.of(host.targetInputType),
            snippetsEnabled = snippetsEnabled,
            snippets = if (snippetsEnabled) com.involta.voice.settings.SnippetStore.all(context) else emptyList(),
            numbers = prefs.dictationNumbers,
            suppressed = suppressedSnippets.toList(),
        )
        val res = ru.voicelab.variants.DictationRewrite.rewriteDetailed(body, timing, options)
        val out = res.text
        android.util.Log.i("VoiceKbdRu", "final rewrite: address=${options.address} snippets=${options.snippets.size} numbers=${options.numbers} changed=${out != body}")
        if (options.snippetsEnabled && options.snippets.isNotEmpty() && out == body) {
            // Без текста: только длины слов — понять, почему код не совпал (например, лишнее слово).
            android.util.Log.i("VoiceKbdRu", "snippet miss: words=${final.words.size} lens=${final.words.map { it.length }} pauses=${final.pauses.size}")
        }
        val outLen = out.length
        val base = head.length
        val preserved = if (hasPrefix && prefix.isNotEmpty()) {
            editSnippets.filter { it.end <= prefix.length }.map { EditSnippet(it.start, it.end, it.code) }
        } else emptyList()
        val fresh = res.applied.mapNotNull { a ->
            val s = a.sourceStart.coerceIn(0, body.length)
            val e = a.sourceEnd.coerceIn(0, body.length)
            val code = if (e > s) body.substring(s, e).trim() else ""
            if (code.isEmpty()) null
            else {
                val os = (base + a.outStart).coerceIn(0, base + outLen)
                val oe = (base + a.outEnd).coerceIn(os, base + outLen)
                EditSnippet(os, oe, code)
            }
        }
        return RewriteOutcome(head + out, preserved + fresh)
    }

    override fun onError(message: String) {
        autoSend = false
        error.value = message
        if (phase.value != Phase.Editing) {
            nextEditSnippets = editSnippets.toList()
            enterEditing(editText.text?.toString().orEmpty())
        }
    }

    // ---- состояние ----

    private fun setDraft(text: CharSequence, cursor: Int) {
        applyingText = true
        editText.setText(text)
        editText.setSelection(cursor.coerceIn(0, text.length))
        applyingText = false
        empty.value = text.isEmpty()
        editText.post { editText.bringPointIntoView(editText.selectionEnd.coerceAtLeast(0)) }
    }

    private fun enterEditing(finalText: String, cursor: Int = finalText.length) {
        if (phase.value == Phase.Editing) return
        phase.value = Phase.Editing
        editText.hint = context.getString(R.string.dictation_text_hint)
        setDraft(finalText, cursor)
        editSnippets = nextEditSnippets.toMutableList()
        nextEditSnippets = emptyList()
        recordChange(draftBefore, finalText, cursor)
        overrideInput()
        setKeyboardVisible(true)
    }

    /** Кнопка микрофона клавиатуры при открытом редакторе: продолжить запись в этот же черновик. */
    /**
     * Микрофон клавиатуры в поле редактора: на паузе — продолжить запись здесь же с места
     * курсора (как ▶), во время записи и вставки — ничего; второй записи не бывает.
     */
    fun onKeyboardMic() {
        android.util.Log.i("VoiceKbdRu", "keyboard mic: ${phase.value.name.lowercase()}")
        resumeDictation()
    }

    /** Микрофон после «Стоп»: новая диктовка вставляется в позицию курсора. */
    private fun resumeDictation() {
        if (phase.value != Phase.Editing || inserted) return
        closeDrum()
        finishPendingReplace()
        if (!dictation.hasPermission()) {
            requestMic()
            return
        }
        val text = editText.text?.toString().orEmpty()
        val start = minOf(editText.selectionStart, editText.selectionEnd).coerceIn(0, text.length)
        val end = maxOf(editText.selectionStart, editText.selectionEnd).coerceIn(0, text.length)
        draftBefore = text
        prefix = text.substring(0, start)
        suffix = text.substring(end)
        // Правка до первых слов — тоже относительно этого места, а не прошлой записи.
        liveCursor = start
        liveSep = false
        error.value = null
        levels.clear()
        noiseMeter.reset()
        noiseHint.value = null
        autoSend = false
        sendOnInsert = false
        resumeAfterBackground = false
        lastPartial = null
        liveTailClosed = false
        activeSnippet = null
        activeSnippetOut = null
        suppressedSnippets.clear()
        elapsedMs.longValue = 0
        phase.value = Phase.Recording
        // Продолжение диктовки: подгонка от текущего размера (не растёт).
        editText.post { fitTextSize() }
        showCursorNow()
        editText.hint = context.getString(R.string.dictation_speak)
        setKeyboardVisible(false)
        composer = DictationComposer(prefix)
        breakWaiting.value = false
        dictation = RuDictation(context, state.engine, host.scope, this) { host.shown }
        dictation.start()
    }

    private fun overrideInput() {
        if (inputOverridden) return
        if (!host.attachInput(editText)) return
        inputOverridden = true
        editText.requestFocus()
    }

    private fun releaseInput() {
        if (!inputOverridden) return
        inputOverridden = false
        host.detachInput()
    }

    private fun setKeyboardVisible(visible: Boolean) {
        keyboardVisible.value = visible
        host.setKeyboardVisible(editText, visible)
    }

    /** Пауза: микрофон выключается, модель дораспознаёт хвост; дальше текст можно править. */
    private fun pauseDictation() {
        android.util.Log.i("VoiceKbdRu", "dictation: pause")
        stopDictation()
    }

    private fun stopDictation() {
        if (phase.value != Phase.Recording) return
        phase.value = Phase.Finishing
        dictation.stop()
    }

    private fun openAppPermissions() {
        val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.fromParts("package", context.packageName, null))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        discard()
        context.startActivity(intent)
    }

    private fun discard() {
        discarded = true
        autoSend = false
        sendOnInsert = false
        host.closeEditor()
    }

    /** Текущий текст черновика (сохранить, если окно закрывается не по кнопке). */
    val draftText: String get() = editText.text?.toString().orEmpty().trim()
    val isInserted: Boolean get() = inserted

    /**
     * Системная «Назад» — и во время записи, и при правке: запись останавливается, ничего не
     * вставляется, редактор закрывается.
     */
    fun onSystemBack() {
        // Барабан на экране — «Назад» убирает только его, слово остаётся прежним.
        if (drum.value != null) { closeDrum(); return }
        android.util.Log.i("VoiceKbdRu", "back: close without insert (${phase.value.name.lowercase()})")
        insertAfterFinal = false
        dictation.cancel()
        discard()
    }

    /** «Далее»: вставить черновик в исходное поле ровно один раз; [send] — затем отправить поле. */
    private fun insert(send: Boolean = false) {
        if (send) sendOnInsert = true
        if (inserted) return
        closeDrum()
        finishPendingReplace()
        when (phase.value) {
            Phase.Recording -> { insertAfterFinal = true; stopDictation(); return }
            Phase.Finishing -> { insertAfterFinal = true; return }
            Phase.Editing -> {}
        }
        insertAfterFinal = false
        val text = editText.text?.toString().orEmpty().trim()
        if (text.isEmpty()) {
            sendOnInsert = false
            discard()
            return
        }
        releaseInput()
        val sendNow = sendOnInsert
        sendOnInsert = false
        if (!host.deliver(text, sendNow)) {
            // Фокус или поле сменились: ничего не вставляем, текст остаётся в редакторе.
            android.util.Log.i("VoiceKbdRu", "insert: field changed, text kept in editor (${text.length} chars)")
            overrideInput()
            return
        }
        inserted = true
        host.closeEditor()
    }

    /** Запись остановили из-за ухода в фон: при возврате продолжить её с тем же текстом. */
    private var resumeAfterBackground = false

    /**
     * Окно ушло в фон (recents, домашний экран, другое приложение): не закрывать и не терять
     * надиктованное. Запись останавливается как по «Паузе», итог остаётся в черновике.
     */
    fun onAppBackground() {
        if (phase.value == Phase.Recording) {
            android.util.Log.i("VoiceKbdRu", "background: pause dictation, draft kept")
            resumeAfterBackground = true
            stopDictation()
        }
    }

    /** Вернулись в окно из фона: продолжить запись или снова показать клавиатуру в правке. */
    fun onAppForeground() {
        if (phase.value != Phase.Editing) return
        if (resumeAfterBackground) {
            resumeAfterBackground = false
            android.util.Log.i("VoiceKbdRu", "foreground: resume dictation with kept text")
            resumeDictation()
        } else {
            setKeyboardVisible(true)
        }
    }

    /** Редактор закрыт: запись, барабан, ввод и мигание курсора — остановить. */
    fun dispose() {
        closeDrum()
        finishPendingReplace()
        dictation.cancel()
        releaseInput()
        stopCursorBlink()
        if (DraftUndo.current === draftUndo) DraftUndo.current = null
    }

    /** Содержимое редактора. */
    @Composable
    fun Content() {
        val font = RuFonts.family
        LaunchedEffect(RuColors.dark) {
            editText.setTextColor(RuColors.Text.toArgb())
            editText.setHintTextColor(RuColors.Hint.toArgb())
            editText.highlightColor = RuColors.Blue.copy(alpha = 0.35f).toArgb()
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                editText.textCursorDrawable?.setTint(RuColors.Blue.toArgb())
                // Ручки выделения и курсора — тоже синие (без бирюзовой/серой системной).
                val blue = RuColors.Blue.toArgb()
                editText.textSelectHandle?.mutate()?.let { it.setTint(blue); editText.setTextSelectHandle(it) }
                editText.textSelectHandleLeft?.mutate()?.let { it.setTint(blue); editText.setTextSelectHandleLeft(it) }
                editText.textSelectHandleRight?.mutate()?.let { it.setTint(blue); editText.setTextSelectHandleRight(it) }
            }
        }
        val ph = phase.value

        LaunchedEffect(Unit) {
            // Окно создаётся до того, как клавиатура выставит свою видимость: выставить свою.
            host.setKeyboardVisible(editText, keyboardVisible.value)
        }

        LaunchedEffect(ph) {
            // Курсор виден всегда (после подсвеченного слова при записи): поле в фокусе,
            // своё мигание — только после «Стоп».
            editText.requestFocus()
            startCursorBlink()
        }

        Column(Modifier.fillMaxSize().background(RuColors.Background)) {
            error.value?.let { msg ->
                Text(msg, Modifier.fillMaxWidth()
                    .clickable { openAppPermissions() }
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                    style = TextStyle(fontFamily = font, fontSize = 14.sp, color = RuColors.Red))
            }

            // Альбомная, правка: отдельной строки кнопок нет — ✕ слева от текста, справа «Далее»;
            // кнопки — 85 %. Портрет и запись — как было.
            val landscape = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val side = ph == Phase.Editing && landscape
            Row(Modifier.weight(1f).fillMaxWidth().then(if (landscape) Modifier.clipToBounds() else Modifier)) {
                if (side) Box(Modifier.padding(start = 14.dp, top = 8.dp).wrapContentHeight(Alignment.Top, unbounded = true)) {
                    CircleButton(R.drawable.vk_close, stringResource(R.string.dictation_discard), RuColors.Red, Color.White, scale = SIDE_BUTTONS) { discard() }
                }
                // Черновик
                Box(Modifier.weight(1f).fillMaxHeight().padding(horizontal = if (side) 12.dp else 20.dp, vertical = 8.dp)) {
                    AndroidView(factory = { editText }, modifier = Modifier.fillMaxSize())
                    drum.value?.let { DrumOverlay(it) }
                }
                if (side) Box(Modifier.padding(end = 14.dp, top = 8.dp).wrapContentHeight(Alignment.Top, unbounded = true)) {
                    CircleButton(R.drawable.vk_next, stringResource(R.string.dictation_next), RuColors.Blue, RuColors.OnBlue, enabled = !inserted, scale = SIDE_BUTTONS) { insert() }
                }
            }

            // Строка кнопок снизу — кроме альбомной правки (там кнопки по бокам текста).
            if (!side && ph != Phase.Editing) {
                // Запись: один ряд [Пауза] [⌫] [волна] [↵] [Далее], равномерно; с жестами — без ⌫ и ↵.
                val live = ph == Phase.Recording
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    CircleButton(R.drawable.vk_pause, stringResource(R.string.dictation_pause), RuColors.Red, Color.White, enabled = live) { pauseDictation() }
                    if (!gestures) CircleButton(R.drawable.vk_backspace, stringResource(R.string.dictation_erase_word), RuColors.Button, RuColors.ButtonIcon, enabled = live) { eraseWord() }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MiniWave(levels, { lastLevelNanos }, Modifier.width(40.dp).height(14.dp))
                        noiseHint.value?.let { h ->
                            Text(
                                text = stringResource(if (h == ru.voicelab.variants.NoiseMeter.Hint.NOISY) R.string.dictation_noise_noisy else R.string.dictation_noise_quiet),
                                style = TextStyle(fontFamily = font, fontSize = 10.sp,
                                    color = if (h == ru.voicelab.variants.NoiseMeter.Hint.NOISY) RuColors.Red else RuColors.Hint),
                                maxLines = 1,
                            )
                        }
                    }
                    if (!gestures) CircleButton(R.drawable.vk_return, stringResource(R.string.dictation_new_line), RuColors.Button,
                        if (breakWaiting.value) RuColors.Blue else RuColors.ButtonIcon, enabled = live) { newLine() }
                    CircleButton(R.drawable.vk_next, stringResource(R.string.dictation_next), RuColors.Blue, RuColors.OnBlue, enabled = !inserted) { insert() }
                }
            } else if (!side) Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Пауза (правка): слева ✕ — закрыть без вставки, справа «Далее»; отмена — свайпами по клавиатуре.
                // Продолжить запись с места курсора — микрофоном на панели клавиатуры.
                CircleButton(R.drawable.vk_close, stringResource(R.string.dictation_discard), RuColors.Red, Color.White) { discard() }
                Spacer(Modifier.weight(1f))
                CircleButton(R.drawable.vk_next, stringResource(R.string.dictation_next), RuColors.Blue, RuColors.OnBlue, enabled = !inserted) { insert() }
            }
        }
    }

}

/** Кнопки сбоку текста в альбомной: 85 % обычных. */
private const val SIDE_BUTTONS = 0.85f

/** «Отправить» + пауза: сколько тишины после команды достаточно, мс. */
private const val SEND_PAUSE_MS = 1800L

/** Живые сниппеты: пауза после кодовой фразы, после которой она считается законченной, мс. */
private const val SNIPPET_PAUSE_MS = 500L

private fun Color.toArgbInt(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()
)

/** Голубой скруглённый фон под словом, которое сейчас распознаётся; ширина слова не меняется. */
private class WordHighlightSpan(
    private val color: Int, private val radius: Float, private val padH: Float, private val padV: Float
) : android.text.style.ReplacementSpan() {
    override fun getSize(paint: android.graphics.Paint, text: CharSequence, start: Int, end: Int,
                         fm: android.graphics.Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return kotlin.math.ceil(paint.measureText(text, start, end)).toInt()
    }

    override fun draw(canvas: android.graphics.Canvas, text: CharSequence, start: Int, end: Int,
                      x: Float, top: Int, y: Int, bottom: Int, paint: android.graphics.Paint) {
        val w = paint.measureText(text, start, end)
        val m = paint.fontMetrics
        val old = paint.color
        paint.color = color
        canvas.drawRoundRect(x - padH, y + m.ascent - padV, x + w + padH, y + m.descent + padV, radius, radius, paint)
        paint.color = old
        canvas.drawText(text, start, end, x, y.toFloat(), paint)
    }
}

@Composable
private fun CircleButton(
    @DrawableRes icon: Int, label: String, bg: Color, fg: Color,
    enabled: Boolean = true, scale: Float = 1f, onClick: () -> Unit
) {
    Box(
        Modifier.size(48.dp * scale).clip(CircleShape).background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = fg, modifier = Modifier.size(24.dp * scale))
    }
}

@Composable
private fun MiniWave(levels: List<Float>, lastLevelNanos: () -> Long, modifier: Modifier) {
    // Уровень приходит 10 раз в секунду; чтобы волна не дёргалась, она плавно сдвигается
    // на каждом кадре экрана (60/90/120 Гц) — перерисовывается только Canvas.
    val frame = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame.longValue = it }
    }
    run {
        Canvas(modifier.clipToBounds()) {
            frame.longValue // перерисовка на каждом кадре
            val n = 6 // 6–7 палочек видно
            val gap = size.width / n
            val barW = gap * 0.55f
            val mid = size.height / 2
            val last = lastLevelNanos()
            val progress = if (last == 0L) 0f
                else ((System.nanoTime() - last) / 100_000_000f).coerceIn(0f, 1f)
            val count = levels.size
            for (i in 0..n) {
                val idx = count - n - 1 + i
                val v = if (idx in 0 until count) levels[idx] else 0f
                val h = (size.height * (0.06f + 0.94f * v)).coerceAtMost(size.height)
                val x = (i - progress) * gap
                drawRoundRect(
                    color = RuColors.Wave.copy(alpha = if (idx >= 0) 1f else 0.25f),
                    topLeft = Offset(x + (gap - barW) / 2, mid - h / 2),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2, barW / 2)
                )
            }
        }
    }
}
