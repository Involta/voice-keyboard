package com.involta.voice.settings

import com.involta.voice.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.involta.voice.dictation.RuDictation
import com.involta.voice.dictation.RuDictationListener
import com.involta.voice.dictation.RuDictationState
import com.involta.voice.dictation.RuDraftText
import com.involta.voice.setup.SetupFlow
import com.involta.voice.setup.SetupStep
import com.involta.voice.setup.SetupVoiceCheck
import com.involta.voice.setup.SetupVoiceCheck.State
import com.involta.voice.setup.SetupVoiceCheck.active
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Действия кнопок мастера. */
internal class SetupActions(
    val enable: () -> Unit,
    val select: () -> Unit,
    val mic: () -> Unit,
    val micLater: () -> Unit,
    val download: () -> Unit,
    val pause: () -> Unit,
    val finish: () -> Unit,
)

/**
 * Мастер первоначальной настройки: сверху сегменты шагов (как в сторис), под ними значок и
 * «Involta Voice Keyboard»; по центру — большая линейная иконка шага, ниже — заголовок и подсказка,
 * внизу — одна большая кнопка.
 */
@Composable
internal fun SetupWizard(
    step: SetupStep,
    segments: List<Float>,
    files: SetupFiles,
    micGranted: Boolean,
    actions: SetupActions,
) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (f in segments) {
                Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(c.outlineVariant)) {
                    if (f > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(c.onSurface))
                }
            }
        }
        Row(Modifier.padding(start = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // Клавиатура без подписи «voice» (284): «Involta Voice Keyboard» — по центру значка. Значок приложения не меняется.
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(com.involta.voice.R.drawable.wizard_header_icon), null,
                Modifier.size(38.dp), tint = c.onSurface)
            Spacer(Modifier.width(10.dp))
            Text("Involta Voice Keyboard", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.onSurface)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(if (step == SetupStep.DONE) 28.dp else 56.dp))
            StepIcon(step, Modifier.size(if (step == SetupStep.DONE) 110.dp else 150.dp).align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(if (step == SetupStep.DONE) 24.dp else 48.dp))
            when (step) {
                SetupStep.ENABLE -> {
                    Title(stringResource(R.string.wizard_enable_title), center = true)
                    Body(withBoldName(stringResource(R.string.wizard_enable_text)), center = true)
                }
                SetupStep.SELECT -> {
                    Title(stringResource(R.string.wizard_select_title), center = true)
                    Body(withBoldName(stringResource(R.string.wizard_select_text)), center = true)
                }
                SetupStep.MIC -> {
                    Title(stringResource(R.string.wizard_mic_title), center = true)
                    Body(buildAnnotatedString { append(stringResource(R.string.wizard_mic_text)) }, center = true)
                }
                SetupStep.DOWNLOAD -> Download(files)
                SetupStep.DONE -> {
                    Title(stringResource(R.string.wizard_done_title), center = true)
                    Body(buildAnnotatedString { append(stringResource(R.string.wizard_done_text)) }, center = true)
                    Spacer(Modifier.height(24.dp))
                    VoiceCheckCard(micGranted = micGranted, onRequestMic = actions.mic)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            when (step) {
                SetupStep.ENABLE -> Primary(stringResource(R.string.wizard_enable_button), actions.enable)
                SetupStep.SELECT -> Primary(stringResource(R.string.wizard_select_button), actions.select)
                SetupStep.MIC -> {
                    // «Позже» над кнопкой: «Разрешить микрофон» внизу, на месте кнопок других шагов.
                    TextButton(actions.micLater, Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.later), fontSize = 15.sp, color = c.onSurfaceVariant)
                    }
                    Primary(stringResource(R.string.wizard_mic_button), actions.mic)
                }
                SetupStep.DOWNLOAD -> when (files.status.value) {
                    SetupFiles.Status.RUNNING -> Ghost(stringResource(R.string.wizard_pause), actions.pause)
                    SetupFiles.Status.PAUSED -> Ghost(stringResource(R.string.wizard_continue), actions.download)
                    SetupFiles.Status.FAILED -> Primary(stringResource(R.string.retry), actions.download)
                    else -> Primary(stringResource(R.string.download), actions.download)
                }
                SetupStep.DONE -> Primary(stringResource(R.string.wizard_done_button), actions.finish)
            }
        }
    }
}

