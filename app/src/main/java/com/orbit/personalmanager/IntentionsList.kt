package com.orbit.personalmanager

import androidx.annotation.StringRes
import android.content.Context
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.core.content.edit
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.personalmanager.data.Intention
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.orbit.personalmanager.data.IntentionStatus

@Composable
internal fun IntentionsList(
    intentions: List<Intention>,
    summaries: Map<Long, IntentionSummary>,
    todayIds: Set<Long>?,
    onOpen: (Long) -> Unit,
    onManage: (Long) -> Unit,
    oneOffIds: Set<Long>,
    onCheck: (Intention) -> Unit,
    checking: Boolean,
    onAdd: (Long) -> Unit,
    onPlay: (Intention) -> Unit,
    onLog: (Intention) -> Unit,
) {
    val context = LocalContext.current
    var compact by remember { mutableStateOf(listCompact(context)) }
    var query by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf<IntentionStatus?>(null) }
    // Completed and archived items live under Settings, so this list only ever shows current ones.
    val current = remember(intentions) { intentions.filterNot { it.status.ended } }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(IntentionSort.CREATED_AT) }
    var recurringOnly by rememberSaveable { mutableStateOf(false) }
    var withoutActivityOnly by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val tags = remember(current) { current.flatMap { it.tags }.distinct().sorted() }
    val results = remember(current, summaries, query, status, tag, sort, recurringOnly, withoutActivityOnly) {
        sortIntentions(filterIntentions(current, query, status, tag, summaries, recurringOnly, withoutActivityOnly),
            summaries, sort)
    }
    val titleCounts = remember(intentions) { intentions.groupingBy { it.title }.eachCount() }
    val focus = LocalFocusManager.current

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        state = listState,
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 100.dp),
    ) {
        item(key = "list-controls") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.intentions_list_title),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (results.isNotEmpty()) {
                            Text(
                                stringResource(R.string.intentions_list_swipe_hint, results.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IntentionViewOptions(
                        compact = compact,
                        onCompact = {
                            compact = it
                            saveListCompact(context, it)
                        },
                        sort = sort,
                        recurringOnly = recurringOnly,
                        withoutActivityOnly = withoutActivityOnly,
                        onSort = {
                            sort = it
                            listState.requestScrollToItem(0)
                        },
                        onRecurring = {
                            recurringOnly = !recurringOnly
                            listState.requestScrollToItem(0)
                        },
                        onWithoutActivity = {
                            withoutActivityOnly = !withoutActivityOnly
                            listState.requestScrollToItem(0)
                        },
                    )
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        listState.requestScrollToItem(0)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.intentions_list_search)) },
                    trailingIcon = if (query.isEmpty()) null else {
                        {
                            TextButton(onClick = {
                                query = ""
                                listState.requestScrollToItem(0)
                            }) {
                                Text(stringResource(R.string.intentions_list_clear))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(null, IntentionStatus.ACTIVE, IntentionStatus.PAUSED)) { option ->
                        val label = if (option == null) {
                            stringResource(R.string.intentions_list_all)
                        } else statusLabel(option)
                        IntentionFilterChip(
                            selected = option == status,
                            onClick = {
                                status = option
                                listState.requestScrollToItem(0)
                            },
                            label = label,
                        )
                    }
                    if (tags.isNotEmpty() || tag != null) {
                        item {
                            TagFilter(tags = tags, selected = tag, onSelect = {
                                tag = it
                                listState.requestScrollToItem(0)
                            })
                        }
                    }
                }
            }
        }
        if (results.isEmpty()) {
            item(key = "list-empty") {
                val emptyLabel = when {
                    intentions.isEmpty() -> R.string.intentions_list_empty
                    current.isEmpty() -> R.string.intentions_list_no_current
                    summaries.isEmpty() && (recurringOnly || withoutActivityOnly) -> R.string.intentions_list_summary_loading
                    else -> R.string.intentions_list_no_results
                }
                Text(
                    stringResource(emptyLabel),
                    Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        itemsIndexed(results, key = { _, intention -> intention.id }) { index, intention ->
            val last = index == results.lastIndex
            val top = if (index == 0) 16.dp else 0.dp
            val bottom = if (last) 16.dp else 0.dp
            IntentionListRow(
                modifier = Modifier.clip(RoundedCornerShape(top, top, bottom, bottom)),
                intention = intention,
                summary = summaries[intention.id],
                duplicate = titleCounts.getValue(intention.title) > 1,
                showDescription = query.isNotBlank() && intention.description.contains(query.trim(), ignoreCase = true),
                todayIds = todayIds,
                onOpen = {
                    focus.clearFocus()
                    onOpen(intention.id)
                },
                onManage = {
                    focus.clearFocus()
                    onManage(intention.id)
                },
                onCheck = if (canCheckOff(intention, oneOffIds)) {
                    { onCheck(intention) }
                } else null,
                checking = checking,
                onAdd = { onAdd(intention.id) },
                compact = compact,
                onPlay = { onPlay(intention) },
                onLog = { onLog(intention) },
            )
            if (!last) HorizontalDivider()
        }
    }
}

/**
 * Completed and archived intentions, reached from Settings so they stay out of everyday views. History is
 * kept; the only bulk action removes completed one-off items that never had any activity.
 */
@Composable
internal fun EndedIntentions(
    intentions: List<Intention>,
    summaries: Map<Long, IntentionSummary>,
    oneOffIds: Set<Long>,
    withActivity: Set<Long>?,
    busy: Boolean,
    back: () -> Unit,
    onOpen: (Long) -> Unit,
    onManage: (Long) -> Unit,
    onCleanup: (List<Intention>) -> Unit,
) {
    var cleanup by rememberSaveable { mutableStateOf(false) }
    val ended = remember(intentions) { sortEnded(intentions.filter { it.status.ended }) }
    val removable = remember(intentions, oneOffIds, withActivity) {
        withActivity?.let { cleanupCandidates(intentions, oneOffIds, it) }.orEmpty()
    }
    val titleCounts = remember(intentions) { intentions.groupingBy { it.title }.eachCount() }
    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
    ) {
        item(key = "ended-header") {
            Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconControl(Symbol.BACK, R.string.back, back)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.ended_title), Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                }
                Text(stringResource(R.string.ended_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (removable.isNotEmpty()) {
                    TextButton(onClick = { cleanup = true }, enabled = !busy) {
                        Text(stringResource(R.string.cleanup_action, removable.size))
                    }
                }
            }
        }
        if (ended.isEmpty()) item(key = "ended-empty") {
            Text(stringResource(R.string.ended_empty), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
        }
        itemsIndexed(ended, key = { _, intention -> intention.id }) { index, intention ->
            val last = index == ended.lastIndex
            val top = if (index == 0) 16.dp else 0.dp
            val bottom = if (last) 16.dp else 0.dp
            IntentionListRow(
                modifier = Modifier.clip(RoundedCornerShape(top, top, bottom, bottom)),
                intention = intention,
                summary = summaries[intention.id],
                duplicate = titleCounts.getValue(intention.title) > 1,
                showDescription = false,
                todayIds = null,
                onOpen = { onOpen(intention.id) },
                onManage = { onManage(intention.id) },
                onCheck = null,
                checking = busy,
                onAdd = {},
            )
            if (!last) HorizontalDivider()
        }
    }
    if (cleanup && removable.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { cleanup = false },
            title = { Text(stringResource(R.string.cleanup_title, removable.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.cleanup_body))
                    val shown = removable.take(CLEANUP_PREVIEW)
                    Text(shown.joinToString("、") { it.title } +
                        if (removable.size > shown.size) stringResource(R.string.cleanup_more, removable.size - shown.size)
                        else "", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    cleanup = false
                    onCleanup(removable)
                }) { Text(stringResource(R.string.cleanup_confirm, removable.size), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { cleanup = false }) { Text(stringResource(R.string.cleanup_cancel)) } },
        )
    }
}

