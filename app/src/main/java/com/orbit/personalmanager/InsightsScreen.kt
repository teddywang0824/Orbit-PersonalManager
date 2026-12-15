package com.orbit.personalmanager

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import com.orbit.personalmanager.data.DayActivity
import com.orbit.personalmanager.data.DayStart
import com.orbit.personalmanager.data.dayActivity
import com.orbit.personalmanager.data.hourOfDay
import java.time.Instant
import java.time.ZoneId
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.DailySnapshot
import com.orbit.personalmanager.data.Disposition
import com.orbit.personalmanager.data.InsightActivity
import com.orbit.personalmanager.data.InsightBucket
import com.orbit.personalmanager.data.InsightDailyStatus
import com.orbit.personalmanager.data.InsightDates
import com.orbit.personalmanager.data.InsightDistribution
import com.orbit.personalmanager.data.InsightPeriod
import com.orbit.personalmanager.data.InsightProgress
import com.orbit.personalmanager.data.InsightTotals
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.insightActivities
import com.orbit.personalmanager.data.insightBuckets
import com.orbit.personalmanager.data.insightDates
import com.orbit.personalmanager.data.insightPeriod
import com.orbit.personalmanager.data.InsightSpan
import com.orbit.personalmanager.data.insightSpanBuckets
import com.orbit.personalmanager.data.insightWindow
import com.orbit.personalmanager.data.shiftInsightAnchor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val InsightShortDate = DateTimeFormatter.ofPattern("M/d", Locale.TAIWAN)
private val InsightFullDate = DateTimeFormatter.ofPattern("yyyy/M/d", Locale.TAIWAN)
private val InsightDayTitle = DateTimeFormatter.ofPattern("M 月 d 日 EEE", Locale.TAIWAN)
private val InsightCardShape = RoundedCornerShape(16.dp)

private enum class InsightRange(@param:StringRes val label: Int, val span: InsightSpan?) {
    DAY(R.string.insights_day, InsightSpan.DAY),
    WEEK(R.string.insights_week, InsightSpan.WEEK),
    MONTH(R.string.insights_month, InsightSpan.MONTH),
    YEAR(R.string.insights_year, InsightSpan.YEAR),
    ALL(R.string.activity_all, null),
}

private data class InsightChart(
    val dates: InsightDates,
    val activities: List<InsightActivity>,
    val buckets: List<InsightBucket>,
    val period: InsightPeriod,
    /** One day track per day of a week view (ADR 0012 item 12); empty for other spans. */
    val days: List<DayActivity> = emptyList(),
    /** Recorded seconds per hour of the Orbit day; null for the day view. */
    val hours: LongArray? = null,
)

