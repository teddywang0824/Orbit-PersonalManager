package com.orbit.personalmanager.data

import java.time.LocalDate
import java.time.ZoneId

internal data class InsightDates(val first: LocalDate, val last: LocalDate) {
    operator fun contains(date: LocalDate): Boolean = date in first..last
}

internal data class InsightActivity(
    val session: ActivitySession,
    val byDate: Map<LocalDate, Long?>,
)

internal fun insightActivities(sessions: List<ActivitySession>): List<InsightActivity> =
    sessions.map { InsightActivity(it, it.dailySeconds()) }

internal data class InsightTotals(
    val seconds: Long?,
    val count: Int,
    val unknown: Int,
    val recordedDays: Int,
)

internal data class InsightBucket(val dates: InsightDates, val totals: InsightTotals)

internal data class InsightDistribution(
    val title: String,
    val intentionId: Long?,
    val totals: InsightTotals,
    val latestDate: LocalDate,
    val latest: ActivitySession,
)

internal enum class InsightProgress { NO_RECORD, RECORDED, PARTIAL, REACHED }

internal data class InsightDailyStatus(
    val date: LocalDate,
    val intention: Intention,
    val progress: InsightProgress,
    val progressLabel: String?,
    val hasActivity: Boolean,
    val disposition: Disposition,
    val reason: String?,
)

internal data class InsightPeriod(
    val totals: InsightTotals,
    val distribution: List<InsightDistribution>,
    val overlaps: Boolean,
    val daily: List<InsightDailyStatus>,
)

internal fun insightDates(
    today: LocalDate,
    days: Long?,
    activities: List<InsightActivity>,
    snapshots: List<DailySnapshot>,
): InsightDates {
    val first = if (days != null) today.minusDays(days - 1) else minOf(
        activities.minOfOrNull { it.byDate.keys.minOrNull() ?: today } ?: today,
        snapshots.minOfOrNull { LocalDate.parse(it.localDate) } ?: today,
        today,
    )
    return InsightDates(first, today)
}

internal fun insightBuckets(dates: InsightDates, activities: List<InsightActivity>): List<InsightBucket> {
    val days = dates.last.toEpochDay() - dates.first.toEpochDay() + 1
    val count = minOf(days, 7).toInt()
    return List(count) { index ->
        val first = dates.first.plusDays(days * index / count)
        val last = dates.first.plusDays(days * (index + 1) / count - 1)
        val bucket = InsightDates(first, last)
        InsightBucket(bucket, activities.during(bucket).insightTotals())
    }
}

internal fun insightPeriod(
    dates: InsightDates,
    activities: List<InsightActivity>,
    intentions: List<Intention>,
    snapshots: List<DailySnapshot>,
): InsightPeriod {
    val period = activities.during(dates)
    val intentionsById = intentions.associateBy { it.id }
    val distribution = period.groupBy { activity ->
        val session = activity.session
        session.intentionId to session.title.takeIf { session.intentionId == null }
    }.map { (group, records) ->
        val latest = records.maxWith(compareBy<InsightActivity> { it.byDate.keys.max() }
            .thenBy { it.session.occurredAtMillis() }
            .thenBy { it.session.createdAt }
            .thenBy { it.session.id })
        InsightDistribution(
            title = intentionsById[group.first]?.title ?: latest.session.title,
            intentionId = group.first,
            totals = records.insightTotals(),
            latestDate = latest.byDate.keys.max(),
            latest = latest.session,
        )
    }.sortedWith(compareByDescending<InsightDistribution> { it.totals.seconds }
        .thenBy { it.title }.thenBy { it.intentionId })
    val activitiesByIntention = activities.groupBy { it.session.intentionId }
    val daily = snapshots.mapNotNull { snapshot ->
        val date = LocalDate.parse(snapshot.localDate)
        val intention = intentionsById[snapshot.intentionId]
        if (date !in dates || intention == null) return@mapNotNull null
        val records = activitiesByIntention[snapshot.intentionId].orEmpty()
        val hasActivity = records.any { date in it.byDate }
        val progress = dailyProgress(date, snapshot, records.map { it.session })
        InsightDailyStatus(
            date = date,
            intention = intention,
            progress = when {
                progress.reached -> InsightProgress.REACHED
                (progress.fraction ?: 0f) > 0f -> InsightProgress.PARTIAL
                hasActivity -> InsightProgress.RECORDED
                else -> InsightProgress.NO_RECORD
            },
            progressLabel = progress.label.takeIf { progress.hasMetric },
            hasActivity = hasActivity,
            disposition = snapshot.disposition,
            reason = snapshot.reason,
        )
    }.sortedWith(compareByDescending<InsightDailyStatus> { it.date }.thenBy { it.intention.title }
        .thenBy { it.intention.id })
    return InsightPeriod(period.insightTotals(), distribution, hasInsightOverlap(dates, period), daily)
}