private const val CLEANUP_PREVIEW = 8

internal val IntentionStatus.ended get() = this == IntentionStatus.COMPLETED || this == IntentionStatus.ARCHIVED

/** Most recently finished first; archived items without a completion time fall back to their creation time. */
internal fun sortEnded(items: List<Intention>): List<Intention> =
    items.sortedWith(compareByDescending<Intention> { it.completedAtMillis ?: it.createdAtMillis }.thenByDescending { it.id })

/**
 * Bulk cleanup only offers completed one-off items with no activity: they carry nothing but a title, so
 * removing them loses no history. Everything else is deleted one at a time from its detail page.
 */
internal fun cleanupCandidates(intentions: List<Intention>, oneOffIds: Set<Long>, withActivity: Set<Long>): List<Intention> =
    sortEnded(intentions.filter {
        it.status == IntentionStatus.COMPLETED && it.id in oneOffIds && it.id !in withActivity
    })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntentionListRow(
    modifier: Modifier,
    intention: Intention,
    summary: IntentionSummary?,
    duplicate: Boolean,
    showDescription: Boolean,
    todayIds: Set<Long>?,
    onOpen: () -> Unit,
    onManage: () -> Unit,
    onCheck: (() -> Unit)?,
    checking: Boolean,
    onAdd: () -> Unit,
    compact: Boolean = false,
    onPlay: (() -> Unit)? = null,
    onLog: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val manage by rememberUpdatedState(onManage)
    val manageLabel = stringResource(R.string.intentions_list_manage)
    val swipe = rememberSwipeToDismissBoxState(
        positionalThreshold = { distance -> distance * 0.4f },
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) manage()
            value == SwipeToDismissBoxValue.Settled
        },
    )
    SwipeToDismissBox(
        state = swipe,
        modifier = modifier,
        enableDismissFromEndToStart = false,
        backgroundContent = {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 14.dp).clearAndSetSemantics {},
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    manageLabel,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .heightIn(min = if (compact) 48.dp else 64.dp).padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onCheck != null) {
                Spacer(Modifier.width(4.dp))
                CheckOffBox(intention.title, !checking, onCheck)
            }
            Column(
                Modifier.weight(1f).clickable(onClick = onOpen)
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction(manageLabel) {
                            manage()
                            true
                        })
                    }
                    .padding(start = if (onCheck != null) 0.dp else 16.dp, top = if (compact) 8.dp else 12.dp,
                        end = 8.dp, bottom = if (compact) 8.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(intention.title, style = MaterialTheme.typography.titleMedium)
                if (summary != null) {
                    val recentLabel = if (summary.lastMillis != null) {
                        stringResource(R.string.intentions_list_last_activity, summary.lastLabel)
                    } else summary.lastLabel
                    IntentionRowText(listOfNotNull(recentLabel, summary.schedule).joinToString(" · "),
                        maxLines = if (compact) 1 else 2)
                    // Compact density keeps one line of context; the rest is on the detail page.
                    if (!compact && summary.lastMillis != null) {
                        val latest = summary.progress?.takeIf(String::isNotBlank)
                            ?: summary.note?.takeIf(String::isNotBlank)?.let { note ->
                                if (summary.noteDate == null) note
                                else stringResource(R.string.latest_note, note)
                            }
                        if (latest != null) IntentionRowText(latest, maxLines = 1)
                    }
                }
                // Active is the default state, so only other states are labelled.
                val statusText = if (intention.status == IntentionStatus.ACTIVE) null else statusLabel(intention.status)
                val finished = intention.completedAtMillis?.takeIf { intention.status.ended }?.let {
                    stringResource(R.string.intentions_list_completed_on, ShortListDate.format(
                        java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault())))
                }
                val duplicateId = if (duplicate) stringResource(R.string.intentions_list_id, intention.id) else null
                val onToday = if (todayIds != null && intention.id in todayIds && intention.status == IntentionStatus.ACTIVE) {
                    stringResource(R.string.intentions_list_on_today)
                } else null
                val metadata = listOfNotNull(statusText, onToday, finished, duplicateId) + intention.tags
                if (!compact && metadata.isNotEmpty()) IntentionRowText(metadata.joinToString(" · "))
                if (showDescription) {
                    IntentionRowText(intention.description)
                }
            }
            // One primary action per row (start); adding to Today and backfilling sit in the menu.
            val active = intention.status == IntentionStatus.ACTIVE
            if (active && onPlay != null) {
                val startLabel = stringResource(R.string.quick_play_for, intention.title)
                IconButton(onClick = onPlay, modifier = Modifier.semantics { contentDescription = startLabel }) {
                    Box(Modifier.size(36.dp).background(colors.primaryContainer, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center) { OrbitIcon(Symbol.PLAY, colors.primary, 18) }
                }
            }
            val canAdd = todayIds != null && active && intention.id !in todayIds
            if (canAdd || onLog != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    val menuLabel = stringResource(R.string.intention_row_options_for, intention.title)
                    IconButton(onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = menuLabel }) {
                        OrbitIcon(Symbol.MORE, colors.onSurfaceVariant, 20)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (canAdd) DropdownMenuItem(text = { Text(stringResource(R.string.today_add)) },
                            onClick = { menu = false; onAdd() })
                        if (onLog != null) DropdownMenuItem(text = { Text(stringResource(R.string.log_general)) },
                            onClick = { menu = false; onLog() })
                    }
                }
            }
        }
    }
}