@Composable
internal fun InsightsScreen(
    sessions: List<ActivitySession>,
    intentions: List<Intention>,
    daily: List<DailySnapshot>,
    today: LocalDate,
    onOpen: (Long) -> Unit,
) {
    var range by rememberSaveable { mutableStateOf(InsightRange.WEEK) }
    // Steps back from the current period; 0 follows today across date changes.
    var offset by rememberSaveable(range) { mutableLongStateOf(0L) }
    val anchor = range.span?.let { shiftInsightAnchor(it, today, offset) } ?: today
    var selectedStart by rememberSaveable(range, offset, today.toEpochDay()) { mutableStateOf<Long?>(null) }
    var chart by remember(sessions, intentions, daily, today, range, offset) { mutableStateOf<InsightChart?>(null) }
    LaunchedEffect(sessions, intentions, daily, today, range, offset) {
        chart = withContext(Dispatchers.Default) {
            val activities = insightActivities(sessions)
            val span = range.span
            val dates = if (span == null) insightDates(today, null, activities, daily) else insightWindow(span, anchor)
            val buckets = if (span == null) insightBuckets(dates, activities) else insightSpanBuckets(span, dates, activities)
            val zone = ZoneId.systemDefault()
            val days = if (span == InsightSpan.WEEK) {
                generateSequence(dates.first) { it.plusDays(1) }.takeWhile { it <= dates.last }
                    .map { dayActivity(it, sessions, zone) }.toList()
            } else emptyList()
            val hours = if (span == InsightSpan.DAY) null else hourOfDay(sessions, dates.first, dates.last, zone)
            InsightChart(dates, activities, buckets, insightPeriod(dates, activities, intentions, daily), days, hours)
        }
    }
    val activeChart = chart
    val selection = activeChart?.buckets?.firstOrNull { it.dates.first.toEpochDay() == selectedStart }
    var selectionPeriod by remember(activeChart, selection) { mutableStateOf<InsightPeriod?>(null) }
    var selectionHours by remember(activeChart, selection) { mutableStateOf<LongArray?>(null) }
    LaunchedEffect(activeChart, selection) {
        if (activeChart != null && selection != null) {
            withContext(Dispatchers.Default) {
                selectionPeriod = insightPeriod(selection.dates, activeChart.activities, intentions, daily)
                // The time-of-day chart follows a selected bar, like the distribution below it.
                if (activeChart.hours != null) {
                    selectionHours = hourOfDay(sessions, selection.dates.first, selection.dates.last, ZoneId.systemDefault())
                }
            }
        }
    }
    val period = if (selection == null) activeChart?.period else selectionPeriod
    val hours = if (selection == null) activeChart?.hours else selectionHours
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize().background(colors.background),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "insights-title") {
            Text(
                stringResource(R.string.tab_insights),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium,
            )
        }
        item(key = "insights-ranges") {
            InsightRangeChoices(range) { choice ->
                selectedStart = null
                range = choice
            }
        }
        item(key = "insights-stepper") {
            val span = range.span
            if (span == null) {
                InsightStepper(stringResource(R.string.insights_all_title), stringResource(R.string.insights_all_note),
                    null, false, {}, {})
            } else {
                InsightStepper(insightWindowLabel(span, insightWindow(span, anchor)), insightRelative(span, offset),
                    offset, offset < 0, { offset -= 1 }, { offset += 1 })
            }
        }
        if (activeChart != null) {
            item(key = "insights-chart") {
                OrbitBlock(Modifier.padding(top = 8.dp)) {
                    InsightChartCard(activeChart, selection, { selectedStart = null }) {
                        selectedStart = it.dates.first.toEpochDay()
                    }
                }
            }
            if (hours != null && (period?.totals?.count ?: 0) > 0) item(key = "insights-hours") {
                Column {
                    InsightHeading(R.string.insights_hours)
                    OrbitBlock { InsightHours(hours, activeChart, selection) }
                }
            }
        }
        if (period == null) {
            item(key = "insights-loading") { InsightSecondaryText(stringResource(R.string.intention_loading)) }
        } else {
            // Each part is a heading on the page and one block, so the sections read apart (ADR 0012).
            item(key = "insights-distribution") {
                Column {
                    InsightHeading(R.string.insights_distribution)
                    if (period.overlaps) InsightSecondaryText(stringResource(R.string.activity_overlap), Modifier.padding(bottom = 8.dp))
                    if (period.distribution.isEmpty()) {
                        InsightSecondaryText(stringResource(R.string.insights_no_activity))
                    } else OrbitBlock(spacing = 0.dp) {
                        period.distribution.forEachIndexed { index, item ->
                            InsightDistributionRow(item, period.totals.seconds, onOpen)
                            if (index < period.distribution.lastIndex) {
                                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant)
                            }
                        }
                    }
                }
            }
            // The daily list is a per-day record; longer spans already summarise it in the distribution.
            if (range == InsightRange.DAY) item(key = "insights-daily") {
                Column {
                    InsightHeading(R.string.insights_daily_progress)
                    if (period.daily.isEmpty()) {
                        InsightSecondaryText(stringResource(R.string.insights_no_daily))
                    } else OrbitBlock(spacing = 0.dp) {
                        period.daily.forEachIndexed { index, row ->
                            InsightDailyRow(row) { onOpen(row.intention.id) }
                            if (index < period.daily.lastIndex) {
                                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightRangeChoices(range: InsightRange, onSelect: (InsightRange) -> Unit) {
    SegmentedChoice(InsightRange.entries, range, { stringResource(it.label) }, onSelect)
}

/** The chart grows from zero each time its data changes (ADR 0012 motion: 360ms). */
@Composable
private fun rememberGrowth(key: Any): Float {
    val growth = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { growth.animateTo(1f, tween(360)) }
    return growth.value
}

@Composable
private fun InsightChartCard(
    chart: InsightChart,
    selected: InsightBucket?,
    onClear: () -> Unit,
    onSelect: (InsightBucket) -> Unit,
) {
    val totals = chart.period.totals
    val growth = rememberGrowth(chart)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(insightSentence(totals), Modifier.semantics { heading() }, style = MaterialTheme.typography.bodyLarge)
        if (totals.seconds != null && totals.unknown > 0) {
            InsightSecondaryText(stringResource(R.string.insights_unknown_line, totals.unknown))
        }
        if (chart.days.isNotEmpty() && totals.count > 0) {
            InsightWeekTracks(chart, selected, growth, onSelect)
        } else if (totals.count > 0 && chart.buckets.size > 1) {
            InsightBars(chart.buckets, selected, growth, onSelect)
            if (totals.seconds != null) InsightSecondaryText(stringResource(R.string.insights_totals_scope))
        }
        if (chart.period.overlaps && selected != null) {
            InsightSecondaryText(stringResource(R.string.activity_overlap))
        }
        if (selected != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(insightDateSpan(selected.dates), style = MaterialTheme.typography.titleSmall)
                    InsightSecondaryText(stringResource(
                        R.string.insights_selection_counts, insightDuration(selected.totals),
                        stringResource(R.string.activity_counts, selected.totals.count, selected.totals.unknown),
                    ))
                }
                TextButton(onClick = onClear) { Text(stringResource(R.string.insights_entire_period)) }
            }
            if (chart.days.isNotEmpty()) InsightDayRecords(selected.dates.first, chart.activities)
        }
    }
}

/** Seven day tracks; tapping one selects that day and lists its records under the tracks. */
@Composable
private fun InsightWeekTracks(chart: InsightChart, selected: InsightBucket?, growth: Float, onSelect: (InsightBucket) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        chart.days.forEachIndexed { index, day ->
            val bucket = chart.buckets.firstOrNull { it.dates.first == day.date } ?: return@forEachIndexed
            val active = selected == bucket
            val length = when {
                day.knownSeconds > 0 -> summaryDuration(day.knownSeconds)
                day.unknownCount > 0 -> stringResource(R.string.activity_unknown_duration)
                else -> ""
            }
            // Prototype `.days`: "一　12/14", one short row per day so the whole week fits without scrolling.
            val label = "${InsightWeekdays[day.date.dayOfWeek.value - 1]} ${day.date.format(InsightShortDate)}"
            val description = stringResource(R.string.insights_track_row, label, dayTrackDescription(day))
            // Later rows start a little later, so the week reads top to bottom as it grows.
            val rowGrowth = ((growth * 1.3f) - index * .05f).coerceIn(0f, 1f)
            Row(
                Modifier.fillMaxWidth().selectable(active, role = Role.RadioButton) { onSelect(bucket) }
                    .clearAndSetSemantics { contentDescription = description; this.selected = active }
                    .heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1, softWrap = false,
                    color = if (active) colors.primary else colors.onSurfaceVariant,
                    fontWeight = if (active) FontWeight.SemiBold else null)
                DayTrack(day.dayStart, day.dayEnd,
                    day.spans.map { span ->
                        TrackMark(span.start, span.end?.let { span.start + ((it - span.start) * rowGrowth).toLong() }, span.title)
                    },
                    null, Modifier.weight(1f), description = "", small = true)
                Text(length, Modifier.width(72.dp), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.onSurfaceVariant, textAlign = TextAlign.End, maxLines = 1)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.width(64.dp))
            Box(Modifier.weight(1f)) { DayTrackAxis(DayStart.minutes) }
            Spacer(Modifier.width(72.dp))
        }
    }
}

