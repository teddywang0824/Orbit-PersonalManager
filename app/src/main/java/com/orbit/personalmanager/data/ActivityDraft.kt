package com.orbit.personalmanager.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

internal data class ActivityDraft(
    val intentionId: Long?,
    val title: String,
    val date: String,
    val duration: String = "",
    val start: String = "",
    val end: String = "",
    val progress: String = "",
    val note: String = "",
) {
    companion object {
        fun from(session: ActivitySession): ActivityDraft {
            val zone = ZoneId.of(session.zoneId)
            fun clockText(millis: Long?) = millis?.let {
                Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toString()
            }.orEmpty()
            return ActivityDraft(
                intentionId = session.intentionId,
                title = session.title,
                date = session.localDate,
                duration = session.durationSeconds?.let {
                    if (it % 60 == 0L) (it / 60).toString() else "${it / 60}:${(it % 60).toString().padStart(2, '0')}"
                }.orEmpty(),
                start = clockText(session.startMillis),
                end = clockText(session.endMillis),
                progress = session.progress.orEmpty(),
                note = session.note,
            )
        }
    }
}

internal data class ActivityMetric(val unit: String, val mode: QuantityMode)

internal fun activityMetric(intentionId: Long?, original: ActivitySession?, policy: PolicyEntity?): ActivityMetric? {
    if (intentionId == null) return null
    if (original != null && original.intentionId == intentionId && original.unit != null && original.quantityMode != null) {
        return ActivityMetric(original.unit, original.quantityMode)
    }
    if (policy == null || policy.intentionId != intentionId || policy.trackingMode != TrackingMode.QUANTITY) return null
    return ActivityMetric(policy.quantityUnit ?: return null, policy.quantityMode ?: return null)
}

internal enum class ActivityInputIssue { TITLE, DATE, DURATION, TIMES, DURATION_MISMATCH, PROGRESS }

internal data class ActivityPreparation(val session: ActivitySession?, val issue: ActivityInputIssue? = null)

private val ActivityNumber = Regex("[0-9]+(?:\\.[0-9]+)?")
private val ActivityDuration = Regex("([0-9]+)(?::([0-5][0-9]))?")

internal fun activityDate(text: String): LocalDate? = try {
    LocalDate.parse(text.trim()).takeIf { it.year in 1..9999 }
} catch (_: DateTimeParseException) {
    null
}

internal fun prepareActivity(
    draft: ActivityDraft,
    original: ActivitySession?,
    metric: ActivityMetric?,
    zone: ZoneId,
    id: String,
    createdAt: Long,
): ActivityPreparation {
    val title = draft.title.trim()
    if (title.isEmpty()) return ActivityPreparation(null, ActivityInputIssue.TITLE)
    val date = activityDate(draft.date) ?: return ActivityPreparation(null, ActivityInputIssue.DATE)
    val progress = draft.progress.trim().ifEmpty { null }
    if (progress != null && (metric == null || !ActivityNumber.matches(progress))) {
        return ActivityPreparation(null, ActivityInputIssue.PROGRESS)
    }

    val previous = original?.let { ActivityDraft.from(it) }
    val keepTiming = previous != null && date.toString() == previous.date &&
        draft.start.trim() == previous.start && draft.end.trim() == previous.end &&
        draft.duration.trim() == previous.duration
    val storedZone = original?.zoneId?.let(ZoneId::of) ?: zone
    var start = original?.startMillis
    var end = original?.endMillis
    var duration = original?.durationSeconds
    if (!keepTiming) {
        val durationText = draft.duration.trim()
        duration = durationText.takeIf { it.isNotEmpty() }?.let { text ->
            activityDurationSeconds(text) ?: return ActivityPreparation(null, ActivityInputIssue.DURATION)
        }
        if (draft.start.isBlank() && draft.end.isBlank()) {
            start = null
            end = null
        } else {
            val startTime = activityTime(draft.start) ?: return ActivityPreparation(null, ActivityInputIssue.TIMES)
            val endTime = activityTime(draft.end) ?: return ActivityPreparation(null, ActivityInputIssue.TIMES)
            // Times before the day start belong to the night after the chosen date.
            val startDate = date.calendarDateOf(startTime)
            val endDate = if (endTime < startTime) startDate.plusDays(1) else startDate
            start = activityMillis(startDate, startTime, storedZone)
                ?: return ActivityPreparation(null, ActivityInputIssue.TIMES)
            end = activityMillis(endDate, endTime, storedZone)
                ?: return ActivityPreparation(null, ActivityInputIssue.TIMES)
            val elapsed = (end - start) / 1_000
            if (duration != null && duration != elapsed) {
                return ActivityPreparation(null, ActivityInputIssue.DURATION_MISMATCH)
            }
            duration = elapsed
        }
    }
    return ActivityPreparation(ActivitySession(
        id = original?.id ?: id,
        intentionId = draft.intentionId,
        title = title,
        localDate = date.toString(),
        zoneId = storedZone.id,
        durationSeconds = duration,
        startMillis = start,
        endMillis = end,
        segments = if (keepTiming) original?.segments.orEmpty() else "",
        progress = progress,
        unit = metric?.unit?.takeIf { progress != null },
        quantityMode = metric?.mode?.takeIf { progress != null },
        note = draft.note.trim(),
        source = original?.source ?: "MANUAL",
        createdAt = original?.createdAt ?: createdAt,
    ))
}

