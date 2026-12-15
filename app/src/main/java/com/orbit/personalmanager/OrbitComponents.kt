package com.orbit.personalmanager

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Underlined tabs shared by density, appearance, Insights period and similar single choices (ADR 0012).
 * The selected option is bold and underlined, so the choice never relies on colour alone (NFR-07).
 */
@Composable
internal fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
    val colors = MaterialTheme.colorScheme
    val index = options.indexOf(selected).coerceAtLeast(0)
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(height).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { option ->
                    val chosen = option == selected
                    Box(
                        Modifier.weight(1f).height(height)
                            .selectable(chosen, role = Role.RadioButton) { onSelect(option) }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (chosen) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        // The divider and the sliding underline share one row so the underline sits on the divider.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 4.dp
            val width = (maxWidth - gap * (options.size - 1)) / options.size
            val start by animateDpAsState((width + gap) * index, tween(240), label = "segment")
            HorizontalDivider(Modifier.align(Alignment.Center), color = colors.outlineVariant)
            Box(Modifier.offset { IntOffset(start.roundToPx(), 0) }.width(width).height(2.dp)
                .background(colors.primary, RoundedCornerShape(2.dp)))
        }
    }
}

/** Serif section title with an optional note on the right and a divider below (ADR 0012). */
@Composable
internal fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    top: Dp = 32.dp,
) {
    Column(modifier.fillMaxWidth().padding(top = top)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MaterialTheme.typography.titleLarge.fontFamily),
                fontWeight = FontWeight.SemiBold,
            )
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** One recorded stretch on a day track, or a dot when the start is known but the duration is not. */
internal data class TrackMark(val start: Long, val end: Long?, val description: String)

/**
 * A day as a horizontal track from the day start to the next day start (ADR 0012). Known durations are
 * segments, unknown durations hollow dots, and the line marks the current time. Untracked time is left
 * as plain track: it is not labelled as wasted or missed.
 */
@Composable
internal fun DayTrack(
    dayStart: Long,
    dayEnd: Long,
    marks: List<TrackMark>,
    now: Long?,
    modifier: Modifier = Modifier,
    description: String,
    small: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val track = colors.outlineVariant
    val past = if (colors.background.luminance() < .5f) Color(0xFF4A433D) else Color(0xFFD3CABF)
    val span = (dayEnd - dayStart).coerceAtLeast(1L).toFloat()
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(if (small) 12.dp else 20.dp)
        .semantics { contentDescription = description }) {
        fun x(millis: Long) = ((millis - dayStart) / span).coerceIn(0f, 1f) * size.width
        val mid = size.height / 2
        val thin = 2.dp.toPx()
        drawLine(track, androidx.compose.ui.geometry.Offset(0f, mid), androidx.compose.ui.geometry.Offset(size.width, mid),
            thin, StrokeCap.Round)
        if (now != null) drawLine(past, androidx.compose.ui.geometry.Offset(0f, mid),
            androidx.compose.ui.geometry.Offset(x(now), mid), thin, StrokeCap.Round)
        val bar = (if (small) 8.dp else 10.dp).toPx()
        marks.forEach { mark ->
            val start = x(mark.start)
            if (mark.end == null) {
                val radius = (if (small) 4.dp else 5.dp).toPx()
                drawCircle(colors.background, radius, androidx.compose.ui.geometry.Offset(start, mid))
                drawCircle(colors.onSurfaceVariant, radius, androidx.compose.ui.geometry.Offset(start, mid),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(thin))
            } else {
                val end = maxOf(x(mark.end), start + bar)
                drawLine(colors.primary, androidx.compose.ui.geometry.Offset(start + bar / 2, mid),
                    androidx.compose.ui.geometry.Offset(end - bar / 2, mid), bar, StrokeCap.Round)
            }
        }
        if (now != null) {
            val at = x(now)
            drawLine(colors.onSurface, androidx.compose.ui.geometry.Offset(at, 0f),
                androidx.compose.ui.geometry.Offset(at, size.height), thin, StrokeCap.Round)
        }
    }
}

/** Hour labels under a day track, starting at the configured day start. */
@Composable
internal fun DayTrackAxis(dayStartMinutes: Int) {
    val first = dayStartMinutes / 60
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(0, 6, 12, 18, 24).forEachIndexed { index, step ->
            val hour = (first + step) % 24
            val label = when {
                index == 0 -> "%d:00".format(hour)
                index == 4 -> (if (hour == 0) 24 else hour).toString()
                else -> hour.toString()
            }
            Text(label, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
