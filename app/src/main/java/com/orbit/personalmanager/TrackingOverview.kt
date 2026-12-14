package com.orbit.personalmanager

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.orbit.personalmanager.data.DailyItem
import com.orbit.personalmanager.data.IntentionStatus
import com.orbit.personalmanager.data.TrackingMode

@Composable
internal fun TrackingOverview(summary: IntentionSummary, status: IntentionStatus, day: DailyItem?) {
    val colors = MaterialTheme.colorScheme
    val type = when (summary.mode) {
        TrackingMode.FREE -> R.string.last_activity
        TrackingMode.DURATION -> R.string.duration_overview
        TrackingMode.FREQUENCY -> R.string.frequency_overview
        TrackingMode.QUANTITY -> R.string.quantity_overview
        TrackingMode.COMPLETION -> R.string.completion_overview
    }
    val main = when (summary.mode) {
        TrackingMode.FREE -> summary.lastLabel
        TrackingMode.COMPLETION -> statusLabel(status)
        else -> if (summary.progress != null) day?.progressLabel ?: summary.progress
            else if (summary.recordedToday) "今天已記錄" else "本期尚無紀錄"
    }
    Surface(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(listOfNotNull(stringResource(type), summary.schedule).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            Text(main, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
            (if (day != null) day.fraction else summary.fraction)?.let {
                LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth(),
                    trackColor = colors.primaryContainer)
            }
            if (summary.mode != TrackingMode.FREE) {
                Text(if (summary.lastMillis == null) summary.lastLabel
                    else stringResource(R.string.recent_activity_at, summary.lastLabel),
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            summary.note?.let { note ->
                if (summary.noteDate != null) {
                    Text(stringResource(R.string.latest_note, summary.noteDate),
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                Text(note, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickActions(mode: TrackingMode?, play: () -> Unit, setup: () -> Unit, log: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(onClick = play, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 14.dp)) {
            OrbitIcon(Symbol.PLAY, size = 16)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.timer_start))
        }
        FilledTonalButton(onClick = log, shape = RoundedCornerShape(12.dp)) {
            Text(stringResource(if (mode == TrackingMode.QUANTITY) R.string.update_quantity else R.string.log_general))
        }
        val options = stringResource(R.string.timer_options)
        IconButton(onClick = setup, modifier = Modifier.semantics { contentDescription = options }) {
            OrbitIcon(Symbol.CLOCK, MaterialTheme.colorScheme.primary, 22)
        }
    }
}

@Composable
internal fun WeekEffort(week: List<DayEffort>) {
    val colors = MaterialTheme.colorScheme
    val scale = week.maxOf { it.seconds ?: 0L }.coerceAtLeast(1)
    var selected by rememberSaveable(week.last().date) { mutableIntStateOf(6) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.recent_week), style = MaterialTheme.typography.titleSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            week.forEachIndexed { index, day ->
                val label = day.label()
                val tint = if (index == selected) colors.primary else colors.onSurfaceVariant
                Column(Modifier.weight(1f).semantics { contentDescription = label }.clickable { selected = index },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.BottomCenter) {
                        day.seconds?.let { seconds ->
                            Box(Modifier.width(16.dp).height((48f * seconds / scale).coerceAtLeast(2f).dp)
                                .background(if (index == selected) tint else tint.copy(alpha = .4f),
                                    RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                        }
                        if (day.unknown > 0) Box(Modifier.align(Alignment.TopCenter).size(6.dp)
                            .background(tint, CircleShape))
                    }
                    HorizontalDivider(color = if (index == selected) colors.primary else colors.outlineVariant)
                    Text("一二三四五六日"[day.date.dayOfWeek.value - 1].toString(),
                        Modifier.padding(vertical = 6.dp), color = tint, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text(week[selected].label(), style = MaterialTheme.typography.bodyMedium)
        if (week.any { it.unknown > 0 }) Text(stringResource(R.string.week_caption),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun DayEffort.label(): String {
    val duration = when {
        seconds != null -> activityDurationLabel(seconds)
        unknown > 0 -> stringResource(R.string.week_unknown)
        else -> stringResource(R.string.week_missing)
    }
    val more = if (unknown > 0 && seconds != null) stringResource(R.string.week_unknown_count, unknown) else null
    return listOfNotNull("${date.monthValue}/${date.dayOfMonth}", duration, more).joinToString(" · ")
}
