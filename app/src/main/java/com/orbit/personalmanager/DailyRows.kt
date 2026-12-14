package com.orbit.personalmanager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.data.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.catch

internal val DailyItem.pending get() = disposition == Disposition.OPEN && !reached

private val SkipReasons = listOf("臨時有事", "有點累", "改天再說")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DailyRow(
    day: DailyItem,
    today: TodayScreenState,
    manager: IntentionViewModel,
    logModel: ActivityLogViewModel,
    timer: (Intention?) -> Unit,
    play: (Intention) -> Unit,
    open: (() -> Unit)? = null,
    checkOff: (() -> Unit)? = null,
) {
    val item = day.intention
    val colors = MaterialTheme.colorScheme
    val enabled = !today.writing && item.status == IntentionStatus.ACTIVE
    var skip by rememberSaveable { mutableStateOf(false) }
    val swipe = rememberSwipeToDismissBoxState(
        positionalThreshold = { it * .4f },
        confirmValueChange = {
            if (it == SwipeToDismissBoxValue.StartToEnd) skip = true
            it == SwipeToDismissBoxValue.Settled
        },
    )
    // Swipe right to skip, matching the prototype and the Intentions list's swipe-right gesture.
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = day.pending && enabled,
        enableDismissFromEndToStart = false,
        modifier = Modifier.padding(vertical = 4.dp),
        backgroundContent = {
            if (day.pending) Box(Modifier.fillMaxSize().clearAndSetSemantics {}
                .background(colors.primary, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart) { Text("今天先不做", color = colors.onPrimary) }
        },
    ) {
        val isDetail = open == null
        val status = when {
            day.disposition == Disposition.SKIPPED -> "已略過"
            day.disposition == Disposition.CLOSED -> "已結束"
            day.reached -> "已達標"
            day.scheduled -> "依排程"
            else -> "手動加入"
        }
        Row(Modifier.fillMaxWidth()
            .background(if (day.pending) colors.surface else colors.surfaceVariant, RoundedCornerShape(12.dp))
            .then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
            .padding(start = if (checkOff != null && day.pending) 0.dp else 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (checkOff != null && day.pending) CheckOffBox(item.title, enabled, checkOff)
            Column(Modifier.weight(1f).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isDetail) Text(item.title, fontWeight = FontWeight.Medium, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                val secondary = if (isDetail) listOfNotNull("今日 · $status", day.reason)
                    else listOfNotNull(status.takeIf { !day.pending }, day.progressLabel, day.reason)
                Text(secondary.joinToString(" · "), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall, maxLines = if (isDetail) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis)
                if (!isDetail && day.pending) day.fraction?.let {
                    LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().height(3.dp),
                        trackColor = colors.primary.copy(alpha = .12f))
                }
            }
            if (item.status == IntentionStatus.ACTIVE && day.pending) {
                if (!isDetail) {
                    val logLabel = stringResource(R.string.quick_record_for, item.title)
                    val startLabel = stringResource(R.string.quick_play_for, item.title)
                    IconButton(onClick = { logModel.log(item, today.date) },
                        modifier = Modifier.semantics { contentDescription = logLabel }) {
                        OrbitIcon(Symbol.LOG, colors.onSurfaceVariant, 20)
                    }
                    IconButton(onClick = { play(item) }, modifier = Modifier.semantics {
                        contentDescription = startLabel
                    }) {
                        Box(Modifier.size(36.dp).background(colors.primaryContainer, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center) { OrbitIcon(Symbol.PLAY, colors.primary, 18) }
                    }
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    val label = stringResource(R.string.daily_options_for, item.title)
                    IconButton(onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = label }) {
                        OrbitIcon(Symbol.MORE, colors.onSurfaceVariant, 20)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!isDetail) DropdownMenuItem(text = { Text(stringResource(R.string.timer_options)) },
                            onClick = { menu = false; timer(item) })
                        DropdownMenuItem(text = { Text("今天先不做") }, enabled = enabled,
                            onClick = { menu = false; skip = true })
                        DropdownMenuItem(text = { Text("結束今日") }, enabled = enabled, onClick = {
                            menu = false
                            manager.decide(today.date, day, Disposition.CLOSED, null)
                        })
                    }
                }
            } else if (day.disposition != Disposition.OPEN && item.status == IntentionStatus.ACTIVE) {
                TextButton(onClick = { manager.decide(today.date, day, Disposition.OPEN, null) },
                    enabled = enabled) { Text("恢復今日") }
            }
        }
    }
    if (skip && day.pending) {
        var reason by rememberSaveable { mutableStateOf("") }
        AlertDialog(onDismissRequest = { skip = false },
            title = { Text("今天先不做？") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("「${item.title}」會移到今日歷史，保留已記錄的進度。今天仍可恢復。")
                    // Quick reasons only fill the optional field; skipping never requires one.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkipReasons.forEach { option ->
                            FilterChip(selected = reason == option, onClick = {
                                reason = if (reason == option) "" else option
                            }, label = { Text(option) })
                        }
                    }
                    OutlinedTextField(reason, { reason = it }, label = { Text("原因（選填）") }, maxLines = 3)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    skip = false
                    manager.decide(today.date, day, Disposition.SKIPPED, reason)
                }, enabled = enabled) { Text("略過今天") }
            },
            dismissButton = { TextButton(onClick = { skip = false }) { Text("取消") } })
    }
}

