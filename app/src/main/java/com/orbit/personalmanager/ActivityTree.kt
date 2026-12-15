package com.orbit.personalmanager

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.occurredAtMillis
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val WEEKDAYS = "一二三四五六日"

/** "12/14 週一 09:30 · 30 分 · 3 頁". Records without a time of day show the date only. */
@Composable
private fun recordLine(session: ActivitySession): String {
    val date = LocalDate.parse(session.localDate)
    val time = session.startMillis?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.of(session.zoneId)).toLocalTime().toString().take(5)
    }
    val day = "${date.monthValue}/${date.dayOfMonth} 週${WEEKDAYS[date.dayOfWeek.value - 1]}"
    return listOfNotNull(listOfNotNull(day, time).joinToString(" "), activityDurationLabel(session.durationSeconds),
        session.progress?.let { it + session.unit.orEmpty() }).joinToString(" · ")
}

/**
 * An item's activity records as a time tree, newest first (ADR 0012 §10). One record at a time opens in
 * place to show its full note; "編輯" turns the same card into a form that saves through
 * [ActivityLogViewModel], the use case the bottom sheet uses.
 */
@Composable
internal fun ActivityTree(sessions: List<ActivitySession>, model: ActivityLogViewModel) {
    val colors = MaterialTheme.colorScheme
    val records = remember(sessions) {
        sessions.sortedWith(compareByDescending<ActivitySession> { it.occurredAtMillis() }.thenByDescending { it.createdAt })
    }
    var count by rememberSaveable { mutableIntStateOf(20) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val editor by model.editor.collectAsStateWithLifecycle()
    // Leaving the page with a form open drops the unsaved draft, like closing the sheet would.
    DisposableEffect(Unit) { onDispose { if (model.editor.value?.inline == true) model.dismiss() } }
    Column {
        SectionHeader(stringResource(R.string.tree_title), top = 8.dp,
            note = if (records.isEmpty()) null else stringResource(R.string.tree_count, records.size))
        if (records.isEmpty()) {
            Text(stringResource(R.string.tree_no_records), Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            return@Column
        }
        val shown = records.take(count)
        shown.forEachIndexed { index, session ->
            val date = LocalDate.parse(session.localDate)
            val previous = shown.getOrNull(index - 1)?.let { LocalDate.parse(it.localDate) }
            if (previous == null || previous.year != date.year || previous.month != date.month) {
                TreeMonth(stringResource(R.string.tree_month, date.year, date.monthValue), first = index == 0)
            }
            val expanded = open == session.id
            TreeRecord(session, expanded, last = index == shown.lastIndex && records.size <= count,
                editing = editor?.takeIf { it.inline && it.id == session.id }, model) {
                if (editor?.inline == true && editor?.saving != true) model.dismiss()
                open = if (expanded) null else session.id
            }
        }
        if (records.size > count) TextButton(onClick = { count += 20 }) { Text(stringResource(R.string.tree_more)) }
    }
}

private val Rail = 24.dp

@Composable
private fun TreeMonth(label: String, first: Boolean) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(Rail).fillMaxHeight().drawBehind {
            if (!first) drawLine(line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx())
        })
        Text(label, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TreeRecord(
    session: ActivitySession,
    expanded: Boolean,
    last: Boolean,
    editing: ActivityEditorState?,
    model: ActivityLogViewModel,
    toggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val radius by animateDpAsState(if (expanded) 6.dp else 4.dp, tween(240), label = "dot")
    val known = session.durationSeconds != null
    val state = stringResource(if (expanded) R.string.tree_collapse else R.string.tree_expand)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        // The rail: one line through every record, a filled dot for a known duration, hollow for unknown.
        Box(Modifier.width(Rail).fillMaxHeight().drawBehind {
            val x = size.width / 2
            val y = 22.dp.toPx()
            drawLine(colors.outlineVariant, Offset(x, 0f), Offset(x, if (last) y else size.height), 2.dp.toPx())
            if (known) drawCircle(colors.primary, radius.toPx(), Offset(x, y))
            else {
                drawCircle(colors.background, radius.toPx(), Offset(x, y))
                drawCircle(colors.onSurfaceVariant, radius.toPx() - 1.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
            }
        })
        Column(Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth().clickable(onClickLabel = state, onClick = toggle)
                .semantics { stateDescription = state }.padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (session.note.isBlank()) Text(stringResource(R.string.tree_no_note),
                    style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                else Text(session.note, style = MaterialTheme.typography.bodyLarge, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(recordLine(session), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            AnimatedVisibility(expanded, enter = expandVertically(tween(240)) + fadeIn(tween(240)),
                exit = shrinkVertically(tween(240)) + fadeOut(tween(240))) {
                // The one card left in the redesign: a temporary editing surface, only one open at a time.
                Surface(Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = RoundedCornerShape(12.dp),
                    color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant)) {
                    if (editing != null) TreeForm(editing, model)
                    else TreeReading(session) { model.editInline(session) }
                }
            }
        }
    }
}

@Composable
private fun TreeReading(session: ActivitySession, edit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(listOf(recordLine(session), session.title.takeIf { session.intentionId != null }
            ?: stringResource(R.string.tree_general)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        // The full note, line breaks kept, so a long note can be read to the end.
        if (session.note.isBlank()) Text(stringResource(R.string.tree_no_note),
            style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        else Text(session.note, style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = edit) { Text(stringResource(R.string.tree_edit)) }
        }
    }
}

@Composable
private fun TreeForm(editor: ActivityEditorState, model: ActivityLogViewModel) {
    val colors = MaterialTheme.colorScheme
    val draft = editor.draft
    val enabled = !editor.saving
    val timed = editor.original?.let { it.startMillis != null && it.endMillis != null } == true
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(draft.note, { model.change(draft.copy(note = it)) }, Modifier.fillMaxWidth().padding(end = 8.dp),
            label = { Text(stringResource(R.string.tree_note)) }, minLines = 3, maxLines = 10, enabled = enabled)
        Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(draft.date, { model.change(draft.copy(date = it)) }, Modifier.weight(1f),
                label = { Text(stringResource(R.string.tree_date)) }, placeholder = { Text("2026-12-13") }, singleLine = true, enabled = enabled)
            // A changed duration cannot keep the old start and end, so they are cleared with it.
            OutlinedTextField(draft.duration, { model.change(draft.copy(duration = it, start = "", end = "")) },
                Modifier.weight(1f), label = { Text(stringResource(R.string.tree_duration)) }, placeholder = { Text("25") }, singleLine = true,
                enabled = enabled, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        if (timed) Text(stringResource(R.string.tree_timing_hint), style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant)
        if (editor.original?.unit != null || draft.progress.isNotBlank()) {
            OutlinedTextField(draft.progress, { model.change(draft.copy(progress = it)) },
                Modifier.fillMaxWidth().padding(end = 8.dp), label = { Text(stringResource(R.string.activity_progress_optional)) },
                singleLine = true, enabled = enabled, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
        editor.issue?.let { Text(stringResource(it.message()), color = colors.error, style = MaterialTheme.typography.bodySmall) }
        if (editor.writeFailed) Text(stringResource(R.string.activity_write_failed), color = colors.error,
            style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth()) {
            TextButton(onClick = { confirmDelete = true }, enabled = enabled,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                Text(stringResource(R.string.activity_delete))
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = model::dismiss, enabled = enabled) { Text(stringResource(R.string.tree_cancel)) }
            TextButton(onClick = model::save, enabled = enabled) { Text(stringResource(R.string.tree_save)) }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.activity_delete_confirm)) },
        confirmButton = {
            TextButton(onClick = { confirmDelete = false; model.delete() },
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) {
                Text(stringResource(R.string.activity_delete))
            }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.tree_cancel)) } })
}
