package com.orbit.personalmanager

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.stateDescription
import com.orbit.personalmanager.data.DayStart
import com.orbit.personalmanager.data.dayActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.QuantityMode
import com.orbit.personalmanager.data.activitiesOverlapOn
import com.orbit.personalmanager.data.dailySeconds
import com.orbit.personalmanager.data.occurredAtMillis
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val ActivityMillisPerDay = 86_400_000L
private val ActivityLongDate = DateTimeFormatter.ofPattern("M 月 d 日 EEEE", Locale.TAIWAN)
private val ActivityShortDate = DateTimeFormatter.ofPattern("M/d", Locale.TAIWAN)
private val ActivityClockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.TAIWAN)
private val ActivityWeekdays = listOf("一", "二", "三", "四", "五", "六", "日")
internal enum class ActivityTypeFilter(@param:StringRes val label: Int) {
    ALL(R.string.activity_all), LINKED(R.string.activity_linked), INDEPENDENT(R.string.activity_independent),
}

internal data class ActivityTimelineRecord(val session: ActivitySession, val dailySeconds: Map<LocalDate, Long?>)

internal fun activityTimeline(records: List<ActivitySession>): List<ActivityTimelineRecord> = records
    .sortedWith(compareByDescending<ActivitySession> { it.occurredAtMillis() }.thenByDescending { it.createdAt }.thenByDescending { it.id })
    .map { ActivityTimelineRecord(it, it.dailySeconds()) }

internal fun visibleActivityRecords(
    timeline: List<ActivityTimelineRecord>,
    date: LocalDate,
    filter: ActivityTypeFilter,
    rawSearch: String,
): List<ActivityTimelineRecord> {
    val search = rawSearch.trim()
    return timeline.filter { row ->
        val session = row.session
        val matchesType = when (filter) {
            ActivityTypeFilter.ALL -> true
            ActivityTypeFilter.LINKED -> session.intentionId != null
            ActivityTypeFilter.INDEPENDENT -> session.intentionId == null
        }
        matchesType && if (search.isEmpty()) date in row.dailySeconds else {
            session.title.contains(search, ignoreCase = true) || session.note.contains(search, ignoreCase = true)
        }
    }
}