@Composable
internal fun DecisionHistory(id: Long, date: LocalDate, manager: IntentionViewModel) {
    var failed by remember(id, date) { mutableStateOf(false) }
    val decisions by remember(id, date) {
        manager.decisions(id, date).catch { failed = true }
    }.collectAsStateWithLifecycle(emptyList())
    if (failed) Text("無法讀取今日決策")
    if (decisions.isEmpty()) return
    val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("今日決策", style = MaterialTheme.typography.titleSmall)
        decisions.forEach { decision ->
            val action = when (decision.to) {
                Disposition.OPEN -> "恢復"
                Disposition.CLOSED -> "結束"
                Disposition.SKIPPED -> "略過"
            }
            Text(listOfNotNull(clock.format(Instant.ofEpochMilli(decision.occurredAt)), action, decision.reason)
                .joinToString(" · "), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun durationText(seconds: Long?): String = when {
    seconds == null -> "時長未知"
    seconds < 60 -> "$seconds 秒"
    seconds % 60 == 0L -> "${seconds / 60} 分"
    else -> "${seconds / 60} 分 ${seconds % 60} 秒"
}

@Composable
internal fun SessionHistory(sessions: List<ActivitySession>, date: LocalDate?, edit: (ActivitySession) -> Unit,
    log: (() -> Unit)? = null,
) {
    val records = remember(sessions, date) {
        sessions.mapNotNull { session ->
            if (date == null) session to session.durationSeconds
            else session.dailySeconds().let { if (date in it) session to it[date] else null }
        }.sortedWith(compareByDescending<Pair<ActivitySession, Long?>> { it.first.occurredAtMillis() }
            .thenByDescending { it.first.createdAt })
    }
    val known = records.mapNotNull { it.second }
    val unknown = records.size - known.size
    val heading = if (date == null) "活動紀錄" else "今日活動"
    var count by rememberSaveable(date) { mutableIntStateOf(3) }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (records.isEmpty()) heading else "$heading · ${records.size} 筆",
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (log != null) TextButton(onClick = log) { Text(stringResource(R.string.log_general)) }
        }
        if (records.isEmpty()) {
            Text(stringResource(R.string.no_activity_yet), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Text(listOfNotNull(known.takeIf { it.isNotEmpty() }?.let { "已知時長合計 ${durationText(it.sum())}" },
            if (unknown > 0) "時長未知 $unknown 筆" else null).joinToString(" · "),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        val overlaps = remember(records) {
            if (date != null) activitiesOverlapOn(date, records.map { it.first })
            else {
                val spans = records.flatMap { it.first.recordedIntervals() }.sortedBy { it.first }
                spans.zipWithNext().any { (previous, next) -> previous.second > next.first }
            }
        }
        if (overlaps) Text(androidx.compose.ui.res.stringResource(R.string.activity_overlap),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        records.take(count).forEach { (session, seconds) ->
            Row(Modifier.fillMaxWidth().clickable { edit(session) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(session.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subtitle = listOfNotNull(if (date == null) session.localDate else null,
                        session.progress?.let { it + session.unit.orEmpty() }, session.note.ifBlank { null })
                    if (subtitle.isNotEmpty()) Text(subtitle.joinToString(" · "), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(durationText(seconds), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (records.size > count) TextButton(onClick = { count += 10 }) { Text("顯示更多紀錄") }
    }
}

/** Leading checkbox for one-off items. It completes the whole item, not just today; undo is offered. */
@Composable
internal fun CheckOffBox(title: String, enabled: Boolean, onCheck: () -> Unit) {
    val label = stringResource(R.string.check_off_for, title)
    Checkbox(checked = false, onCheckedChange = { if (it) onCheck() }, enabled = enabled,
        modifier = Modifier.semantics { contentDescription = label })
}
