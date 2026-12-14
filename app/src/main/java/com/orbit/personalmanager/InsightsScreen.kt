package com.orbit.personalmanager

import androidx.annotation.StringRes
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
private val InsightCardShape = RoundedCornerShape(16.dp)
private val InsightControlShape = RoundedCornerShape(12.dp)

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
            InsightChart(dates, activities, buckets, insightPeriod(dates, activities, intentions, daily))
        }
    }
    val activeChart = chart
    val selection = activeChart?.buckets?.firstOrNull { it.dates.first.toEpochDay() == selectedStart }
    var selectionPeriod by remember(activeChart, selection) { mutableStateOf<InsightPeriod?>(null) }
    LaunchedEffect(activeChart, selection) {
        if (activeChart != null && selection != null) {
            selectionPeriod = withContext(Dispatchers.Default) {
                insightPeriod(selection.dates, activeChart.activities, intentions, daily)
            }
        }
    }
    val period = if (selection == null) activeChart?.period else selectionPeriod
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        Modifier.fillMaxSize().background(colors.background),
        contentPadding = PaddingValues(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "insights-title") {
            Text(
                stringResource(R.string.tab_insights),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        item(key = "insights-ranges") {
            InsightRangeChoices(range) { choice ->
                selectedStart = null
                range = choice
            }
        }
        range.span?.let { span ->
            item(key = "insights-stepper") {
                InsightStepper(insightWindowLabel(span, insightWindow(span, anchor), today), offset < 0,
                    { offset -= 1 }, { offset += 1 })
            }
        }
        if (activeChart != null) {
            item(key = "insights-chart") {
                InsightChartCard(activeChart, selection, { selectedStart = null }) {
                    selectedStart = it.dates.first.toEpochDay()
                }
            }
        }
        if (period == null) {
            item(key = "insights-loading") { InsightSecondaryText(stringResource(R.string.intention_loading)) }
        } else {
            item(key = "insights-distribution") {
                InsightHeading(R.string.insights_distribution)
            }
            if (period.overlaps) {
                item(key = "insights-overlap") { InsightSecondaryText(stringResource(R.string.activity_overlap)) }
            }
            if (period.distribution.isEmpty()) {
                item(key = "insights-no-distribution") { InsightSecondaryText(stringResource(R.string.insights_no_activity)) }
            }
            items(period.distribution, key = { it.intentionId?.let { id -> "intention-$id" } ?: "activity-${it.title}" }) {
                InsightDistributionRow(it, period.totals.seconds, onOpen)
            }
            if (period.totals.recordedDays > 0) {
                item(key = "insights-observations") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        InsightHeading(R.string.insights_observations)
                        InsightSecondaryText(stringResource(R.string.insights_recorded_days, period.totals.recordedDays))
                    }
                }
            }
            item(key = "insights-daily") { InsightHeading(R.string.insights_daily_progress) }
            if (period.daily.isEmpty()) {
                item(key = "insights-no-daily") { InsightSecondaryText(stringResource(R.string.insights_no_daily)) }
            }
            period.daily.groupBy { it.date }.forEach { (date, rows) ->
                item(key = "insights-daily-$date") {
                    InsightSecondaryText(date.format(InsightFullDate), Modifier.semantics { heading() })
                }
                items(rows, key = { "insights-daily-${it.date}-${it.intention.id}" }) {
                    InsightDailyRow(it) { onOpen(it.intention.id) }
                }
            }
        }
    }
}

@Composable
private fun InsightRangeChoices(range: InsightRange, onSelect: (InsightRange) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InsightRange.entries.forEach { choice ->
            val selected = choice == range
            Surface(
                modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = { onSelect(choice) }),
                shape = InsightControlShape,
                color = if (selected) colors.primaryContainer else colors.surfaceVariant,
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            ) {
                Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(choice.label), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun InsightChartCard(
    chart: InsightChart,
    selected: InsightBucket?,
    onClear: () -> Unit,
    onSelect: (InsightBucket) -> Unit,
) {
    val totals = chart.period.totals
    Surface(shape = InsightCardShape, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                insightDuration(totals),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
            )
            InsightSecondaryText(stringResource(R.string.activity_counts, totals.count, totals.unknown))
            if (totals.count > 0 && chart.buckets.size > 1) {
                InsightBars(chart.buckets, selected, onSelect)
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
            }
        }
    }
}

@Composable
private fun InsightBars(buckets: List<InsightBucket>, selected: InsightBucket?, onSelect: (InsightBucket) -> Unit) {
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
                            .height((64f * (bar.toDouble() / scale).toFloat()).coerceAtLeast(4f).dp)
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
    Text(
        stringResource(label),
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
    )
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

@Composable
private fun InsightStepper(label: String, canForward: Boolean, onBack: () -> Unit, onForward: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val back = stringResource(R.string.insights_previous)
        IconButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = back }) {
            OrbitIcon(Symbol.BACK, colors.onSurfaceVariant, 20)
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        val next = stringResource(R.string.insights_next)
        // The current period is the latest one; there is nothing to show ahead of it.
        IconButton(onClick = onForward, enabled = canForward, modifier = Modifier.semantics { contentDescription = next }) {
            OrbitIcon(Symbol.NEXT, if (canForward) colors.onSurfaceVariant else colors.outlineVariant, 20)
        }
    }
}

@Composable
private fun insightWindowLabel(span: InsightSpan, dates: InsightDates, today: LocalDate): String {
    val label = when (span) {
        InsightSpan.DAY -> dates.first.format(InsightFullDate)
        InsightSpan.WEEK -> stringResource(R.string.activity_date_span,
            dates.first.format(InsightFullDate), dates.last.format(InsightShortDate))
        InsightSpan.MONTH -> stringResource(R.string.insights_month_label, dates.first.year, dates.first.monthValue)
        InsightSpan.YEAR -> stringResource(R.string.insights_year_label, dates.first.year)
    }
    return if (today in dates) stringResource(R.string.insights_current_suffix, label, stringResource(when (span) {
        InsightSpan.DAY -> R.string.insights_this_day
        InsightSpan.WEEK -> R.string.insights_this_week
        InsightSpan.MONTH -> R.string.insights_this_month
        InsightSpan.YEAR -> R.string.insights_this_year
    })) else label
}