/** Every record of the selected day, date-only ones included (they have no time of day, so no clock). */
@Composable
private fun InsightDayRecords(date: LocalDate, activities: List<InsightActivity>) {
    val zone = remember { ZoneId.systemDefault() }
    val clock = remember { DateTimeFormatter.ofPattern("HH:mm").withZone(zone) }
    val unknown = stringResource(R.string.activity_unknown_duration)
    val rows = activities.filter { date in it.byDate }
        .sortedWith(compareBy(nullsLast()) { it.session.startMillis })
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEach { row ->
            val length = row.byDate[date]?.let { summaryDuration(it) } ?: unknown
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(row.session.startMillis?.let { clock.format(Instant.ofEpochMilli(it)) } ?: "", Modifier.width(48.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(row.session.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                InsightSecondaryText(length)
            }
        }
    }
}

/**
 * Recorded time per hour of the Orbit day (ADR 0012). Only records with a start and an end have a time
 * of day; date-only and unknown-duration records are left out rather than guessed.
 */
@Composable
private fun InsightHours(hours: LongArray, chart: InsightChart, selected: InsightBucket?) {
    val colors = MaterialTheme.colorScheme
    val growth = rememberGrowth(chart to selected)
    val peak = hours.indices.maxByOrNull { hours[it] } ?: 0
    val first = DayStart.minutes / 60
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hours.all { it == 0L }) {
            InsightSecondaryText(stringResource(R.string.insights_hours_none))
            return@Column
        }
        val peakHour = (first + peak) % 24
        val description = stringResource(R.string.insights_hours_description,
            hours.indices.filter { hours[it] > 0 }.map {
                "${(first + it) % 24} 點 ${summaryDuration(hours[it])}"
            }.joinToString("、"))
        val scale = hours.max().toFloat()
        Canvas(Modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = description }) {
            val slot = size.width / 24
            val bar = slot * .6f
            hours.forEachIndexed { index, seconds ->
                if (seconds == 0L) return@forEachIndexed
                val height = (size.height * seconds / scale * growth).coerceAtLeast(2.dp.toPx())
                drawRoundRect(if (index == peak) colors.primary else colors.primary.copy(alpha = .5f),
                    Offset(index * slot + (slot - bar) / 2, size.height - height), Size(bar, height),
                    CornerRadius(2.dp.toPx()))
            }
            drawLine(colors.outlineVariant, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
        DayTrackAxis(DayStart.minutes)
        InsightSecondaryText(stringResource(R.string.insights_hours_peak, peakHour, (peakHour + 1) % 24))
        InsightSecondaryText(stringResource(R.string.insights_hours_scope))
    }
}

