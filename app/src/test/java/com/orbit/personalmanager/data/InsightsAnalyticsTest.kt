package com.orbit.personalmanager.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsAnalyticsTest {
    private val today = LocalDate.of(2026, 12, 14)
    private val yesterday = today.minusDays(1)
    private val zone = ZoneId.of("Asia/Taipei")
    private val firstIntention = Intention(1, "盲打練習", 0)

    @Test
    fun calendarWindowsStartOnMondayAndTheFirstOfMonthOrYear() {
        // 2026-12-16 is a Wednesday.
        val wednesday = LocalDate.of(2026, 12, 16)
        assertEquals(InsightDates(wednesday, wednesday), insightWindow(InsightSpan.DAY, wednesday))
        assertEquals(InsightDates(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20)),
            insightWindow(InsightSpan.WEEK, wednesday))
        assertEquals(InsightDates(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
            insightWindow(InsightSpan.MONTH, wednesday))
        assertEquals(InsightDates(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)),
            insightWindow(InsightSpan.YEAR, wednesday))
        // Stepping back from a month end clamps to the shorter month instead of skipping it.
        assertEquals(InsightDates(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28)),
            insightWindow(InsightSpan.MONTH, shiftInsightAnchor(InsightSpan.MONTH, LocalDate.of(2027, 3, 31), -1)))
        assertEquals(LocalDate.of(2026, 12, 9), shiftInsightAnchor(InsightSpan.WEEK, wednesday, -1))
    }

    @Test
    fun spanBucketsUseDaysForAWeekAndMonthsForAYear() {
        val march = activity("timer", LocalDate.of(2026, 3, 10), 30 * 60L)
        val december = activity("log", today, null)
        val activities = insightActivities(listOf(march, december))

        val week = insightSpanBuckets(InsightSpan.WEEK, insightWindow(InsightSpan.WEEK, today), activities)
        assertEquals(7, week.size)
        assertEquals(today, week.first().dates.first)
        assertEquals(InsightTotals(null, count = 1, unknown = 1, recordedDays = 1), week.first().totals)

        val year = insightSpanBuckets(InsightSpan.YEAR, insightWindow(InsightSpan.YEAR, today), activities)
        assertEquals(12, year.size)
        assertEquals(InsightDates(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)), year[1].dates)
        assertEquals(1_800L, year[2].totals.seconds)
        // An unknown duration stays unknown; it is not counted as zero minutes.
        assertNull(year[11].totals.seconds)
        assertEquals(1, year[11].totals.unknown)
        assertTrue(insightSpanBuckets(InsightSpan.DAY, InsightDates(today, today), activities).isEmpty())
    }

    @Test
    fun midnightActivityContributesToBothDaysButCountsOnceForThePeriod() {
        val session = activity("timer", yesterday, 20 * 60L).copy(
            startMillis = at(yesterday, 23, 50),
            endMillis = at(today, 0, 10),
        )
        val activities = insightActivities(listOf(session))
        val dates = InsightDates(today.minusDays(6), today)
        val report = insightPeriod(dates, activities, listOf(firstIntention), emptyList())

        assertEquals(InsightTotals(1_200, count = 1, unknown = 0, recordedDays = 2), report.totals)
        assertEquals(listOf(600L, 600L), insightBuckets(dates, activities).takeLast(2).map { it.totals.seconds })
        assertEquals(600L, insightPeriod(InsightDates(today, today), activities, listOf(firstIntention),
            emptyList()).distribution.single().totals.seconds)
    }

    @Test
    fun unknownTimeStaysUnknownAndSharesNoBucketWithUnrecordedDays() {
        val unknown = activity("unknown", yesterday, null)
        val zero = activity("zero", today, 0)
        val activities = insightActivities(listOf(unknown, zero))
        val dates = InsightDates(today.minusDays(2), today)
        val report = insightPeriod(dates, activities, listOf(firstIntention), emptyList())

        assertEquals(InsightTotals(0, count = 2, unknown = 1, recordedDays = 2), report.totals)
        assertEquals(listOf(
            InsightTotals(null, count = 0, unknown = 0, recordedDays = 0),
            InsightTotals(null, count = 1, unknown = 1, recordedDays = 1),
            InsightTotals(0, count = 1, unknown = 0, recordedDays = 1),
        ), insightBuckets(dates, activities).map { it.totals })
    }

    @Test
    fun overlapIsFlaggedOnlyWhereExplicitIntervalsOverlap() {
        val first = activity("first", yesterday, 20 * 60L).copy(
            startMillis = at(yesterday, 23, 50),
            endMillis = at(today, 0, 10),
        )
        val second = activity("second", today, 20 * 60L).copy(
            startMillis = at(today, 0, 5),
            endMillis = at(today, 0, 25),
        )
        val dateOnly = activity("date-only", today, 600)
        val activities = insightActivities(listOf(first, second, dateOnly))
        val report = insightPeriod(InsightDates(yesterday, today), activities, listOf(firstIntention), emptyList())

        assertTrue(report.overlaps)
        assertEquals(3_000L, report.totals.seconds)
        assertFalse(insightPeriod(InsightDates(yesterday, yesterday), activities,
            listOf(firstIntention), emptyList()).overlaps)
        assertFalse(insightPeriod(InsightDates(today, today), insightActivities(listOf(first, dateOnly)),
            listOf(firstIntention), emptyList()).overlaps)
    }

    @Test
    fun skipsPreservePartialProgressAndHistoricalTargets() {
        val missingDate = today.minusDays(2)
        val snapshots = listOf(
            snapshot(missingDate, "60"),
            snapshot(yesterday, "60").copy(disposition = Disposition.SKIPPED, reason = "另有安排"),
            snapshot(today, "30"),
        )
        val activities = insightActivities(listOf(activity("partial", yesterday, 1_200), activity("reached", today, 1_800)))
        val days = insightPeriod(InsightDates(missingDate, today), activities, listOf(firstIntention), snapshots).daily
            .associateBy { it.date }

        assertEquals(InsightProgress.NO_RECORD, days.getValue(missingDate).progress)
        assertFalse(days.getValue(missingDate).hasActivity)
        val skipped = days.getValue(yesterday)
        assertEquals(InsightProgress.PARTIAL, skipped.progress)
        assertEquals(Disposition.SKIPPED, skipped.disposition)
        assertEquals("20 / 60 分", skipped.progressLabel)
        assertEquals("另有安排", skipped.reason)
        assertEquals(InsightProgress.REACHED, days.getValue(today).progress)
        assertEquals("30 / 30 分", days.getValue(today).progressLabel)
    }

    @Test
    fun distributionKeepsDistinctIntentionsAndUsesRecentActivityRatherThanEntryTime() {
        val sameName = firstIntention.copy(id = 2, status = IntentionStatus.ARCHIVED)
        val standalone = activity("standalone", today, 600).copy(intentionId = null)
        val renamed = activity("original-title", yesterday, 200).copy(title = "舊名稱", createdAt = 100)
        val new = activity("current-title", today, null)
        val archived = activity("archived", yesterday, 400).copy(intentionId = 2)
        val activities = insightActivities(listOf(standalone, renamed, new, archived))
        val distribution = insightPeriod(InsightDates(yesterday, today), activities,
            listOf(firstIntention, sameName), emptyList()).distribution

        assertEquals(listOf(null, 2L, 1L), distribution.map { it.intentionId })
        assertEquals(listOf(600L, 400L, 200L), distribution.map { it.totals.seconds })
        assertEquals(new.id, distribution.last().latest.id)
        assertEquals(today, distribution.last().latestDate)
        assertEquals(1, distribution.last().totals.unknown)
    }

    @Test
    fun allTimeStartsAtTheEarliestHistoryAndStopsAtToday() {
        val older = today.minusDays(45)
        val future = activity("future", today.plusDays(1), 600)
        val activities = insightActivities(listOf(future))
        val daily = listOf(snapshot(older, "30"))
        val dates = insightDates(today, null, activities, daily)
        val buckets = insightBuckets(dates, activities)

        assertEquals(older, dates.first)
        assertEquals(today, dates.last)
        assertEquals(7, buckets.size)
        assertEquals(older, buckets.first().dates.first)
        assertEquals(today, buckets.last().dates.last)
        assertEquals(0, buckets.sumOf { it.totals.count })
        assertNull(insightPeriod(dates, activities, listOf(firstIntention), daily).totals.seconds)
    }

    private fun activity(id: String, date: LocalDate, seconds: Long?) = ActivitySession(
        id = id,
        intentionId = firstIntention.id,
        title = firstIntention.title,
        localDate = date.toString(),
        zoneId = zone.id,
        durationSeconds = seconds,
        createdAt = 0,
    )

    private fun snapshot(date: LocalDate, target: String) = DailySnapshot(
        intentionId = firstIntention.id,
        localDate = date.toString(),
        zoneId = zone.id,
        trackingMode = TrackingMode.DURATION,
        trackingPeriod = TrackingPeriod.DAILY,
        trackingTarget = target,
        quantityUnit = null,
        quantityMode = null,
        scheduled = true,
    )

    private fun at(date: LocalDate, hour: Int, minute: Int): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
}
