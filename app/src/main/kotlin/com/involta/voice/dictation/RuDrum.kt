package com.involta.voice.dictation

import com.involta.voice.R
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.edit.DrumLens
import com.involta.voice.edit.DrumTrack
import ru.voicelab.variants.CorrectionStore
import ru.voicelab.variants.Variant
import kotlin.math.roundToInt

/** Личные исправления «было → стало» хранятся в SharedPreferences клавиатуры (только на телефоне). */
class PrefsCorrectionStore(context: Context, name: String = "voicelab_corrections") : CorrectionStore {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    override fun load(): String? = prefs.getString("map", null)
    override fun save(data: String) { prefs.edit().putString("map", data).apply() }
}

/** Слово в тексте черновика: [start, end). */
data class WordSpan(val start: Int, val end: Int)

/** Слова черновика: буквы и цифры; дефис и точка внутри слова («М.Видео», «кто-то») — часть слова. */
fun findWords(text: CharSequence): List<WordSpan> {
    val out = ArrayList<WordSpan>()
    var i = 0
    val n = text.length
    while (i < n) {
        if (!text[i].isLetterOrDigit()) { i++; continue }
        val start = i
        while (i < n && (text[i].isLetterOrDigit() ||
                    ((text[i] == '-' || text[i] == '.') && i + 1 < n && text[i + 1].isLetter() &&
                            i > start && text[i - 1].isLetter()))) i++
        out.add(WordSpan(start, i))
    }
    return out
}

sealed class DrumRow {
    object Delete : DrumRow()
    object Replace : DrumRow()
    data class Original(val text: String) : DrumRow()
    data class Restore(val text: String) : DrumRow()
    data class Option(val variant: Variant) : DrumRow()
}

/**
 * Подвижный барабан (ТЗ II/02, «матовый монолит»): строки сверху вниз — «Удалить», «Заменить»,
 * текущее слово (или выделенный диапазон), возврат последней замены при наличии, варианты. Список конечный, порядок не меняется.
 * Исходная строка выбора — позиция слова ([lensTop], та же базовая линия): весь барабан едет
 * за пальцем по вертикали ([offset]), выбрана строка, совмещённая с позицией слова.
 * Координаты — px в координатах поля.
 */
class DrumState(
    val fromWord: Int,
    val toWord: Int,
    val spans: List<WordSpan>,
    val textAtOpen: String,
    val rows: List<DrumRow>,
    /** Шаг строк — как у текста поля. */
    val rowHeight: Float,
    /** Базовая линия текста от верха строки. */
    val baseline: Float,
    /** Размер шрифта строк — как у текста поля, px. */
    val textPx: Float,
    val lensX: Float,
    /** Верх строки текста со словом. */
    val lensTop: Float,
    val lensW: Float,
    /** Усиление хода пальца вверх/вниз у края экрана. */
    val gainUp: Float,
    val gainDown: Float,
    /** Раскладка текста поля и её начало в координатах поля — для размытого текста под линзой. */
    val textLayout: android.text.Layout,
    val textX: Float,
    val textY: Float,
) {
    val originalRow: Int = rows.indexOfFirst { it is DrumRow.Original }
    val original = textAtOpen.substring(spans[fromWord].start, spans[toWord].end)
    val hasRestore = rows.any { it is DrumRow.Restore }
    private val off = mutableFloatStateOf(0f)

    /** Сдвиг барабана от исходного положения (вниз — плюс). */
    val offset: Float get() = off.floatValue

    /** Строка на месте слова. */
    val selected: Int get() = DrumTrack.selected(off.floatValue, rowHeight, originalRow, rows.size)

    /** Палец сдвинулся на [dy] от начала жеста. */
    fun drag(dy: Float) {
        off.floatValue = DrumTrack.offset(dy, gainUp, gainDown, rowHeight, originalRow, rows.size)
    }

    companion object {
        fun rows(original: String, variants: List<Variant>, restore: String?): List<DrumRow> = buildList {
            add(DrumRow.Delete)
            add(DrumRow.Replace)
            add(DrumRow.Original(original))
            if (restore != null) add(DrumRow.Restore(restore))
            variants.forEach { add(DrumRow.Option(it)) }
        }

        fun label(row: DrumRow, context: android.content.Context): String = when (row) {
            DrumRow.Delete -> context.getString(R.string.drum_delete)
            DrumRow.Replace -> context.getString(R.string.drum_replace)
            is DrumRow.Original -> row.text
            is DrumRow.Restore -> context.getString(R.string.word_return, row.text)
            is DrumRow.Option -> row.variant.text
        }
    }
}

/** Размытие текста под линзой, dp, и матовая дымка поверх него. */
private const val LENS_BLUR_DP = 8f
private const val LENS_HAZE = 0.6f

/**
 * Барабан поверх черновика (ТЗ II/02): матовая светлая линза — прямоугольник всех строк,
 * едет за пальцем. Под ней тот же текст редактора, размытый (8 dp) и высветленный белой
 * дымкой 60 %; остальной текст чёткий. Строки барабана поверх — чёткие: шрифт, размер и
 * насыщенность как у основного текста, строка на месте слова контрастная, остальные
 * приглушены. Тонкая рамка, без теней и направляющих. До Android 12 (нет RenderEffect) —
 * сплошная матовая линза.
 */