private fun List<InsightActivity>.during(dates: InsightDates): List<InsightActivity> = mapNotNull { activity ->
    val byDate = activity.byDate.filterKeys { it in dates }
    if (byDate.isEmpty()) null else activity.copy(byDate = byDate)
}

private fun List<InsightActivity>.insightTotals(): InsightTotals {
    var seconds: Long? = null
    var unknown = 0
    val recordedDays = mutableSetOf<LocalDate>()
    for (activity in this) {
        // The period contains one record per session, even when it contributes to several days.
        if (activity.session.durationSeconds == null) unknown++
        for ((date, duration) in activity.byDate) {
            recordedDays.add(date)
            if (duration != null) {
                val total = seconds ?: 0L
                seconds = total + duration.coerceAtMost(Long.MAX_VALUE - total)
            }
        }
    }
    return InsightTotals(seconds, size, unknown, recordedDays.size)
}

private data class InsightInterval(val id: String, val start: Long, val end: Long)

private fun hasInsightOverlap(dates: InsightDates, period: List<InsightActivity>): Boolean {
    if (period.size < 2) return false
    val intervals = period.flatMap { activity ->
        val session = activity.session
        val zone = ZoneId.of(session.zoneId)
        val first = dates.first.dayStartMillis(zone)
        val end = dates.last.plusDays(1).dayStartMillis(zone)
        session.recordedIntervals().mapNotNull { (start, stop) ->
            val clippedStart = maxOf(first, start)
            val clippedEnd = minOf(end, stop)
            if (clippedStart < clippedEnd) InsightInterval(session.id, clippedStart, clippedEnd) else null
        }
    }.sortedBy { it.start }
    var latest: InsightInterval? = null
    for (interval in intervals) {
        val previous = latest
        if (previous != null && previous.id != interval.id && previous.end > interval.start) return true
        if (previous == null || interval.end > previous.end) latest = interval
    }
    return false
}

/** Calendar periods for Insights. Weeks start on Monday, matching weekly goals. */
internal enum class InsightSpan { DAY, WEEK, MONTH, YEAR }

internal fun insightWindow(span: InsightSpan, anchor: LocalDate): InsightDates = when (span) {
    InsightSpan.DAY -> InsightDates(anchor, anchor)
    InsightSpan.WEEK -> anchor.minusDays(anchor.dayOfWeek.value - 1L).let { InsightDates(it, it.plusDays(6)) }
    InsightSpan.MONTH -> anchor.withDayOfMonth(1).let { InsightDates(it, it.plusMonths(1).minusDays(1)) }
    InsightSpan.YEAR -> anchor.withDayOfYear(1).let { InsightDates(it, it.plusYears(1).minusDays(1)) }
}

internal fun shiftInsightAnchor(span: InsightSpan, anchor: LocalDate, steps: Long): LocalDate = when (span) {
    InsightSpan.DAY -> anchor.plusDays(steps)
    InsightSpan.WEEK -> anchor.plusWeeks(steps)
    InsightSpan.MONTH -> anchor.plusMonths(steps)
    InsightSpan.YEAR -> anchor.plusYears(steps)
}

/** Day bars for a week, week-sized bars for a month, month bars for a year; a single day has none. */
internal fun insightSpanBuckets(span: InsightSpan, dates: InsightDates, activities: List<InsightActivity>): List<InsightBucket> =
    when (span) {
        InsightSpan.DAY -> emptyList()
        InsightSpan.WEEK, InsightSpan.MONTH -> insightBuckets(dates, activities)
        InsightSpan.YEAR -> List(12) { month ->
            val first = dates.first.plusMonths(month.toLong())
            val bucket = InsightDates(first, first.plusMonths(1).minusDays(1))
            InsightBucket(bucket, activities.during(bucket).insightTotals())
        }
    }
