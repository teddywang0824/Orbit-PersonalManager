package com.orbit.personalmanager

import com.orbit.personalmanager.data.logicalDate
import com.orbit.personalmanager.data.dayStartMillis
import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionStatus
import com.orbit.personalmanager.data.occurredAtMillis
import com.orbit.personalmanager.data.recordedIntervals
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.CancellationException

internal const val RECOMMENDATION_ALGORITHM_VERSION = "rules-v1"
private const val DEADLINE_WINDOW_DAYS = 14

/** Exposure penalty (ADR 0014, SPEC §6.2): days in the past week a card was shown with no interaction since. */
internal const val EXPOSURE_WINDOW_DAYS = 7L
internal const val EXPOSURE_PENALTY_PER_DAY = 0.02
internal const val EXPOSURE_PENALTY_MAX = 0.10

/**
 * Lowers the score of an item that keeps being suggested without the user doing anything with it, so other
 * items get a turn. Counts the past [EXPOSURE_WINDOW_DAYS] days, not today, so the order never moves while the
 * list is on screen. Any interaction ([lastInteraction]: an activity or a recommendation action) clears the
 * days up to and including it. 0.02 a day, at most 0.10.
 */
internal fun exposurePenalty(date: LocalDate, shownOn: Collection<LocalDate>, lastInteraction: LocalDate?): Double {
    val days = shownOn.asSequence().distinct().count { day ->
        day < date && day >= date.minusDays(EXPOSURE_WINDOW_DAYS) && (lastInteraction == null || day > lastInteraction)
    }
    return (days * EXPOSURE_PENALTY_PER_DAY).coerceAtMost(EXPOSURE_PENALTY_MAX)
}

internal enum class RecommendationSort { SMART, LONGEST_INACTIVE }

internal enum class RecommendationReason {
    NO_ACTIVITY_RECORD, ACTIVITY_TODAY, DAYS_SINCE_ACTIVITY, DEADLINE_SOON, DEADLINE_PASSED, PRIORITY,
}

internal data class RecommendationInput(
    val intention: Intention,
    val enabled: Boolean = true,
    val snoozedThrough: LocalDate? = null,
    val importance: Int? = null,
    val reviewIntervalDays: Int = 7,
    val deadline: LocalDate? = null,
    /** Local days a recommendation card for this item was on screen. */
    val shownOn: Set<LocalDate> = emptySet(),
    /** Local day of the latest recommendation action (review, start, log, add, snooze). */
    val lastFeedback: LocalDate? = null,
)

internal data class Recommendation(
    val intention: Intention,
    val latestActivity: ActivitySession?,
    val lastActivityDate: LocalDate?,
    val daysSinceReference: Long,
    val reasons: List<RecommendationReason>,
    val score: Double,
    val typicalDurationSeconds: Long?,
    /** Already subtracted from [score]; kept so tests and diagnostics can see it. */
    val exposurePenalty: Double = 0.0,
)

internal data class RecommendationRankCandidate(
    val intentionId: Long,
    val score: Double,
    val daysSinceReference: Long,
    val hasActivityRecord: Boolean,
    val typicalDurationSeconds: Long?,
)

/** Smart sort may accept a permutation of the eligible IDs. Candidates contain only ranking inputs. */
internal fun interface RecommendationRankProvider {
    fun rank(candidates: List<RecommendationRankCandidate>): List<Long>
}

private val LongestInactiveOrder = compareByDescending(Recommendation::daysSinceReference)
    .thenBy { it.intention.id }
private val SmartOrder = compareByDescending(Recommendation::score).then(LongestInactiveOrder)

internal fun recommend(
    date: LocalDate,
    zone: ZoneId,
    candidates: List<RecommendationInput>,
    sessions: List<ActivitySession>,
    todayMemberIds: Set<Long>,
    todaySkippedIds: Set<Long>,
    sort: RecommendationSort = RecommendationSort.SMART,
    availableMinutes: Int? = null,
    rankProvider: RecommendationRankProvider? = null,
): List<Recommendation> {
    val eligible = candidates.filter {
        it.intention.status == IntentionStatus.ACTIVE && it.enabled &&
            (it.snoozedThrough == null || it.snoozedThrough < date) &&
            it.intention.id !in todayMemberIds && it.intention.id !in todaySkippedIds
    }
    if (eligible.isEmpty()) return emptyList()

    val byIntention = sessions.groupBy(ActivitySession::intentionId)
    val availableSeconds = availableMinutes?.let { it.coerceAtLeast(0) * 60L }
    val recommendations = eligible.map { candidate ->
        candidate.evaluate(date, zone, byIntention[candidate.intention.id].orEmpty())
    }.filter { recommendation ->
        val typicalSeconds = recommendation.typicalDurationSeconds
        availableSeconds == null || typicalSeconds == null || typicalSeconds <= availableSeconds
    }

    return when (sort) {
        RecommendationSort.SMART -> recommendations.sortedWith(SmartOrder).reorder(rankProvider)
        RecommendationSort.LONGEST_INACTIVE -> recommendations.sortedWith(LongestInactiveOrder)
    }
}

