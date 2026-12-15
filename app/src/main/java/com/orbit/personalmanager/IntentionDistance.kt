package com.orbit.personalmanager

import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionStatus
import com.orbit.personalmanager.data.dailySeconds
import com.orbit.personalmanager.data.logicalDate
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * How far an item is from the user's recent activity (ADR 0012). It is distance only: an item in
 * [FAR] is not overdue, and an item with no activity is simply not started yet.
 */
internal enum class Distance(val rings: Int) { NEAR(1), MONTH(2), FAR(3), PAUSED(0) }

/** Thresholds are fixed for now: 3 and 30 days (open question in ADR 0012). */
internal fun distanceOf(status: IntentionStatus, lastMillis: Long?, today: LocalDate, zone: ZoneId): Distance {
    if (status == IntentionStatus.PAUSED) return Distance.PAUSED
    val last = lastMillis?.let { logicalDate(it, zone) } ?: return Distance.FAR
    val days = ChronoUnit.DAYS.between(last, today)
    return when {
        days <= 3 -> Distance.NEAR
        days <= 30 -> Distance.MONTH
        else -> Distance.FAR
    }
}

/**
 * Groups for the "遠近" sort: near to far, then paused. Inside a group the most recent activity comes
 * first; items never started follow, newest first.
 */
internal fun groupByDistance(
    intentions: List<Intention>,
    summaries: Map<Long, IntentionSummary>,
    today: LocalDate,
    zone: ZoneId,
): List<Pair<Distance, List<Intention>>> {
    val order = compareByDescending<Intention> { summaries[it.id]?.lastMillis ?: Long.MIN_VALUE }
        .thenByDescending { it.createdAtMillis }.thenByDescending { it.id }
    val grouped = intentions.groupBy { distanceOf(it.status, summaries[it.id]?.lastMillis, today, zone) }
    return listOf(Distance.NEAR, Distance.MONTH, Distance.FAR, Distance.PAUSED)
        .mapNotNull { group -> grouped[group]?.sortedWith(order)?.let { group to it } }
}

/** One activity on the eight-week line: days before today (0 = today), and whether its duration is known. */
internal data class ActivityDot(val daysAgo: Int, val known: Boolean)

internal const val RECENT_DAYS = 56

/**
 * Each day of the last eight weeks that has activity, as one dot (dots on the same day would overlap).
 * A day is hollow only when none of its records has a duration. There are no cells, so a day without
 * activity is just line, never a broken streak.
 */
internal fun recentDots(sessions: List<ActivitySession>, today: LocalDate): List<ActivityDot> =
    sessions.flatMap { session ->
        session.dailySeconds().mapNotNull { (date, seconds) ->
            val ago = ChronoUnit.DAYS.between(date, today)
            if (ago in 0 until RECENT_DAYS) ActivityDot(ago.toInt(), seconds != null) else null
        }
    }.groupBy { it.daysAgo }.map { (ago, day) -> ActivityDot(ago, day.any { it.known }) }
        .sortedByDescending { it.daysAgo }
