package com.orbit.personalmanager.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

internal fun DailyPolicyVersion.matches(date: LocalDate): Boolean = when (scheduleMode) {
    ScheduleMode.MANUAL_ONLY -> false
    ScheduleMode.DAILY -> true
    ScheduleMode.WEEKLY -> scheduleWeekdays and (1 shl (date.dayOfWeek.value - 1)) != 0
}

internal fun newDailySnapshot(
    id: Long,
    date: LocalDate,
    zone: ZoneId,
    policy: DailyPolicyVersion?,
    scheduled: Boolean,
) = DailySnapshot(
    id, date.toString(), zone.id,
    policy?.trackingMode ?: TrackingMode.FREE, policy?.trackingPeriod ?: TrackingPeriod.NONE,
    policy?.trackingTarget, policy?.quantityUnit, policy?.quantityMode, scheduled,
)

/**
 * "今天就套用" (ADR 0012 item 20): today's row takes the new tracking settings but keeps the user's decision
 * and reason. A row appears only when the new schedule includes today; a schedule that no longer includes
 * today leaves an existing row alone, because removing it would erase what the user already saw and did.
 */
internal fun revisedTodaySnapshot(
    prior: DailySnapshot?,
    version: DailyPolicyVersion,
    date: LocalDate,
    zone: ZoneId,
): DailySnapshot? {
    val scheduled = version.matches(date)
    if (prior == null) return if (scheduled) newDailySnapshot(version.intentionId, date, zone, version, true) else null
    return prior.copy(
        trackingMode = version.trackingMode,
        trackingPeriod = version.trackingPeriod,
        trackingTarget = version.trackingTarget,
        quantityUnit = version.quantityUnit,
        quantityMode = version.quantityMode,
        scheduled = prior.scheduled || scheduled,
    )
}

internal fun canDecide(from: Disposition, to: Disposition): Boolean = when (from) {
    Disposition.OPEN -> to != Disposition.OPEN
    Disposition.SKIPPED, Disposition.CLOSED -> to == Disposition.OPEN
}

