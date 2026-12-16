package com.orbit.personalmanager

import androidx.annotation.StringRes
import android.content.Context
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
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
import java.time.LocalDate
import java.time.ZoneId
import com.orbit.personalmanager.data.logicalDate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.drawscope.Stroke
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
    today: LocalDate? = null,
    importance: Map<Long, Int> = emptyMap(),
) {
    val context = LocalContext.current
    var compact by remember { mutableStateOf(listCompact(context)) }
    var query by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf<IntentionStatus?>(null) }
    // Completed and archived items live under Settings, so this list only ever shows current ones.
    val current = remember(intentions) { intentions.filterNot { it.status.ended } }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(IntentionSort.DISTANCE) }
    var recurringOnly by rememberSaveable { mutableStateOf(false) }
    var withoutActivityOnly by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val tags = remember(current) { current.flatMap { it.tags }.distinct().sorted() }
    val results = remember(current, summaries, query, status, tag, sort, recurringOnly, withoutActivityOnly, importance) {
        sortIntentions(filterIntentions(current, query, status, tag, summaries, recurringOnly, withoutActivityOnly),
            summaries, sort, importance)
    }
    val zone = remember { ZoneId.systemDefault() }
    val date = today ?: logicalDate(System.currentTimeMillis(), zone)
    // Distance groups only change the display; the stored items and their order are untouched.
    val groups = remember(results, summaries, sort, date) {
        if (sort == IntentionSort.DISTANCE) groupByDistance(results, summaries, date, zone)
        else listOf(null to results)
    }
    var searching by rememberSaveable { mutableStateOf(false) }
    val searchOpen = searching || query.isNotEmpty()
    val customized = sort != IntentionSort.DISTANCE || status != null || tag != null || recurringOnly || withoutActivityOnly
    val titleCounts = remember(intentions) { intentions.groupingBy { it.title }.eachCount() }
    val focus = LocalFocusManager.current

    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp),
    ) {
        item(key = "list-controls") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Prototype: the title with a count line, and only search and view options on the right.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.intentions_list_title),
                            Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        if (current.isNotEmpty()) {
                            Text(
                                stringResource(R.string.intentions_list_counts,
                                    current.count { it.status == IntentionStatus.ACTIVE },
                                    current.count { it.status == IntentionStatus.PAUSED }),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconControl(Symbol.SEARCH, if (searchOpen) R.string.intentions_list_search_close
                        else R.string.intentions_list_search_open) {
                        if (searchOpen) {
                            searching = false
                            query = ""
                            focus.clearFocus()
                            listState.requestScrollToItem(0)
                        } else searching = true
                    }
                    IntentionViewOptions(
                        compact = compact,
                        onCompact = {
                            compact = it
                            saveListCompact(context, it)
                        },
                        sort = sort,
                        status = status,
                        tags = tags,
                        tag = tag,
                        recurringOnly = recurringOnly,
                        withoutActivityOnly = withoutActivityOnly,
                        onSort = {
                            sort = it
                            listState.requestScrollToItem(0)
                        },
                        onStatus = {
                            status = it
                            listState.requestScrollToItem(0)
                        },
                        onTag = {
                            tag = it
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
                val searchFocus = remember { FocusRequester() }
                LaunchedEffect(searching) { if (searching && query.isEmpty()) searchFocus.requestFocus() }
                AnimatedVisibility(searchOpen, enter = expandVertically(tween(240)) + fadeIn(tween(240)),
                    exit = shrinkVertically(tween(240)) + fadeOut(tween(240))) {
                OrbitSearchField(
                    value = query,
                    onValueChange = {
                        query = it
                        listState.requestScrollToItem(0)
                    },
                    fieldModifier = Modifier.focusRequester(searchFocus),
                    placeholder = stringResource(R.string.intentions_list_search),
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
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                )
                }
                // Tags filter right on the page (INT-05); tapping the chosen tag again shows everything.
                if (tags.isNotEmpty() || tag != null) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "all-tags") {
                        OrbitChip(tag == null, {
                            tag = null
                            listState.requestScrollToItem(0)
                        }, stringResource(R.string.intentions_list_all_tags))
                    }
                    items((tags + listOfNotNull(tag)).distinct(), key = { "tag-$it" }) { option ->
                        OrbitChip(tag == option, {
                            tag = if (tag == option) null else option
                            listState.requestScrollToItem(0)
                        }, "#$option")
                    }
                }
                // What the list is showing, in words; filters and sorting live in the view options.
                val filters = listOfNotNull(
                    status?.let { statusLabel(it) },
                    tag?.let { "#$it" },
                    stringResource(R.string.intentions_list_recurring).takeIf { recurringOnly },
                    stringResource(R.string.intentions_list_without_activity).takeIf { withoutActivityOnly },
                )
                val order = if (sort == IntentionSort.DISTANCE) stringResource(R.string.intentions_list_by_distance)
                    else stringResource(R.string.intentions_list_by_sort, stringResource(sort.label))
                val described = if (filters.isEmpty()) order
                    else stringResource(R.string.intentions_list_only, order, filters.joinToString("、"))
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(described, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (customized) TextButton(onClick = {
                        sort = IntentionSort.DISTANCE
                        status = null
                        tag = null
                        recurringOnly = false
                        withoutActivityOnly = false
                        listState.requestScrollToItem(0)
                    }) { Text(stringResource(R.string.intentions_list_reset)) }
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
                if (emptyLabel == R.string.intentions_list_summary_loading) {
                    Text(
                        stringResource(emptyLabel),
                        Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    EmptyState(stringResource(emptyLabel), body = when (emptyLabel) {
                        R.string.intentions_list_empty -> stringResource(R.string.intentions_list_empty_hint)
                        R.string.intentions_list_no_results -> stringResource(R.string.intentions_list_no_results_hint)
                        else -> null
                    })
                }
            }
        }
        groups.forEach { (distance, members) ->
            if (distance != null) item(key = "group-${distance.name}") {
                DistanceHeader(distance, members.size, Modifier.animateItem())
            }
            itemsIndexed(members, key = { _, intention -> intention.id }) { index, intention ->
            val last = index == members.lastIndex
            Column(Modifier.animateItem().blockSegment(index == 0, last, MaterialTheme.colorScheme)) {
            IntentionListRow(
                modifier = Modifier,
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
                inPausedGroup = distance == Distance.PAUSED,
                onPlay = { onPlay(intention) },
                onLog = { onLog(intention) },
            )
            }
            }
        }
    }
}