@Composable
private fun InsightBars(buckets: List<InsightBucket>, selected: InsightBucket?, growth: Float, onSelect: (InsightBucket) -> Unit) {
    val scale = buckets.maxOf { it.totals.seconds ?: 0L }.coerceAtLeast(1)
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
    // insightBuckets yields at most 7 buckets, so every bar shares the card width and today is always visible.
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        buckets.forEach { bucket ->
            val active = selected == bucket
            val totals = bucket.totals
            val description = stringResource(
                R.string.insights_chart_point, insightDateSpan(bucket.dates),
                insightDuration(totals),
                stringResource(R.string.activity_counts, totals.count, totals.unknown),
            )
            val bar = totals.seconds ?: 0L
            Column(
                Modifier.weight(1f)
                    .selectable(active, role = Role.RadioButton, onClick = { onSelect(bucket) })
                    .semantics { contentDescription = description }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.BottomCenter) {
                    if (bar > 0L) {
                        Box(Modifier.fillMaxWidth(0.6f)
                            .height((64f * growth * (bar.toDouble() / scale).toFloat()).coerceAtLeast(4f).dp)
                            .background(if (active) colors.primary else colors.primary.copy(alpha = .55f), shape))
                    }
                    if (totals.unknown > 0) {
                        Box(Modifier.align(Alignment.TopCenter).size(4.dp)
                            .background(colors.onSurfaceVariant, CircleShape))
                    }
                    HorizontalDivider(color = if (active) colors.primary else colors.outlineVariant)
                }
                Text(
                    if (bucket.dates.first.dayOfMonth == 1 && bucket.dates.last == bucket.dates.first.plusMonths(1).minusDays(1)) {
                        stringResource(R.string.insights_month_bar, bucket.dates.first.monthValue)
                    } else bucket.dates.first.format(InsightShortDate),
                    modifier = Modifier.clearAndSetSemantics { },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (active) colors.primary else colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun InsightDistributionRow(item: InsightDistribution, total: Long?, onOpen: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val click = item.intentionId?.let { id -> Modifier.clickable(role = Role.Button) { onOpen(id) } } ?: Modifier
    Column(
        Modifier.fillMaxWidth().then(click).heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium)
            InsightSecondaryText(activityDurationLabel(item.totals.seconds))
            if (item.intentionId != null) OrbitIcon(Symbol.NEXT, colors.onSurfaceVariant, size = 16)
        }
        val fraction = (item.totals.seconds ?: 0L).toDouble() / (total ?: 0L).coerceAtLeast(1L)
        if (total != null && total > 0L) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(colors.surfaceVariant, CircleShape)) {
                if (fraction > 0) {
                    Box(Modifier.fillMaxWidth(fraction.toFloat()).height(4.dp).background(colors.primary, CircleShape))
                }
            }
        }
        InsightSecondaryText(stringResource(R.string.insights_recent_activity, item.latestDate.format(InsightFullDate)))
        val note = item.latest.note.ifBlank {
            item.latest.progress?.let { "$it ${item.latest.unit.orEmpty()}".trimEnd() }.orEmpty()
        }
        if (note.isNotBlank()) InsightSecondaryText(note)
    }
}

