package com.involta.voice.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.R
import ru.voicelab.variants.Snippet

/**
 * Экран «Сниппеты»: список кодовых фраз с текстом. Тап по строке — изменить, свайп влево — удалить.
 * Кодовая фраза срабатывает в диктовке, только если сказана отдельно (пауза до и после).
 */
@Composable
fun SnippetsScreen(back: () -> Unit) {
    val context = LocalContext.current
    var list by remember { mutableStateOf(SnippetStore.all(context)) }
    var adding by remember { mutableStateOf(false) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    val dialogOpen = adding || editingIndex != null

    BackHandler {
        if (dialogOpen) { adding = false; editingIndex = null } else back()
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(painterResource(R.drawable.vk_back), stringResource(R.string.back)) }
            Text(stringResource(R.string.snippets_title), fontSize = 22.sp, fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f))
            IconButton({ adding = true }) { Icon(painterResource(R.drawable.vk_add), stringResource(R.string.snippets_add)) }
        }
        if (list.isEmpty()) {
            Text(stringResource(R.string.snippets_hint), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            Text(stringResource(R.string.snippets_empty), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp))
        } else {
            Text(stringResource(R.string.snippets_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(list, key = { _, s -> s.code + "\u0000" + s.text }) { idx, s ->
                    SwipeToDelete(
                        onDelete = {
                            val next = list.toMutableList().also { it.removeAt(idx) }
                            list = next
                            SnippetStore.save(context, next)
                        },
                        onClick = { editingIndex = idx },
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
                            Text(s.code, style = MaterialTheme.typography.bodyLarge)
                            Spacer(Modifier.width(4.dp))
                            Text(s.text.replace('\n', ' '), style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
                item {
                    Text(stringResource(R.string.swipe_left_to_delete), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(16.dp))
                }
            }
        }
    }

    if (dialogOpen) {
        val initial = editingIndex?.let { list.getOrNull(it) }
        SnippetDialog(
            initial = initial,
            existing = list,
            editingIndex = editingIndex,
            onDismiss = { adding = false; editingIndex = null },
            onSave = { s ->
                val next = if (editingIndex == null) list + s else list.toMutableList().also { it[editingIndex!!] = s }
                list = next
                SnippetStore.save(context, next)
                adding = false
                editingIndex = null
            },
        )
    }
}

@Composable
private fun SnippetDialog(
    initial: Snippet?,
    existing: List<Snippet>,
    editingIndex: Int?,
    onDismiss: () -> Unit,
    onSave: (Snippet) -> Unit,
) {
    var code by remember(initial) { mutableStateOf(initial?.code ?: "") }
    var text by remember(initial) { mutableStateOf(initial?.text ?: "") }
    var errorCode by remember { mutableStateOf<Int?>(null) }
    var errorText by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.snippets_new else R.string.snippets_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    code, { code = it; errorCode = null }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.snippets_code)) }, singleLine = true,
                    isError = errorCode != null,
                    supportingText = errorCode?.let { e -> { Text(stringResource(e)) } },
                )
                OutlinedTextField(
                    text, { text = it; errorText = null }, Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    label = { Text(stringResource(R.string.snippets_text)) },
                    maxLines = 6,
                    isError = errorText != null,
                    supportingText = errorText?.let { e -> { Text(stringResource(e)) } },
                )
            }
        },
        confirmButton = {
            TextButton({
                val c = code.trim()
                val t = text.trim()
                if (c.isEmpty()) { errorCode = R.string.snippets_error_code; return@TextButton }
                if (t.isEmpty()) { errorText = R.string.snippets_error_text; return@TextButton }
                val key = SnippetStore.codeKey(c)
                val dup = existing.withIndex().any { (i, s) -> i != editingIndex && SnippetStore.codeKey(s.code) == key }
                if (dup) { errorCode = R.string.snippets_error_exists; return@TextButton }
                onSave(Snippet(c, t))
            }) { Text(stringResource(R.string.snippets_save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
