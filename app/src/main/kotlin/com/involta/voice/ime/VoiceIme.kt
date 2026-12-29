package com.involta.voice.ime

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import com.involta.voice.dictation.RuDictationState
import com.involta.voice.dictation.RuEditorActivity
import com.involta.voice.settings.userUnlocked
import com.involta.voice.dictation.RuInsertBridge
import com.involta.voice.keys.EmojiCatalog
import com.involta.voice.keys.EmojiGroup
import com.involta.voice.keys.EnterAction
import com.involta.voice.keys.EnterKind
import com.involta.voice.keys.EnterRule
import com.involta.voice.keys.GridOptions
import com.involta.voice.keys.Lang
import com.involta.voice.keys.LangCycle
import com.involta.voice.keys.LetterCase
import com.involta.voice.keys.RecentList
import com.involta.voice.keys.Sheet
import com.involta.voice.keys.Sheets
import com.involta.voice.keys.ShiftLatch
import com.involta.voice.keys.ClipOffer
import com.involta.voice.keys.SymbolReturn
import com.involta.voice.keys.Tap
import com.involta.voice.settings.KeyboardPrefs
import com.involta.voice.keys.DoubleSpace
import com.involta.voice.words.AutoCorrection
import com.involta.voice.words.SentenceStart
import com.involta.voice.words.SuggestionRow
import com.involta.voice.words.WordContext
import java.text.BreakIterator

/**
 * Клавиатура Involta Voice Keyboard (вид — как у iPhone): буквы, «?123», «#+=», эмодзи по смайлику,
 * свежий скопированный текст первой подсказкой, глобус и микрофон под клавишами, Enter по полю.
 */
class VoiceIme : InputMethodService(), KeySink {
    private var frame: KeyboardFrame? = null
    private val latch = ShiftLatch()
    private var sheet = Sheet.LETTERS
    private var lang = Lang.RU
    private var enter = EnterAction(EnterKind.NEW_LINE, 0)
    private var editor: EditorInfo? = null
    private lateinit var prefs: KeyboardPrefs
    private lateinit var clips: ClipBook
    private lateinit var recents: RecentList
    @Volatile private var emoji: List<EmojiGroup>? = null
    /** Подсказки и автокоррекция (словарь — при первом показе клавиатуры). */
    private lateinit var words: WordHelper
    /** Слова по умолчанию в начале предложения (база и личный счётчик). */
    private lateinit var startWords: StartWordStore
    /**
     * Последняя замена пробелом или знаком: свайп влево сразу после неё возвращает исходное. ⌫,
     * стёрший только разделитель, её не забывает; стёр букву или набрали дальше — забыта.
     */
    private var lastCorrection: AutoCorrection? = null
    /** Шаги для свайпов влево и вправо — только в памяти, до перехода в другое поле. */
    private val ownJournal = com.involta.voice.words.EditJournal()
    /** Поле — редактор голосового ввода: журнал — его (в нём и диктовка с барабаном). */
    private var draft: com.involta.voice.dictation.DraftUndo? = null
    private val journal: com.involta.voice.words.EditJournal get() = draft?.journal ?: ownJournal

    /** Поле начато заново: шаги прежнего поля забыть; у редактора они живут, пока он открыт. */
    private fun freshJournal() { if (draft != null) journal.lost() else journal.reset() }
    /** Слово, оставленное свайпом влево (до замены или после): пробел или знак сразу после него его не заменяют. */
    private var keepWord: String?
        get() = journal.kept
        set(value) { journal.kept = value }
    /** Номер последнего свайп-ввода: если после свайпа что-то набрали, ответ словаря уже не нужен. */
    private var swipeSeq = 0
    /** До какого времени после свайп-ввода не запускать нейросеть (её подсветка мешает). */
    private var neuralPauseUntil = 0L
    /** Пробел после свайпа только что вставлен сам (не явный): знак встанет вплотную к слову. */
    private var swipeSpace = false
    /** Поле получено, клавиатура в нём ещё не показана; диктовка успела вставить текст — её шаг не сбрасывать. */
    private var beforeView = false
    private var dictatedBeforeView = false
    /** Обучение автозамены на исправлениях пользователя (русская и английская раскладки, хранилища раздельные). */
    private val learner = com.involta.voice.words.Learner.byLang { l -> LearnedStore.of(this, l) }

    /** Событие обучения; выученное сохраняется, если изменилось (у каждого языка — своё). */
    private fun learn(event: com.involta.voice.words.Learner.() -> Unit) {
        val before = LearnedStore.LANGS.map { LearnedStore.of(this, it)?.changes ?: return }
        learner.event()
        LearnedStore.LANGS.forEachIndexed { i, l -> if (LearnedStore.of(this, l)?.changes != before[i]) LearnedStore.save(this, l) }
    }
    /** Знак на листе символов и пробел — назад к буквам. */
    private val symbolReturn = SymbolReturn()