@Composable
private fun IntentionRowText(text: String, maxLines: Int = 2) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntentionViewOptions(
    compact: Boolean,
    onCompact: (Boolean) -> Unit,
    sort: IntentionSort,
    recurringOnly: Boolean,
    withoutActivityOnly: Boolean,
    onSort: (IntentionSort) -> Unit,
    onRecurring: () -> Unit,
    onWithoutActivity: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val appliedFilters = listOf(recurringOnly, withoutActivityOnly).count { it }
    val label = if (appliedFilters > 0) {
        stringResource(R.string.intentions_list_options_count, appliedFilters)
    } else stringResource(R.string.intentions_list_options)
    Box {
        IntentionFilterChip(
            selected = appliedFilters > 0 || sort != IntentionSort.CREATED_AT,
            onClick = { expanded = true },
            label = label,
        )
    }
    if (expanded) ModalBottomSheet(onDismissRequest = { expanded = false },
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.intentions_view_options), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
            IntentionMenuHeading(R.string.intentions_view_density)
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                .padding(4.dp).selectableGroup()) {
                listOf(false to R.string.intentions_view_list, true to R.string.intentions_view_compact)
                    .forEach { (option, label) ->
                        val chosen = option == compact
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                            .background(if (chosen) MaterialTheme.colorScheme.surface
                                else MaterialTheme.colorScheme.surfaceVariant)
                            .selectable(chosen, role = Role.RadioButton) { onCompact(option) }
                            .padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
            }
            IntentionMenuHeading(R.string.intentions_list_sort_heading)
            for (option in IntentionSort.entries) {
                val active = sort == option
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .selectable(active, role = Role.RadioButton) { onSort(option) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = active, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
                    Text(stringResource(option.label))
                }
            }
            IntentionMenuHeading(R.string.intentions_list_filter_heading)
            IntentionSheetFilter(R.string.intentions_list_recurring, recurringOnly, onRecurring)
            IntentionSheetFilter(R.string.intentions_list_without_activity, withoutActivityOnly, onWithoutActivity)
        }
    }
}

