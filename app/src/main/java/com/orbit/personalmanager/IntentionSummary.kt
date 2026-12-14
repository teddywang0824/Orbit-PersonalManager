package com.orbit.personalmanager

import com.orbit.personalmanager.data.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal data class IntentionSummary(
    val lastMillis: Long?,
    val lastLabel: String,
    val note: String?,
    val progress: String?,
    val schedule: String?,
    val mode: TrackingMode = TrackingMode.FREE,
    val fraction: Float? = null,
    val week: List<DayEffort> = emptyList(),
    val recordedToday: Boolean = false,
    val noteDate: String? = null,
)

internal data class DayEffort(
    val date: LocalDate,
    val seconds: Long?,
    val unknown: Int,
)

internal fun intentionSummaries(
    date: LocalDate,
    intentions: List<Intention>,
    versions: List<DailyPolicyVersion>,
    sessions: List<ActivitySession>,
): Map<Long, IntentionSummary> {
    val byId = sessions.groupBy { it.intentionId }
    val rules = versions.associateBy { it.intentionId }
    return intentions.associate { item ->
        val policy = rules[item.id]
        val records = byId[item.id].orEmpty()
        item.id to intentionSummary(date, item, policy, records)
    }
}

private fun intentionSummary(
    date: LocalDate,
    item: Intention,
    policy: DailyPolicyVersion?,
    records: List<ActivitySession>,
): IntentionSummary {
    // Backfilling or editing an old activity must never make it the most recent one.
    val past = records.filter { LocalDate.parse(it.localDate) <= date }
    val byOccurrence = compareBy(ActivitySession::occurredAtMillis,
        ActivitySession::createdAt, ActivitySession::id)
    val latest = past.maxWithOrNull(byOccurrence)
    // A stopwatch can be newer than the last note. Never infer an hour for a date-only entry.
    val annotated = past.asSequence().filter { it.note.isNotBlank() }.maxWithOrNull(byOccurrence)
    val lastDate = latest?.dailySeconds()?.keys?.lastOrNull { it <= date }
    val lastLabel = when (val age = lastDate?.let { ChronoUnit.DAYS.between(it, date) }) {
        null -> "尚無活動紀錄"
        0L -> "今天"
        1L -> "昨天"
        else -> "$age 天前"
    }
    val mode = policy?.trackingMode ?: TrackingMode.FREE
    // Project the effective rule without persisting a membership or generating a new daily item.
    val metric = if (mode.hasMeasure) {
        dailyProgress(date, newDailySnapshot(item.id, date, ZoneId.systemDefault(), policy, false), past)
    } else null
    val schedule = when (policy?.scheduleMode) {
        ScheduleMode.DAILY -> "每天"
        ScheduleMode.WEEKLY -> "每週" + "一二三四五六日".filterIndexed { index, _ ->
            policy.scheduleWeekdays and (1 shl index) != 0
        }.toList().joinToString("、")
        else -> null
    }
    val note = annotated?.note ?: latest?.let { session ->
        session.title.takeIf { it != item.title } ?: session.progress?.let { it + session.unit.orEmpty() }
    }
    return IntentionSummary(
        lastMillis = latest?.occurredAtMillis(),
        lastLabel = lastLabel,
        note = note,
        noteDate = annotated?.localDate,
        progress = metric?.takeIf { it.hasMetric }?.label,
        schedule = schedule,
        mode = mode,
        fraction = metric?.fraction,
        recordedToday = lastDate == date,
        week = if (mode == TrackingMode.DURATION) recentWeek(date, past) else emptyList(),
    )
}

internal fun recentWeek(today: LocalDate, sessions: List<ActivitySession>): List<DayEffort> {
    val byDay = sessions.flatMap { it.dailySeconds().entries }.groupBy({ it.key }, { it.value })
    return (6L downTo 0L).map { offset ->
        val day = today.minusDays(offset)
        val values = byDay[day].orEmpty()
        DayEffort(day, values.filterNotNull().takeIf { it.isNotEmpty() }?.sum(), values.count { it == null })
    }
}

/** One-off items (Completion tracking) can be checked off straight from a list; others complete via More. */
internal fun canCheckOff(item: Intention, oneOffIds: Set<Long>): Boolean =
    item.status == IntentionStatus.ACTIVE && item.id in oneOffIds