@Composable
private fun InsightDailyRow(row: InsightDailyStatus, onOpen: () -> Unit) {
    val progress = when (row.progress) {
        InsightProgress.NO_RECORD -> R.string.insights_daily_no_activity
        InsightProgress.RECORDED -> R.string.insights_activity_recorded
        InsightProgress.PARTIAL -> R.string.insights_partial
        InsightProgress.REACHED -> R.string.insights_reached
    }
    val disposition = when (row.disposition) {
        Disposition.OPEN -> null
        Disposition.SKIPPED -> stringResource(R.string.insights_skipped)
        Disposition.CLOSED -> stringResource(R.string.insights_closed)
    }
    val status = listOfNotNull(disposition, stringResource(progress), row.progressLabel).joinToString(" · ")
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(row.intention.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        InsightSecondaryText(status)
        if (!row.hasActivity && row.progress != InsightProgress.NO_RECORD) {
            InsightSecondaryText(stringResource(R.string.insights_daily_no_activity))
        }
        row.reason?.let { InsightSecondaryText(it) }
    }
}

@Composable
private fun InsightHeading(@StringRes label: Int) {
    // Items are spaced by 8dp, so 24dp more keeps the 32dp section rhythm.
    SectionHeader(stringResource(label), Modifier.padding(bottom = 4.dp), top = 24.dp, divider = false)
}

@Composable
private fun InsightSecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun insightDuration(totals: InsightTotals): String = when {
    totals.count == 0 -> stringResource(R.string.insights_no_activity)
    totals.seconds == null -> stringResource(R.string.activity_unknown_duration)
    else -> stringResource(R.string.activity_recorded_duration, activityDurationLabel(totals.seconds))
}

@Composable
private fun insightDateSpan(dates: InsightDates): String {
    val first = dates.first.format(InsightFullDate)
    return if (dates.first == dates.last) first
    else stringResource(R.string.activity_date_span, first, dates.last.format(InsightFullDate))
}

