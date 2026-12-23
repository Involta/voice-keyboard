package com.involta.voice.settings

import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.R
import kotlinx.coroutines.launch
import ru.voicelab.variants.LearnedHotwords

/** Источник «Словаря»: весь список, удаление и добавление слова. */
interface DictionarySource {
    /** Все слова одним списком (встроенные, выученные, ручные, системные), без исключённых. Не на главном потоке. */
    fun load(): List<String>
    /** Удалить: своё — удаляется, встроенное или системное — исключается. */
    fun delete(word: String)
    fun add(word: String): LearnedHotwords.Add
}

/**
 * «Словарь»: все слова, что идут в hotwords и подсказки, одним списком без меток. Поиск по
 * подстроке без учёта регистра, свайп влево по строке — «Удалить» убирает слово из использования, «+» добавляет одно
 * слово. [changed] — список изменился (модель перечитает hotwords при следующем запуске диктовки).
 */
@Composable
fun DictionaryScreen(words: DictionarySource, changed: () -> Unit, back: () -> Unit) {
    var list by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun reload() {
        scope.launch {
            list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                LearnedHotwords.sortedForScreen(words.load())
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { reload() }
    var query by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    /** Строка, у которой открыта кнопка «Удалить». */
    var revealed by remember { mutableStateOf<String?>(null) }
    BackHandler { if (revealed != null) revealed = null else back() }
    val shown = if (query.isBlank()) list else list.filter { it.contains(query.trim(), ignoreCase = true) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(painterResource(R.drawable.vk_back), stringResource(R.string.back)) }
            Text(stringResource(R.string.settings_dictionary), fontSize = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, modifier = Modifier.weight(1f))
            IconButton({ adding = true }) { Icon(painterResource(R.drawable.vk_add), stringResource(R.string.dictionary_add_word)) }
        }
        OutlinedTextField(
            query, { query = it; revealed = null }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(stringResource(R.string.dictionary_search)) }, singleLine = true,
        )
        if (shown.isEmpty()) {
            Text(stringResource(if (list.isEmpty()) R.string.dictionary_empty else R.string.dictionary_not_found),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp))
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp)) {
            items(shown, key = { it }) { w ->
                SwipeToDelete(
                    onDelete = {
                        revealed = null
                        words.delete(w)
                        list = list - w
                        changed()
                    },
                    onClick = { revealed = null },
                ) {
                    Text(w, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp))
                }
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (shown.isNotEmpty()) item {
                Text(stringResource(R.string.swipe_left_to_delete), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
        }
    }

    if (adding) AddWordDialog(
        add = { w ->
            when (words.add(w)) {
                LearnedHotwords.Add.OK -> { reload(); changed(); adding = false; null }
                LearnedHotwords.Add.EMPTY -> R.string.dictionary_error_empty
                LearnedHotwords.Add.NOT_ONE_WORD -> R.string.dictionary_error_not_one
                LearnedHotwords.Add.EXISTS -> R.string.dictionary_error_exists
                LearnedHotwords.Add.FULL -> R.string.dictionary_error_full
            }
        },
        dismiss = { adding = false },
    )
}

/** «Новое слово»: [add] возвращает строку ошибки (ресурс) или null, если слово добавлено. */
@Composable
private fun AddWordDialog(add: (String) -> Int?, dismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.dictionary_new_word)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    text, { text = it; error = null }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.dictionary_word)) }, singleLine = true, isError = error != null,
                    supportingText = error?.let { e -> { Text(stringResource(e)) } },
                )
            }
        },
        confirmButton = { TextButton({ error = add(text) }) { Text(stringResource(R.string.dictionary_add)) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Поля экрана настроек: строка выходит за них — подсветка нажатия от края до края, текст на месте. */
internal val ROW_BLEED = 20.dp

/** Растянуть на [h] за левый и правый край родителя (ширина родителя + 2·[h]), высота — своя. */
internal fun Modifier.bleed(h: androidx.compose.ui.unit.Dp): Modifier = layout { m, c ->
    val e = h.roundToPx()
    val w = c.maxWidth + 2 * e
    val p = m.measure(c.copy(minWidth = w, maxWidth = w))
    layout(c.maxWidth, p.height) { p.place(-e, 0) }
}

/** Строка пункта настроек, открывающего экран: заголовок, подпись и шеврон справа. */
@Composable
fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.bleed(ROW_BLEED).clickable(onClick = onClick).padding(horizontal = ROW_BLEED, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Canvas(Modifier.size(width = 10.dp, height = 18.dp)) {
            val p = Path().apply { moveTo(size.width * 0.15f, 0f); lineTo(size.width * 0.85f, size.height / 2f); lineTo(size.width * 0.15f, size.height) }
            drawPath(p, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