@Composable
fun DrumOverlay(drum: DrumState) {
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    val shape = RoundedCornerShape(10.dp)
    val style = TextStyle(fontFamily = RuFonts.family, fontSize = with(density) { drum.textPx.toSp() }, fontWeight = FontWeight.Normal)
    // Строка на месте слова: перерисовка строк только при её смене, не на каждый сдвиг пальца.
    val sel by remember(drum) { derivedStateOf { drum.selected } }
    val blur = android.os.Build.VERSION.SDK_INT >= 31
    val blurPx = with(density) { LENS_BLUR_DP.dp.toPx() }
    // Запас слоя размытия: у краёв линзы размытие не светлеет.
    val margin = 2 * blurPx
    val lensH = DrumLens.height(drum.rows.size, drum.rowHeight)
    val effect = remember(blurPx) { BlurEffect(blurPx, blurPx, TileMode.Decal) }
    // Слой во всё поле: линза едет внутри него (сдвиг читается при раскладке и рисовании,
    // без перекомпоновки); обрезка — по краям поля.
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Box(
            Modifier
                .offset { IntOffset(drum.lensX.roundToInt(), DrumLens.top(drum.lensTop, drum.originalRow, drum.rowHeight, drum.offset).roundToInt()) }
                .size(dp(drum.lensW), dp(lensH))
                .clip(shape)
                .background(if (blur) RuColors.Background else RuColors.Button.compositeOver(RuColors.Background))
        ) {
            if (blur) {
                // Текст поля под линзой: та же раскладка, на своём месте, размытый.
                Box(
                    Modifier
                        .requiredSize(dp(drum.lensW + 2 * margin), dp(lensH + 2 * margin))
                        .graphicsLayer { renderEffect = effect }
                        .drawBehind {
                            val top = DrumLens.top(drum.lensTop, drum.originalRow, drum.rowHeight, drum.offset)
                            val dx = DrumLens.textShiftX(drum.textX, drum.lensX, margin)
                            val dy = DrumLens.textShiftY(drum.textY, top, margin)
                            drawIntoCanvas { c ->
                                val nc = c.nativeCanvas
                                val save = nc.save()
                                nc.translate(dx, dy)
                                drum.textLayout.draw(nc)
                                nc.restoreToCount(save)
                            }
                        }
                )
                Box(Modifier.matchParentSize().background(RuColors.Background.copy(alpha = LENS_HAZE)))
            }
            Column(Modifier.matchParentSize()) {
                drum.rows.forEachIndexed { i, row ->
                    val current = row is DrumRow.Original
                    val original = row is DrumRow.Restore || current && !drum.hasRestore
                    val selected = i == sel
                    val color = when (row) {
                        DrumRow.Delete -> RuColors.Red
                        DrumRow.Replace, is DrumRow.Restore -> if (RuColors.dark) Color(0xFF9ECFFF) else Color(0xFF095DAB)
                        else -> RuColors.Text
                    }
                    val tint = when {
                        original -> RuColors.Blue.copy(alpha = if (selected) 0.22f else 0.13f)
                        selected -> RuColors.Text.copy(alpha = 0.10f)
                        else -> Color.Transparent
                    }
                    Row(
                        Modifier.fillMaxWidth().height(dp(drum.rowHeight)).background(tint)
                            .drawBehind {
                                if (selected) drawRect(color, size = size.copy(width = 3.dp.toPx()))
                            }.padding(horizontal = DRUM_PAD),
                    ) {
                        Text(
                            DrumState.label(row, androidx.compose.ui.platform.LocalContext.current),
                            modifier = Modifier.weight(1f).paddingFromBaseline(top = dp(drum.baseline)),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = style.copy(
                                color = color.copy(alpha = if (selected || original || current) 1f else 0.60f),
                                fontSize = if (row is DrumRow.Restore) minOf(17f, style.fontSize.value).sp else style.fontSize,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        )
                        if (current || original) WordBadge(original, Modifier.align(Alignment.CenterVertically))
                    }
                }
            }
            Box(Modifier.matchParentSize().border(1.dp, RuColors.Text.copy(alpha = 0.14f), shape))
        }
    }
}

/** Отступ текста строки от краёв линзы: текст строки начинается там же, где слово. */
val DRUM_PAD = 12.dp

@Composable
private fun WordBadge(original: Boolean, modifier: Modifier) {
    Text(
        stringResource(if (original) R.string.word_original else R.string.word_current),
        modifier = modifier.clip(RoundedCornerShape(6.dp))
            .background(if (!original) RuColors.Button else if (RuColors.dark) Color(0xFF254563) else Color(0xFFD9ECFF))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = TextStyle(fontFamily = RuFonts.family, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            color = if (!original) RuColors.Text else if (RuColors.dark) Color(0xFFBBDFFF) else Color(0xFF065895)),
        maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

/** Под пальцем может не быть видно метки. Дублируем результат отпускания над клавиатурой. */
@Composable
internal fun DrumPreview(drum: DrumState) {
    val index by remember(drum) { derivedStateOf { drum.selected } }
    val row = drum.rows[index]
    val original = drum.original
    val title = when (row) {
        is DrumRow.Original -> stringResource(R.string.word_keep, original)
        is DrumRow.Restore -> stringResource(R.string.word_return, row.text)
        DrumRow.Delete -> stringResource(R.string.word_delete, original)
        DrumRow.Replace -> stringResource(R.string.word_edit, original)
        is DrumRow.Option -> {
            val v = row.variant
            val source = drum.textAtOpen.substring(drum.spans[v.fromWord].start, drum.spans[v.toWord].end)
            stringResource(R.string.word_preview, source, v.text)
        }
    }
    Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        style = TextStyle(fontFamily = RuFonts.family, fontSize = 15.sp, fontWeight = FontWeight.Medium,
            color = if (row is DrumRow.Delete) RuColors.Red else RuColors.Text))
}

@Composable
internal fun RestoreWordButton(original: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(20.dp)).background(RuColors.Button)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(stringResource(R.string.word_return, original), fontFamily = RuFonts.family,
            fontSize = 15.sp, fontWeight = FontWeight.Medium, color = RuColors.ButtonIcon,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