/**
 * Prototype `.period`: "‹  12 月 14 日 – 20 日 / 本週  ›", the title centred in serif titleLarge with the arrows on
 * either side. "全部" has no arrows; spacers keep its title centred.
 */
@Composable
private fun InsightStepper(
    label: String, note: String, offset: Long?, canForward: Boolean, onBack: () -> Unit, onForward: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (offset != null) {
            val back = stringResource(R.string.insights_previous)
            IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = back }) {
                OrbitIcon(Symbol.BACK, colors.onSurfaceVariant, 20)
            }
        } else Spacer(Modifier.width(48.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(label, transitionSpec = {
                // The new period slides in from the side of the arrow that was pressed.
                val forward = (targetState > initialState)
                (slideInHorizontally(tween(240)) { if (forward) it / 4 else -it / 4 } + fadeIn(tween(240)))
                    .togetherWith(fadeOut(tween(120)))
            }, label = "period") { text ->
                Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center)
            }
            InsightSecondaryText(note)
        }
        if (offset != null) {
            val next = stringResource(R.string.insights_next)
            // The current period is the latest one; there is nothing to show ahead of it.
            IconButton(onClick = onForward, enabled = canForward, modifier = Modifier.semantics { contentDescription = next }) {
                OrbitIcon(Symbol.NEXT, if (canForward) colors.onSurfaceVariant else colors.outlineVariant, 20)
            }
        } else Spacer(Modifier.width(48.dp))
    }
}

@Composable
private fun insightWindowLabel(span: InsightSpan, dates: InsightDates): String = when (span) {
    InsightSpan.DAY -> dates.first.format(InsightDayTitle)
    InsightSpan.WEEK -> weekSpan(dates.first, dates.last)
    InsightSpan.MONTH -> stringResource(R.string.insights_month_label, dates.first.year, dates.first.monthValue)
    InsightSpan.YEAR -> stringResource(R.string.insights_year_label, dates.first.year)
}

@Composable
private fun insightRelative(span: InsightSpan, offset: Long): String {
    val back = (-offset).toInt()
    return when (span) {
        InsightSpan.DAY -> when (back) {
            0 -> stringResource(R.string.insights_this_day); 1 -> stringResource(R.string.insights_yesterday)
            else -> stringResource(R.string.insights_days_ago, back)
        }
        InsightSpan.WEEK -> when (back) {
            0 -> stringResource(R.string.insights_this_week); 1 -> stringResource(R.string.insights_last_week)
            else -> stringResource(R.string.insights_weeks_ago, back)
        }
        InsightSpan.MONTH -> when (back) {
            0 -> stringResource(R.string.insights_this_month); 1 -> stringResource(R.string.insights_last_month)
            else -> stringResource(R.string.insights_months_ago, back)
        }
        InsightSpan.YEAR -> when (back) {
            0 -> stringResource(R.string.insights_this_year); 1 -> stringResource(R.string.insights_last_year)
            else -> stringResource(R.string.insights_years_ago, back)
        }
    }
}

/** "記下了 6 小時 15 分，分在 7 天。" with the numbers in serif, as on Today (ADR 0012). */
@Composable
private fun insightSentence(totals: InsightTotals): AnnotatedString {
    val text = when {
        totals.count == 0 -> stringResource(R.string.insights_no_activity)
        totals.seconds == null -> stringResource(R.string.insights_sentence_unknown, totals.count, totals.recordedDays)
        else -> stringResource(R.string.insights_sentence, summaryDuration(totals.seconds), totals.recordedDays)
    }
    val number = MaterialTheme.typography.headlineSmall.toSpanStyle()
    return buildAnnotatedString {
        append(text)
        Regex("\\d+").findAll(text).forEach { addStyle(number, it.range.first, it.range.last + 1) }
    }
}

private val InsightWeekdays = listOf("一", "二", "三", "四", "五", "六", "日")
