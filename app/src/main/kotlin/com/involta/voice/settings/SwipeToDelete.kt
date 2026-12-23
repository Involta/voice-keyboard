package com.involta.voice.settings

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import com.involta.voice.gesture.SwipeDelete
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.R

/** Красная кнопка «Удалить» под строкой. */
internal val DELETE_RED = Color(0xFFD93025)

/**
 * Строка со свайпом влево, как принято в Android (сборка 275): строка уходит за пальцем, справа
 * открывается красная «Удалить» на ширину сдвига, но не шире кнопки (96 dp) — красной заливки
 * строки не бывает (276). Отпустили дальше половины ширины строки или на быстром движении влево
 * (сборка 309, [SwipeDelete]: 125 dp/с и сдвиг не меньше 56 dp) — красная прячется обратно,
 * строка гаснет, место плавно схлопывается, затем [onDelete]. Иначе — строка плавно
 * возвращается, красное прячется; открытой кнопка не остаётся.
 * Подсветки нажатия нет (273): тап — [onClick] без ripple, чтобы строка не мигала при свайпе.
 */
@Composable
internal fun SwipeToDelete(onDelete: () -> Unit, onClick: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val labelPx = with(density) { LABEL_WIDTH.toPx() }
    val scope = rememberCoroutineScope()
    var rowWidth by remember { mutableStateOf(0) }
    // Сдвиг строки влево, px: за пальцем — снапом, после отпускания — анимацией от того же места.
    val shift = remember { Animatable(0f) }
    // Высота строки при удалении: 1 → 0 (список схлопывается).
    val height = remember { Animatable(1f) }
    // При удалении: красная прячется (1 → 0), строка гаснет (1 → 0).
    val red = remember { Animatable(1f) }
    val fade = remember { Animatable(1f) }
    var pos by remember { mutableStateOf(0f) }
    var gone by remember { mutableStateOf(false) }
    // Скорость пальца — для удаления быстрым свайпом короче половины строки. Кормится с касания
    // (down), а не после touch slop: на быстром свайпе после slop остаётся 1–2 точки (сборка 310).
    val velocity = remember { VelocityTracker() }
    val track = remember { LongArray(2) }      // время касания и последней точки, мс
    val trackX = remember { FloatArray(2) }    // x касания и последней точки, px
    val count = remember { IntArray(1) }     // точек за жест (не состояние: без перерисовки)
    Box(
        Modifier.fillMaxWidth().clipToBounds()
            .layout { m, c ->
                val p = m.measure(c)
                layout(p.width, (p.height * height.value).roundToInt()) { p.place(0, 0) }
            }
            .onSizeChanged { rowWidth = it.width }
            .height(IntrinsicSize.Min)
            // Все точки жеста — до того, как их заберёт свайп (проход Initial, ничего не поглощается).
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    velocity.resetTracking()
                    velocity.addPosition(down.uptimeMillis, down.position)
                    count[0] = 1
                    track[0] = down.uptimeMillis; track[1] = down.uptimeMillis
                    trackX[0] = down.position.x; trackX[1] = down.position.x
                    while (true) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        velocity.addPosition(c.uptimeMillis, c.position)
                        count[0]++
                        track[1] = c.uptimeMillis
                        trackX[1] = c.position.x
                        if (!c.pressed) break
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { pos = shift.value },
                    onDragEnd = {
                        if (gone) return@detectHorizontalDragGestures
                        val vx = SwipeDelete.releaseVelocity(velocity.calculateVelocity().x, count[0],
                            trackX[1] - trackX[0], track[1] - track[0])
                        if (SwipeDelete.shouldDelete(pos, rowWidth.toFloat(), vx, density.density)) {
                            gone = true
                            scope.launch {
                                launch { red.animateTo(0f) }
                                fade.animateTo(0f)
                                height.animateTo(0f)
                                onDelete()
                            }
                        } else scope.launch { shift.animateTo(0f) }
                    },
                    onDragCancel = { if (!gone) scope.launch { shift.animateTo(0f) } },
                ) { change, d ->
                    change.consume()
                    if (gone) return@detectHorizontalDragGestures
                    pos = (pos - d).coerceIn(0f, rowWidth.toFloat())
                    scope.launch { shift.snapTo(pos) }
                }
            }
            .pointerInput(onClick) { detectTapGestures(onTap = { if (!gone && shift.value == 0f) onClick() }) },
    ) {
        val w = shift.value
        val r = minOf(w, labelPx) * red.value
        if (r > 0.5f) {
            // Красное — ровно на открытую часть; подпись проявляется, когда для неё хватает места.
            val label = ((w - labelPx * 0.6f) / (labelPx * 0.4f)).coerceIn(0f, 1f) * red.value
            Box(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(with(density) { r.toDp() }).clipToBounds()
                    .background(DELETE_RED),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Column(Modifier.width(LABEL_WIDTH).wrapContentWidth(unbounded = true).alpha(label),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(R.drawable.vk_delete), stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(22.dp))
                    Text(stringResource(R.string.delete), color = Color.White, fontSize = 14.sp, maxLines = 1, softWrap = false)
                }
            }
        }
        Box(Modifier.fillMaxWidth().offset { IntOffset(-w.roundToInt(), 0) }.alpha(fade.value)) { content() }
    }
}

/** Место под подпись «Удалить» у правого края. */
private val LABEL_WIDTH = 96.dp