@Composable
private fun IntentionSheetFilter(@StringRes label: Int, active: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .toggleable(active, role = Role.Checkbox) { onToggle() }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = active, onCheckedChange = null, modifier = Modifier.padding(horizontal = 12.dp))
        Text(stringResource(label))
    }
}

@Composable
private fun IntentionMenuHeading(@StringRes label: Int) {
    Text(
        stringResource(label),
        Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun IntentionFilterChip(selected: Boolean, onClick: () -> Unit, label: String) {
    val theme = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        shape = RoundedCornerShape(50),
        modifier = Modifier.widthIn(max = 180.dp),
        border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = theme.surfaceVariant,
            labelColor = theme.onSurfaceVariant,
            selectedContainerColor = theme.primaryContainer,
            selectedLabelColor = theme.onPrimaryContainer,
        ),
    )
}

@Composable
private fun TagFilter(tags: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IntentionFilterChip(
            selected = selected != null,
            onClick = { expanded = true },
            label = if (selected == null) stringResource(R.string.intentions_list_all_tags)
            else stringResource(R.string.intentions_list_tag, selected),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.intentions_list_all_tags)) },
                onClick = {
                    onSelect(null)
                    expanded = false
                },
            )
            for (tag in tags) {
                DropdownMenuItem(
                    text = { Text(tag) },
                    onClick = {
                        onSelect(tag)
                        expanded = false
                    },
                )
            }
        }
    }
}

