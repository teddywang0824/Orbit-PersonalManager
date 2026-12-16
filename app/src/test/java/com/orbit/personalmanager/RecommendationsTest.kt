package com.orbit.personalmanager

import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionStatus
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationsTest {
    private val date = LocalDate.of(2026, 12, 13)
    private val zone = ZoneId.of("Asia/Taipei")

    @Test fun latestRecordedActivityUsesActualDateAndKeepsFirstTimeIntentionsEligible() {
        val book = candidate(1L)
        val untried = candidate(2L, date.minusDays(2))
        val latest = activity("latest", book, date.minusDays(7)).copy(progress = "95", unit = "頁", note = "第三章")
        val backfill = latest.copy(id = "backfill", localDate = date.minusDays(10).toString(), createdAt = 99)
        val future = latest.copy(id = "future", localDate = date.plusDays(1).toString())
        val unrelated = latest.copy(id = "general", intentionId = null, localDate = date.toString())

        val recommendations = results(listOf(book, untried), listOf(latest, backfill, future, unrelated))
        val result = recommendations.first()
        assertEquals(latest, result.latestActivity)
        assertEquals(date.minusDays(7), result.lastActivityDate)
        assertEquals(7L, result.daysSinceReference)
        assertEquals(listOf(RecommendationReason.DAYS_SINCE_ACTIVITY), result.reasons)
        assertNull(result.latestActivity?.durationSeconds)

        val newResult = recommendations.last()
        assertEquals(untried.intention.id, newResult.intention.id)
        assertNull(newResult.latestActivity)
        assertNull(newResult.lastActivityDate)
        assertEquals(2L, newResult.daysSinceReference)
        assertEquals(listOf(RecommendationReason.NO_ACTIVITY_RECORD), newResult.reasons)
    }

    @Test fun exclusionsRespectBothTodayMembershipAndSkipAndIncludeSnoozeEndDate() {
        val active = candidate(1L)
        val paused = candidate(2L, status = IntentionStatus.PAUSED)
        val complete = candidate(3L, status = IntentionStatus.COMPLETED)
        val archived = candidate(4L, status = IntentionStatus.ARCHIVED)
        val disabled = candidate(5L).copy(enabled = false)
        val snoozed = candidate(6L).copy(snoozedThrough = date)
        val expiredSnooze = candidate(7L).copy(snoozedThrough = date.minusDays(1))
        val member = candidate(8L)
        val skipped = candidate(9L)
        val candidates = listOf(active, paused, complete, archived, disabled, snoozed, expiredSnooze, member, skipped)

        assertEquals(listOf(1L, 7L), results(candidates, members = setOf(8L), skipped = setOf(9L)).ids())
        assertEquals(listOf(1L, 6L, 7L, 8L, 9L), results(candidates, today = date.plusDays(1)).ids())
    }

    @Test fun weightedScoreUsesImportanceAndOnlyTreatsAnExplicitDeadlineAsUrgent() {
        val old = candidate(1L, date.minusDays(20)).copy(importance = 1)
        val nextWeek = candidate(2L, date.minusDays(3)).copy(importance = 5, deadline = date.plusDays(7))
        val overdue = candidate(3L, date).copy(deadline = date.minusDays(1))
        val outsideWindow = candidate(4L, date).copy(deadline = date.plusDays(14))
        val candidates = listOf(outsideWindow, overdue, nextWeek, old)

        val smart = results(candidates)
        assertEquals(listOf(2L, 1L, 3L, 4L), smart.ids())
        assertEquals(0.50 * (3.0 / 7) + 0.30 + 0.10, smart[0].score, 1e-12)
        assertEquals(0.50, smart[1].score, 1e-12)
        assertEquals(0.35, smart[2].score, 1e-12)
        assertEquals(0.15, smart[3].score, 1e-12)
        assertTrue(RecommendationReason.DEADLINE_SOON in smart[0].reasons)
        assertTrue(RecommendationReason.PRIORITY in smart[0].reasons)
        assertTrue(RecommendationReason.DEADLINE_PASSED in smart[2].reasons)
        assertEquals(listOf(RecommendationReason.NO_ACTIVITY_RECORD), smart[3].reasons)
        assertEquals(listOf(1L, 2L, 3L, 4L), results(candidates, sort = RecommendationSort.LONGEST_INACTIVE).ids())
    }

    @Test fun fixedIdsBreakTiesAfterInactivityDays() {
        val recent = candidate(1L, date.minusDays(7))
        val older = candidate(2L, date.minusDays(20))
        val alsoOlder = candidate(3L, date.minusDays(20))
        val candidates = listOf(recent, alsoOlder, older)

        assertEquals(listOf(2L, 3L, 1L), results(candidates).ids())
        assertEquals(results(candidates), results(candidates.reversed()))
    }

    @Test fun sameTimeActivityTiesUseCreatedAtThenActivityId() {
        val book = candidate(1L)
        val first = activity("z", book, date).copy(createdAt = 1L)
        val second = first.copy(id = "a", createdAt = 2L)
        val last = second.copy(id = "b")

        assertEquals(last, results(listOf(book), listOf(last, first, second)).single().latestActivity)
    }

    @Test fun crossMidnightUsesLastActualIntervalAndReevaluatesAfterDeletion() {
        val book = candidate(1L)
        val midnight = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val past = activity("past", book, date.minusDays(1))
        val stoppedAfterMidnight = past.copy(
            id = "paused",
            startMillis = midnight - 60_000,
            endMillis = midnight + 60_000,
            segments = "${midnight - 60_000}:$midnight",
            durationSeconds = 60,
        )
        val overnight = stoppedAfterMidnight.copy(
            id = "continued",
            segments = "${midnight - 60_000}:${midnight + 60_000}",
            durationSeconds = 120,
        )

        val current = results(listOf(book), listOf(past, stoppedAfterMidnight, overnight)).single()
        assertEquals(overnight, current.latestActivity)
        assertEquals(date, current.lastActivityDate)
        assertEquals(listOf(RecommendationReason.ACTIVITY_TODAY), current.reasons)
        val afterDelete = results(listOf(book), listOf(past, stoppedAfterMidnight)).single()
        assertEquals(stoppedAfterMidnight, afterDelete.latestActivity)
        assertEquals(date.minusDays(1), afterDelete.lastActivityDate)
    }

    @Test fun timeFilterUsesMedianOfKnownDurationsAndKeepsUnknownCandidates() {
        val fortyFiveMinutes = candidate(1L)
        val fifteenMinutes = candidate(2L)
        val unknown = candidate(3L)
        val noActivity = candidate(4L)
        val candidates = listOf(fortyFiveMinutes, fifteenMinutes, unknown, noActivity)
        val sessions = listOf(
            activity("long1", fortyFiveMinutes, date, 1_800),
            activity("long2", fortyFiveMinutes, date, 3_600),
            activity("fit1", fifteenMinutes, date, 600),
            activity("fit2", fifteenMinutes, date, 900),
            activity("fit3", fifteenMinutes, date, 3_600),
            activity("unknownDuration", fifteenMinutes, date),
            activity("unknownCandidate", unknown, date),
        )

        val estimates = results(candidates, sessions).associate { it.intention.id to it.typicalDurationSeconds }
        assertEquals(mapOf(1L to 2_700L, 2L to 900L, 3L to null, 4L to null), estimates)
        assertEquals(listOf(2L, 3L, 4L), results(candidates, sessions, availableMinutes = 15).ids())
    }

    @Test fun providerSeesOnlyEligibleIdsAndInvalidResponsesUseLocalRanking() {
        val first = candidate(1L)
        val second = candidate(2L)
        val policyExcluded = candidate(3L).copy(enabled = false)
        val timeExcluded = candidate(4L)
        val candidates = listOf(first, second, policyExcluded, timeExcluded)
        val sessions = listOf(activity("long", timeExcluded, date, 1_200))
        val baseline = results(candidates, sessions, availableMinutes = 15)
        var seen = emptyList<Long>()
        val reverse = RecommendationRankProvider { input ->
            seen = input.map { it.intentionId }
            seen.reversed()
        }

        assertEquals(baseline.reversed(), results(candidates, sessions, availableMinutes = 15, provider = reverse))
        assertEquals(listOf(1L, 2L), seen)
        for (invalid in listOf(listOf(2L, 3L), listOf(2L, 4L), listOf(2L, 2L), listOf(2L))) {
            assertEquals(baseline, results(candidates, sessions, availableMinutes = 15, provider = { invalid }))
        }
        val unavailable = RecommendationRankProvider { error("Ranking provider unavailable") }
        assertEquals(baseline, results(candidates, sessions, availableMinutes = 15, provider = unavailable))

        var called = false
        results(candidates, sessions, sort = RecommendationSort.LONGEST_INACTIVE, provider = {
            called = true
            emptyList()
        })
        assertFalse(called)
    }

    @Test fun exposurePenaltyCountsPastWeekDaysWithoutInteractionAndIsCapped() {
        val days = (1L..9L).map { date.minusDays(it) }.toSet()
        // Today and anything older than a week never count; five or more days reach the 0.10 cap.
        assertEquals(0.0, exposurePenalty(date, setOf(date), null), 1e-12)
        assertEquals(0.0, exposurePenalty(date, setOf(date.minusDays(8)), null), 1e-12)
        assertEquals(0.02, exposurePenalty(date, setOf(date.minusDays(7)), null), 1e-12)
        assertEquals(0.06, exposurePenalty(date, setOf(date.minusDays(1), date.minusDays(2), date.minusDays(3)), null), 1e-12)
        assertEquals(0.10, exposurePenalty(date, days, null), 1e-12)
        // An interaction clears the days up to and including it.
        assertEquals(0.04, exposurePenalty(date, days, date.minusDays(3)), 1e-12)
        assertEquals(0.0, exposurePenalty(date, days, date.minusDays(1)), 1e-12)
    }

    @Test fun repeatedlyShownItemGivesWayUntilTheUserInteracts() {
        val shown = (1L..5L).map { date.minusDays(it) }.toSet()
        // Equal items: the one shown all week with nothing done drops below the other.
        val ignored = candidate(1L, date.minusDays(3)).copy(shownOn = shown)
        val other = candidate(2L, date.minusDays(3))
        val ranked = results(listOf(ignored, other))
        assertEquals(listOf(2L, 1L), ranked.ids())
        assertEquals(0.10, ranked[1].exposurePenalty, 1e-12)
        assertEquals(ranked[0].score - 0.10, ranked[1].score, 1e-12)
        // Reviewing it yesterday, or an activity yesterday, resets the penalty.
        assertEquals(0.0, results(listOf(ignored.copy(lastFeedback = date.minusDays(1)))).single().exposurePenalty, 1e-12)
        val active = results(listOf(ignored), listOf(activity("a", ignored, date.minusDays(1)))).single()
        assertEquals(0.0, active.exposurePenalty, 1e-12)
        // The penalty never pushes a score below zero and does not change the longest-inactive order.
        assertTrue(results(listOf(candidate(3L).copy(shownOn = shown, importance = 1))).single().score >= 0.0)
        assertEquals(listOf(1L, 2L), results(listOf(ignored, other), sort = RecommendationSort.LONGEST_INACTIVE).ids())
    }

    private fun candidate(
        id: Long,
        created: LocalDate = date,
        status: IntentionStatus = IntentionStatus.ACTIVE,
    ) = RecommendationInput(Intention(id, "Intention", created.atStartOfDay(zone).toInstant().toEpochMilli(), status))

    private fun activity(id: String, candidate: RecommendationInput, day: LocalDate, seconds: Long? = null) =
        ActivitySession(id, candidate.intention.id, "Activity", day.toString(), zone.id, seconds, createdAt = 0)

    private fun results(
        candidates: List<RecommendationInput>,
        sessions: List<ActivitySession> = emptyList(),
        today: LocalDate = date,
        members: Set<Long> = emptySet(),
        skipped: Set<Long> = emptySet(),
        sort: RecommendationSort = RecommendationSort.SMART,
        availableMinutes: Int? = null,
        provider: RecommendationRankProvider? = null,
    ) = recommend(today, zone, candidates, sessions, members, skipped, sort, availableMinutes, provider)

    private fun List<Recommendation>.ids() = map { it.intention.id }
}
