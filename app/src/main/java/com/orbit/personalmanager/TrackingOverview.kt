package com.orbit.personalmanager

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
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

/**
 * The detail page's progress head (prototype `detailPage`): what is measured, the current figure in the
 * headline serif, and a 4dp bar when there is an expectation. No frame: the buttons below close it.
 */
@Composable
internal fun TrackingOverview(summary: IntentionSummary, status: IntentionStatus, day: DailyItem?) {
    val colors = MaterialTheme.colorScheme
    val type = when (summary.mode) {
        TrackingMode.FREE -> R.string.free_overview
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
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(stringResource(type), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Text(main, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MaterialTheme.typography.titleLarge.fontFamily),
            fontWeight = FontWeight.SemiBold)
        (if (day != null) day.fraction else summary.fraction)?.let {
            LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp),
                trackColor = colors.surfaceVariant, strokeCap = StrokeCap.Round, drawStopIndicator = {}, gapSize = 0.dp)
        }
    }
}

/**
 * The last activity, framed by two lines instead of a card (prototype `.last`): when, its note, and how long.
 * Without any record it says so plainly, with no sense of falling behind.
 */
@Composable
internal fun LastActivity(summary: IntentionSummary, durationSeconds: Long?, hasRecord: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = colors.outlineVariant)
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!hasRecord) {
                Text(stringResource(R.string.no_activity_yet), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
                Text(stringResource(R.string.no_activity_hint), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(stringResource(R.string.last_activity_at, summary.lastLabel), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
                Text(summary.note ?: stringResource(R.string.no_activity_note), style = MaterialTheme.typography.bodyLarge,
                    maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(activityDurationLabel(durationSeconds), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
    }
}

/** Start and log share the row equally (prototype `.btns`); countdown settings live in the ⋯ menu. */
@Composable
internal fun QuickActions(mode: TrackingMode?, play: () -> Unit, log: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = play, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
            OrbitIcon(Symbol.PLAY, size = 16)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.timer_start))
        }
        OrbitOutlinedButton(onClick = log, modifier = Modifier.weight(1f)) {
            Text(stringResource(if (mode == TrackingMode.QUANTITY) R.string.update_quantity else R.string.log_general))
        }
    }
}

/**
 * Last eight weeks as one line with a dot per activity (ADR 0012). Hollow dots have unknown duration.
 * Days without activity stay plain line: there are no empty cells to read as a broken streak.
 */
@Composable
internal fun RecentDots(dots: List<ActivityDot>) {
    val colors = MaterialTheme.colorScheme
    val known = dots.count { it.known }
    val unknown = dots.size - known
    val description = when {
        dots.isEmpty() -> stringResource(R.string.recent_dots_none)
        unknown == 0 -> stringResource(R.string.recent_dots_known, dots.size)
        else -> stringResource(R.string.recent_dots_mixed, dots.size, unknown)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.recent_dots_title), top = 0.dp, note = description)
        Canvas(Modifier.fillMaxWidth().height(20.dp).clearAndSetSemantics { contentDescription = description }) {
            val mid = size.height / 2
            val radius = 4.dp.toPx()
            val usable = size.width - radius * 2
            fun x(daysAgo: Int) = radius + usable * (RECENT_DAYS - 1 - daysAgo) / (RECENT_DAYS - 1)
            drawLine(colors.outlineVariant, Offset(0f, mid), Offset(size.width, mid), 2.dp.toPx(), StrokeCap.Round)
            // Week ticks, so a reader can count back without labelling every day.
            for (week in 0..8) {
                val at = x((week * 7).coerceAtMost(RECENT_DAYS - 1))
                drawLine(colors.outlineVariant, Offset(at, mid - 4.dp.toPx()), Offset(at, mid + 4.dp.toPx()), 1.dp.toPx())
            }
            dots.forEach { dot ->
                val center = Offset(x(dot.daysAgo), mid)
                if (dot.known) drawCircle(colors.primary, radius, center)
                else {
                    drawCircle(colors.background, radius, center)
                    drawCircle(colors.onSurfaceVariant, radius - 1.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
                }
            }
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            Text(stringResource(R.string.recent_dots_start), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
            Text(stringResource(R.string.recent_dots_today), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
    }
}