internal fun filterIntentions(
    intentions: List<Intention>,
    query: String,
    status: IntentionStatus?,
    tag: String?,
    summaries: Map<Long, IntentionSummary> = emptyMap(),
    recurringOnly: Boolean = false,
    withoutActivityOnly: Boolean = false,
): List<Intention> {
    val term = query.trim()
    return intentions.filter { intention ->
        val summary = summaries[intention.id]
        (status == null || status == intention.status) &&
            (tag == null || tag in intention.tags) &&
            (!recurringOnly || summary?.schedule != null) &&
            (!withoutActivityOnly || (summary != null && summary.lastMillis == null)) &&
            (term.isEmpty() || intention.title.contains(term, ignoreCase = true) ||
                intention.description.contains(term, ignoreCase = true))
    }
}

internal enum class IntentionSort(@param:StringRes val label: Int) {
    RECENT_ACTIVITY(R.string.intentions_list_recent_activity),
    OLDEST_ACTIVITY(R.string.intentions_list_oldest_activity),
    CREATED_AT(R.string.intentions_list_created_at),
}

internal fun sortIntentions(
    intentions: List<Intention>,
    summaries: Map<Long, IntentionSummary>,
    sort: IntentionSort,
): List<Intention> {
    val newestFirst = compareByDescending<Intention> { it.createdAtMillis }.thenByDescending { it.id }
    val order = when (sort) {
        IntentionSort.RECENT_ACTIVITY -> compareByDescending<Intention> { summaries[it.id]?.lastMillis }
            .then(newestFirst)
        IntentionSort.OLDEST_ACTIVITY -> compareBy<Intention> { summaries[it.id]?.lastMillis == null }
            .thenBy { summaries[it.id]?.lastMillis }
            .then(newestFirst)
        IntentionSort.CREATED_AT -> newestFirst
    }
    return intentions.sortedWith(order)
}

private val ShortListDate = DateTimeFormatter.ofPattern("M/d", Locale.TAIWAN)

@Composable
internal fun statusLabel(status: IntentionStatus): String = stringResource(
    when (status) {
        IntentionStatus.ACTIVE -> R.string.intentions_status_active
        IntentionStatus.PAUSED -> R.string.intentions_status_paused
        IntentionStatus.COMPLETED -> R.string.intentions_status_completed
        IntentionStatus.ARCHIVED -> R.string.intentions_status_archived
    },
)

private const val LIST_PREFS = "orbit_settings"
private const val LIST_COMPACT = "intentions_compact"

private fun listCompact(context: Context): Boolean =
    context.getSharedPreferences(LIST_PREFS, Context.MODE_PRIVATE).getBoolean(LIST_COMPACT, false)

private fun saveListCompact(context: Context, value: Boolean) =
    context.getSharedPreferences(LIST_PREFS, Context.MODE_PRIVATE).edit { putBoolean(LIST_COMPACT, value) }
