package com.orbit.personalmanager

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.data.ActivityInputIssue
import com.orbit.personalmanager.data.deriveTiming
import com.orbit.personalmanager.data.TimingField
import com.orbit.personalmanager.data.ActivityMetric
import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.QuantityMode
import com.orbit.personalmanager.data.activityDate
import com.orbit.personalmanager.data.activityEndsNextDay
import com.orbit.personalmanager.data.overlapsAny
import com.orbit.personalmanager.data.prepareActivity
import kotlinx.coroutines.CancellationException

@Composable
internal fun ActivityLogHost(
    model: ActivityLogViewModel,
    intentions: List<Intention>,
    sessions: List<ActivitySession>,
) {
    val state by model.editor.collectAsStateWithLifecycle()
    val editor = state ?: return
    if (editor.inline) return
    key(editor.id) { ActivityLogSheet(editor, intentions, sessions, model) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivityLogSheet(
    editor: ActivityEditorState,
    intentions: List<Intention>,
    sessions: List<ActivitySession>,
    model: ActivityLogViewModel,
) {
    val draft = editor.draft
    val date = activityDate(draft.date)
    val metricResult by produceState<Result<ActivityMetric?>?>(null, draft.intentionId, date) {
        value = null
        value = try {
            Result.success(model.resolveMetric(draft.intentionId, date, editor.original))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    val metric = metricResult?.getOrNull()
    val overlap = remember(draft, metric, sessions) {
        prepareActivity(draft, editor.original, metric, editor.zone, editor.id, createdAt = 0).session
            ?.overlapsAny(sessions) == true
    }
    val preservedTiming = editor.original?.segments?.isNotBlank() == true
    val newRecord = editor.original == null
    val linkedItem = intentions.find { it.id == draft.intentionId }
    var editTiming by rememberSaveable { mutableStateOf(!preservedTiming) }
    var expandedDetails by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(editor.issue) {
        val issueInDetails = when (editor.issue) {
            ActivityInputIssue.TITLE -> draft.intentionId != null
            ActivityInputIssue.DATE, ActivityInputIssue.TIMES, ActivityInputIssue.DURATION_MISMATCH -> true
            else -> false
        }
        if (newRecord && issueInDetails && editor.issue != ActivityInputIssue.TITLE) expandedDetails = true
    }
    val saving by rememberUpdatedState(editor.saving)
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true) { value ->
        value != SheetValue.Hidden || !saving
    }

    ModalBottomSheet(
        onDismissRequest = model::dismiss,
        sheetState = sheet,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        val focus = LocalFocusManager.current
        val change = model::change
        val nameField: @Composable () -> Unit = {
            ActivityField(
                draft.title, { change(draft.copy(title = it)) }, R.string.activity_name,
                editor.saving, error = editor.issue == ActivityInputIssue.TITLE,
            )
        }
        val relationField: @Composable () -> Unit = {
            ActivityRelationPicker(intentions, draft.intentionId, enabled = !editor.saving) { item ->
                if (draft.intentionId != item?.id) {
                    // A new record linked to an item is named after it; only 一般活動 asks for a name.
                    val title = when {
                        !newRecord -> draft.title.ifBlank { item?.title.orEmpty() }
                        item != null -> item.title
                        draft.title == linkedItem?.title -> ""
                        else -> draft.title
                    }
                    change(draft.copy(intentionId = item?.id, title = title, progress = ""))
                }
            }
        }
        // Date on a calendar, times on a clock; the third timing field follows the other two.
        val dateField: @Composable () -> Unit = {
            ActivityDatePicker(draft.date, !editor.saving, editor.issue == ActivityInputIssue.DATE) {
                change(draft.copy(date = it))
            }
        }
        val intervalFields: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val error = editor.issue == ActivityInputIssue.TIMES || editor.issue == ActivityInputIssue.DURATION_MISMATCH
                ActivityTimePicker(R.string.activity_start, draft.start, !editor.saving, error, Modifier.weight(1f)) {
                    change(draft.copy(start = it).deriveTiming(TimingField.START))
                }
                ActivityTimePicker(R.string.activity_end, draft.end, !editor.saving, error, Modifier.weight(1f)) {
                    change(draft.copy(end = it).deriveTiming(TimingField.END))
                }
            }
            if (activityEndsNextDay(draft)) ActivityFormHint(R.string.activity_ends_next_day)
            ActivityFormHint(R.string.activity_timing_auto)
        }
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp)) {
            val headingLabel = if (newRecord) R.string.activity_quick_log_title else R.string.activity_edit_title
            Text(
                stringResource(headingLabel),
                Modifier.padding(bottom = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            LazyColumn(
                // The sheet grows and shrinks with the fields instead of jumping (ADR 0016).
                Modifier.weight(1f, fill = false).animateContentSize(tween(240, easing = FastOutSlowInEasing)),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // A new record starts from which item it counts toward; a name is asked only for 一般活動.
                if (newRecord) {
                    item(key = "relation-top") { relationField() }
                    if (draft.intentionId == null) item(key = "name") { nameField() }
                    if (!expandedDetails) item(key = "quick-summary") {
                        // Gone at once: fading, it would show through the fields moving up into its place.
                        Column(Modifier.animateItem(FieldFadeIn, FieldPlacement, fadeOutSpec = null)) { ActivityQuickSummary(editor) }
                    }
                } else {
                    item(key = "name") { nameField() }
                    item(key = "relation") { relationField() }
                }
                if (!editTiming) {
                    item(key = "timing-summary") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(draft.date, style = MaterialTheme.typography.titleMedium)
                            Text(
                                activityDurationLabel(editor.original?.durationSeconds, precise = true),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { editTiming = true }, enabled = !editor.saving) {
                                Text(stringResource(R.string.activity_edit_timing))
                            }
                        }
                    }
                } else {
                    if (!newRecord) {
                        item(key = "date") {
                            if (preservedTiming) ActivityFormHint(R.string.activity_replace_segments)
                            dateField()
                        }
                    }
                    item(key = "duration") {
                        ActivityField(
                            draft.duration, { change(draft.copy(duration = it).deriveTiming(TimingField.DURATION)) },
                            R.string.activity_duration,
                            editor.saving,
                            error = editor.issue == ActivityInputIssue.DURATION ||
                                editor.issue == ActivityInputIssue.DURATION_MISMATCH,
                        )
                        if (newRecord) {
                            ActivityDurationPresets(draft.duration, enabled = !editor.saving) {
                                change(draft.copy(duration = it).deriveTiming(TimingField.DURATION))
                            }
                            ActivityFormHint(R.string.activity_duration_blank)
                        }
                    }
                    if (!newRecord) {
                        item(key = "interval") { intervalFields() }
                    }
                }
                if (metric != null || draft.progress.isNotBlank()) {
                    item(key = "progress") {
                        val progressLabel = if (metric == null) {
                            stringResource(R.string.activity_progress_optional)
                        } else {
                            val label = if (metric.mode == QuantityMode.ABSOLUTE) {
                                R.string.activity_progress_absolute
                            } else R.string.activity_progress_delta
                            stringResource(label, metric.unit)
                        }
                        val incompatibleProgress = metricResult?.isSuccess == true && metric == null
                        OrbitTextField(
                            draft.progress,
                            { change(draft.copy(progress = it)) },
                            modifier = Modifier.fillMaxWidth(),
                            label = progressLabel,
                            singleLine = true,
                            enabled = !editor.saving,
                            isError = editor.issue == ActivityInputIssue.PROGRESS || incompatibleProgress,
                            supportingText = if (incompatibleProgress) stringResource(R.string.activity_progress_incompatible) else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                    }
                }
                if (metricResult?.isFailure == true) {
                    item(key = "metric-unavailable") { ActivityFormHint(R.string.activity_progress_unavailable) }
                }
                item(key = "note") {
                    ActivityField(
                        draft.note, { change(draft.copy(note = it)) }, R.string.activity_note,
                        editor.saving, singleLine = false,
                    )
                }
                if (newRecord) {
                    item(key = "details-toggle") {
                        TextButton(
                            onClick = {
                                if (expandedDetails) focus.clearFocus()
                                expandedDetails = !expandedDetails
                            },
                            enabled = !editor.saving,
                        ) {
                            Text(stringResource(
                                if (expandedDetails) R.string.activity_hide_details else R.string.activity_show_details,
                            ))
                        }
                    }
                    if (expandedDetails) {
                        item(key = "detail-date") {
                            Column(Modifier.animateItem(FieldFadeIn, FieldPlacement, FieldFadeOut)) { dateField() }
                        }
                        item(key = "detail-interval") {
                            Column(Modifier.animateItem(FieldFadeIn, FieldPlacement, FieldFadeOut)) { intervalFields() }
                        }
                    }
                }
                if (overlap) {
                    item(key = "overlap") { ActivityFormHint(R.string.activity_overlap) }
                }
                if (editor.original != null) {
                    item(key = "delete") {
                        TextButton(onClick = { confirmDelete = true }, enabled = !editor.saving) {
                            Text(stringResource(R.string.activity_delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            HorizontalDivider()
            val error = editor.issue?.message() ?: R.string.activity_write_failed.takeIf { editor.writeFailed }
            if (error != null) {
                Text(
                    stringResource(error),
                    Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = model::dismiss, enabled = !editor.saving) {
                    Text(stringResource(R.string.intention_cancel))
                }
                Button(
                    onClick = {
                        focus.clearFocus()
                        model.save()
                    },
                    enabled = !editor.saving,
                ) {
                    Text(stringResource(if (editor.saving) R.string.intention_saving else R.string.intention_save))
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.activity_delete_confirm)) },
            text = { Text(editor.original?.title.orEmpty()) },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.intention_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    model.delete()
                }) {
                    Text(stringResource(R.string.activity_delete), color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}

@Composable
private fun ActivityQuickSummary(editor: ActivityEditorState) {
    val draft = editor.draft
    val colors = MaterialTheme.colorScheme
    val blank = stringResource(R.string.activity_field_blank)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        run {
            Text(
                stringResource(R.string.activity_quick_date_summary, draft.date.ifBlank { blank }),
                color = if (editor.issue == ActivityInputIssue.DATE) colors.error else colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (draft.start.isNotBlank() || draft.end.isNotBlank()) {
                Text(
                    stringResource(
                        R.string.activity_quick_interval_summary,
                        draft.start.ifBlank { blank }, draft.end.ifBlank { blank },
                    ),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityDurationPresets(selectedDuration: String, enabled: Boolean, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActivityMinutePresets.forEach { minutes ->
            val value = minutes.toString()
            FilterChip(
                selected = selectedDuration.trim() == value,
                onClick = { onSelect(value) },
                enabled = enabled,
                label = { Text(stringResource(R.string.activity_quick_minutes, minutes)) },
            )
        }
    }
}

private val ActivityMinutePresets = listOf(10, 15, 25, 30)

@Composable
internal fun ActivityRelationPicker(
    intentions: List<Intention>,
    selected: Long?,
    enabled: Boolean,
    onSelect: (Intention?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val titleCounts = remember(intentions) { intentions.groupingBy { it.title }.eachCount() }
    val intention = intentions.find { it.id == selected }
    val name = when {
        intention != null -> activityRelationLabel(intention, titleCounts.getValue(intention.title))
        selected != null -> stringResource(R.string.intentions_list_id, selected)
        else -> stringResource(R.string.activity_independent)
    }
    Box(Modifier.fillMaxWidth()) {
        OrbitOutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.activity_relation, name),
                Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.activity_independent)) },
                onClick = {
                    expanded = false
                    onSelect(null)
                },
            )
            // Ongoing items only, plus the current link so an ended item is not silently dropped from an edit.
            intentions.filter { !it.status.ended || it.id == selected }.forEach { item ->
                DropdownMenuItem(
                    text = { Text(activityRelationLabel(item, titleCounts.getValue(item.title))) },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    },
                )
            }
        }
    }
}

@Composable
private fun activityRelationLabel(item: Intention, matches: Int): String = if (matches > 1) {
    "${item.title} · ${stringResource(R.string.intentions_list_id, item.id)}"
} else item.title

@Composable
private fun ActivityField(
    value: String,
    onChange: (String) -> Unit,
    @StringRes label: Int,
    saving: Boolean,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    singleLine: Boolean = true,
) {
    OrbitTextField(
        value,
        onChange,
        modifier = modifier.fillMaxWidth(),
        label = stringResource(label),
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 4,
        enabled = !saving,
        isError = error,
    )
}

@Composable
private fun ActivityFormHint(@StringRes label: Int) {
    Text(
        stringResource(label),
        Modifier.padding(top = 4.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@StringRes
internal fun ActivityInputIssue.message(): Int = when (this) {
    ActivityInputIssue.TITLE -> R.string.activity_name_required
    ActivityInputIssue.DATE -> R.string.activity_date_invalid
    ActivityInputIssue.DURATION -> R.string.activity_duration_invalid
    ActivityInputIssue.TIMES -> R.string.activity_times_invalid
    ActivityInputIssue.DURATION_MISMATCH -> R.string.activity_duration_mismatch
    ActivityInputIssue.PROGRESS -> R.string.activity_progress_invalid
}

// The extra fields fade in after the rows below have moved aside, and fade out before they close up.
private val FieldFadeIn = tween<Float>(240, delayMillis = 120)
private val FieldFadeOut = tween<Float>(90)
private val FieldPlacement = tween<IntOffset>(240, easing = FastOutSlowInEasing)
