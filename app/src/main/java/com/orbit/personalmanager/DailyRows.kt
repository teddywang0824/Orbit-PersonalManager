package com.orbit.personalmanager

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch

internal val DailyItem.pending get() = open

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
            day.completedToday -> "已完成"
            day.reached -> "已達標"
            day.scheduled -> "依排程"
            else -> "手動加入"
        }
        // List rows sit straight on the page (no card); the solid page colour hides the swipe background.
        Row(Modifier.fillMaxWidth()
            .then(if (isDetail) Modifier.background(colors.surface, RoundedCornerShape(12.dp)).padding(start = 12.dp)
                else Modifier.background(colors.background))
            .then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
            .heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (checkOff != null && day.pending) CheckOffBox(item.title, enabled, onCheck = checkOff)
            Column(Modifier.weight(1f).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isDetail) Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                if (isDetail) Text(listOfNotNull("今日 · $status", day.reason).joinToString(" · "),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                else FittedText(listOfNotNull(day.progressLabel, day.reason).joinToString(" · "),
                    listOfNotNull(day.progressShort, day.reason).joinToString(" · "))
                if (!isDetail && day.pending) day.fraction?.let {
                    LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().height(2.dp),
                        trackColor = colors.outlineVariant, drawStopIndicator = {}, gapSize = 0.dp)
                }
            }
            if (item.status == IntentionStatus.ACTIVE && day.pending) {
                // One main action per row: start for tracked items, the checkbox for one-off items.
                if (!isDetail && checkOff == null) {
                    val startLabel = stringResource(R.string.quick_play_for, item.title)
                    IconButton(onClick = { play(item) }, modifier = Modifier.size(48.dp).semantics {
                        contentDescription = startLabel
                    }) {
                        Box(Modifier.size(36.dp).background(colors.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center) { OrbitIcon(Symbol.PLAY, colors.onPrimaryContainer, 16) }
                    }
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    val label = stringResource(R.string.daily_options_for, item.title)
                    IconButton(onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = label }) {
                        OrbitIcon(Symbol.MORE, colors.onSurfaceVariant, 20)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!isDetail) DropdownMenuItem(text = { Text(stringResource(R.string.log_activity_short)) },
                            onClick = { menu = false; logModel.log(item, today.date) })
                        if (!isDetail) DropdownMenuItem(text = { Text(stringResource(R.string.timer_options)) },
                            onClick = { menu = false; timer(item) })
                        DropdownMenuItem(text = { Text("今天先不做") }, enabled = enabled,
                            onClick = { menu = false; skip = true })
                        DropdownMenuItem(text = { Text("今天到此為止") }, enabled = enabled, onClick = {
                            menu = false
                            manager.decide(today.date, day, Disposition.CLOSED, null)
                        })
                    }
                }
            } else if (isDetail && day.disposition != Disposition.OPEN && item.status == IntentionStatus.ACTIVE) {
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

/** Uses the full text unless it would be cut off, then the short form with the same facts (ADR 0012). */
@Composable
internal fun FittedText(full: String, short: String) {
    var useShort by remember(full, short) { mutableStateOf(false) }
    Text(if (useShort) short else full, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (it.hasVisualOverflow && !useShort && short != full) useShort = true })
}

/**
 * Leading checkbox for one-off items. Checking completes the whole item, not just today; the tick draws
 * first so the user sees the change before the row moves to the done group. Unchecking reopens the item.
 */
@Composable
internal fun CheckOffBox(title: String, enabled: Boolean, checked: Boolean = false, onCheck: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var ticked by remember(checked) { mutableStateOf(checked) }
    val draw by animateFloatAsState(if (ticked) 1f else 0f, tween(240), label = "tick")
    LaunchedEffect(ticked) {
        if (ticked != checked) {
            delay(240)
            onCheck()
            // A successful change moves the row away; if the write failed, show the real state again.
            delay(1500)
            ticked = checked
        }
    }
    val label = stringResource(if (checked) R.string.today_uncheck_for else R.string.check_off_for, title)
    Box(Modifier.size(48.dp).toggleable(ticked, enabled = enabled && ticked == checked, role = Role.Checkbox) {
        ticked = it
    }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        val tint = if (enabled) colors.primary else colors.onSurfaceVariant
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            val corner = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
            if (draw > 0f) drawRoundRect(tint.copy(alpha = draw), cornerRadius = corner)
            drawRoundRect(if (draw > 0f) tint else colors.onSurfaceVariant, cornerRadius = corner,
                style = Stroke(2.dp.toPx()))
            if (draw > 0f) {
                val tick = Path().apply {
                    moveTo(size.width * .22f, size.height * .52f)
                    lineTo(size.width * .43f, size.height * .72f)
                    lineTo(size.width * .78f, size.height * .3f)
                }
                val measure = PathMeasure().apply { setPath(tick, false) }
                val part = Path()
                measure.getSegment(0f, measure.length * draw, part, true)
                drawPath(part, colors.onPrimary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/**
 * A row in 今日已達成與略過. Done rows are struck through (drawn left to right when they have just moved
 * here); skipped rows are only dimmed, because skipping is not finishing (ADR 0012, DAY-05).
 */
@Composable
internal fun DoneRow(day: DailyItem, today: TodayScreenState, manager: IntentionViewModel, animateStrike: Boolean,
    open: () -> Unit,
) {
    val item = day.intention
    val colors = MaterialTheme.colorScheme
    val skipped = day.disposition == Disposition.SKIPPED
    val enabled = !today.writing
    val secondary = when {
        skipped -> listOfNotNull(stringResource(R.string.today_done_skipped), day.reason)
        day.completedToday -> listOf(stringResource(R.string.today_done_completed))
        day.disposition == Disposition.CLOSED -> listOf(stringResource(R.string.today_done_closed), day.progressLabel)
        else -> listOf(stringResource(R.string.today_done_reached, day.progressLabel))
    }.joinToString(" · ")
    val strike = remember(item.id) { Animatable(if (animateStrike && !skipped) 0f else 1f) }
    LaunchedEffect(item.id, skipped) {
        if (!skipped && strike.value < 1f) strike.animateTo(1f, tween(360, delayMillis = 240))
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (day.completedToday) {
            CheckOffBox(item.title, enabled, checked = true) {
                manager.changeStatus(item, IntentionStatus.ACTIVE)
            }
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            val line = colors.onSurfaceVariant
            Text(item.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = colors.onSurfaceVariant, onTextLayout = { layout = it },
                modifier = if (skipped) Modifier else Modifier.drawWithContent {
                    drawContent()
                    val text = layout ?: return@drawWithContent
                    val widths = (0 until text.lineCount).map { text.getLineRight(it) - text.getLineLeft(it) }
                    var left = widths.sum() * strike.value
                    for (index in 0 until text.lineCount) {
                        if (left <= 0f) break
                        val length = minOf(left, widths[index])
                        val y = (text.getLineTop(index) + text.getLineBottom(index)) / 2
                        val x = text.getLineLeft(index)
                        drawLine(line, Offset(x, y), Offset(x + length, y), 1.5.dp.toPx())
                        left -= length
                    }
                })
            Text(secondary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (!day.completedToday && day.disposition != Disposition.OPEN && item.status == IntentionStatus.ACTIVE) {
            TextButton(onClick = { manager.decide(today.date, day, Disposition.OPEN, null) }, enabled = enabled) {
                Text(stringResource(R.string.today_restore))
            }
        }
    }
}
