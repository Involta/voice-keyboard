package com.involta.voice.settings

import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import com.involta.voice.ime.KeyFont
import com.involta.voice.ime.KeyboardPicture
import com.involta.voice.words.HelpExample
import com.involta.voice.keys.KeyText
import com.involta.voice.words.DebugWord
import com.involta.voice.words.DebugTable
import com.involta.voice.words.HelpText
import androidx.compose.ui.layout.Layout
import com.involta.voice.words.KeyLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.R
import com.involta.voice.words.ExplanationText
import com.involta.voice.words.SuggestLogView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «Лог автозамены»: набранные слова, новые сверху — «набрано → вставлено», решение, время.
 * Автозамены и их отмены выделены цветом; тап — подробный разбор, как в окне отладки; свайп
 * влево по строке — кнопка «Удалить»; «Очистить» сверху — весь лог (с подтверждением).
 * [lines] — строки лога (читаются в фоне), [remove] — удалить одну, [clear] — все.
 */
@Composable
fun SuggestLogScreen(lines: () -> List<String>, remove: (String) -> Unit, clear: () -> Unit, back: () -> Unit) {
    var all by remember { mutableStateOf<List<String>?>(null) }
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<SuggestLogView.Record?>(null) }
    /** Строка, у которой открыта кнопка «Удалить». */
    var revealed by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) {
        all = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { lines() }
    }
    val detail = open
    BackHandler {
        when {
            open != null -> open = null
            revealed != null -> revealed = null
            else -> back()
        }
    }
    if (detail != null) { RecordDetail(detail) { open = null }; return }

    val records = remember(all, query) { SuggestLogView.records(all.orEmpty(), query) }
    val count = remember(all) { SuggestLogView.records(all.orEmpty()).size }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(painterResource(R.drawable.vk_back), "Назад") }
            Text("Лог автозамены", fontSize = 22.sp, fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f))
            if (count > 0) IconButton({ revealed = null; confirmClear = true }) {
                Icon(painterResource(R.drawable.vk_delete), "Очистить лог", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            }
        }
        OutlinedTextField(query, { query = it; revealed = null }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Поиск по слову") }, singleLine = true)
        when {
            all == null -> {}
            count == 0 -> Muted("Пока пусто. Здесь появятся слова, которые исправила автозамена или нейросеть.")
            records.isEmpty() -> Muted("Ничего не найдено")
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
            items(records, key = { it.line }) { r ->
                SwipeToDelete(
                    onDelete = {
                        revealed = null
                        all = all.orEmpty().toMutableList().also { l -> l.lastIndexOf(r.line).takeIf { it >= 0 }?.let(l::removeAt) }
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) { remove(r.line) }
                    },
                    onClick = { if (revealed != null) revealed = null else open = r },
                ) { RecordRow(r) }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (records.isNotEmpty()) item {
                Text("Свайп влево по строке — удалить", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Очистить лог?") },
        text = { Text("Будут удалены все ${count} ${words(count)}. Отменить нельзя.") },
        confirmButton = {
            TextButton({
                confirmClear = false
                all = emptyList()
                scope.launch(kotlinx.coroutines.Dispatchers.IO) { clear() }
            }) { Text("Очистить", color = RED, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Отмена", color = BLUE, fontWeight = FontWeight.SemiBold) } },
    )
}

/**
 * «Исправления» (бывшее «Выученное клавиатурой», в 270–271 — «Сохранённые исправления»): только слова — «набрал → итог» или
 * своё слово. Тап — окно «почему оно здесь» ([com.involta.voice.words.LearnedExplain]); свайп
 * влево — удалить запись; корзина сверху — очистить всё (с подтверждением).
 */
@Composable
fun LearnedScreen(items: () -> List<com.involta.voice.words.Learned.Row>, remove: (com.involta.voice.words.Learned.Row) -> Unit, clear: () -> Unit, back: () -> Unit) {
    var all by remember { mutableStateOf(items()) }
    var revealed by remember { mutableStateOf<com.involta.voice.words.Learned.Row?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var why by remember { mutableStateOf<com.involta.voice.words.Learned.Row?>(null) }
    BackHandler { if (revealed != null) revealed = null else back() }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(painterResource(R.drawable.vk_back), stringResource(R.string.back)) }
            Text(stringResource(R.string.settings_learned), fontSize = 22.sp, fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f))
            if (all.isNotEmpty()) IconButton({ revealed = null; confirmClear = true }) {
                Icon(painterResource(R.drawable.vk_delete), stringResource(R.string.learned_clear_all), tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(24.dp))
            }
        }
        if (all.isEmpty()) Muted(stringResource(R.string.learned_empty))
        LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
            items(all, key = { it.lang.tag + (if (it.blocked) "!" else "") + it.typed + "\t" + it.item.word }) { item ->
                SwipeToDelete(
                    onDelete = { revealed = null; all = all - item; remove(item) },
                    onClick = { if (revealed != null) revealed = null else why = item },
                ) {
                    LearnedTitle(item, MaterialTheme.typography.bodyLarge,
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp))
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (all.isNotEmpty()) item {
                Text(stringResource(R.string.learned_footer), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
        }
    }
    why?.let { item ->
        AlertDialog(
            onDismissRequest = { why = null },
            title = { LearnedTitle(item, TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Normal), Modifier) },
            text = { Text(learnedText(item), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant) },
            confirmButton = { TextButton({ why = null }) { Text(stringResource(R.string.close), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold) } },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.learned_clear_title)) },
        text = { Text(stringResource(R.string.learned_clear_text, all.size)) },
        confirmButton = {
            TextButton({ confirmClear = false; all = emptyList(); clear() }) { Text(stringResource(R.string.learned_clear), color = RED, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton({ confirmClear = false }) { Text(stringResource(R.string.cancel), color = BLUE, fontWeight = FontWeight.SemiBold) } },
    )
}

/**
 * Строка «Исправлений»: как раньше («набрал → итог» или слово); заблокированное слово (сборка 329) —
 * слово и красный знак «запрещено» на месте стрелки, без слова замены.
 */
@Composable
private fun LearnedTitle(row: com.involta.voice.words.Learned.Row, style: TextStyle, modifier: Modifier) {
    if (!row.blocked) { Text(com.involta.voice.words.LearnedExplain.title(row), style = style, modifier = modifier); return }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(row.item.typedText, style = style)
        Spacer(Modifier.width(8.dp))
        Icon(painterResource(R.drawable.vk_blocked), stringResource(R.string.learned_blocked_icon), tint = RED, modifier = Modifier.size(18.dp))
    }
}

/** Текст окна «почему оно здесь» из ресурсов; случай — [com.involta.voice.words.LearnedExplain.kind]. */
@Composable
private fun learnedText(row: com.involta.voice.words.Learned.Row): String {
    if (row.blocked) return stringResource(R.string.learned_blocked, row.item.typedText)
    val item = row.item
    val r = LocalContext.current.resources
    val n = item.count
    val left = com.involta.voice.words.Learned.MIN_COUNT - item.count
    return when (com.involta.voice.words.LearnedExplain.kind(item)) {
        com.involta.voice.words.LearnedExplain.Kind.OWN_DONE ->
            stringResource(R.string.learned_own_done, r.getQuantityString(R.plurals.learned_times, n, n), item.typedText)
        com.involta.voice.words.LearnedExplain.Kind.OWN_PROGRESS ->
            stringResource(R.string.learned_own_progress, r.getQuantityString(R.plurals.learned_times, n, n), item.typedText,
                r.getQuantityString(R.plurals.learned_times_more, left, left))
        com.involta.voice.words.LearnedExplain.Kind.FORBIDDEN, com.involta.voice.words.LearnedExplain.Kind.BLOCKED -> stringResource(R.string.learned_forbidden, item.typedText, item.wordText)
        com.involta.voice.words.LearnedExplain.Kind.UNDONE -> stringResource(R.string.learned_undone, item.typedText, item.wordText)
        com.involta.voice.words.LearnedExplain.Kind.ACCEPTED_DONE ->
            stringResource(R.string.learned_accepted_done, r.getQuantityString(R.plurals.learned_times, n, n), item.typedText, item.wordText)
        com.involta.voice.words.LearnedExplain.Kind.ACCEPTED_PROGRESS ->
            stringResource(R.string.learned_accepted_progress, r.getQuantityString(R.plurals.learned_times, n, n), item.typedText, item.wordText,
                com.involta.voice.words.Learned.MIN_COUNT)
    }
}

/** «?» в сером кружке — открыть справку. */
@Composable
private fun HelpButton(open: () -> Unit) {
    Box(Modifier.padding(end = 8.dp).size(32.dp).background(Color(0xFF5F6368), androidx.compose.foundation.shape.CircleShape)
        .clickable(onClickLabel = "Справка", onClick = open), contentAlignment = Alignment.Center) {
        Text("?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

/** «слово / слова / слов» для числа [n]. */
private fun words(n: Int): String {
    val d = n % 100
    return when {
        d in 11..14 -> "слов"
        n % 10 == 1 -> "слово"
        n % 10 in 2..4 -> "слова"
        else -> "слов"
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(20.dp))
}

private val AUTO = Color(0xFF1E8E3E)
private val UNDONE = Color(0xFFD93025)
private val RED = DELETE_RED
private val BLUE = Color(0xFF1A73E8)

private fun outcomeColor(o: SuggestLogView.Outcome): Color? = when (o) {
    SuggestLogView.Outcome.AUTOCORRECT -> AUTO
    SuggestLogView.Outcome.UNDONE -> UNDONE
    SuggestLogView.Outcome.NEURAL -> BLUE
    SuggestLogView.Outcome.NEURAL_UNDONE -> UNDONE
    else -> null
}

/** Время: сегодня — «15:28», раньше — «12 дек 15:28». */
private fun timeText(ms: Long?): String {
    if (ms == null || ms <= 0) return ""
    val day = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
    val today = day.format(Date()) == day.format(Date(ms))
    return SimpleDateFormat(if (today) "HH:mm" else "d MMM HH:mm", Locale("ru")).format(Date(ms))
}

@Composable
private fun RecordRow(r: SuggestLogView.Record) {
    val mark = outcomeColor(r.outcome)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(r.title, style = MaterialTheme.typography.bodyLarge, color = mark ?: MaterialTheme.colorScheme.onSurface,
                fontWeight = if (r.highlighted) FontWeight.Bold else FontWeight.Normal)
            Text(r.outcome.label, style = MaterialTheme.typography.bodySmall,
                color = mark ?: MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(timeText(r.time), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Подробный разбор записи — те же строки, что в окне отладки, на тёмной плашке; под ними клавиатура с касаниями. */
@Composable
private fun RecordDetail(r: SuggestLogView.Record, back: () -> Unit) {
    var help by remember { mutableStateOf(false) }
    if (help) { HelpScreen(HelpText.parts(r.explanation.candidates.firstOrNull())) { help = false }; return }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(painterResource(R.drawable.vk_back), "Назад") }
            Column(Modifier.weight(1f)) {
                Text(r.title, fontSize = 20.sp)
                Text(listOf(r.outcome.label, timeText(r.time)).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = outcomeColor(r.outcome) ?: MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Справка «Как читать» — как кнопка «?» в окне отладки.
            HelpButton { help = true }
        }
        // Текст разбора прокручивается в оставшейся высоте; клавиатура с точками — закреплена снизу.
        Column(Modifier.fillMaxWidth().weight(1f).padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .background(Color(0xFF202124), RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState()).padding(12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val measurer = rememberTextMeasurer()
                val volki = volkiFamily()
                val widthPx = constraints.maxWidth
                val lines = remember(r) { ExplanationText.lines(r.explanation) }
                // Кегль каждой таблицы: все ячейки помещаются между соседними столбцами.
                val tableSize = remember(lines, widthPx) {
                    lines.filter { it.cells != null }.groupBy { l -> l.cells!!.map { it.x } }.mapValues { (_, rows) ->
                        DETAIL_SP * fitCells(rows, widthPx.toFloat()) { text, bold ->
                            measurer.measure(text, TextStyle(fontFamily = volki, fontSize = DETAIL_SP.sp,
                                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal), softWrap = false).size.width.toFloat()
                        }
                    }
                }
                Column(Modifier.fillMaxWidth()) {
                    for (l in lines) {
                        val (color, bold) = style(l.kind)
                        val weight = if (bold) FontWeight.Bold else FontWeight.Normal
                        val cells = l.cells
                        if (cells != null) {
                            CellsLine(cells, color, weight, tableSize.getValue(cells.map { it.x }))
                            continue
                        }
                        // Строка таблицы не переносится (столбцы ровные): не влезает — мельче, как в окне отладки.
                        val size = if (!l.table) DETAIL_SP else {
                            val w = measurer.measure(l.text, TextStyle(fontFamily = volki, fontSize = DETAIL_SP.sp, fontWeight = weight),
                                softWrap = false).size.width
                            if (w <= widthPx || w == 0) DETAIL_SP else DETAIL_SP * widthPx / w * 0.98f
                        }
                        Text(l.text, color = color, fontFamily = volki, fontSize = size.sp,
                            fontWeight = weight, softWrap = !l.table, maxLines = if (l.table) 1 else Int.MAX_VALUE)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(12.dp)) {
            if (r.hasTouches) TouchKeyboard(r.pictureLayout, DebugWord.dots(r.explanation))
            else Text("касаний нет", color = Color(0xFF9AA0A6), fontSize = DETAIL_SP.sp)
        }
    }
}

private fun style(kind: ExplanationText.Kind): Pair<Color, Boolean> = when (kind) {
    ExplanationText.Kind.TITLE -> Color(0xFFE8EAED) to true
    ExplanationText.Kind.HEADER -> Color(0xFF8AB4F8) to true
    ExplanationText.Kind.TEXT, ExplanationText.Kind.OK -> Color(0xFFE8EAED) to false
    ExplanationText.Kind.MUTED -> Color(0xFF9AA0A6) to false
    ExplanationText.Kind.BEST, ExplanationText.Kind.AUTO -> Color(0xFF81C995) to true
    ExplanationText.Kind.CONTESTED, ExplanationText.Kind.BAD, ExplanationText.Kind.CHANGED -> Color(0xFFF28B82) to false
    ExplanationText.Kind.MISS -> Color(0xFFFDD663) to false
    ExplanationText.Kind.NO_AUTO -> Color(0xFFFDD663) to true
}

/**
 * Во сколько раз уменьшить кегль, чтобы ячейки строк [rows] не наезжали друг на друга и не
 * выходили за края ширины [width]: [measure] — ширина текста при обычном кегле.
 */
private fun fitCells(rows: List<ExplanationText.Line>, width: Float, measure: (String, Boolean) -> Float): Float {
    val gap = width * 0.012f
    var k = 1f
    for (l in rows) {
        val bold = l.kind == ExplanationText.Kind.HEADER || l.kind == ExplanationText.Kind.BEST
        val cells = l.cells!!
        val w = cells.map { measure(it.text, bold) }
        fun leftOf(i: Int) = if (cells[i].left) 0f else w[i] / 2
        fun rightOf(i: Int) = if (cells[i].left) w[i] else w[i] / 2
        for (i in cells.indices) {
            val room = if (i == 0) cells[0].x * width else (cells[i].x - cells[i - 1].x) * width - gap
            val need = leftOf(i) + if (i == 0) 0f else rightOf(i - 1)
            if (need > room && need > 0f) k = minOf(k, room / need)
        }
        val last = cells.lastIndex
        val end = (1f - cells[last].x) * width
        if (rightOf(last) > end) k = minOf(k, end / rightOf(last))
    }
    return k.coerceAtLeast(0.5f)
}

/** Шрифт приложения (Volki с запасным Inter): таблицы рисуются по ячейкам, моноширинный не нужен. */
@Composable
private fun volkiFamily(): FontFamily = com.involta.voice.Volki.family(LocalContext.current)

/** Строка таблицы: каждая ячейка — центром на своей доле ширины (как заголовок столбца), слово — слева. */
@Composable
private fun CellsLine(cells: List<DebugTable.Cell>, color: Color, weight: FontWeight, size: Float) {
    Layout(content = {
        for (c in cells) Text(c.text, color = color, fontFamily = volkiFamily(), fontSize = size.sp,
            fontWeight = weight, softWrap = false, maxLines = 1)
    }, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val w = constraints.maxWidth
        val placeables = measurables.map { it.measure(androidx.compose.ui.unit.Constraints()) }
        val h = placeables.maxOfOrNull { it.height } ?: 0
        layout(w, h) {
            placeables.forEachIndexed { i, p ->
                val x = cells[i].x * w
                p.place((if (cells[i].left) x else x - p.width / 2f).roundToInt(), 0)
            }
        }
    }
}

/** Справка «Как читать» — тот же текст, что в окне отладки ([HelpText]); с прокруткой и переносом. */
@Composable
private fun HelpScreen(parts: List<HelpText.Part>, close: () -> Unit) {
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(painterResource(R.drawable.vk_back), "Назад") }
            Text("Справка", fontSize = 22.sp, fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f))
        }
        Column(Modifier.fillMaxWidth().weight(1f).padding(12.dp).background(Color.White, RoundedCornerShape(14.dp))
            .verticalScroll(rememberScrollState()).padding(16.dp)) {
            for (p in parts) when (p.style) {
                HelpText.Style.TITLE -> Text(p.text, color = Color(0xFF202124), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                HelpText.Style.HEAD -> Text(p.text, color = BLUE, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                HelpText.Style.EXAMPLE -> Text(p.text, color = Color(0xFF188038), fontSize = 14.sp, fontFamily = volkiFamily(),
                    fontWeight = FontWeight.Bold)
                HelpText.Style.SUBHEAD -> Text(p.text, color = Color(0xFF202124), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp))
                HelpText.Style.PICTURE -> HelpPicture()
                HelpText.Style.CAPTION -> Text(p.text, color = Color(0xFF80868B), fontSize = 13.sp)
                HelpText.Style.TEXT, HelpText.Style.BULLET -> Text(p.text, color = Color(0xFF202124), fontSize = 14.sp,
                    lineHeight = 19.sp, modifier = Modifier.padding(vertical = 1.dp))
            }
        }
    }
}

/** Кегль текста разбора, sp. */
private const val DETAIL_SP = 13f

/**
 * Клавиатура раскладки [layout] (та же разметка, что у настоящей, шрифт клавиш Involta) с красными
 * пронумерованными точками касаний [dots] — номера как в таблице разбора.
 */
@Composable
private fun TouchKeyboard(layout: KeyLayout, dots: List<DebugWord.Dot>) {
    val context = LocalContext.current
    val font = remember { KeyFont.get(context) }
    val bold = remember { com.involta.voice.Volki.typeface(context, com.involta.voice.Volki.Weight.Bold) }
    Canvas(Modifier.fillMaxWidth().aspectRatio(1f / KeyboardPicture.aspect(layout))) {
        KeyboardPicture.touches(drawContext.canvas.nativeCanvas, size.width, layout, font, dots, bold)
    }
}

/** Пример справки (касание между «й» и «ц») — тот же рисунок, что в окне отладки. */
@Composable
private fun HelpPicture() {
    val context = LocalContext.current
    val font = remember { KeyFont.get(context) }
    val bold = remember { com.involta.voice.Volki.typeface(context, com.involta.voice.Volki.Weight.Bold) }
    Canvas(Modifier.fillMaxWidth().padding(vertical = 6.dp).aspectRatio(1f / KeyboardPicture.aspect(HelpExample.layout, lettersOnly = true))) {
        KeyboardPicture.example(drawContext.canvas.nativeCanvas, size.width, font, bold)
    }
}