internal fun activityEndsNextDay(draft: ActivityDraft): Boolean {
    val start = activityTime(draft.start) ?: return false
    val end = activityTime(draft.end) ?: return false
    return end < start
}

internal fun ActivitySession.overlapsAny(others: List<ActivitySession>): Boolean {
    val intervals = recordedIntervals()
    return intervals.isNotEmpty() && others.any { other ->
        other.id != id && other.recordedIntervals().any { (otherStart, otherEnd) ->
            intervals.any { (start, end) -> start < otherEnd && otherStart < end }
        }
    }
}

internal fun activitiesOverlapOn(date: LocalDate, sessions: List<ActivitySession>): Boolean {
    if (sessions.size < 2) return false
    val intervals = sessions.flatMap { session ->
        val zone = ZoneId.of(session.zoneId)
        val dayStart = date.dayStartMillis(zone)
        val dayEnd = date.plusDays(1).dayStartMillis(zone)
        session.recordedIntervals().mapNotNull { (start, end) ->
            val clippedStart = maxOf(start, dayStart)
            val clippedEnd = minOf(end, dayEnd)
            if (clippedStart < clippedEnd) ActivityInterval(session.id, clippedStart, clippedEnd) else null
        }
    }.sortedBy { it.start }
    var latest: ActivityInterval? = null
    for (interval in intervals) {
        if (latest == null) {
            latest = interval
            continue
        }
        if (latest.id != interval.id && latest.end > interval.start) return true
        if (interval.end > latest.end) latest = interval
    }
    return false
}

private data class ActivityInterval(val id: String, val start: Long, val end: Long)

private fun activityDurationSeconds(text: String): Long? {
    val fields = ActivityDuration.matchEntire(text)?.groupValues ?: return null
    val minutes = fields[1].toLongOrNull() ?: return null
    val seconds = fields[2].toLongOrNull() ?: 0L
    return if (minutes <= (Long.MAX_VALUE - seconds) / 60) minutes * 60 + seconds else null
}

/** Which timing field the user just changed, so the other two can follow it. */
internal enum class TimingField { START, END, DURATION }

/** Duration text as the form writes it: whole minutes, or "m:ss" when there are leftover seconds. */
internal fun draftDurationText(seconds: Long): String =
    if (seconds % 60 == 0L) (seconds / 60).toString() else "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

/**
 * Fills in the third timing field from the two the user gave: start and end give the duration (an end
 * before the start is the next day); start and duration give the end; end and duration give an empty
 * start. Nothing is filled from a field that does not parse, and a blank field is never overwritten
 * by a guess: an unknown duration stays unknown (null, not zero).
 */
internal fun ActivityDraft.deriveTiming(changed: TimingField): ActivityDraft {
    val start = activityTime(this.start)
    val end = activityTime(this.end)
    val seconds = duration.trim().takeIf { it.isNotEmpty() }?.let(::activityDurationSeconds)
    // Seconds stay when a duration has them, so the derived end never disagrees with the duration on save.
    fun clock(time: LocalTime) = time.withNano(0).toString()
    return when (changed) {
        TimingField.START, TimingField.END -> when {
            start != null && end != null -> {
                val elapsed = java.time.Duration.between(start, end).seconds.let { if (it < 0) it + 86_400 else it }
                copy(duration = draftDurationText(elapsed))
            }
            changed == TimingField.START && start != null && seconds != null && this.end.isBlank() ->
                copy(end = clock(start.plusSeconds(seconds)))
            changed == TimingField.END && end != null && seconds != null && this.start.isBlank() ->
                copy(start = clock(end.minusSeconds(seconds)))
            else -> this
        }
        TimingField.DURATION -> when {
            seconds == null || seconds >= 86_400 -> this
            start != null -> copy(end = clock(start.plusSeconds(seconds)))
            end != null -> copy(start = clock(end.minusSeconds(seconds)))
            else -> this
        }
    }
}

internal fun activityTime(text: String): LocalTime? = try {
    LocalTime.parse(text.trim())
} catch (_: DateTimeParseException) {
    null
}

private fun activityMillis(date: LocalDate, time: LocalTime, zone: ZoneId): Long? {
    val value = date.atTime(time)
    // Gaps do not have a real local instant. On a repeated hour, prefer its earlier offset.
    return zone.rules.getValidOffsets(value).firstOrNull()?.let { value.toInstant(it).toEpochMilli() }
}
