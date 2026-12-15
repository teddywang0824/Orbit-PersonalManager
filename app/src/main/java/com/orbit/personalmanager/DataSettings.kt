package com.orbit.personalmanager

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.orbit.personalmanager.data.ClearScope
import com.orbit.personalmanager.data.Intention

/** A Settings group: a heading on the page and its rows on one [OrbitBlock]. */
@Composable
internal fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeader(title, Modifier.padding(bottom = 4.dp), top = 16.dp, divider = false)
        OrbitBlock(spacing = 0.dp) { content() }
    }
}

/** Thin line between rows inside a Settings block. */
@Composable
internal fun SettingsRule() {
    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** Settings → 資料: the two clear options, each opening [ClearSheet]. */
@Composable
internal fun ClearDataRows(activityCount: Int, itemCount: Int, open: (ClearScope) -> Unit) {
    ClearRow(stringResource(R.string.clear_activities_title),
        stringResource(R.string.clear_activities_note, activityCount)) { open(ClearScope.ACTIVITIES) }
    SettingsRule()
    ClearRow(stringResource(R.string.clear_all_title),
        stringResource(R.string.clear_all_note, itemCount, activityCount)) { open(ClearScope.EVERYTHING) }
}

@Composable
private fun ClearRow(title: String, note: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = colors.error)
        Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

/**
 * The three steps before anything is cleared: the user chose the row, types the confirmation word here,
 * and then confirms once more in a dialog. A running timer blocks it, as it blocks deleting an item.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClearSheet(
    scope: ClearScope,
    activityCount: Int,
    itemCount: Int,
    timerRunning: Boolean,
    dismiss: () -> Unit,
    confirm: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val word = stringResource(R.string.clear_confirm_word)
    var typed by rememberSaveable(scope) { mutableStateOf("") }
    var finalStep by rememberSaveable(scope) { mutableStateOf(false) }
    val matches = typed.trim() == word
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(if (scope == ClearScope.EVERYTHING) R.string.clear_all_sheet else R.string.clear_activities_sheet),
                style = MaterialTheme.typography.titleMedium)
            Text(if (scope == ClearScope.EVERYTHING) stringResource(R.string.clear_all_impact, itemCount, activityCount)
                else stringResource(R.string.clear_activities_impact, activityCount),
                style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.clear_no_undo), style = MaterialTheme.typography.bodyMedium, color = colors.error)
            if (timerRunning) {
                Text(stringResource(R.string.clear_timer_running), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
            } else {
                OrbitTextField(typed, { typed = it }, label = stringResource(R.string.clear_type_label, word),
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (matches) finalStep = true }))
            }
            Button(onClick = { finalStep = true }, modifier = Modifier.fillMaxWidth(), enabled = matches && !timerRunning,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)) {
                Text(stringResource(R.string.clear_continue))
            }
            TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
        }
    }
    if (finalStep) {
        AlertDialog(
            onDismissRequest = { finalStep = false },
            title = { Text(stringResource(R.string.clear_final_title)) },
            text = { Text(stringResource(if (scope == ClearScope.EVERYTHING) R.string.clear_final_all else R.string.clear_final_activities)) },
            confirmButton = {
                TextButton(onClick = { finalStep = false; dismiss(); confirm() }) {
                    Text(stringResource(R.string.clear_final_confirm), color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = { finalStep = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private const val TAG_PREFS = "tags"
private const val TAG_CATALOG = "catalog"

/** Tags created in Settings before any item uses them; tags in use come from the items themselves. */
internal fun tagCatalog(context: Context): Set<String> =
    context.getSharedPreferences(TAG_PREFS, Context.MODE_PRIVATE).getStringSet(TAG_CATALOG, null).orEmpty().toSet()

internal fun saveTagCatalog(context: Context, tags: Set<String>) {
    context.getSharedPreferences(TAG_PREFS, Context.MODE_PRIVATE).edit { putStringSet(TAG_CATALOG, tags) }
}

/** Every tag the user can pick: those created in Settings and those already on an item. */
internal fun allTags(context: Context, intentions: List<Intention>): List<String> =
    (tagCatalog(context) + intentions.flatMap { it.tags }).sorted()

/** A typed tag without a leading "#" or surrounding space; null when nothing is left. */
internal fun cleanTag(raw: String): String? = raw.trim().trimStart('#').trim().takeIf { it.isNotEmpty() }

/** Settings → 標籤: create, rename and remove tags. Renaming or removing applies to every item. */
@Composable
internal fun TagsPage(intentions: List<Intention>, manager: IntentionViewModel, back: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var catalog by remember { mutableStateOf(tagCatalog(context)) }
    val store: (Set<String>) -> Unit = { catalog = it; saveTagCatalog(context, it) }
    val counts = remember(intentions) { intentions.flatMap { it.tags }.groupingBy { it }.eachCount() }
    val tags = (catalog + counts.keys).sorted()
    var input by rememberSaveable { mutableStateOf("") }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val newTag = cleanTag(input)?.takeIf { it !in tags }
    val add = { newTag?.let { store(catalog + it); input = "" } }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SubPageTitle(stringResource(R.string.tags_title), back)
        Text(stringResource(R.string.tags_note), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrbitTextField(input, { input = it }, label = stringResource(R.string.tags_new), modifier = Modifier.weight(1f),
                placeholder = stringResource(R.string.tags_new_example),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }))
            OrbitOutlinedButton(onClick = { add() }, enabled = newTag != null) { Text(stringResource(R.string.tags_add)) }
        }
        if (tags.isEmpty()) {
            EmptyState(stringResource(R.string.tags_empty), body = stringResource(R.string.tags_empty_hint))
        } else {
            OrbitBlock(spacing = 0.dp) {
                tags.forEachIndexed { index, tag ->
                    TagRow(tag, counts[tag] ?: 0, { renaming = tag }, { removing = tag })
                    if (index < tags.lastIndex) HorizontalDivider(color = colors.outlineVariant)
                }
            }
        }
    }
    renaming?.let { from ->
        var name by rememberSaveable(from) { mutableStateOf(from) }
        val to = cleanTag(name)
        val valid = to != null && (to == from || to !in tags)
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.tags_rename_title, from)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.tags_rename_note, counts[from] ?: 0), style = MaterialTheme.typography.bodyMedium)
                    OrbitTextField(name, { name = it }, label = stringResource(R.string.tags_name),
                        isError = to != null && to != from && to in tags,
                        supportingText = if (to != null && to != from && to in tags) stringResource(R.string.tags_exists) else null)
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    if (to != null && to != from) {
                        manager.changeTag(from, to)
                        store(catalog - from + to)
                    }
                    renaming = null
                }) { Text(stringResource(R.string.tags_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    removing?.let { tag ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.tags_remove_title, tag)) },
            text = { Text(stringResource(R.string.tags_remove_note, counts[tag] ?: 0)) },
            confirmButton = {
                TextButton(onClick = {
                    manager.changeTag(tag, null)
                    store(catalog - tag)
                    removing = null
                }) { Text(stringResource(R.string.tags_remove), color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun TagRow(tag: String, count: Int, rename: () -> Unit, remove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("#$tag", color = colors.primary)
            Text(if (count == 0) stringResource(R.string.tags_unused) else stringResource(R.string.tags_count, count),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        val label = stringResource(R.string.tags_options, tag)
        androidx.compose.foundation.layout.Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = label }) {
                OrbitIcon(Symbol.MORE, colors.onSurfaceVariant, 20)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.tags_rename)) }, onClick = { menu = false; rename() })
                DropdownMenuItem(text = { Text(stringResource(R.string.tags_remove), color = colors.error) },
                    onClick = { menu = false; remove() })
            }
        }
    }
}
