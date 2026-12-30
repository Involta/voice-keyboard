package com.involta.voice.settings

import com.involta.voice.R
import androidx.compose.ui.res.stringResource
import android.content.Intent
import com.involta.voice.ime.SuggestLogStore
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SwitchDefaults
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.setup.SetupFlow
import com.involta.voice.setup.SetupMode
import com.involta.voice.setup.SetupState
import com.involta.voice.setup.SetupStep

/** Настройки при запуске с иконки: включение клавиатуры, языки, ряд цифр, тема. */
class SettingsActivity : ComponentActivity() {
    private lateinit var prefs: KeyboardPrefs
    /** Растёт при возврате на экран — статус клавиатуры перечитывается. */
    private val resumes = mutableIntStateOf(0)
    /** Тема клавиатуры: по ней же красится и экран настроек. */
    private val theme = mutableStateOf(ThemeChoice.WHITE)
    /**
     * Мастер вместо настроек: первая настройка или починка (клавиатуру выключили или выбрали
     * другую); null — настройки.
     */
    private val wizard = mutableStateOf<SetupMode?>(null)
    /** Шаги идущей починки (по ним — сегменты сверху). */
    private val repairPlan = mutableStateOf(emptyList<SetupStep>())
    /** «Позже» на микрофоне в идущей починке (не запоминается). */
    private var repairMicLater = false
    /** Ответ на системный запрос микрофона — шаг мастера пересчитывается. */
    private val micRequest = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        resumes.intValue++
    }
    /** Открыт экран «Словарь». */
    private val dictionary = mutableStateOf(false)
    /** Открыт экран «Лог автозамены». */
    private val suggestLog = mutableStateOf(false)
    /** Открыт экран «Исправления». */
    private val learned = mutableStateOf(false)
    /** Открыта «Справка по жестам». */
    private val gestureHelp = mutableStateOf(false)
    /** Открыт экран «Сниппеты». */
    private val snippets = mutableStateOf(false)
    /** «Словарь» менялся: модель перечитает hotwords один раз — при выходе из него или с экрана. */
    private var dictionaryChanged = false

    private fun applyDictionary() {
        if (!dictionaryChanged) return
        dictionaryChanged = false
        com.involta.voice.dictation.RuDictationState.get(this).engine.requestReload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        prefs = KeyboardPrefs(this)
        theme.value = prefs.theme
        checkSetup()
        // Файлы проверены (метки, перенос копии модели) — может понадобиться загрузка недостающего.
        SetupFiles.get(this).whenPrepared { checkSetup() }
        setContent {
            val choice = theme.value
            val dark = choice.isDark(this)
            LaunchedEffect(dark) {
                // Значки статус-бара и полосы навигации: светлые на тёмном экране, тёмные на белом.
                val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            // Только чёрный, белый и серый: светлый — белый фон, тёмный — чёрный.
            val scheme = if (dark) monoDark(Color.Black) else monoLight
            // Шрифт приложения — Involta Volki (размеры и жирность — как были).
            val volkiTypography = androidx.compose.runtime.remember { com.involta.voice.volkiTypography(com.involta.voice.Volki.family(this)) }
            MaterialTheme(colorScheme = scheme, typography = volkiTypography) {
                Surface(Modifier.fillMaxSize()) {
                    // Возврат на экран, смена клавиатуры в системе, выход с подэкрана — нужен ли мастер.
                    LaunchedEffect(resumes.intValue, dictionary.value, learned.value, suggestLog.value, gestureHelp.value, snippets.value) { checkSetup() }
                    // Мастер — только в портрете (280); настройки поворачиваются как обычно.
                    val inWizard = wizard.value != null
                    LaunchedEffect(inWizard) {
                        requestedOrientation = if (inWizard) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                    // Подэкраны — стандартным сдвигом: вперёд — справа налево, назад — обратно.
                    val page = when {
                        wizard.value != null -> Page.WIZARD
                        dictionary.value -> Page.DICTIONARY
                        gestureHelp.value -> Page.GESTURES
                        learned.value -> Page.LEARNED
                        suggestLog.value -> Page.LOG
                        snippets.value -> Page.SNIPPETS
                        else -> Page.MAIN
                    }
                    androidx.compose.animation.AnimatedContent(page, label = "page", transitionSpec = {
                        val t = if (initialState == Page.WIZARD || targetState == Page.WIZARD) {
                            // Мастер — без анимации.
                            androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                        } else {
                            val forward = targetState != Page.MAIN
                            val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(300, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                            val fade = androidx.compose.animation.core.tween<Float>(300)
                            (androidx.compose.animation.slideInHorizontally(spec) { if (forward) it else -it / 4 } + androidx.compose.animation.fadeIn(fade)) togetherWith
                                (androidx.compose.animation.slideOutHorizontally(spec) { if (forward) -it / 4 else it } + androidx.compose.animation.fadeOut(fade))
                        }
                        // Подэкран — поверх главного и когда въезжает, и когда уезжает.
                        t.targetContentZIndex = if (targetState == Page.MAIN) 0f else 1f
                        t
                    }) { p -> Surface(Modifier.fillMaxSize()) { Page(p) } }
                }
            }
        }
    }

    /** Экран настроек: главный, подэкраны, мастер. */
    private enum class Page { MAIN, DICTIONARY, LEARNED, LOG, GESTURES, SNIPPETS, WIZARD }

    @Composable
    private fun Page(p: Page) {
                    if (p == Page.WIZARD) Wizard()
                    else if (p == Page.DICTIONARY) {
                        // Тот же список, что у диктовки (одно состояние на процесс).
                        val state = com.involta.voice.dictation.RuDictationState.get(this)
                        val source = remember {
                            object : DictionarySource {
                                override fun load() = state.allWords(state.refreshSystemWords())
                                override fun delete(word: String) = state.learned.delete(word)
                                override fun add(word: String) = state.learned.add(word,
                                    com.involta.voice.dictation.RuEngineConfig.terms(this@SettingsActivity).hotwords + state.systemCache)
                            }
                        }
                        DictionaryScreen(source, changed = { dictionaryChanged = true }) {
                            applyDictionary()
                            dictionary.value = false
                        }
                    } else if (p == Page.LEARNED) {
                        // Один общий список RU и EN, новые сверху (сборка 330): хранилища раздельные.
                        val langs = com.involta.voice.ime.LearnedStore.LANGS
                        val store = { l: com.involta.voice.keys.Lang -> com.involta.voice.ime.LearnedStore.of(this, l) }
                        LearnedScreen({ com.involta.voice.words.Learned.merged(langs.mapNotNull { store(it) }) },
                            { row -> store(row.lang)?.remove(row); com.involta.voice.ime.LearnedStore.save(this, row.lang) },
                            { langs.forEach { l -> store(l)?.clear(); com.involta.voice.ime.LearnedStore.save(this, l) } }) { learned.value = false }
                    } else if (p == Page.GESTURES) {
                        GestureHelpScreen { gestureHelp.value = false }
                    } else if (p == Page.SNIPPETS) {
                        SnippetsScreen { snippets.value = false }
                    } else if (p == Page.LOG) {
                        SuggestLogScreen({ SuggestLogStore.lines(this) }, { SuggestLogStore.remove(this, it) }, { SuggestLogStore.clear(this) }) { suggestLog.value = false }
                    } else Screen()
    }

    /** Выбор в диалоге клавиатур не вызывает onResume — следим за самой настройкой. */
    private val imeObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { resumes.intValue++ }
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++
    }

    override fun onStart() {
        super.onStart()
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, imeObserver)
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_INPUT_METHODS), false, imeObserver)
    }

    override fun onStop() {
        applyDictionary()
        contentResolver.unregisterContentObserver(imeObserver)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) resumes.intValue++
    }

    private fun isEnabled(): Boolean =
        getSystemService(InputMethodManager::class.java)?.enabledInputMethodList?.any { it.packageName == packageName } == true

    private fun isSelected(): Boolean =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true

    @Composable
    private fun Screen() {
        resumes.intValue
        var autocorrect by remember { mutableStateOf(prefs.autocorrect) }
        var gestures by remember { mutableStateOf(prefs.dictationGestures) }
        var musicPause by remember { mutableStateOf(prefs.musicPause) }
        var numbers by remember { mutableStateOf(prefs.dictationNumbers) }
        var send by remember { mutableStateOf(prefs.dictationSend) }
        var sendWord by remember { mutableStateOf(prefs.dictationSendWord) }
        var snippetsEnabled by remember { mutableStateOf(prefs.snippetsEnabled) }
        val snippetCount = remember(snippets.value) { SnippetStore.all(this).size }
        val logSize = remember(suggestLog.value) { SuggestLogStore.size(this) }
        var picked by theme
        var probe by remember { mutableStateOf("") }

        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = ROW_BLEED, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Involta Voice Keyboard", fontSize = 28.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))

            // Одним списком с тонкими разделителями (сборка 270): языков нет — всегда русский и английский.
            SwitchRow(stringResource(R.string.settings_autocorrect), autocorrect, stringResource(R.string.settings_autocorrect_hint)) { autocorrect = it; prefs.autocorrect = it }
            Divider()
            SwitchRow(stringResource(R.string.settings_gestures), gestures, stringResource(R.string.settings_gestures_hint)) {
                gestures = it; prefs.dictationGestures = it
            }
            Divider()
            SwitchRow(stringResource(R.string.settings_music_pause), musicPause, stringResource(R.string.settings_music_pause_hint)) {
                musicPause = it; prefs.musicPause = it
            }
            Divider()
            SwitchRow(stringResource(R.string.settings_numbers), numbers, stringResource(R.string.settings_numbers_hint)) {
                numbers = it; prefs.dictationNumbers = it
            }
            Divider()
            SwitchRow(stringResource(R.string.settings_send), send, stringResource(R.string.settings_send_hint)) {
                send = it; prefs.dictationSend = it
            }
            if (send) {
                OutlinedTextField(
                    sendWord, { sendWord = it; prefs.dictationSendWord = it },
                    Modifier.fillMaxWidth().padding(horizontal = 0.dp, vertical = 2.dp),
                    label = { Text(stringResource(R.string.settings_send_word)) },
                    placeholder = { Text(ru.voicelab.variants.DictationRewrite.SEND_COMMAND) },
                    singleLine = true,
                )
                Hint(stringResource(R.string.settings_send_word_hint))
            }
            Divider()
            SwitchRow(stringResource(R.string.settings_snippets), snippetsEnabled, stringResource(R.string.settings_snippets_hint)) {
                snippetsEnabled = it; prefs.snippetsEnabled = it
            }
            Divider()
            NavRow(stringResource(R.string.settings_snippets_list), stringResource(R.string.settings_snippets_list_hint, snippetCount)) { snippets.value = true }
            Divider()
            NavRow(stringResource(R.string.settings_suggest_log), stringResource(R.string.settings_suggest_log_hint, logSize)) { suggestLog.value = true }
            Divider()
            NavRow(stringResource(R.string.settings_learned), stringResource(R.string.settings_learned_hint)) { learned.value = true }
            Divider()
            NavRow(stringResource(R.string.settings_dictionary), stringResource(R.string.settings_dictionary_hint)) { dictionary.value = true }
            Divider()
            NavRow(stringResource(R.string.gestures_title), stringResource(R.string.settings_gesture_help_hint)) { gestureHelp.value = true }
            Divider()
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (t in ThemeChoice.entries) ThemeCard(t, picked == t, Modifier.weight(1f)) { picked = t; prefs.theme = t }
            }
            Spacer(Modifier.height(4.dp))
            Hint(stringResource(R.string.settings_debug_hint))

            Text(stringResource(R.string.settings_probe), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
            OutlinedTextField(probe, { probe = it }, Modifier.fillMaxWidth(), placeholder = { Text(stringResource(R.string.settings_probe_hint)) })
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.settings_version, appVersion()), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text(stringResource(R.string.about_dictionaries), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center)
            Text(stringResource(R.string.about_morph), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center)
            var ofl by remember { mutableStateOf(false) }
            Text(stringResource(R.string.about_font),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clickable { ofl = true }, textAlign = TextAlign.Center)
            if (ofl) LicenseDialog("Involta Volki — SIL Open Font License 1.1", "licenses/OFL-Volki.txt") { ofl = false }
            Text(stringResource(R.string.about_fix),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp), textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
        }
    }

    /** Полный текст лицензии из assets — в окне с прокруткой. */
    @Composable
    private fun LicenseDialog(title: String, asset: String, onClose: () -> Unit) {
        val body = remember(asset) {
            runCatching { assets.open(asset).bufferedReader().use { it.readText() } }.getOrDefault("")
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onClose,
            confirmButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
            title = { Text(title) },
            text = {
                Text(body, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(rememberScrollState()))
            },
        )
    }

    /** «1.0 (307)»: версия и номер сборки (versionCode из BuildConfig). */
    private fun appVersion(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    }.getOrDefault("?") + " (${com.involta.voice.BuildConfig.VERSION_CODE})"

    /** Белый экран с чёрным акцентом (кнопки, переключатели, радио) — без фиолетового Material. */
    private val monoLight = lightColorScheme(
        primary = Color.Black, onPrimary = Color.White,
        primaryContainer = Color(0xFFE4E4E4), onPrimaryContainer = Color.Black,
        secondary = Color.Black, onSecondary = Color.White,
        secondaryContainer = Color(0xFFE4E4E4), onSecondaryContainer = Color.Black,
        tertiary = Color.Black, onTertiary = Color.White,
        background = Color.White, onBackground = Color.Black,
        surface = Color.White, onSurface = Color.Black,
        surfaceVariant = Color(0xFFEDEDED), onSurfaceVariant = Color(0xFF5E5E5E),
        surfaceTint = Color.Black, outline = Color(0xFF8C8C8C), outlineVariant = Color(0xFFDADADA),
    )

    /** Тёмный экран: акцент белый (чёрный на чёрном не виден). */
    private fun monoDark(bg: Color) = darkColorScheme(
        primary = Color.White, onPrimary = Color.Black,
        primaryContainer = Color(0xFF2E2E2E), onPrimaryContainer = Color.White,
        secondary = Color.White, onSecondary = Color.Black,
        secondaryContainer = Color(0xFF2E2E2E), onSecondaryContainer = Color.White,
        tertiary = Color.White, onTertiary = Color.Black,
        background = bg, onBackground = Color.White,
        surface = bg, onSurface = Color.White,
        surfaceVariant = Color(0xFF262626), onSurfaceVariant = Color(0xFFB0B0B0),
        surfaceTint = Color.White, outline = Color(0xFF8C8C8C), outlineVariant = Color(0xFF3A3A3A),
        surfaceContainerHigh = Color(0xFF1E1E1E), surfaceContainer = Color(0xFF1A1A1A),
    )

    private fun setupState(files: SetupFiles?) = SetupState(
        enabled = isEnabled(),
        selected = isSelected(),
        mic = com.involta.voice.dictation.RuMicPermission.has(this),
        micLater = prefs.micLater,
        filesReady = files?.ready() ?: true,
    )

    /**
     * Открыть мастер, если он нужен: не пройден — первая настройка; клавиатура не включена или
     * не выбрана — починка. Пока открыт подэкран («Словарь» и т. п.) — не перебивать, проверка
     * повторится при выходе с него. Идущий мастер не трогается.
     */
    private fun checkSetup() {
        if (wizard.value != null || dictionary.value || learned.value || suggestLog.value || gestureHelp.value || snippets.value) return
        // Не хватает файлов (обновление со сборки с моделями в APK, новая версия в files.txt) — починка
        // с шагом загрузки недостающего. Пока SetupFiles не проверил файлы — считается, что хватает.
        val files = SetupFiles.get(this)
        val mode = SetupFlow.mode(prefs.setupDone, isEnabled(), isSelected(), files.ready()) ?: return
        if (mode == SetupMode.REPAIR) {
            repairPlan.value = SetupFlow.repairPlan(setupState(files))
            repairMicLater = false
        }
        wizard.value = mode
    }

    /** Мастер: шаг — по фактическому состоянию; возврат из системных окон пересчитывает его. */
    @Composable
    private fun Wizard() {
        resumes.intValue
        val files = remember { SetupFiles.get(this) }
        files.status.value
        val mode = wizard.value ?: return
        files.prepared.value
        val state = setupState(files)
        val repairStep = if (mode == SetupMode.REPAIR) {
            // Выключили клавиатуру посреди починки — шаги добавляются.
            val plan = SetupFlow.repairPlan(state, repairPlan.value)
            if (plan != repairPlan.value) repairPlan.value = plan
            SetupFlow.repairStep(plan, state, repairMicLater)
        } else null
        if (mode == SetupMode.REPAIR && repairStep == null) {
            // Починка закончена — сразу настройки.
            LaunchedEffect(Unit) { wizard.value = null }
            return
        }
        val step = repairStep ?: SetupFlow.step(state)
        val segments = if (mode == SetupMode.REPAIR) SetupFlow.segments(repairPlan.value, step) else SetupFlow.segments(step)
        var askMetered by remember { mutableStateOf(false) }
        fun download() { if (files.metered()) askMetered = true else files.start() }
        LaunchedEffect(step) {
            if (step == SetupStep.DOWNLOAD) {
                files.refreshProgress()
                if (files.status.value == SetupFiles.Status.IDLE) download()
            }
        }
        SetupWizard(step, segments, files, SetupActions(
            enable = { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
            select = { pick() },
            mic = { askMic() },
            micLater = {
                if (mode == SetupMode.REPAIR) repairMicLater = true else prefs.micLater = true
                resumes.intValue++
            },
            download = { download() },
            pause = { files.pause() },
            finish = { prefs.setupDone = true; wizard.value = null },
        ))
        if (askMetered) androidx.compose.material3.AlertDialog(
            onDismissRequest = { askMetered = false },
            title = { Text(stringResource(R.string.metered_title)) },
            text = { Text(stringResource(R.string.metered_text, SetupFlow.mb(files.total - files.done.longValue))) },
            confirmButton = { androidx.compose.material3.TextButton({ askMetered = false; files.start() }) { Text(stringResource(R.string.download)) } },
            dismissButton = { androidx.compose.material3.TextButton({ askMetered = false }) { Text(stringResource(R.string.later)) } },
        )
    }

    /** Запрос микрофона; если система больше не спрашивает — настройки приложения. */
    private fun askMic() {
        val perm = android.Manifest.permission.RECORD_AUDIO
        if (prefs.micAsked && !shouldShowRequestPermissionRationale(perm)) {
            com.involta.voice.dictation.RuMicPermission.openSettings(this)
        } else {
            prefs.micAsked = true
            micRequest.launch(perm)
        }
    }

    private fun pick() {
        getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Тонкий разделитель между пунктами. */
@Composable
private fun Divider() {
    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.bleed(ROW_BLEED).clickable { onChange(!checked) }.padding(horizontal = ROW_BLEED, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        // Включён — дорожка цвета текста (чёрная / белая), бегунок — цвета фона; выключен — серая.
        val c = MaterialTheme.colorScheme
        Switch(checked, onChange, colors = SwitchDefaults.colors(
            checkedTrackColor = c.onSurface, checkedThumbColor = c.surface, checkedBorderColor = c.onSurface,
            uncheckedTrackColor = c.surfaceVariant, uncheckedThumbColor = if (c.surface == Color.Black) Color.Black else Color.White,
            uncheckedBorderColor = c.surfaceVariant,
        ))
    }
}

/** Карточка темы: мини-клавиатура и подпись; выбранная — толстая рамка цвета текста, подпись жирная. */
@Composable
private fun ThemeCard(theme: ThemeChoice, selected: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier.clip(shape)
            .border(if (selected) 3.dp else 1.dp, if (selected) c.onSurface else c.outlineVariant, shape)
            .background(if (c.surface == Color.Black) Color(0xFF1C1C1C) else Color.White)
            .clickable(onClick = onSelect).padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MiniKeyboard(theme, Modifier.fillMaxWidth().aspectRatio(1.75f))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(theme.title), style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Мини-клавиатура темы: 3 ряда по 5 клавиш; у «Системной» левая половина светлая, правая тёмная. */
@Composable
private fun MiniKeyboard(theme: ThemeChoice, modifier: Modifier) {
    val lightBg = Color(0xFFE2E3E6); val lightKey = Color.White
    val darkBg = Color(0xFF2C2C2E); val darkKey = Color(0xFF5A5A5E)
    Canvas(modifier) {
        val r = CornerRadius(6.dp.toPx())
        fun board(bg: Color, key: Color) {
            drawRoundRect(bg, cornerRadius = r)
            val pad = size.width * 0.06f
            val gap = size.width * 0.035f
            val cols = 5; val rows = 3
            val kw = (size.width - 2 * pad - (cols - 1) * gap) / cols
            val kh = (size.height - 2 * pad - (rows - 1) * gap) / rows
            for (row in 0 until rows) for (col in 0 until cols)
                drawRoundRect(key, Offset(pad + col * (kw + gap), pad + row * (kh + gap)), Size(kw, kh), CornerRadius(2.dp.toPx()))
        }
        when (theme) {
            ThemeChoice.WHITE -> board(lightBg, lightKey)
            ThemeChoice.BLACK -> board(darkBg, darkKey)
            ThemeChoice.SYSTEM -> {
                clipRect(right = size.width / 2f) { board(lightBg, lightKey) }
                clipRect(left = size.width / 2f) { board(darkBg, darkKey) }
            }
        }
    }
}
