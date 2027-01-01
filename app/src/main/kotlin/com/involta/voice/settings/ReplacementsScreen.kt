package com.involta.voice.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.involta.voice.R
import kotlinx.coroutines.delay
import ru.voicelab.variants.DictationRules

/** Правила для голосового ввода. Отдельны от словаря распознавания и подсказок. */
@Composable
internal fun ReplacementsScreen(rules: DictationRules, revision: Int, back: () -> Unit) {
    var list by remember(rules, revision) { mutableStateOf(rules.list) }
    var query by rememberSaveable { mutableStateOf("") }
    var deleted by remember { mutableStateOf<DictationRules.Rule?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var original by rememberSaveable { mutableStateOf<String?>(null) }
    var from by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf("") }

    fun edit(rule: DictationRules.Rule?) {
        deleted = null
        original = rule?.source
        from = rule?.source.orEmpty()
        to = rule?.target.orEmpty()
        editing = true
    }
    fun leave() {
        if (editing) editing = false else back()
    }
    BackHandler { leave() }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(::leave) { Icon(painterResource(R.drawable.vk_back), stringResource(R.string.back)) }
            val title = when {
                !editing -> R.string.settings_replacements
                original == null -> R.string.rules_add
                else -> R.string.rules_edit
            }
            Text(stringResource(title), fontSize = 22.sp, modifier = Modifier.weight(1f))
            if (!editing) IconButton({ edit(null) }) {
                Icon(painterResource(R.drawable.vk_add), stringResource(R.string.rules_add))
            }
        }
        if (editing) {
            val previous = original?.let(rules::lookup)
            val candidate = DictationRules.rule(from, to)
            val conflict = rules.lookup(from)?.let { it != previous } == true
            val error = when {
                conflict -> R.string.rules_duplicate
                from.isNotBlank() && to.isNotBlank() && candidate == null -> R.string.rules_invalid
                else -> null
            }
            fun save() {
                if (candidate == null || conflict) return
                rules.save(candidate, previous)
                list = rules.list
                query = ""
                editing = false
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(from, { from = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.rules_from)) },
                    placeholder = { Text(stringResource(R.string.rules_from_example)) },
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false))
                OutlinedTextField(to, { to = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.rules_to)) },
                    placeholder = { Text(stringResource(R.string.rules_to_example)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onDone = { save() }))
                if (error != null) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                Button(::save, Modifier.fillMaxWidth(), enabled = candidate != null && !conflict) {
                    Text(stringResource(R.string.rules_save))
                }
                Text(stringResource(R.string.rules_case), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        val filter = query.trim()
        val shown = if (filter.isEmpty()) list else list.filter {
            it.source.contains(filter, ignoreCase = true) || it.target.contains(filter, ignoreCase = true)
        }
        if (list.size > 5 || query.isNotEmpty()) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text(stringResource(R.string.dictionary_search)) }, singleLine = true)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            item {
                Text(stringResource(R.string.rules_help), Modifier.padding(20.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (list.isEmpty()) item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.rules_example), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Text(stringResource(R.string.rules_empty))
                    Button({ edit(null) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.rules_add)) }
                }
            } else if (shown.isEmpty()) item {
                Text(stringResource(R.string.dictionary_not_found), Modifier.padding(horizontal = 20.dp))
            }
            items(shown, key = { it.source }) { rule ->
                HorizontalDivider(Modifier.padding(horizontal = 20.dp))
                Row(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.rules_edit)) { edit(rule) }
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(rule.source, Modifier.weight(1f))
                    Text("→", Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(rule.target, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    IconButton({
                        rules.delete(rule)
                        list = rules.list
                        deleted = rule
                        if (list.isEmpty()) query = ""
                    }) {
                        Icon(painterResource(R.drawable.vk_delete), stringResource(R.string.rules_delete, rule.source))
                    }
                }
            }
        }
        deleted?.let { rule ->
            LaunchedEffect(rule) { delay(6000); deleted = null }
            Snackbar(Modifier.padding(12.dp), action = {
                TextButton({
                    if (rules.lookup(rule.source) == null) rules.save(rule)
                    list = rules.list
                    deleted = null
                }) {
                    Text(stringResource(R.string.rules_restore), color = MaterialTheme.colorScheme.inverseOnSurface)
                }
            }) { Text(stringResource(R.string.rules_deleted)) }
        }
    }
}