@Composable
internal fun ActivityScreen(
    sessions: List<ActivitySession>,
    today: LocalDate,
    onLog: (LocalDate) -> Unit,
    onEdit: (ActivitySession) -> Unit,
    onTimer: () -> Unit,
) {
    // One record open at a time; it survives rotation and process death.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var filter by rememberSaveable { mutableStateOf(ActivityTypeFilter.ALL) }
    var search by rememberSaveable { mutableStateOf("") }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    val selected = selectedEpochDay?.let(LocalDate::ofEpochDay) ?: today
    val searching = search.isNotBlank()
    val timeline = remember(sessions) { activityTimeline(sessions) }
    val recordedDates = remember(timeline) { timeline.flatMap { it.dailySeconds.keys } }
    val first = minOf(today, recordedDates.minOrNull() ?: today)
    val last = maxOf(today, recordedDates.maxOrNull() ?: today)
    val visible = remember(timeline, selected, filter, search) {
        visibleActivityRecords(timeline, selected, filter, search)
    }
    val overlaps = remember(visible, searching, selected) {
        !searching && activitiesOverlapOn(selected, visible.map { it.session })
    }
    val focus = LocalFocusManager.current
    val theme = MaterialTheme.colorScheme

    LazyColumn(
        Modifier.fillMaxSize().background(theme.background),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "activity-actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.activity_screen_title),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            focus.clearFocus()
                            onLog(if (searching) today else selected)
                        },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp),
                    ) { Text(stringResource(R.string.activity_log_title)) }
                    OutlinedButton(onClick = {
                        focus.clearFocus()
                        onTimer()
                    }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.activity_start_timer))
                    }
                }
            }
        }
        item(key = "activity-search") {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.activity_search)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                trailingIcon = if (search.isEmpty()) null else {
                    { TextButton(onClick = { search = "" }) { Text(stringResource(R.string.intentions_list_clear)) } }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = theme.surface,
                    unfocusedContainerColor = theme.surface,
                    unfocusedBorderColor = theme.outlineVariant,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ActivityTypeFilter.entries) { option ->
                    FilterChip(
                        selected = option == filter,
                        onClick = { filter = option },
                        label = { Text(stringResource(option.label)) },
                        shape = CircleShape,
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = theme.surfaceVariant, labelColor = theme.onSurfaceVariant,
                            selectedContainerColor = theme.primaryContainer, selectedLabelColor = theme.onPrimaryContainer,
                        ),
                    )
                }
            }
        }
        if (searching) {
            item(key = "activity-results") {
                Text(
                    stringResource(R.string.activity_search_count, visible.size),
                    Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                )
            }
        } else {
            item(key = "activity-week") {
                ActivityWeek(selected, today, first, last, timeline) {
                    selectedEpochDay = it.toEpochDay()
                }
            }
            item(key = "activity-summary") {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            selected.format(ActivityLongDate), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val durations = visible.map { it.dailySeconds[selected] }
                        if (durations.isNotEmpty()) {
                            ActivitySummary(durations)
                        }
                    }
                    TextButton(onClick = { showDatePicker = true }) {
                        Text(stringResource(R.string.activity_choose_date))
                    }
                }
                if (overlaps) {
                    Text(
                        stringResource(R.string.activity_overlap), Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant,
                    )
                }
            }
            item(key = "activity-track") {
                // The selected day as a track (ADR 0012), drawn from the same records the list shows.
                val zone = remember { ZoneId.systemDefault() }
                val day = remember(visible, selected) { dayActivity(selected, visible.map { it.session }, zone) }
                val now = System.currentTimeMillis().takeIf { it in day.dayStart until day.dayEnd }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayTrack(day.dayStart, day.dayEnd, day.spans.map { TrackMark(it.start, it.end, it.title) }, now,
                        description = dayTrackDescription(day))
                    DayTrackAxis(DayStart.minutes)
                }
            }
        }
        if (visible.isEmpty()) {
            item(key = "activity-empty") {
                Text(
                    stringResource(if (searching) R.string.activity_no_results else R.string.activity_no_records),
                    Modifier.padding(vertical = 8.dp),
                    color = theme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        items(visible, key = { it.session.id }) { row ->
            Column(Modifier.animateItem()) {
                ActivityTimelineEntry(row, selected, searching, open == row.session.id, {
                    focus.clearFocus()
                    open = if (open == row.session.id) null else row.session.id
                }) {
                    focus.clearFocus()
                    onEdit(row.session)
                }
                HorizontalDivider(color = theme.outlineVariant)
            }
        }
    }

    if (showDatePicker) {
        ActivityCalendarDialog(
            selected = selected,
            earliest = first,
            latest = last,
            onSelect = { selectedEpochDay = it.toEpochDay() },
            onDismiss = { showDatePicker = false },
        )
    }
}

@Composable
private fun ActivityWeek(
    selected: LocalDate,
    today: LocalDate,
    first: LocalDate,
    last: LocalDate,
    timeline: List<ActivityTimelineRecord>,
    onDate: (LocalDate) -> Unit,
) {
    val weekStart = selected.minusDays(selected.dayOfWeek.value.toLong() - 1)
    val days = (0L..6).map(weekStart::plusDays)
    val dayCounts = remember(days, timeline) { days.associateWith { day -> timeline.count { day in it.dailySeconds } } }
    val weekDurations = remember(days, timeline) {
        timeline.flatMap { row -> row.dailySeconds.filterKeys { it in days }.values }
    }
    val theme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ActivityWeekArrow(R.string.activity_previous_week, "‹", first < weekStart) {
                onDate(selected.minusWeeks(1).coerceAtLeast(first))
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val title = if (today in days) stringResource(R.string.activity_this_week) else {
                    stringResource(
                        R.string.activity_date_span, weekStart.format(ActivityShortDate), days.last().format(ActivityShortDate),
                    )
                }
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (weekDurations.isNotEmpty()) {
                    Text(
                        activityTotalLabel(weekDurations), style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant,
                    )
                }
            }
            ActivityWeekArrow(R.string.activity_next_week, "›", last > days.last()) {
                onDate(selected.plusWeeks(1).coerceAtMost(last))
            }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            days.forEach { day ->
                val active = day == selected
                val count = dayCounts.getValue(day)
                val description = stringResource(R.string.activity_day_count, day.format(ActivityLongDate), count)
                val surface = if (active) theme.primaryContainer else theme.surfaceVariant
                val ink = when {
                    active -> theme.onPrimaryContainer
                    day > last -> theme.onSurfaceVariant.copy(alpha = 0.55f)
                    else -> theme.onSurfaceVariant
                }
                Surface(
                    modifier = Modifier.weight(1f)
                        .selectable(active, enabled = day <= last, role = Role.RadioButton) { onDate(day) }
                        .semantics { contentDescription = description },
                    color = surface, contentColor = ink, shape = RoundedCornerShape(10.dp),
                ) {
                    Column(
                        Modifier.clearAndSetSemantics {}.heightIn(min = 48.dp).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(ActivityWeekdays[day.dayOfWeek.value - 1], style = MaterialTheme.typography.labelSmall)
                        Text(
                            day.dayOfMonth.toString(),
                            color = if (count > 0 && !active) theme.primary else ink,
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityWeekArrow(@StringRes label: Int, glyph: String, enabled: Boolean, onClick: () -> Unit) {
    val description = stringResource(label)
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = description }) {
        Text(glyph, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
    }
}

/**
 * A record as a list row. Tapping opens a small card in place with the full note (line breaks kept);
 * "編輯" there still opens the existing edit sheet (user decision 2026-12-15).
 */
@Composable
private fun ActivityTimelineEntry(
    row: ActivityTimelineRecord,
    day: LocalDate,
    searching: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
) {
    val record = row.session
    val time = record.startMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneId.of(record.zoneId)) }
    val timeText = when {
        searching -> listOfNotNull(record.localDate, time?.format(ActivityClockFormat)).joinToString(" · ")
        day.toString() != record.localDate -> stringResource(R.string.activity_continued)
        else -> time?.format(ActivityClockFormat)
    }
    val theme = MaterialTheme.colorScheme
    val state = stringResource(if (expanded) R.string.tree_collapse else R.string.tree_expand)
    val progress = if (record.progress != null && record.unit != null) {
        stringResource(if (record.quantityMode == QuantityMode.DELTA) R.string.activity_delta_value
            else R.string.activity_absolute_value, record.progress, record.unit)
    } else null
    val duration = activityDurationLabel(if (searching) record.durationSeconds else row.dailySeconds[day])
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClickLabel = state, onClick = onToggle)
                .semantics { stateDescription = state }.heightIn(min = 56.dp).padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(timeText.orEmpty(), Modifier.widthIn(min = 44.dp), color = theme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(record.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val sub = listOfNotNull(progress, record.note.takeIf { it.isNotBlank() })
                if (sub.isNotEmpty()) Text(sub.joinToString(" · "), color = theme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(duration, color = if (record.durationSeconds == null) theme.onSurfaceVariant.copy(alpha = .7f)
                else theme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
        }
        AnimatedVisibility(expanded, enter = expandVertically(tween(240)) + fadeIn(tween(240)),
            exit = shrinkVertically(tween(240)) + fadeOut(tween(240))) {
            Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = RoundedCornerShape(12.dp),
                color = theme.surface, border = BorderStroke(1.dp, theme.outlineVariant)) {
                Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val date = LocalDate.parse(record.localDate)
                    Text(listOfNotNull(date.format(ActivityLongDate), time?.format(ActivityClockFormat), duration,
                        if (record.intentionId == null) stringResource(R.string.tree_general) else record.title,
                    ).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant)
                    if (record.note.isBlank()) Text(stringResource(R.string.tree_no_note),
                        style = MaterialTheme.typography.bodyLarge, color = theme.onSurfaceVariant)
                    else Text(record.note, style = MaterialTheme.typography.bodyLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onEdit) { Text(stringResource(R.string.tree_edit)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivityCalendarDialog(
    selected: LocalDate, earliest: LocalDate, latest: LocalDate, onSelect: (LocalDate) -> Unit, onDismiss: () -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = selected.toEpochDay() * ActivityMillisPerDay,
        yearRange = minOf(1900, earliest.year, selected.year)..maxOf(2100, latest.year, selected.year),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                Math.floorDiv(utcTimeMillis, ActivityMillisPerDay) <= latest.toEpochDay()
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.intention_cancel)) } },
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onSelect(LocalDate.ofEpochDay(Math.floorDiv(it, ActivityMillisPerDay))) }
                onDismiss()
            }, enabled = state.selectedDateMillis != null) { Text(stringResource(R.string.activity_choose_date)) }
        },
    ) { DatePicker(state) }
}

@Composable
private fun ActivitySummary(durations: List<Long?>) {
    Text(activityTotalLabel(durations), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(
        stringResource(R.string.activity_counts, durations.size, durations.count { it == null }),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun activityTotalLabel(durations: List<Long?>): String {
    val known = durations.filterNotNull()
    if (known.isEmpty()) return stringResource(R.string.activity_unknown_duration)
    val seconds = known.fold(0L) { total, duration -> total + duration.coerceAtMost(Long.MAX_VALUE - total) }
    return stringResource(R.string.activity_recorded_duration, activityDurationLabel(seconds))
}

@Composable
internal fun activityDurationLabel(seconds: Long?): String {
    if (seconds == null) return stringResource(R.string.activity_unknown_duration)
    val components = listOfNotNull(
        if (seconds >= 3_600) stringResource(R.string.activity_hours, seconds / 3_600) else null,
        if (seconds / 60 % 60 > 0) stringResource(R.string.activity_minutes, seconds / 60 % 60) else null,
        if (seconds == 0L || seconds % 60 > 0) stringResource(R.string.activity_seconds, seconds % 60) else null,
    )
    return components.joinToString(" ")
}