/** Быстрая проверка микрофона и распознавания речи на финальном шаге мастера. */
@Composable
private fun VoiceCheckCard(micGranted: Boolean, onRequestMic: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var state by remember { mutableStateOf<State>(State.Idle) }
    var activeDictation by remember { mutableStateOf<RuDictation?>(null) }
    var generation by remember { mutableStateOf(0) }

    fun cancelDictation() {
        generation++
        activeDictation?.cancel()
        activeDictation = null
        state = SetupVoiceCheck.onCancel()
    }

    fun startDictation() {
        if (!micGranted) {
            onRequestMic()
            return
        }
        if (state.active) return
        val token = ++generation
        state = SetupVoiceCheck.onStart(micGranted = true)
        val appContext = context.applicationContext
        scope.launch {
            val engine = withContext(Dispatchers.IO) { RuDictationState.get(appContext).engine }
            if (token != generation) return@launch
            val dictation = RuDictation(
                context = appContext,
                engine = engine,
                scope = scope,
                listener = object : RuDictationListener {
                    override fun onLoading(loading: Boolean) {
                        if (token == generation) state = SetupVoiceCheck.onLoading(state, loading)
                    }

                    override fun onLevel(level: Float) {
                        if (token == generation) state = SetupVoiceCheck.onLevel(state, level)
                    }

                    override fun onPartial(text: RuDraftText) {
                        if (token == generation) state = SetupVoiceCheck.onPartial(state, text.full)
                    }

                    override fun onFinal(text: RuDraftText) {
                        if (token != generation) return
                        activeDictation = null
                        state = SetupVoiceCheck.onFinal(state, text.full)
                    }

                    override fun onError(message: String) {
                        if (token != generation) return
                        activeDictation = null
                        state = SetupVoiceCheck.onError(message)
                    }
                },
                shown = { lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) },
            )
            activeDictation = dictation
            dictation.start()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && (state.active || activeDictation != null)) {
                cancelDictation()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            generation++
            activeDictation?.cancel()
            activeDictation = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, c.outlineVariant, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.wizard_voice_check_title),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        when (val s = state) {
            State.Idle -> {
                Text(
                    text = stringResource(
                        if (micGranted) R.string.wizard_voice_check_hint else R.string.wizard_voice_check_no_mic,
                    ),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            is State.Loading -> {
                LevelBar(s.level)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.wizard_voice_check_loading),
                    fontSize = 14.sp,
                    color = c.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            is State.Listening -> {
                LevelBar(s.level)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = s.text.ifEmpty { stringResource(R.string.wizard_voice_check_listening) },
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = if (s.text.isEmpty()) c.onSurfaceVariant else c.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
            is State.Result -> {
                Text(
                    text = s.text.ifEmpty { stringResource(R.string.wizard_voice_check_empty) },
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    color = if (s.text.isEmpty()) c.onSurfaceVariant else c.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
            is State.Error -> {
                Text(
                    text = s.message,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = c.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        when {
            !micGranted -> Ghost(stringResource(R.string.wizard_mic_button), onRequestMic)
            state.active -> Ghost(stringResource(R.string.wizard_voice_check_stop)) {
                activeDictation?.stop()
            }
            state is State.Result -> Ghost(stringResource(R.string.wizard_voice_check_again)) {
                startDictation()
            }
            state is State.Error -> Ghost(stringResource(R.string.retry)) {
                startDictation()
            }
            else -> Ghost(stringResource(R.string.wizard_voice_check_start)) {
                startDictation()
            }
        }
    }
}

@Composable
private fun LevelBar(level: Float) {
    val c = MaterialTheme.colorScheme
    val clamped = level.coerceIn(0.06f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(c.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(clamped)
                .clip(RoundedCornerShape(3.dp))
                .background(c.onSurface),
        )
    }
}

/** Шаг 4: один общий прогресс на все файлы. */
@Composable
private fun Download(files: SetupFiles) {
    val c = MaterialTheme.colorScheme
    val done = files.done.longValue
    val total = files.total
    Title(stringResource(R.string.wizard_download_title))
    Body(buildAnnotatedString { append(stringResource(R.string.wizard_download_text)) })
    Spacer(Modifier.height(24.dp))
    val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 1f
    Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceVariant)) {
        if (fraction > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(RoundedCornerShape(3.dp)).background(c.onSurface))
    }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(stringResource(R.string.wizard_download_size, SetupFlow.mb(done), SetupFlow.mb(total)), Modifier.weight(1f), fontSize = 15.sp, color = c.onSurface)
        Text("${SetupFlow.percent(done, total)}%", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.onSurface)
    }
    if (files.status.value == SetupFiles.Status.FAILED) {
        Text(stringResource(R.string.wizard_download_failed), Modifier.padding(top = 10.dp),
            fontSize = 14.sp, color = c.onSurfaceVariant)
    }
}

@Composable
private fun Title(text: String, center: Boolean = false) {
    Text(text, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface, textAlign = if (center) TextAlign.Center else TextAlign.Start)
}

@Composable
private fun Body(text: androidx.compose.ui.text.AnnotatedString, center: Boolean = false) {
    Text(text, Modifier.fillMaxWidth(), fontSize = 16.sp, lineHeight = 23.sp, color = MaterialTheme.colorScheme.onSurface,
        textAlign = if (center) TextAlign.Center else TextAlign.Start)
}

@Composable
private fun Primary(text: String, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(27.dp)) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Ghost(text: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    OutlinedButton(onClick, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(27.dp),
        border = BorderStroke(1.5.dp, c.onSurface), colors = ButtonDefaults.outlinedButtonColors(contentColor = c.onSurface)) {
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

/** Большая линейная иконка шага (сетка 48×48, цвет текста — видна и в тёмной теме). */
@Composable
private fun StepIcon(step: SetupStep, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        val u = size.minDimension / 48f
        val ox = (size.width - 48f * u) / 2f
        val oy = (size.height - 48f * u) / 2f
        val sw = 2.2f * u
        val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, p(x1, y1), p(x2, y2), sw, StrokeCap.Round)
        fun box(l: Float, t: Float, r: Float, b: Float, rad: Float) =
            drawRoundRect(color, p(l, t), Size((r - l) * u, (b - t) * u), CornerRadius(rad * u), style = stroke)
        fun poly(vararg xy: Float) = drawPath(Path().apply {
            moveTo(p(xy[0], xy[1]).x, p(xy[0], xy[1]).y)
            for (i in 2 until xy.size step 2) lineTo(p(xy[i], xy[i + 1]).x, p(xy[i], xy[i + 1]).y)
        }, color, style = stroke)
        when (step) {
            SetupStep.ENABLE -> {
                box(5f, 12f, 43f, 36f, 4f)
                for (i in 0..4) line(11.5f + i * 6.25f, 19f, 12.5f + i * 6.25f, 19f)
                for (i in 0..3) line(14.6f + i * 6.25f, 24.5f, 15.6f + i * 6.25f, 24.5f)
                line(16f, 30f, 32f, 30f)
            }
            SetupStep.SELECT -> {
                box(8f, 9f, 40f, 39f, 5f)
                drawCircle(color, 2.8f * u, p(16f, 19f), style = stroke)
                line(22f, 19f, 33f, 19f)
                drawCircle(color, 3.4f * u, p(16f, 29f))
                line(22f, 29f, 33f, 29f)
            }
            SetupStep.MIC -> {
                box(18f, 5f, 30f, 29f, 6f)
                drawArc(color, 0f, 180f, false, p(12f, 12f), Size(24f * u, 24f * u), style = stroke)
                line(24f, 36f, 24f, 42f)
                line(17f, 42f, 31f, 42f)
            }
            SetupStep.DOWNLOAD -> {
                line(24f, 6f, 24f, 31f)
                poly(15f, 22f, 24f, 31f, 33f, 22f)
                poly(9f, 30f, 9f, 40f, 39f, 40f, 39f, 30f)
            }
            SetupStep.DONE -> {
                drawCircle(color, 18f * u, p(24f, 24f), style = stroke)
                poly(15.5f, 24.5f, 21.5f, 30.5f, 33f, 18f)
            }
        }
    }
}

/** Текст шага с названием клавиатуры на месте %1$s — название жирным. */
private fun withBoldName(template: String) = buildAnnotatedString {
    val at = template.indexOf("%1\$s")
    if (at < 0) { append(template); return@buildAnnotatedString }
    append(template.substring(0, at))
    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Involta Voice Keyboard") }
    append(template.substring(at + 4))
}
