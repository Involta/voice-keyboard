package com.involta.voice.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.R

/**
 * Значок жеста: линии в поле 48×48. Клавиша с чёрточкой под ней — удерживать, с двумя точками — нажать
 * дважды; [letter] — буква на клавише.
 */
private class Sign(val lines: String, @StringRes val letter: Int? = null, val twice: Boolean = false)

private const val KEY = "M16 8H32A6 6 0 0 1 38 14V28A6 6 0 0 1 32 34H16A6 6 0 0 1 10 28V14A6 6 0 0 1 16 8Z"
private const val HOLD = "M17 41H31"

private val LEFT = Sign("M36 24H13M21 15L12 24L21 33")
private val RIGHT = Sign("M12 24H35M27 15L36 24L27 33")
private val DOWN = Sign("M24 12V35M15 27L24 36L33 27")
private val UP_DOWN = Sign("M24 10V38M17 17L24 10L31 17M17 31L24 38L31 31")
private val SIDEWAYS = Sign("M10 24H38M17 17L10 24L17 31M31 17L38 24L31 31")
private val SELECT = Sign("M10 13V35M10 24H37M30 17L37 24L30 31")
private val STAR = Sign("M12 11H22A6 6 0 0 1 28 17V31A6 6 0 0 1 22 37H12A6 6 0 0 1 6 31V17A6 6 0 0 1 12 11ZM17 18V30M11.8 21L22.2 27M22.2 21L11.8 27M32 24H42M38 20L42 24L38 28")
private val LETTER = Sign("$KEY$HOLD", R.string.gesture_more_key)
private val ZERO = Sign("$KEY$HOLD", R.string.gesture_debug_key)
private val ERASE = Sign("$KEY${HOLD}M21 15H32V27H21L15 21ZM24 19L28 23M28 19L24 23")
private val SHIFT = Sign("${KEY}M24 13L17 21H21V27H27V21H31Z", twice = true)
private val SPACE = Sign("${KEY}M17 20V25H31V20", twice = true)
private val ENTER = Sign("${KEY}M31 15V22H17M21 18L17 22L21 26", twice = true)
private val GLOBE = Sign("${HOLD}M13 20A11 11 0 1 0 35 20A11 11 0 1 0 13 20ZM13 20H35M24 9C16 16 16 24 24 31M24 9C32 16 32 24 24 31")

private class Gesture(val sign: Sign, @StringRes val title: Int, @StringRes val how: Int)
private class Section(@StringRes val title: Int, @StringRes val note: Int?, val gestures: List<Gesture>)

private val SECTIONS = listOf(
    Section(R.string.gestures_keyboard, null, listOf(
        Gesture(LEFT, R.string.gesture_undo, R.string.gesture_undo_how),
        Gesture(RIGHT, R.string.gesture_redo, R.string.gesture_redo_how),
        Gesture(DOWN, R.string.gesture_hide, R.string.gesture_hide_how),
        Gesture(SIDEWAYS, R.string.gesture_cursor, R.string.gesture_cursor_how),
        Gesture(STAR, R.string.gesture_symbol, R.string.gesture_symbol_how),
        Gesture(LETTER, R.string.gesture_more, R.string.gesture_more_how),
        Gesture(ERASE, R.string.gesture_erase, R.string.gesture_erase_how),
        Gesture(SHIFT, R.string.gesture_caps, R.string.gesture_caps_how),
        Gesture(SPACE, R.string.gesture_period, R.string.gesture_period_how),
        Gesture(ENTER, R.string.gesture_paragraph, R.string.gesture_paragraph_how),
        Gesture(GLOBE, R.string.gesture_settings, R.string.gesture_settings_how),
        Gesture(ZERO, R.string.gesture_debug, R.string.gesture_debug_how),
    )),
    Section(R.string.gestures_voice, R.string.gestures_voice_note, listOf(
        Gesture(LEFT, R.string.gesture_voice_erase, R.string.gesture_voice_erase_how),
        Gesture(DOWN, R.string.gesture_voice_line, R.string.gesture_voice_line_how),
        Gesture(RIGHT, R.string.gesture_snippet_undo, R.string.gesture_snippet_undo_how),
    )),
    Section(R.string.gestures_editor, R.string.gestures_editor_note, listOf(
        Gesture(UP_DOWN, R.string.gesture_word, R.string.gesture_word_how),
        Gesture(UP_DOWN, R.string.gesture_snippet_back, R.string.gesture_snippet_back_how),
        Gesture(SELECT, R.string.gesture_select, R.string.gesture_select_how),
        Gesture(SIDEWAYS, R.string.gesture_cursor, R.string.gesture_cursor_how),
    )),
    Section(R.string.gestures_words, null, listOf(
        Gesture(LEFT, R.string.gesture_delete_word, R.string.gesture_delete_word_how),
    )),
)

/** «Справка по жестам»: все жесты приложения. */
@Composable
fun GestureHelpScreen(back: () -> Unit) {
    BackHandler { back() }
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(painterResource(R.drawable.vk_back), stringResource(R.string.back)) }
            Text(stringResource(R.string.gestures_title), fontSize = 22.sp, fontWeight = FontWeight.Normal)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            for (s in SECTIONS) {
                Text(stringResource(s.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                if (s.note != null) Text(stringResource(s.note), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp))
                for (g in s.gestures) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        SignTile(g.sign)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(g.title), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(g.how), style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(color = c.outlineVariant)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SignTile(sign: Sign) {
    val c = MaterialTheme.colorScheme
    val path = remember(sign) { PathParser().parsePathString(sign.lines).toPath() }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, color = c.onSurface)
    val text = sign.letter?.let { stringResource(it) }
    val letter = remember(text, style) { text?.let { measurer.measure(it, style) } }
    Canvas(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(c.surfaceVariant).padding(5.dp)) {
        val k = size.width / 48f
        scale(k, k, Offset.Zero) {
            drawPath(path, c.onSurface, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (sign.twice) for (x in listOf(20f, 28f)) drawCircle(c.onSurface, 2f, Offset(x, 41f))
        }
        if (letter != null) drawText(letter, topLeft = Offset(24f * k - letter.size.width / 2f, 21f * k - letter.size.height / 2f))
    }
}