private fun RecommendationInput.evaluate(
    date: LocalDate,
    zone: ZoneId,
    sessions: List<ActivitySession>,
): Recommendation {
    val occurrences = sessions.mapNotNull { it.occurrenceThrough(date) }
    val latest = occurrences.maxWithOrNull(OccurrenceOrder)
    val reference = latest?.date ?: logicalDate(intention.createdAtMillis, zone)
    val daysSinceReference = ChronoUnit.DAYS.between(reference, date).coerceAtLeast(0L)
    val daysToDeadline = deadline?.let { ChronoUnit.DAYS.between(date, it) }
    val staleness = (daysSinceReference.toDouble() / reviewIntervalDays.coerceAtLeast(1)).coerceAtMost(1.0)
    val importanceWeight = importance?.let { (it.coerceIn(1, 5) - 1) / 4.0 } ?: 0.5
    val urgency = daysToDeadline?.let { (1 - it.toDouble() / DEADLINE_WINDOW_DAYS).coerceIn(0.0, 1.0) } ?: 0.0
    val reasons = buildList {
        if (daysToDeadline != null && daysToDeadline < 0) add(RecommendationReason.DEADLINE_PASSED)
        else if (urgency > 0.0) add(RecommendationReason.DEADLINE_SOON)
        add(when {
            latest == null -> RecommendationReason.NO_ACTIVITY_RECORD
            daysSinceReference == 0L -> RecommendationReason.ACTIVITY_TODAY
            else -> RecommendationReason.DAYS_SINCE_ACTIVITY
        })
        if (importanceWeight > 0.5) add(RecommendationReason.PRIORITY)
    }
    val lastInteraction = listOfNotNull(latest?.date, lastFeedback).maxOrNull()
    val penalty = exposurePenalty(date, shownOn, lastInteraction)
    return Recommendation(
        intention = intention,
        latestActivity = latest?.session,
        lastActivityDate = latest?.date,
        daysSinceReference = daysSinceReference,
        reasons = reasons,
        score = (0.50 * staleness + 0.30 * importanceWeight + 0.20 * urgency - penalty).coerceAtLeast(0.0),
        typicalDurationSeconds = occurrences.mapNotNull { it.session.durationSeconds }.durationMedian(),
        exposurePenalty = penalty,
    )
}

private data class ActivityOccurrence(val session: ActivitySession, val date: LocalDate)

private val OccurrenceOrder = compareBy(ActivityOccurrence::date)
    .thenBy { it.session.occurredAtMillis() }
    .thenBy { it.session.createdAt }
    .thenBy { it.session.id }

private fun ActivitySession.occurrenceThrough(date: LocalDate): ActivityOccurrence? {
    val recordedDate = LocalDate.parse(localDate)
    if (recordedDate > date) return null
    val intervals = recordedIntervals()
    if (intervals.isEmpty()) return ActivityOccurrence(this, recordedDate)

    val recordedZone = ZoneId.of(zoneId)
    val dayEnd = date.plusDays(1).dayStartMillis(recordedZone)
    val lastMillis = intervals.asSequence().filter { (start, _) -> start < dayEnd }
        .maxOfOrNull { (_, end) -> minOf(end, dayEnd) - 1 } ?: return null
    val lastDate = logicalDate(lastMillis, recordedZone)
    return ActivityOccurrence(this, lastDate)
}

private fun List<Long>.durationMedian(): Long? {
    if (isEmpty()) return null
    val values = sorted()
    val upper = values[values.size / 2]
    if (values.size % 2 != 0) return upper
    val lower = values[values.size / 2 - 1]
    val distance = upper - lower
    // Round a half second upward without adding two potentially large durations.
    return lower + distance / 2 + distance % 2
}

private fun List<Recommendation>.reorder(provider: RecommendationRankProvider?): List<Recommendation> {
    if (provider == null || isEmpty()) return this
    val byId = associateBy { it.intention.id }
    val order = try {
        provider.rank(map {
            RecommendationRankCandidate(it.intention.id, it.score, it.daysSinceReference,
                it.lastActivityDate != null, it.typicalDurationSeconds)
        }).toList()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        return this
    }
    if (order.size != size || order.toSet() != byId.keys) return this
    return order.map(byId::getValue)
}