internal fun projectDailyItems(
    date: LocalDate,
    currentDay: Boolean,
    intentions: List<Intention>,
    snapshots: List<DailySnapshot>,
    members: List<Long>,
    activities: List<ActivitySession>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<DailyItem> {
    val manual = members.toSet()
    val byId = snapshots.associateBy { it.intentionId }
    val byIntention = activities.groupBy { it.intentionId }
    return intentions.mapNotNull { intention ->
        val snapshot = byId[intention.id]
        if (intention.id !in manual && snapshot?.scheduled != true) return@mapNotNull null
        val disposition = snapshot?.disposition ?: Disposition.OPEN
        val records = byIntention[intention.id].orEmpty()
        val progress = dailyProgress(date, snapshot, records)
        val inactive = intention.status != IntentionStatus.ACTIVE
        // Completing a one-off item today keeps it on today's list as done; other ended items leave it.
        val completedToday = intention.status == IntentionStatus.COMPLETED &&
            intention.completedAtMillis?.let { logicalDate(it, zone) } == date
        if (currentDay && inactive && !completedToday && disposition == Disposition.OPEN && !progress.reached) {
            return@mapNotNull null
        }
        val since = daysSinceActivity(date, records)
        DailyItem(
            intention, disposition, progress.reached, todayLabel(progress, since),
            snapshot?.reason,
            snapshot?.scheduled == true, progress.fraction,
            inactive || disposition != Disposition.OPEN || progress.reached,
            completedToday,
            todayShortLabel(progress, since),
            progress.durationSeconds,
            progress.targetSeconds,
        )
    }
}

internal data class DailyProgress(
    val label: String,
    val reached: Boolean = false,
    val fraction: Float? = null,
    val hasMetric: Boolean = false,
    /** For a duration expectation: known seconds already recorded in the period, and the expected seconds. */
    val durationSeconds: Long? = null,
    val targetSeconds: Long? = null,
)

internal fun dailyProgress(
    date: LocalDate,
    snapshot: DailySnapshot?,
    sessions: List<ActivitySession>,
): DailyProgress {
    val mode = snapshot?.trackingMode ?: TrackingMode.FREE
    val period = snapshot?.trackingPeriod ?: TrackingPeriod.NONE
    val start = when (period) {
        TrackingPeriod.TOTAL -> null
        TrackingPeriod.WEEKLY -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        else -> date
    }
    val inPeriod: (LocalDate) -> Boolean = { day -> day <= date && (start == null || day >= start) }
    val dayRecords = sessions.flatMap { it.dailySeconds().entries }
    val hasRecordedToday = dayRecords.any { it.key == date }
    val durationRecords = dayRecords.filter { inPeriod(it.key) }
    val amounts = when (mode) {
        TrackingMode.DURATION -> durationRecords.mapNotNull { (_, seconds) -> seconds?.let(BigDecimal::valueOf) }
        TrackingMode.QUANTITY -> sessions.filter { session ->
            session.unit == snapshot?.quantityUnit && session.quantityMode == snapshot?.quantityMode &&
                inPeriod(LocalDate.parse(session.localDate))
        }.sortedWith(compareBy(ActivitySession::occurredAtMillis, ActivitySession::createdAt, ActivitySession::id))
            .mapNotNull { it.progress?.toBigDecimalOrNull() }
        TrackingMode.FREQUENCY -> listOf(BigDecimal.valueOf(
            sessions.count { inPeriod(LocalDate.parse(it.localDate)) }.toLong(),
        ))
        TrackingMode.FREE, TrackingMode.COMPLETION -> emptyList()
    }
    val rawAmount = if (mode == TrackingMode.QUANTITY && snapshot?.quantityMode == QuantityMode.ABSOLUTE) {
        amounts.lastOrNull()
    } else {
        amounts.takeIf { it.isNotEmpty() }?.fold(BigDecimal.ZERO, BigDecimal::add)
    }
    val actual = if (mode == TrackingMode.DURATION) {
        rawAmount?.divide(BigDecimal.valueOf(60), 8, RoundingMode.HALF_UP)
    } else rawAmount
    val target = snapshot?.trackingTarget?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }
    val unit = when (mode) {
        TrackingMode.DURATION -> " 分"
        TrackingMode.FREQUENCY -> " 次"
        TrackingMode.QUANTITY -> snapshot?.quantityUnit?.let { " $it" }.orEmpty()
        else -> ""
    }
    val prefix = when (period) {
        TrackingPeriod.WEEKLY -> "本週 "
        TrackingPeriod.TOTAL -> "累計 "
        else -> ""
    }
    val actualLabel = when {
        mode == TrackingMode.DURATION && actual == null ->
            if (durationRecords.isEmpty()) "0" else "時長未知"
        // Durations read in whole minutes (SPEC §5.5), rounded down so "30 / 30" never shows before it is reached.
        actual != null -> (if (mode == TrackingMode.DURATION) actual.setScale(0, RoundingMode.DOWN) else actual)
            .stripTrailingZeros().toPlainString()
        else -> "—"
    }
    val label = when {
        target != null -> "$prefix$actualLabel / ${target.stripTrailingZeros().toPlainString()}$unit"
        actual == null || (mode == TrackingMode.FREQUENCY && actual.signum() == 0) ->
            // Scoped to the day: "尚無活動紀錄" elsewhere means never active, which earlier days may contradict.
            if (hasRecordedToday) "今天已記錄活動" else "今天尚無活動"
        else -> "$prefix$actualLabel$unit"
    }
    val fraction = if (actual == null || target == null) null else
        actual.divide(target, 6, RoundingMode.HALF_UP).toFloat().coerceIn(0f, 1f)
    // Reaching a period target affects the daily view only, never the intention's long-term status.
    val reached = period != TrackingPeriod.NONE && actual != null && target != null && actual >= target
    val hasMetric = target != null || (actual != null && (mode != TrackingMode.FREQUENCY || actual.signum() > 0))
    val durationTarget = if (mode == TrackingMode.DURATION && target != null) {
        target.multiply(BigDecimal.valueOf(60)).setScale(0, RoundingMode.HALF_UP).toLong()
    } else null
    val durationSoFar = if (durationTarget != null) {
        durationRecords.sumOf { it.value ?: 0L }
    } else null
    return DailyProgress(label, reached, fraction, hasMetric, durationSoFar, durationTarget)
}

/** Whole days since the latest activity on or before [date]; null when the intention has none yet. */
internal fun daysSinceActivity(date: LocalDate, sessions: List<ActivitySession>): Long? =
    sessions.flatMap { it.dailySeconds().keys }.filter { it <= date }.maxOrNull()
        ?.let { ChronoUnit.DAYS.between(it, date) }

/**
 * Today's row tells how long it has been since the user last came back, so they can decide whether to do it
 * today. It states elapsed time only: a gap never means the user forgot or failed.
 */
internal fun todayLabel(progress: DailyProgress, days: Long?): String {
    val since = when (days) {
        null -> "尚無活動紀錄"
        0L -> return progress.label
        1L -> "最近活動 昨天"
        else -> "最近活動 $days 天前"
    }
    return if (progress.hasMetric) "${progress.label} · $since" else since
}

/** Narrow-screen form of [todayLabel]: drops the "最近活動" prefix but keeps every fact. */
internal fun todayShortLabel(progress: DailyProgress, days: Long?): String {
    val since = when (days) {
        null -> "尚無紀錄"
        0L -> return progress.label
        1L -> "昨天"
        else -> "$days 天前"
    }
    return if (progress.hasMetric) "${progress.label} · $since" else since
}