    /** Настройки поменялись (экран настроек открыт поверх) — перерисовать. */
    private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        lang = prefs.current
        frame?.setPalette(palette())
        render()
    }

    override fun onCreate() {
        super.onCreate()
        prefs = KeyboardPrefs(this)
        lang = prefs.current
        prefs.listen(prefsListener)
        clips = ClipBook(this, { editor?.let { EnterRule.isPassword(it.inputType) } == true }) { refreshWords() }
        recents = RecentList(32, prefs.recentEmoji)
        startWords = StartWordStore(this)
        // Личные слова «Словаря» — только после разблокировки (они в обычной памяти).
        // Обучение — только русская раскладка (для английской пока не решено).
        words = WordHelper(this, { userWords() }) { l -> LearnedStore.of(this, l) }
        words.lang = lang
        neural = NeuralHelper(this)
        // Список эмодзи разбирается заранее, в фоне.
        Thread {
            val parsed = runCatching {
                assets.open("emoji-test.txt").bufferedReader().useLines { EmojiCatalog.parse(it) }
            }.getOrDefault(emptyList())
            emoji = EmojiPanel.drawable(parsed)
        }.start()
        warmUpVoice()
    }

    /**
     * Модель GigaAM и hotwords грузятся в фоне при старте клавиатуры, а не по микрофону. Одна
     * модель на процесс; микрофон, нажатый раньше конца загрузки, ждёт её. Процесс убит по
     * нехватке памяти — при новом старте клавиатуры загрузка начнётся снова; модель выгружена
     * или не загрузилась — снова при следующем показе клавиатуры.
     */
    private fun warmUpVoice() {
        // До разблокировки после перезагрузки модель и личные словари недоступны.
        if (!userUnlocked()) return
        // Проверка файлов мастера и перенос копии модели из прежних сборок — в фоне, один раз.
        com.involta.voice.settings.SetupFiles.get(this)
        if (com.involta.voice.dictation.RuDebugDraft.noVoice(this)) return
        val loaded = RuDictationState.peek()
        if (loaded != null) { loaded.engine.preloadInBackground(); return }
        val app = applicationContext
        Thread({ RuDictationState.get(app).engine.preloadInBackground() }, "voice-warmup").start()
    }

    override fun onDestroy() {
        prefs.unlisten(prefsListener)
        clips.close()
        words.close()
        neural.close()
        super.onDestroy()
    }

    private fun palette() = Palette.of(prefs.theme, this)

    /**
     * Без полноэкранного режима ввода и в альбомной ориентации: над клавиатурой — приложение, как у
     * iPhone (системный по умолчанию в альбомной закрыл бы его своим полем ввода).
     */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val pad = KeyPadView(this, this)
        // Свайп по строке подсказок — как по клавишам: влево — отменить, вправо — вернуть.
        val toolbar = ToolbarView(this, { pick(it) }, { pasteClip() },
            { dir -> swipe(if (dir < 0) com.involta.voice.keys.Swipe.LEFT else com.involta.voice.keys.Swipe.RIGHT) },
            onFix = { applyNeuralFix() })
        val f = KeyboardFrame(this, toolbar, pad)
        fullWidthWindow()
        debugView = null
        f.setPalette(palette())
        frame = f
        render()
        return f
    }

    /** Режим выреза камеры у окна клавиатуры, какой дала система (портрет — с ним, как до 258). */
    private var systemCutoutMode: Int? = null

    /**
     * Альбомная: окно клавиатуры — на всю ширину экрана и под вырезом камеры: без этого система
     * оставляет сбоку от выреза пустую полосу (на OnePlus — около 5 % ширины). Клавиши — по центру
     * экрана, без привязки к телефону. Портрет — режим системы: с режимом «под вырезом» отступ
     * полосы навигации снизу другой, и в 258 клавиатура в портрете съехала на 6 px вниз.
     */
    private fun fullWidthWindow() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val w = window?.window ?: return
        val default = systemCutoutMode ?: w.attributes.layoutInDisplayCutoutMode.also { systemCutoutMode = it }
        val dm = resources.displayMetrics
        val mode = when {
            !com.involta.voice.keys.LandscapeMetrics.underCutout(dm.widthPixels, dm.heightPixels) -> default
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else -> WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (w.attributes.layoutInDisplayCutoutMode != mode) w.attributes = w.attributes.apply { layoutInDisplayCutoutMode = mode }
    }

    /** Экранная клавиатура показывается и при подключённой физической (как у большинства клавиатур). */
    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        draft = if (RuInsertBridge.fieldOf(attribute).dictationEditor) com.involta.voice.dictation.DraftUndo.current else null
        if (!restarting) {
            freshJournal()
            beforeView = true
            dictatedBeforeView = false
        }
        // Текст из окна диктовки вставляется один раз, когда вернулось исходное поле.
        RuInsertBridge.onStartInput(this, attribute)
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        swipeSeq++
        swipeSpace = false
        // Повернули экран: режим выреза — по новой ориентации.
        fullWidthWindow()
        super.onStartInputView(info, restarting)
        editor = info
        cursor = if (info.initialSelStart >= 0 && info.initialSelStart == info.initialSelEnd) info.initialSelStart else -1
        if (!restarting) clearNeural()
        if (!restarting) {
            // Курсор — спросить у поля при первой правке: при повторном показе в том же поле info старый.
            if (!dictatedBeforeView) freshJournal()
            beforeView = false
            dictatedBeforeView = false
        } else if (info.initialSelStart >= 0) journal.selection(info.initialSelStart, info.initialSelEnd, SystemClock.uptimeMillis())
        // В поле пароля и до разблокировки телефона после перезагрузки микрофона нет.
        frame?.pad?.micVisible = !EnterRule.isPassword(info.inputType) && userUnlocked()
        if (!restarting) warmUpVoice()
        // Нейросеть — заранее, в фоне, один раз на процесс; не загрузилась — клавиатура без неё.
        if (!restarting && prefs.suggestions && com.involta.voice.BuildConfig.SAGE) neural.warmUp()
        enter = EnterRule.of(info.imeOptions, info.inputType)
        if (!restarting) {
            // Другое поле: касания и разбор прошлого слова к нему не относятся.
            touchesOf.values.forEach { it.reset() }
            lastFinished = null
            lastEntry = null
            pendingFinished = null
            sheet = EnterRule.startSheet(info.inputType)
            latch.reset()
            symbolReturn.reset()
            closePanel()
        }
        lang = prefs.current
        frame?.setPalette(palette())
        forgetCorrection()
        keepWord = null
        syncLang()
        if (prefs.suggestions) words.open()
        // Личный словарь Android — перечитать в фоне (слова идут в подсказки).
        if (!restarting && userUnlocked()) RuDictationState.peek()?.let { st -> Thread({ st.refreshSystemWords() }, "user-dict").start() }
        autoCapital()
        render()
    }

    override fun onFinishInput() {
        unhighlight()
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        swipeSeq++
        swipeSpace = false
        super.onFinishInputView(finishingInput)
        latch.reset()
        closePanel()
        words.cancel()
        clearNeural()
        frame?.typed = null
        frame?.suggestions = null
        frame?.clip = null
        frame?.pad?.savedWord = null
        // Замену последнего слова больше не отменят — в лог; и она подтверждена для обучения.
        SuggestLogStore.flush(this)
        learn { end() }
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // Выделили текст — слово не набирается: касаний нет.
        if (newSelStart != newSelEnd) touches.clear()
        cursor = if (newSelStart == newSelEnd) newSelStart else -1
        journal.selection(newSelStart, newSelEnd, SystemClock.uptimeMillis())
        refreshWords()
        checkNeural()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Памяти мало — нейросеть выгружается (загрузится при следующей проверке).
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) { neural.trim(); clearNeural() }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        neural.trim()
        clearNeural()
    }

    // ---- нейросеть исправления ошибок (SAGE) ----

    private lateinit var neural: NeuralHelper
    /** Позиция курсора в поле (без выделения); −1 — неизвестна или выделен текст. */
    private var cursor = -1
    /** Исправление на плашке ✦. */
    private var neuralFix: com.involta.voice.fix.Fix? = null

    private fun userWords(): Collection<String> =
        if (userUnlocked()) RuDictationState.peek()?.allWords().orEmpty() else emptyList()

    /**
     * Нейросеть — только в обычном текстовом поле с подсказками и русской раскладкой: не в
     * паролях, почте, адресной строке и полях без подсказок.
     */
    private fun neuralAllowed(): Boolean {
        // Нейросеть выключена в сборке (voicelab.sage): не грузится и не запускается.
        if (!com.involta.voice.BuildConfig.SAGE) return false
        if (editor == null || sheet != Sheet.LETTERS || lang != Lang.RU) return false
        val f = field()
        return SuggestionRow.allowed(prefs.suggestions, lang, f) && f.plainText && SuggestionRow.autocorrectAllowed(f)
    }

    private fun clearNeural() {
        unhighlight()
        neural.cancel()
        neuralFix = null
        neuralRun = null
        neuralFixes = emptyList()
        frame?.fix = null
    }

    /** Ответ нейросети: что проверялось (позиция в поле) и найденные замены слов. */
    private var neuralRun: com.involta.voice.fix.FixText.Input? = null
    private var neuralFixes: List<com.involta.voice.fix.Fix> = emptyList()
    /** Слово, подсвеченное в поле (composing span); null — подсветки нет. */
    private var highlight: com.involta.voice.fix.Fix? = null

    /**
     * После ввода или правки: исправление ✦ — пока его слово стоит в тексте; текущее предложение
     * до курсора (с набираемым словом) — на проверку (в фоне, с паузой; новый ввод отменяет
     * устаревший запрос).
     */
    private fun checkNeural() {
        val ic = currentInputConnection
        if (SystemClock.uptimeMillis() < neuralPauseUntil) { clearNeural(); return }
        if (ic == null || cursor < 0 || !neuralAllowed()) { clearNeural(); return }
        val before = ic.getTextBeforeCursor(com.involta.voice.fix.FixText.READ, 0) ?: run { clearNeural(); return }
        val inWord = ic.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetterOrDigit() == true
        val input = com.involta.voice.fix.FixText.sentence(before, cursor, inWord)
        // Исправили сами, стёрли или ушли в другое предложение — исправления нет.
        val keep = neuralFix?.takeIf {
            input != null && it.start >= input.start && com.involta.voice.fix.FixApply.stillThere(before, cursor, it)
        }
        showFix(keep, before)
        if (input == null) { neural.cancel(); return }
        neural.check(input) { run -> neuralDone(run) }
    }

    private fun neuralDone(run: NeuralHelper.Run) {
        val user = userWords().map { it.lowercase() }.toSet()
        val fixes = com.involta.voice.fix.WordAlign.fixes(run.input.text, run.output, run.input.start) { it.lowercase() in user }
        val ic = currentInputConnection ?: return
        if (cursor < 0 || !neuralAllowed()) return
        val before = ic.getTextBeforeCursor(com.involta.voice.fix.FixText.READ, 0) ?: return
        neuralRun = run.input
        neuralFixes = fixes
        // Модель подтверждает (или нет): исправление набираемого слова, иначе ближайшее, что ещё в тексте.
        showFix(com.involta.voice.fix.NeuralPick.shown(neuralFixes, before, cursor), before)
    }


    /** Исправление [fix] — в правую ячейку, его слово — подсветить в поле. */
    private fun showFix(fix: com.involta.voice.fix.Fix?, before: CharSequence) {
        // Слово оставили свайпом влево — его не исправлять.
        val shown = fix?.takeUnless { it.end == cursor && it.from == keepWord }
        neuralFix = shown
        frame?.fix = shown
        highlightWord(shown, before)
    }

    /**
     * Подсветить слово исправления в поле: composing span с полупрозрачным синим фоном (текст
     * тот же, курсор на месте). Любой ввод клавиатуры сначала снимает подсветку ([unhighlight]),
     * иначе поле заменило бы подсвеченное слово.
     */
    private fun highlightWord(fix: com.involta.voice.fix.Fix?, before: CharSequence) {
        if (fix == highlight) return
        val ic = currentInputConnection ?: return
        val edit = fix?.let { com.involta.voice.fix.FixApply.plan(before, cursor, it) }
        ic.beginBatchEdit()
        if (highlight != null) ic.finishComposingText()
        highlight = null
        if (fix != null && edit != null) {
            val styled = android.text.SpannableString(fix.from)
            styled.setSpan(android.text.style.BackgroundColorSpan(HIGHLIGHT_BG), 0, fix.from.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ic.setComposingRegion(fix.start, fix.end)
            ic.setComposingText(styled, 1)
            ic.setSelection(cursor, cursor)
            highlight = fix
        }
        ic.endBatchEdit()
    }

    /** Снять подсветку слова (перед любым вводом и правкой). */
    private fun unhighlight() {
        if (highlight == null) return
        highlight = null
        currentInputConnection?.finishComposingText()
    }

    /**
     * Тап по ✦: поставить вариант нейросети для набираемого слова [ctx] и разделитель [separator]
     * (слово выбрал пользователь — свайп влево его не откатывает). Пробел ([fresh]) вариант нейросети не
     * ставит ([com.involta.voice.fix.NeuralUse.onSeparator]): там только автозамена по касаниям.
     * true — замена сделана.
     */
    private fun neuralReplace(ctx: WordContext, wordTouches: List<com.involta.voice.words.Touch?>?, separator: String, fresh: Boolean): Boolean {
        if (!neuralAllowed() || cursor < 0 || ctx.typed.isEmpty()) return false
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val before = ic.getTextBeforeCursor(com.involta.voice.fix.FixText.READ, 0) ?: return false
        val fix = if (fresh) com.involta.voice.fix.NeuralUse.onSeparator(neuralRun, neuralFixes, before, cursor)
            else com.involta.voice.fix.NeuralUse.onTap(neuralFix, before, cursor)
        if (fix == null || fix.from != ctx.typed) return false
        unhighlight()
        val undoable = AutoCorrection.undoable(fix.from, fix.to, separator,
            if (fresh) AutoCorrection.By.SEPARATOR else AutoCorrection.By.TAP)
        note(ic) { now -> if (undoable != null) corrected(undoable, now) else replaced(fix.from, fix.to + separator, now) }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(fix.from.length, 0)
        ic.commitText(fix.to + separator, 1)
        ic.endBatchEdit()
        lastCorrection = undoable
        neuralFix = null
        frame?.fix = null
        wordFinished(ctx, wordTouches, fix.to, com.involta.voice.words.SuggestLog.How.NEURAL)
        return true
    }

    /**
     * Тап по ✦: набираемое слово — вариант и пробел (без отката свайпом); слово
     * раньше в предложении — заменить именно его (по позиции, если текст там тот же), курсор на месте.
     */
    private fun applyNeuralFix() {
        val fix = neuralFix ?: return
        val ctx0 = wordBefore()
        val t0 = touches.forWord(ctx0.typed)
        if (fix.end == cursor && neuralReplace(ctx0, t0, " ", fresh = false)) {
            Haptics.tick(this)
            touches.clear()
            learnStart()
            latch.consumed()
            autoCapital()
            render()
            return
        }
        val ic = currentInputConnection ?: return
        unhighlight()
        val before = ic.getTextBeforeCursor(com.involta.voice.fix.FixText.READ, 0)
        val edit = if (before == null || cursor < 0) null else com.involta.voice.fix.FixApply.plan(before, cursor, fix)
        neuralFix = null
        frame?.fix = null
        if (edit == null) return
        Haptics.tick(this)
        note(ic) { now -> replacedAt(edit.start, fix.from, edit.text, edit.cursor, now) }
        ic.beginBatchEdit()
        ic.setSelection(edit.start, edit.end)
        ic.commitText(edit.text, 1)
        ic.setSelection(edit.cursor, edit.cursor)
        ic.endBatchEdit()
        forgetCorrection()
        touches.clear()
    }

    // ---- подсказки и автокоррекция ----

    /** Поле для автозамены: подсказки включены, русская или английская раскладка, обычный текст без запрета подсказок (лист — любой). */
    private fun wordsField(): Boolean {
        if (!prefs.suggestions || (lang != Lang.RU && lang != Lang.EN) || editor == null) return false
        return periodAllowed() && SuggestionRow.autocorrectAllowed(field())
    }

    private fun field(): SuggestionRow.Field {
        val t = editor?.inputType ?: 0
        return SuggestionRow.Field(
            plainText = periodAllowed(),
            password = EnterRule.isPassword(t),
            noSuggestions = t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0,
            uri = !rawField && t and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
                t and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_URI,
        )
    }

    /** Слова по умолчанию возможны в этом поле и на этом листе (место в тексте — отдельно). */
    private fun startActive(): Boolean =
        sheet == Sheet.LETTERS && editor != null && SuggestionRow.showStart(prefs.suggestions, lang, field(), "")

    /** Клавиши на экране — для списков букв по касаниям (как их раскладывает поле клавиш). */
    private fun syncKeys() {
        syncLang()
        val p = frame?.pad ?: return
        if (p.width > 0) words.keys = com.involta.voice.words.KeyRects.of(p.width / resources.displayMetrics.density, p.digitsRow, lang, Landscape.shortSideDp(resources))
    }

    /**
     * Раскладка сменилась (глобус, настройки): словарь подсказок — её языка (открывается при первой
     * смене). Касания у каждого языка свои: набираемое слово откладывается в недавние, и после
     * возврата языка замена и слово на пробеле — прежние.
     */
    private fun syncLang() {
        if (words.lang == lang) return
        touches.clear()
        words.cancel()
        words.lang = lang
        if (prefs.suggestions) words.open()
    }

    /** Раскладка, на которой набрано слово [typed], — для картинки клавиатуры в логе подсказок. */
    private fun keyLayout(typed: String): com.involta.voice.words.KeyLayout? {
        val p = frame?.pad ?: return null
        if (p.width <= 0) return null
        return com.involta.voice.words.KeyLayout(lang, sheet, com.involta.voice.words.KeyLayout.caseOf(typed),
            p.digitsRow, p.width / resources.displayMetrics.density, Landscape.shortSideDp(resources))
    }

    private fun refreshWords() {
        syncKeys()
        refreshRow()
        refreshDebug()
    }

    private fun refreshRow() {
        val bar = frame ?: return
        val ic = currentInputConnection
        bar.clip = clipShown()?.let { ClipOffer.preview(it) }
        if (ic == null || !ic.getSelectedText(0).isNullOrEmpty()) {
            words.cancel()
            bar.typed = null
            bar.suggestions = null
            return
        }
        val before = ic.getTextBeforeCursor(64, 0) ?: ""
        // Лист знаков: слово, набранное на листе букв, пробел и знак исправляют и здесь — подсказка остаётся.
        if (!SuggestionRow.onSheet(sheet, WordContext.of(before).typed) || editor == null || !SuggestionRow.allowed(prefs.suggestions, lang, field())) {
            words.cancel()
            bar.typed = null
            bar.suggestions = null
            return
        }
        val f = field()
        // Слово не начато, курсор в начале предложения — слова по умолчанию (как у iPhone).
        if (sheet == Sheet.LETTERS && SuggestionRow.showStart(prefs.suggestions, lang, f, before)) {
            words.cancel()
            bar.typed = null
            bar.suggestions = SuggestionRow.start(startWords.top(lang))
            return
        }
        val ctx = WordContext.of(before)
        // Адресная строка: слова — только при наборе слова.
        if (ctx.typed.isEmpty() && !SuggestionRow.wordsBeforeTyping(f)) {
            words.cancel()
            bar.typed = null
            bar.suggestions = null
            return
        }
        // Слово оставили свайпом влево — плашки автозамены у него нет.
        val keep = keepWord
        bar.typed = ctx.typed
        words.suggest(ctx, touches.forWord(ctx.typed)) {
            val s = SuggestionRow.forField(it, f)
            // Автокоррекция выключена или слово вернули — пробел не заменяет: ни плашки, ни слова на пробеле.
            bar.suggestions = SuggestionRow.shown(s, ctx.typed, keep, prefs.autocorrect)
        }
    }

    /** Свежий скопированный текст — кроме поля пароля и «сырых» полей. */
    private fun clipShown(): String? {
        val t = editor?.inputType ?: return null
        if (EnterRule.isPassword(t) || rawField) return null
        return clips.current()
    }

    /** Тап по скопированному тексту: вставить его целиком; больше не предлагать. */
    private fun pasteClip() {
        val text = clipShown() ?: return
        unhighlight()
        swipeSeq++
        swipeSpace = false
        clips.dismiss()
        touches.clear()
        forgetCorrection()
        learner.unkeep()
        commit(text, whole = true)
        latch.consumed()
        autoCapital()
        render()
    }

    /** Только что введён разделитель: слово, которым начато предложение, — в личный счётчик. */
    private fun learnStart() {
        if (!startActive()) return
        val ic = currentInputConnection ?: return
        val word = SentenceStart.finishedWord(ic.getTextBeforeCursor(64, 0) ?: return) ?: return
        startWords.learn(lang, word)
    }

    /** Тап по подсказке: набранная часть слова заменяется словом и пробелом. */
    private fun pick(word: String) {
        unhighlight()
        swipeSeq++
        swipeSpace = false
        val picked = touches.forWord(wordBefore().typed)
        touches.clear()
        val ic = currentInputConnection ?: return
        forgetCorrection()
        val ctx = WordContext.of(ic.getTextBeforeCursor(64, 0) ?: "")
        wordFinished(ctx, picked, word, com.involta.voice.words.SuggestLog.How.PICKED)
        note(ic) { now -> if (selected(ic).isEmpty()) replaced(ctx.typed, "$word ", now) else clear() }
        ic.beginBatchEdit()
        if (ctx.typed.isNotEmpty()) ic.deleteSurroundingText(ctx.typed.length, 0)
        ic.commitText("$word ", 1)
        ic.endBatchEdit()
        learnStart()
        latch.consumed()
        autoCapital()
        render()
    }

    /**
     * Пробел или знак [separator] после слова: замена — ровно та, что на плашке (подсказки,
     * посчитанные с касаниями букв [wordTouches], взятыми до их сброса). Нет плашки — без замены.
     * true — замена сделана (разделитель уже вставлен).
     */
    private fun autocorrect(separator: String, wordTouches: List<com.involta.voice.words.Touch?>?): Boolean {
        // Знак с «123» и «#+=» исправляет слово так же, как с листа букв.
        if (!com.involta.voice.words.WordsGate.correction(wordsField(), prefs.autocorrect, sheet)) return false
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        unhighlight()
        syncKeys()
        val before = ic.getTextBeforeCursor(64, 0) ?: ""
        val ctx = WordContext.of(before)
        val fix = separatorFix(ctx, wordTouches, separator, before) ?: return false
        note(ic) { now -> corrected(AutoCorrection(ctx.typed, fix, separator), now) }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(ctx.typed.length, 0)
        ic.commitText(fix + separator, 1)
        ic.endBatchEdit()
        lastCorrection = AutoCorrection.undoable(ctx.typed, fix, separator, AutoCorrection.By.SEPARATOR)
        return true
    }

    /** На что разделитель заменит слово [ctx] в конце текста [before]; null — не заменит. */
    private fun separatorFix(ctx: WordContext, wordTouches: List<com.involta.voice.words.Touch?>?, separator: String, before: CharSequence): String? {
        val raw = com.involta.voice.words.SeparatorFix.decide(ctx, wordTouches, separator) { c, t -> words.now(c, t) }?.corrected ?: return null
        // Английское короткое слово с цифрой первой в начале предложения: «5he» → «The» (сборка 315).
        return if (lang != Lang.EN) raw else com.involta.voice.words.EnShortDigit.capital(raw, ctx.typed,
            before.toString().removeSuffix(ctx.typed), capsField())
    }

    /**
     * На что пробел заменил бы набираемое слово [ctx] (автозамена по плашке, в том числе деление
     * пробелом, или вариант ✦); null — не заменил бы.
     */
    private fun replacementBySpace(ctx: WordContext): String? {
        val ic = currentInputConnection ?: return null
        if (neuralAllowed() && cursor >= 0) {
            val before = ic.getTextBeforeCursor(com.involta.voice.fix.FixText.READ, 0)
            if (before != null) com.involta.voice.fix.NeuralUse.onSeparator(neuralRun, neuralFixes, before, cursor)
                ?.takeIf { it.from == ctx.typed }?.let { return it.to }
        }
        if (!com.involta.voice.words.WordsGate.correction(wordsField(), prefs.autocorrect, sheet)) return null
        syncKeys()
        return separatorFix(ctx, touches.forWord(ctx.typed), " ", ic.getTextBeforeCursor(64, 0) ?: "")
    }

    // ---- отмена и возврат (свайпы влево и вправо) ----

    /** Шаги ведутся в этом поле: не пароль и не «сырое» (в нём нет текста, с которым сверяться). */
    private fun journaled(): Boolean {
        if (draft?.recording?.invoke() == true) return false
        val t = (currentInputEditorInfo ?: editor)?.inputType ?: return false
        return !EnterRule.isPassword(t) && t and InputType.TYPE_MASK_CLASS != InputType.TYPE_NULL
    }

    /** Записать правку в журнал — до самой правки. Место курсора у поля спрашивается, только пока оно неизвестно. */
    private inline fun note(ic: android.view.inputmethod.InputConnection, edit: com.involta.voice.words.EditJournal.(Long) -> Unit) {
        if (!journaled()) return
        if (journal.caret < 0) {
            val et = extracted(ic)
            // Есть выделение — следующая правка заменит его: [selected] спросит текст.
            if (et != null && et.selectionStart != et.selectionEnd) cursor = -1
            journal.place(et?.let { it.startOffset + minOf(it.selectionStart, it.selectionEnd) }
                ?: cursor.takeIf { it >= 0 } ?: UNKNOWN_CARET)
        }
        journal.edit(SystemClock.uptimeMillis())
    }

    private fun extracted(ic: android.view.inputmethod.InputConnection): android.view.inputmethod.ExtractedText? =
        ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
            ?.takeIf { it.text != null && it.selectionStart >= 0 && it.selectionEnd >= 0 }

    /** Выделенный текст (его заменит ввод); выделения нет — без запроса к полю. */
    private fun selected(ic: android.view.inputmethod.InputConnection): String =
        if (cursor >= 0) "" else ic.getSelectedText(0)?.toString().orEmpty()

    /** Диктовка вставляет [text] в поле (зовётся до вставки): отменяется одним шагом. */
    fun dictated(ic: android.view.inputmethod.InputConnection, text: String) {
        if (beforeView) dictatedBeforeView = true
        journal.move(-1, SystemClock.uptimeMillis())
        note(ic) { now -> inserted(text, ic.getSelectedText(0)?.toString().orEmpty(), now) }
    }

    /** Текст поля для сверки; null — есть выделение. Поле не отдаёт весь текст — только перед курсором. */
    private fun fieldText(ic: android.view.inputmethod.InputConnection): com.involta.voice.words.EditJournal.Window? {
        if (!ic.getSelectedText(0).isNullOrEmpty()) return null
        extracted(ic)?.let { et ->
            if (et.selectionStart != et.selectionEnd) return null
            return com.involta.voice.words.EditJournal.Window(et.text.toString(), et.startOffset, et.startOffset + et.selectionStart)
        }
        if (journal.caret < 0) journal.place(UNKNOWN_CARET)
        val before = ic.getTextBeforeCursor(maxOf(64, journal.reach), 0)?.toString() ?: return null
        return com.involta.voice.words.EditJournal.Window(before, journal.caret - before.length, journal.caret)
    }

    /**
     * Свайп влево: отменить последний шаг. Автозамена — вернуть исходное («Привет » → «Прмвет», курсор
     * в конце слова; знак и перенос остаются): обучение — отмена (первая — счёт, вторая — запрет пары),
     * в логе — отмена. Набираемое слово пробел заменил бы — сначала оставить набранное: текст не
     * меняется, отмена засчитается, когда слово закончат. true — что-то отменено.
     */
    private fun undo(): Boolean {
        val ic = currentInputConnection ?: return false
        if (!journaled()) return false
        draft?.before?.invoke(true)
        val w = fieldText(ic) ?: return false
        when (val act = journal.left(w) { replacementBySpace(it) } ?: return false) {
            // ✦ для этого слова тоже не нужен.
            is com.involta.voice.words.EditJournal.Left.Keep ->
                ic.getTextBeforeCursor(com.involta.voice.fix.FixText.READ, 0)?.let { showFix(neuralFix, it) }
            is com.involta.voice.words.EditJournal.Left.Undo -> {
                if (!apply(ic, act.change, w)) return false
                val step = act.change.step
                step.correction?.let { c ->
                    learn { undone(c.original, c.corrected, separatorKept = c.separator != " ") }
                    // Запись лога — только об этом слове: после него могли закончить другие.
                    if (step.logSeq == finishedSeq) { if (explainedSeq == finishedSeq) SuggestLogStore.undone() else revertedSeq = finishedSeq }
                }
            }
        }
        stepDone()
        return true
    }

    /** Свайп вправо: вернуть отменённое. В обучение не пишется: отмена остаётся засчитанной. */
    private fun redo(): Boolean {
        val ic = currentInputConnection ?: return false
        if (!journaled() || !journal.canRedo) return false
        draft?.before?.invoke(false)
        val w = fieldText(ic) ?: return false
        if (!apply(ic, journal.right(w) ?: return false, w)) return false
        stepDone()
        return true
    }

    /**
     * Выполнить шаг в поле. Перед правкой текст у курсора сверяется ещё раз — до beginBatchEdit: поля на
     * Compose выполняют правки только в конце пачки и внутри неё отдают прежний текст.
     */
    private fun apply(ic: android.view.inputmethod.InputConnection, c: com.involta.voice.words.EditJournal.Change, w: com.involta.voice.words.EditJournal.Window): Boolean {
        unhighlight()
        val here = ic.getTextBeforeCursor(c.expected.length + 1, 0) ?: ""
        // Правка не у курсора: [w] уже сверено с шагом, здесь — что [w] и поле говорят об одном месте.
        val ok = if (c.at == w.caret) c.fits(here)
            else com.involta.voice.words.EditJournal.same(here, w.before(w.caret)?.takeLast(c.expected.length + 1) ?: "")
        if (!ok) { journal.clear(); return false }
        ic.beginBatchEdit()
        if (c.at != w.caret) ic.setSelection(c.at, c.at)
        if (c.erase > 0) ic.deleteSurroundingText(c.erase, 0)
        if (c.insert.isNotEmpty()) ic.commitText(c.insert, 1)
        ic.endBatchEdit()
        journal.applied(c, SystemClock.uptimeMillis())
        return true
    }

    /** После отмены или возврата: касания, последняя замена, отметка «оставлено», Shift и подсказки — по новому тексту. */
    private fun stepDone() {
        touches.clear()
        lastCorrection = journal.lastCorrection
        val kept = journal.keptPair
        if (kept != null) learner.keep(kept.first, kept.second, lang, field()) else learner.unkeep()
        autoCapital()
        render()
    }

    /** Тап по плашке ✦ под клавишами (портрет) — как по ✦ в строке подсказок. */
    override fun fix() = applyNeuralFix()

    /**
     * Свайп-ввод: палец провели по буквам без отрыва. Словарь подбирает слово в фоне; слово
     * встаёт с пробелом (как подсказка, в регистре Shift). Слова нет, а путь — ещё и жест
     * ([fallback]) — выполняем жест: отмену, возврат или скрытие клавиатуры.
     */
    override fun swipeTyped(path: List<com.involta.voice.words.SwipePoint>, fallback: com.involta.voice.keys.Swipe) {
        val f = field()
        val allowed = editor != null && sheet == Sheet.LETTERS && SuggestionRow.allowed(prefs.suggestions, lang, f) &&
            !rawField && !f.password && userUnlocked()
        val rects = if (allowed) swipeRects() else null
        if (!allowed || rects == null) {
            if (fallback != com.involta.voice.keys.Swipe.NONE) swipe(fallback)
            return
        }
        val seq = ++swipeSeq
        val l = lang
        val len = swipeLength(path)
        val straight = swipeDeviation(path) <= SWIPE_STRAIGHT_DP
        words.swipe(path, l, rects) { matches ->
            if (seq != swipeSeq) return@swipe
            // Словарь ещё не открывался — ничего не делаем и жест не выполняем.
            if (matches == null) return@swipe
            val best = matches.firstOrNull()
            if (best == null) {
                if (fallback != com.involta.voice.keys.Swipe.NONE) swipe(fallback)
                return@swipe
            }
            // Путь — ещё и жест (отмена, возврат, скрыть): слово важнее жеста, только если оно
            // уверенное. Отмена и возврат — прямой короткий рывок вбок; слово — это заметный
            // путь (как «да» на всю строку) или путь с поворотами.
            val take = when (fallback) {
                com.involta.voice.keys.Swipe.NONE -> true
                com.involta.voice.keys.Swipe.DOWN -> best.cost <= SWIPE_CONFIDENT
                com.involta.voice.keys.Swipe.RIGHT, com.involta.voice.keys.Swipe.LEFT ->
                    best.cost <= SWIPE_CONFIDENT && (len >= SWIPE_WORD_LEN || !straight)
            }
            if (take) applySwipe(best.word) else swipe(fallback)
        }
    }

    /** Насколько путь пальца отклоняется от прямой между концами, dp. */
    private fun swipeDeviation(path: List<com.involta.voice.words.SwipePoint>): Float {
        if (path.size < 3) return 0f
        val a = path.first()
        val b = path.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len2 = dx * dx + dy * dy
        if (len2 < 0.01f) return 0f
        var worst = 0f
        for (i in 1 until path.size - 1) {
            val p = path[i]
            val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / len2).coerceIn(0f, 1f)
            val ex = p.x - (a.x + t * dx)
            val ey = p.y - (a.y + t * dy)
            val d = kotlin.math.sqrt(ex * ex + ey * ey)
            if (d > worst) worst = d
        }
        return worst
    }

    /** Длина пути пальца по точкам, dp. */
    private fun swipeLength(path: List<com.involta.voice.words.SwipePoint>): Float {
        var len = 0f
        for (i in 1 until path.size) {
            val dx = path[i].x - path[i - 1].x
            val dy = path[i].y - path[i - 1].y
            len += kotlin.math.sqrt(dx * dx + dy * dy)
        }
        return len
    }

    /** Клавиши текущей раскладки в dp (с альбомной, если повернули) — для свайп-ввода. */
    private fun swipeRects(): com.involta.voice.words.KeyRects? {
        val p = frame?.pad ?: return null
        if (p.width <= 0) return null
        return com.involta.voice.words.KeyRects.of(p.width / resources.displayMetrics.density, p.digitsRow, lang,
            Landscape.shortSideDp(resources))
    }

    /** Слово свайп-ввода: в регистре Shift и с пробелом; шаг журнала — свайп влево его отменяет. */
    private fun applySwipe(word: String) {
        val ic = currentInputConnection
        unhighlight()
        // Нейросеть после свайпа не проверяет: её подсветка-исправление мешает набору свайпами.
        neuralPauseUntil = SystemClock.uptimeMillis() + NEURAL_PAUSE_MS
        frame?.pad?.savedWord = null
        touches.clear()
        forgetCorrection()
        learner.unkeep()
        val text = swipeCase(word) + " "
        if (ic != null) {
            // Недописанное слово перед курсором заменяется словом свайпа, а не приклеивается к нему.
            val ctx = WordContext.of(ic.getTextBeforeCursor(64, 0) ?: "")
            note(ic) { now -> if (selected(ic).isEmpty()) replaced(ctx.typed, text, now) else clear() }
            ic.beginBatchEdit()
            if (ctx.typed.isNotEmpty()) ic.deleteSurroundingText(ctx.typed.length, 0)
            ic.commitText(text, 1)
            ic.endBatchEdit()
        } else {
            commit(text, whole = true)
        }
        // Пробел после слова вставили сами: знак препинания встанет вплотную к слову.
        swipeSpace = true
        latch.consumed()
        autoCapital()
        render()
    }

    /** Знак [sign] вплотную к слову после свайпа: «слово, » вместо «слово , ». */
    private fun attachPunctuation(sign: String): Boolean {
        if (sign.length != 1 || sign[0] !in ATTACH_SIGNS) return false
        val ic = currentInputConnection ?: return false
        if (!ic.getSelectedText(0).isNullOrEmpty()) return false
        val before = ic.getTextBeforeCursor(2, 0) ?: return false
        if (before.length != 2 || before[1] != ' ' || !before[0].isLetterOrDigit()) return false
        unhighlight()
        note(ic) { now -> replaced(" ", "$sign ", now) }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(1, 0)
        ic.commitText("$sign ", 1)
        ic.endBatchEdit()
        return true
    }

    private fun swipeCase(word: String): String = when (latch.case) {
        LetterCase.LOWER -> word
        LetterCase.UPPER_LOCKED -> word.uppercase()
        else -> word.replaceFirstChar { it.uppercaseChar() }
    }

    /**
     * Тап по плашке «+ слово» (портрет): слово как набрано — в «Словарь» (и в hotwords диктовки),
     * сразу за ним пробел (как по нажатию пробела: курсор дальше, можно писать следующее слово).
     * Слово становится личным: пробел и ✦ его больше не исправляют, в подсказках оно идёт первым.
     * На месте плашки — недолгая отметка «✓ слово».
     */
    override fun keepTyped() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(64, 0) ?: return
        val word = WordContext.of(before).typed
        if (word.isEmpty()) return
        unhighlight()
        // Пробел сразу после тапа слово не заменит, даже если «Словарь» ещё не перечитан.
        keepWord = word
        clearNeural()
        val app = applicationContext
        val st = RuDictationState.peek()
        if (st != null) {
            if (st.learned.add(word, com.involta.voice.dictation.RuEngineConfig.terms(this).hotwords + st.systemCache) ==
                ru.voicelab.variants.LearnedHotwords.Add.OK) st.engine.requestReload()
        } else {
            Thread({
                val s = RuDictationState.get(app)
                if (s.learned.add(word, com.involta.voice.dictation.RuEngineConfig.terms(app).hotwords + s.systemCache) ==
                    ru.voicelab.variants.LearnedHotwords.Add.OK) s.engine.requestReload()
            }, "keep-word").start()
        }
        // Слово оставлено как набрано-и сразу пробел: автозамены нет (keepWord), курсор после пробела.
        space()
        frame?.pad?.savedWord = word
        frame?.postDelayed({ if (frame?.pad?.savedWord == word) frame?.pad?.savedWord = null }, SAVED_SHOW_MS)
    }

    override fun swipe(s: com.involta.voice.keys.Swipe): Boolean {
        swipeSpace = false
        when (s) {
            // Как системный «назад».
            com.involta.voice.keys.Swipe.DOWN -> { requestHideSelf(0); return true }
            com.involta.voice.keys.Swipe.NONE -> return false
            // Вибрация — только если отменили или вернули.
            com.involta.voice.keys.Swipe.LEFT -> if (!undo()) return false
            com.involta.voice.keys.Swipe.RIGHT -> if (!redo()) return false
        }
        Haptics.tick(this)
        return true
    }

    override val canRedo: Boolean get() = journal.canRedo

    /** Долгое нажатие на «0» — окно отладки (в портрете и в альбомной). */
    override fun debug() = openDebug()

    /** Замена больше не отменяется: свайп влево её не вернёт. */
    private fun forgetCorrection() {
        lastCorrection = null
    }

    /** Ряд цифр над буквами — всегда (настройки больше нет, старое значение не читается). */
    private fun options() = GridOptions(digitsRow = true)

    private fun render() {
        refreshWords()
        val grid = Sheets.build(sheet, lang, options())
        frame?.pad?.show(grid, if (sheet == Sheet.LETTERS) latch.case else LetterCase.LOWER, enter.kind, lang.short)
    }

    /** Поле просит заглавную в начале предложения — Shift включается сам. */
    private fun autoCapital() {
        if (sheet != Sheet.LETTERS) return
        val info = editor ?: return
        val ic = currentInputConnection ?: return
        latch.suggest(ic.getCursorCapsMode(info.inputType) != 0)
    }

    /** Поле просит заглавные (предложения, слова или все) — как для автозаглавной Shift. */
    private fun capsField(): Boolean = (editor?.inputType ?: 0) and
        (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0

    private val rawField: Boolean
        get() = (editor?.inputType ?: 0) and InputType.TYPE_MASK_CLASS == InputType.TYPE_NULL

    // ---- панели ----

    /** Долгое нажатие на глобус и шестерёнка в окне отладки: экран настроек клавиатуры. */
    private fun openSettings() {
        closePanel()
        requestHideSelf(0)
        startActivity(android.content.Intent(this, com.involta.voice.settings.SettingsActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    /**
     * Микрофон: полноэкранное окно диктовки. Если клавиатура открыта в поле самого окна
     * (правка после «Стоп»), диктовка продолжается в нём же.
     */
    private fun openDictation() {
        unhighlight()
        closePanel()
        // До разблокировки после перезагрузки голоса нет (микрофон скрыт).
        if (!userUnlocked()) return
        val field = RuInsertBridge.fieldOf(editor ?: currentInputEditorInfo)
        // Поле окна редактора (по метке, не по пакету) — диктовка продолжается в окне; целью оно не бывает.
        if (RuEditorActivity.keyboardMic(field)) return
        RuEditorActivity.open(this, field)
    }

    private fun panelHeight(): Int {
        val f = frame ?: return 0
        return f.pad.heightFor(if (f.width > 0) f.width else resources.displayMetrics.widthPixels)
    }

    private fun openEmoji() {
        val f = frame ?: return
        val groups = emoji ?: return
        val p = palette()
        val panel = EmojiPanel(this, p, groups, { recents.list }, lang.lettersLabel,
            onPick = { e -> commit(e, whole = true); recents.push(e); prefs.recentEmoji = recents.list },
            onErase = { erase() },
            onBack = { closePanel() })
        f.showPanel(panel, panelHeight())
    }

    private fun closePanel() {
        val f = frame ?: return
        if (!f.panelShown) return
        f.showPanel(null, 0)
        render()
    }

    /** Ввести [text]; [whole] — отменяется отдельным шагом (эмодзи, вставка), иначе — вместе со словом. */
    private fun commit(text: String, whole: Boolean = false) {
        val ic = currentInputConnection ?: return
        unhighlight()
        note(ic) { now -> selected(ic).let { if (whole) inserted(text, it, now) else typed(text, it, now) } }
        if (rawField) text.forEach { sendKeyChar(it) } else ic.commitText(text, 1)
    }

    // ---- KeySink ----

    /** Касания букв текущего слова (для опечаток); только в памяти. У каждого языка — свои. */
    private val touchesOf = Lang.entries.associateWith { com.involta.voice.words.WordTouches() }
    private val touches get() = touchesOf.getValue(words.lang)
    private var pendingTouch: com.involta.voice.words.Touch? = null

    override fun keyTouch(dx: Float, dy: Float, hit: com.involta.voice.words.KeyHit?) {
        pendingTouch = com.involta.voice.words.Touch(dx, dy, hit)
    }

    override fun type(text: String) {
        unhighlight()
        swipeSeq++
        frame?.pad?.savedWord = null
        val typed = if (sheet == Sheet.LETTERS) latch.apply(text) else text
        val autoSpace = swipeSpace
        swipeSpace = false
        // Пробел после свайпа не явный: знак ставится вплотную к слову, а не через пробел.
        if (autoSpace && attachPunctuation(typed)) {
            symbolReturn.typed(sheet)
            clips.dismiss()
            latch.consumed()
            autoCapital()
            render()
            return
        }
        // Знак после слова — слово закончено (для отладки: разбор до сброса касаний).
        val ends = typed.length == 1 && !typed[0].isLetterOrDigit() && typed[0] != '-' && typed[0] != '\''
        val ctx0 = if (ends) wordBefore() else null
        val t0 = ctx0?.let { touches.forWord(it.typed) }
        // Слово дописывают — оно уже не то, которое оставили свайпом.
        if (!ends) learner.unkeep()
        touches.typed(typed, pendingTouch)
        pendingTouch = null
        forgetCorrection()
        val keep = keepWord
        keepWord = null
        if (typed.length == 1 && correctsOn(typed[0]) && ctx0?.typed != keep && autocorrect(typed, t0)) {
            ctx0?.let { wordFinished(it, t0, lastCorrection?.corrected ?: it.typed, com.involta.voice.words.SuggestLog.How.AUTOCORRECT) }
            learnStart()
            // Как без замены: знак с листа знаков — затем пробел вернёт к буквам.
            symbolReturn.typed(sheet)
            clips.dismiss()
            latch.consumed()
            autoCapital()
            render()
            return
        }
        ctx0?.let { wordFinished(it, t0, it.typed, com.involta.voice.words.SuggestLog.How.TYPED) }
        commit(typed)
        if (typed.length == 1 && correctsOn(typed[0])) learnStart()
        symbolReturn.typed(sheet)
        // Начали набирать — строка снова для слов.
        clips.dismiss()
        latch.consumed()
        autoCapital()
        render()
    }

    /** Провели с «?123» на знак: знак вводится, и сразу назад к [back]. */
    override fun slideType(text: String, back: Sheet) {
        unhighlight()
        swipeSeq++
        val autoSpace = swipeSpace
        swipeSpace = false
        if (autoSpace && attachPunctuation(text)) {
            symbolReturn.reset()
            sheet = back
            if (sheet == Sheet.LETTERS) autoCapital()
            render()
            return
        }
        val ctx0 = wordBefore()
        if (text.first().let { it.isLetterOrDigit() || it == '-' || it == '\'' }) learner.unkeep()
        wordFinished(ctx0, touches.forWord(ctx0.typed), ctx0.typed, com.involta.voice.words.SuggestLog.How.TYPED)
        touches.clear()
        forgetCorrection()
        commit(text)
        symbolReturn.reset()
        sheet = back
        if (sheet == Sheet.LETTERS) autoCapital()
        render()
    }

    /** Пробел после знака на листе символов — к буквам (как у iPhone); в поле для цифр — нет. */
    private fun returnAfterSpace() {
        val numeric = editor?.let { EnterRule.startSheet(it.inputType) != Sheet.LETTERS } ?: false
        if (symbolReturn.space(sheet, numeric)) sheet = Sheet.LETTERS
    }

    override fun space() {
        unhighlight()
        swipeSeq++
        swipeSpace = false
        frame?.pad?.savedWord = null
        val ctx0 = wordBefore()
        val t0 = touches.forWord(ctx0.typed)
        val keep = keepWord
        keepWord = null
        touches.clear()
        returnAfterSpace()
        val ic = currentInputConnection
        // Пробел-пробел — точка: всегда (настройки больше нет).
        if (ic != null && periodAllowed() &&
            DoubleSpace.period(ic.getTextBeforeCursor(2, 0) ?: "") && ic.getSelectedText(0).isNullOrEmpty()
        ) {
            // Пробел-пробел после слова: «слово. », дальше — с заглавной.
            note(ic) { now -> replaced(" ", ". ", now) }
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            if (sheet == Sheet.LETTERS) latch.suggest(true)
            forgetCorrection()
            render()
            return
        }
        forgetCorrection()
        // Вариант нейросети пробел не ставит (только по нажатию ✦): NeuralUse.onSeparator — всегда нет.
        if (ctx0.typed != keep && neuralReplace(ctx0, t0, " ", fresh = true)) {
            learnStart()
            autoCapital()
            render()
            return
        }
        if (ctx0.typed != keep && autocorrect(" ", t0)) {
            wordFinished(ctx0, t0, lastCorrection?.corrected ?: ctx0.typed, com.involta.voice.words.SuggestLog.How.AUTOCORRECT)
            learnStart()
            autoCapital()
            render()
            return
        }
        wordFinished(ctx0, t0, ctx0.typed, com.involta.voice.words.SuggestLog.How.TYPED)
        commit(" ")
        learnStart()
        autoCapital()
        render()
    }

    /** Точка двойным пробелом — в обычных текстовых полях (не пароль, адрес, почта, не «сырое» поле). */
    private fun periodAllowed(): Boolean {
        val t = editor?.inputType ?: return false
        if (rawField || t and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        val v = t and InputType.TYPE_MASK_VARIATION
        return v != InputType.TYPE_TEXT_VARIATION_PASSWORD && v != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD &&
            v != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD && v != InputType.TYPE_TEXT_VARIATION_URI &&
            v != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS && v != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
    }

    /**
     * Пробел ведёт курсор: на символ влево или вправо. В обычном поле — по выделению из
     * InputConnection (на краях текста стоит), в поле без него — стрелками.
     */
    override fun moveCursor(delta: Int): Boolean {
        val ic = currentInputConnection ?: return false
        unhighlight()
        val et = if (rawField) null else ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        if (et?.text == null) {
            sendDownUpKeyEvents(if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
            journal.move(-1, SystemClock.uptimeMillis())
            return true
        }
        val len = et.startOffset + et.text.length
        val pos = et.startOffset + et.selectionEnd
        val target = (pos + delta).coerceIn(0, len)
        if (target == pos && et.selectionStart == et.selectionEnd) return false
        ic.setSelection(target, target)
        journal.move(target, SystemClock.uptimeMillis())
        return true
    }

    /**
     * ⌫ только стирает: нажатие — один символ (выделение — целиком), автозамену не откатывает
     * (отмена — свайп влево). Стёрт только разделитель после замены — её ещё можно отменить
     * свайпом; стёрта буква заменённого слова — замена не подтверждена (правка, не отмена).
     */
    override fun erase() {
        unhighlight()
        swipeSeq++
        swipeSpace = false
        frame?.pad?.savedWord = null
        touches.erased()
        learner.unkeep()
        val c = lastCorrection
        lastCorrection = null
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        val before = ic.getTextBeforeCursor(maxOf(16, c?.let { it.corrected.length + it.separator.length } ?: 0), 0)
        when {
            !selected.isNullOrEmpty() -> {
                note(ic) { now -> erasedSelection(selected.toString(), now) }
                ic.commitText("", 1)
            }
            rawField || before.isNullOrEmpty() -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            else -> {
                val n = lastGraphemeLength(before)
                if (c != null) {
                    lastCorrection = com.involta.voice.words.CorrectionUndo.afterErase(c, before, n)
                    if (lastCorrection == null && com.involta.voice.words.CorrectionUndo.edits(c, before)) learner.edited()
                }
                note(ic) { now -> erased(before.takeLast(n).toString(), before.toString(), now) }
                ic.deleteSurroundingText(n, 0)
            }
        }
        autoCapital()
        render()
    }

    /** Длина последнего видимого символа (эмодзи из нескольких кодов стирается целиком). */
    private fun lastGraphemeLength(text: CharSequence): Int {
        val s = text.toString()
        val it = BreakIterator.getCharacterInstance()
        it.setText(s)
        val end = it.last()
        val start = it.previous()
        return if (start == BreakIterator.DONE) s.length else (end - start).coerceAtLeast(1)
    }

    override fun enter() {
        unhighlight()
        swipeSeq++
        swipeSpace = false
        val ctx0 = wordBefore()
        val t0 = touches.forWord(ctx0.typed)
        val keep = keepWord
        keepWord = null
        touches.clear()
        forgetCorrection()
        val ic = currentInputConnection
        val info = editor
        // Нейросеть по Enter ничего не заменяет (как и по пробелу) — только автозамена словаря.
        if (ic != null && enter.kind == EnterKind.NEW_LINE && info != null && EnterRule.isMultiLine(info.inputType)) {
            // ↵↵ после строки — точка в её конце (как двойной пробел): «строка↵» → «строка.↵↵».
            if (ctx0.typed.isEmpty() && periodAllowed() && ic.getSelectedText(0).isNullOrEmpty() &&
                com.involta.voice.keys.DoubleEnter.period(ic.getTextBeforeCursor(2, 0) ?: "")
            ) {
                note(ic) { now -> replaced("\n", ".\n\n", now) }
                ic.beginBatchEdit()
                ic.deleteSurroundingText(1, 0)
                ic.commitText(".\n\n", 1)
                ic.endBatchEdit()
                learn { end() }
                autoCapital()
                render()
                return
            }
            // Перенос строки — как пробел: замена, отмена свайпом влево, обучение подтверждает следующее.
            if (ctx0.typed != keep && autocorrect("\n", t0)) {
                wordFinished(ctx0, t0, lastCorrection?.corrected ?: ctx0.typed, com.involta.voice.words.SuggestLog.How.AUTOCORRECT)
                learnStart()
                autoCapital()
                render()
                return
            }
            wordFinished(ctx0, t0, ctx0.typed, com.involta.voice.words.SuggestLog.How.TYPED, sent = true)
            learn { end() }
            commit("\n")
            autoCapital()
            render()
            return
        }
        // Отправка (действие поля или Enter однострочного поля): слово уходит как набрано, без автозамены.
        wordFinished(ctx0, t0, ctx0.typed, com.involta.voice.words.SuggestLog.How.TYPED, sent = true)
        // Ввод или отправка — последняя автозамена подтверждена.
        learn { end() }
        if (ic == null) return
        if (enter.kind == EnterKind.NEW_LINE) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            journal.move(-1, SystemClock.uptimeMillis())
            autoCapital()
            render()
        } else {
            ic.performEditorAction(enter.actionId)
        }
    }

    override fun shift() {
        latch.tap(SystemClock.uptimeMillis())
        render()
    }

    override fun page(tap: Tap.Page) {
        sheet = tap.to
        symbolReturn.reset()
        if (sheet == Sheet.LETTERS) autoCapital()
        render()
    }

    override fun globe() {
        lang = LangCycle.next(lang, prefs.languages)
        prefs.current = lang
        // С листа символов — на буквы нового языка; в цифровом поле лист прежний.
        val start = editor?.let { EnterRule.startSheet(it.inputType) } ?: Sheet.LETTERS
        val to = LangCycle.sheetAfterGlobe(sheet, start)
        if (to != sheet) {
            sheet = to
            symbolReturn.reset()
            autoCapital()
        }
        render()
    }

    override fun globeHold() = openSettings()

    override fun emoji() = openEmoji()

    override fun mic() = openDictation()

    // ---- отладка подсказок ----

    private var debugView: DebugPanelView? = null
    /** Последнее законченное слово и что вставлено: разбор — пока курсор сразу после него. */
    private var lastFinished: Pair<com.involta.voice.words.Explanation, String>? = null
    /** Запись лога о [lastFinished] — для «Поделиться» (отмена автозамены отмечается в ней же). */
    private var lastEntry: com.involta.voice.words.SuggestLog.Entry? = null
    /** Законченное слово (вставленное), чей разбор ещё считается в фоне: окно пока не меняется. */
    private var pendingFinished: String? = null
    /** Номера законченных слов: разбор считается в фоне, а автозамену могут отменить раньше. */
    private var finishedSeq = 0
    /** Номер запроса разбора для окна: показывается только последний. */
    private var debugSeq = 0
    private var explainedSeq = 0
    private var revertedSeq = -1

    private fun wordBefore(): WordContext =
        WordContext.of(currentInputConnection?.getTextBeforeCursor(64, 0) ?: "")

    /** Окно отладки (всегда, без настройки); уже открыто — ничего. */
    private fun openDebug() {
        val f = frame ?: return
        if (debugView != null) return
        val v = DebugPanelView(this, onClose = { closeDebug() }, onSettings = { openSettings() }, onShare = { shareDebug() })
        f.showDebug(v)
        debugView = v
        refreshDebug()
    }

    /** Файл JSON о слове в окне отладки — в системное меню «Поделиться». */
    private fun shareDebug() {
        val v = debugView ?: return
        val x = v.explanation?.takeIf { shareable(it) } ?: return
        // Слово закончено — с тем, что вставлено; ещё набирается — без этого.
        val entry = lastEntry?.takeIf { it.explanation == x && wordBefore().typed.isEmpty() }
        DebugShare.share(this, if (entry != null) com.involta.voice.words.DebugExport.Word.finished(entry, v.noAutocorrect)
            else com.involta.voice.words.DebugExport.Word.typing(x, keyLayout(x.typed), v.noAutocorrect))
    }

    /** Делиться можно там же, где ведётся лог: не пароль, не адрес и не почта, телефон разблокирован. */
    private fun shareable(x: com.involta.voice.words.Explanation?): Boolean =
        x != null && !x.touchesOnly && editor != null && !field().password && userUnlocked() &&
            com.involta.voice.words.SuggestLog.allowed(lang, field())

    private fun closeDebug() {
        if (debugView == null) return
        frame?.showDebug(null)
        debugView = null
        frame?.pad?.debugTouches = emptyList()
    }

    private fun showExplanation(x: com.involta.voice.words.Explanation?, note: String?) {
        val v = debugView ?: return
        // Причина, заметка и разбор — за один раз: одно перестроение окна (сборка 320).
        v.show(when {
            !prefs.autocorrect -> com.involta.voice.words.DebugTable.OFF
            !SuggestionRow.autocorrectAllowed(field()) -> SuggestionRow.noAutocorrectReason(field())
            // Слово вернули свайпом: пробел сразу после него замену не сделает.
            x != null && x.decision.autocorrect != null && x.typed == keepWord -> com.involta.voice.words.DebugTable.KEPT
            else -> null
        }, note, x, shareable(x))
        frame?.pad?.debugTouches = com.involta.voice.words.DebugWord.dots(x)
    }

    /** Окно открыто: разбор набираемого слова, а если слово не начато — последнего набранного. */
    private fun refreshDebug() {
        val v = debugView ?: return
        if (editor == null || field().password) {
            showExplanation(null, "Поле пароля: касания не показываются.")
            return
        }
        val before = currentInputConnection?.getTextBeforeCursor(64, 0) ?: ""
        val ctx = WordContext.of(before)
        val noWords = noWordsReason()
        if (noWords != null) {
            // Английская раскладка, поле без подсказок: словаря нет, а таблица касаний — есть.
            if (ctx.typed.isEmpty()) {
                val idle = com.involta.voice.words.DebugWord.idle(before, lastFinished?.second, pendingFinished)
                if (idle == com.involta.voice.words.DebugWord.Idle.KEEP) return
                val last = lastFinished?.takeIf { idle == com.involta.voice.words.DebugWord.Idle.LAST }
                showExplanation(last?.first, if (last != null) "Последнее набранное слово." else "Подсказок здесь нет: $noWords.")
            } else showExplanation(com.involta.voice.words.Explanation.touchesOnly(ctx.typed, touches.forWord(ctx.typed), "подсказок нет: $noWords"), null)
            return
        }
        if (ctx.typed.isEmpty()) {
            // Разбор законченного слова ещё считается — окно и точки не трогать (не мигать).
            // Стёрли слово целиком или ушли от него — пусто (без точек).
            val idle = com.involta.voice.words.DebugWord.idle(before, lastFinished?.second, pendingFinished)
            if (idle == com.involta.voice.words.DebugWord.Idle.KEEP) return
            val last = lastFinished?.takeIf { idle == com.involta.voice.words.DebugWord.Idle.LAST }
            showExplanation(last?.first, if (last != null) "Последнее набранное слово." else "Слово не начато.")
            return
        }
        // Пока считалось, слово могли стереть или уйти курсором — устаревший разбор не показывать.
        val seq = ++debugSeq
        words.explain(ctx, touches.forWord(ctx.typed)) { x ->
            if (debugView === v && seq == debugSeq) showExplanation(x, if (x == null) "Словарь ещё открывается." else null)
        }
    }

    /**
     * Слово [ctx] перед курсором закончено (вставлено [inserted]): его разбор — в окно и в лог
     * (всегда). Не в полях пароля, адреса, почты и без подсказок.
     */
    /** Почему здесь нет словаря подсказок (а окно отладки показывает только касания); null — словарь есть. */
    private fun noWordsReason(): String? = when {
        !SuggestionRow.allowed(prefs.suggestions, lang, field()) -> if (prefs.suggestions) "пароль, почта или адрес без подсказок" else "подсказки выключены"
        else -> null
    }

    private fun wordFinished(ctx: WordContext, wordTouches: List<com.involta.voice.words.Touch?>?, inserted: String, how: com.involta.voice.words.SuggestLog.How, sent: Boolean = false) {
        if (ctx.typed.isEmpty() || editor == null || field().password) return
        // Обучение: пароли, адреса, почта, поля без подсказок — нет (Learned.allowedRu / allowedEn).
        val f = field()
        val l = lang
        learn { finished(ctx.typed, inserted, how, l, f) }
        noWordsReason()?.let { why ->
            // Без словаря: в окне отладки — касания законченного слова, в лог не пишется.
            lastFinished = com.involta.voice.words.Explanation.touchesOnly(ctx.typed, wordTouches, "подсказок нет: $why") to inserted
            refreshDebug()
            return
        }
        if (!com.involta.voice.words.SuggestLog.allowed(lang, field())) return
        val seq = ++finishedSeq
        if (how == com.involta.voice.words.SuggestLog.How.AUTOCORRECT || how == com.involta.voice.words.SuggestLog.How.NEURAL) journal.mark(seq)
        pendingFinished = inserted
        val noAuto = !SuggestionRow.autocorrectAllowed(field())
        val layout = keyLayout(ctx.typed)
        words.explain(ctx, wordTouches) { found ->
            // Адресная строка: решение в логе — как на деле, без автозамены.
            val x = if (found == null || !noAuto) found else com.involta.voice.words.SuggestionRow.withoutAutocorrect(found, "адресная строка — автозамены нет")
            explainedSeq = seq
            if (seq == finishedSeq) pendingFinished = null
            if (x == null) { refreshDebug(); return@explain }
            // Отправил вводом слово не из словаря, и автозамена его бы не тронула — слабый сигнал «моё».
            if (sent && how == com.involta.voice.words.SuggestLog.How.TYPED && x.typedFreq == null && x.decision.autocorrect == null &&
                x.candidates.none { it.source == com.involta.voice.words.Explanation.Source.USER && it.word.equals(ctx.typed, ignoreCase = true) })
                learn { sent(ctx.typed, l, f) }
            lastFinished = x to inserted
            val entry = com.involta.voice.words.SuggestLog.Entry(x, inserted, how, undone = revertedSeq == seq, time = System.currentTimeMillis(), layout = layout)
            lastEntry = entry
            SuggestLogStore.finish(this, entry)
            refreshDebug()
        }
    }

    private companion object {
        /** Знаки, перед которыми исправляется опечатка (как перед пробелом). */
        fun correctsOn(c: Char) = com.involta.voice.words.HelpText.correctsOn(c)
        /** Подсветка слова, которое исправит нейросеть: синий #3D8BF5 с прозрачностью 30 % — читается в светлой и тёмной теме. */
        const val HIGHLIGHT_BG = 0x4D3D8BF5
        /** Поле не говорит, где курсор: шаги считаются от условного места. */
        const val UNKNOWN_CARET = 1_000_000
        /** Сколько видна отметка «✓ слово» после добавления в «Словарь», мс. */
        const val SAVED_SHOW_MS = 1500L
        /** Свайп-ввод по пути-жесту (отмена, возврат, скрыть): слово принимается, только если так близко. */
        const val SWIPE_CONFIDENT = 26f
        /** Свайп-ввод длиннее этого — уже не рывок отмены/возврата, dp. */
        const val SWIPE_WORD_LEN = 130f
        /** Отклонение пути от прямой до этого — прямой рывок (отмена, возврат), dp. */
        const val SWIPE_STRAIGHT_DP = 16f
        /** Сколько после свайп-ввода нейросеть не проверяет текст, мс. */
        const val NEURAL_PAUSE_MS = 500L
        /** Знаки, которые после свайпа встают вплотную к слову (закрывающие и разделительные). */
        const val ATTACH_SIGNS = ".,!?;:…)]}»”›"
    }
}