/** Group heading: concentric rings where the lit ring is the distance; paused items use a pause mark. */
@Composable
private fun DistanceHeader(distance: Distance, count: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val (title, hint) = when (distance) {
        Distance.NEAR -> R.string.distance_near to R.string.distance_near_hint
        Distance.MONTH -> R.string.distance_month to R.string.distance_month_hint
        Distance.FAR -> R.string.distance_far to R.string.distance_far_hint
        Distance.PAUSED -> R.string.distance_paused to R.string.distance_paused_hint
    }
    val name = stringResource(title)
    val note = stringResource(hint)
    val description = stringResource(R.string.distance_group, name, note, count)
    Column(modifier.fillMaxWidth().padding(top = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clearAndSetSemantics {
            heading()
            contentDescription = description
        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (distance == Distance.PAUSED) OrbitIcon(Symbol.PAUSE, colors.onSurfaceVariant, 20)
            else Canvas(Modifier.size(20.dp)) {
                val stroke = Stroke(1.5.dp.toPx())
                listOf(3.dp, 6.dp, 9.dp).forEachIndexed { index, radius ->
                    val lit = index + 1 == distance.rings
                    drawCircle(if (lit) colors.primary else colors.onSurfaceVariant.copy(alpha = .35f), radius.toPx(), center,
                        style = stroke)
                }
            }
            Text(name, style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = MaterialTheme.typography.titleLarge.fontFamily, fontWeight = FontWeight.SemiBold))
            Text(note, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(count.toString(), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.onSurfaceVariant)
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
                SubPageTitle(stringResource(R.string.ended_title), back)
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
    inPausedGroup: Boolean = false,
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
            // The block colour hides the swipe background; the row pads itself inside its block.
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                .heightIn(min = if (compact) 48.dp else 56.dp).padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onCheck != null) CheckOffBox(intention.title, !checking, onCheck = onCheck)
            Column(
                Modifier.weight(1f).clickable(onClick = onOpen)
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction(manageLabel) {
                            manage()
                            true
                        })
                    }
                    .padding(start = 0.dp, top = if (compact) 8.dp else 12.dp,
                        end = 8.dp, bottom = if (compact) 8.dp else 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(intention.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                // One meta line joined by " · ", cut off at the end (prototype `intRow`); the list density adds
                // today, progress and schedule, the compact one keeps only how recent.
                val recentLabel = summary?.let {
                    if (it.lastMillis != null) stringResource(R.string.intentions_list_last_activity, it.lastLabel) else it.lastLabel
                }
                val statusText = if (intention.status == IntentionStatus.ACTIVE || inPausedGroup) null else statusLabel(intention.status)
                val finished = intention.completedAtMillis?.takeIf { intention.status.ended }?.let {
                    stringResource(R.string.intentions_list_completed_on, ShortListDate.format(
                        java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault())))
                }
                val duplicateId = if (duplicate) stringResource(R.string.intentions_list_id, intention.id) else null
                val onToday = if (todayIds != null && intention.id in todayIds && intention.status == IntentionStatus.ACTIVE) {
                    stringResource(R.string.intentions_list_on_today)
                } else null
                val meta = if (compact) listOfNotNull(statusText, recentLabel, finished, duplicateId)
                    else listOfNotNull(statusText, recentLabel, onToday, summary?.progress?.takeIf(String::isNotBlank),
                        summary?.schedule, finished, duplicateId) + intention.tags.map { "#$it" }
                if (meta.isNotEmpty()) IntentionRowText(meta.joinToString(" · "), maxLines = 1)
                if (showDescription) {
                    IntentionRowText(intention.description)
                }
            }
            // One primary action per row (start); adding to Today and backfilling sit in the menu.
            val active = intention.status == IntentionStatus.ACTIVE
            if (active && onPlay != null) {
                PlayButton(stringResource(R.string.quick_play_for, intention.title), onClick = onPlay)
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
        style = MaterialTheme.typography.bodyMedium,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun IntentionViewOptions(
    compact: Boolean,
    onCompact: (Boolean) -> Unit,
    sort: IntentionSort,
    status: IntentionStatus?,
    tags: List<String>,
    tag: String?,
    recurringOnly: Boolean,
    withoutActivityOnly: Boolean,
    onSort: (IntentionSort) -> Unit,
    onStatus: (IntentionStatus?) -> Unit,
    onTag: (String?) -> Unit,
    onRecurring: () -> Unit,
    onWithoutActivity: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val applied = listOf(recurringOnly, withoutActivityOnly, status != null, tag != null, sort != IntentionSort.DISTANCE)
        .count { it }
    val label = if (applied > 0) stringResource(R.string.intentions_list_options_count, applied)
        else stringResource(R.string.intentions_list_options)
    IconButton(onClick = { expanded = true }, modifier = Modifier.semantics { contentDescription = label }) {
        Box {
            OrbitIcon(Symbol.VIEW, MaterialTheme.colorScheme.onSurface, 24)
            // A small teal dot says the view differs from the default without another chip on the page.
            if (applied > 0) Box(Modifier.align(Alignment.TopEnd).size(6.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
    if (expanded) ModalBottomSheet(onDismissRequest = { expanded = false },
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.intentions_view_options), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
            IntentionMenuHeading(R.string.intentions_view_density)
            SegmentedChoice(listOf(false, true), compact, {
                stringResource(if (it) R.string.intentions_view_compact else R.string.intentions_view_list)
            }, onCompact, height = 40.dp)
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
            SegmentedChoice(listOf(null, IntentionStatus.ACTIVE, IntentionStatus.PAUSED), status, {
                if (it == null) stringResource(R.string.intentions_list_all) else statusLabel(it)
            }, onStatus, height = 40.dp)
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
    DISTANCE(R.string.intentions_list_distance),
    IMPORTANCE(R.string.intentions_list_importance),
    RECENT_ACTIVITY(R.string.intentions_list_recent_activity),
    OLDEST_ACTIVITY(R.string.intentions_list_oldest_activity),
    CREATED_AT(R.string.intentions_list_created_at),
    NAME(R.string.intentions_list_name),
}

/** Between low (1) and high (5); what an unset importance means everywhere (SPEC §6.2). */
private const val NEUTRAL_IMPORTANCE = 3

internal fun sortIntentions(
    intentions: List<Intention>,
    summaries: Map<Long, IntentionSummary>,
    sort: IntentionSort,
    importance: Map<Long, Int> = emptyMap(),
): List<Intention> {
    val newestFirst = compareByDescending<Intention> { it.createdAtMillis }.thenByDescending { it.id }
    val order = when (sort) {
        // Grouping happens in the list; as a flat order, distance reads like recent activity.
        IntentionSort.DISTANCE, IntentionSort.RECENT_ACTIVITY -> compareByDescending<Intention> { summaries[it.id]?.lastMillis }
            .then(newestFirst)
        IntentionSort.OLDEST_ACTIVITY -> compareBy<Intention> { summaries[it.id]?.lastMillis == null }
            .thenBy { summaries[it.id]?.lastMillis }
            .then(newestFirst)
        // High to low. Unset reads as "中性" in the editor, so it sits between high and low, as in
        // recommendations. Ties go to the more recently active item, then to the newer id.
        IntentionSort.IMPORTANCE -> compareByDescending<Intention> { importance[it.id] ?: NEUTRAL_IMPORTANCE }
            .thenByDescending { summaries[it.id]?.lastMillis }
            .thenByDescending { it.id }
        IntentionSort.CREATED_AT -> newestFirst
        IntentionSort.NAME -> compareBy<Intention, String>(java.text.Collator.getInstance(Locale.TAIWAN)) { it.title }
            .then(newestFirst)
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
