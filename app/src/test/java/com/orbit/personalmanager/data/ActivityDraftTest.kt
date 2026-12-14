package com.orbit.personalmanager.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityDraftTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val draft = ActivityDraft(intentionId = 7, title = " 閱讀 ", date = "2026-12-13")
    private val metric = ActivityMetric("頁", QuantityMode.ABSOLUTE)

    @Test
    fun progressCanBeLoggedWithoutDuration() {
        val activity = prepare(draft.copy(progress = "95"), metric = metric).session!!

        assertEquals("閱讀", activity.title)
        assertEquals("95", activity.progress)
        assertEquals("頁", activity.unit)
        assertEquals(QuantityMode.ABSOLUTE, activity.quantityMode)
        assertNull(activity.durationSeconds)
        assertEquals(mapOf(LocalDate.of(2026, 12, 13) to null), activity.dailySeconds())
    }

    @Test
    fun todayRowsSayHowLongSinceTheLastActivity() {
        val today = LocalDate.of(2026, 12, 14)
        fun session(date: LocalDate) = ActivitySession(
            id = date.toString(), intentionId = 7, title = "閱讀", localDate = date.toString(),
            zoneId = zone.id, durationSeconds = 600, createdAt = 0,
        )
        val free = dailyProgress(today, null, emptyList())

        assertEquals(3L, daysSinceActivity(today, listOf(session(today.minusDays(3)), session(today.minusDays(9)))))
        assertNull(daysSinceActivity(today, listOf(session(today.plusDays(1)))))
        assertEquals("尚無活動紀錄", todayLabel(free, null))
        assertEquals("最近活動 昨天", todayLabel(free, 1))
        assertEquals("最近活動 3 天前", todayLabel(free, 3))
        assertEquals(free.label, todayLabel(free, 0))
        val timed = DailyProgress("0 / 60 分", false, 0f, true)
        assertEquals("0 / 60 分 · 最近活動 3 天前", todayLabel(timed, 3))
        assertEquals("0 / 60 分", todayLabel(timed, 0))
    }

    @Test
    fun freeTrackingLabelSpeaksOnlyAboutTheDay() {
        val today = LocalDate.of(2026, 12, 14)
        fun session(date: LocalDate) = ActivitySession(
            id = date.toString(), intentionId = 7, title = "閱讀", localDate = date.toString(),
            zoneId = zone.id, durationSeconds = 600, createdAt = 0,
        )

        val earlierOnly = dailyProgress(today, null, listOf(session(today.minusDays(1))))
        val alsoToday = dailyProgress(today, null, listOf(session(today.minusDays(1)), session(today)))

        assertEquals("今天尚無活動", earlierOnly.label)
        assertEquals("今天已記錄活動", alsoToday.label)
        assertFalse(earlierOnly.hasMetric)
    }

    @Test
    fun zeroDurationIsDistinctFromUnknownForGeneralActivity() {
        val general = draft.copy(intentionId = null, duration = "0")
        val activity = prepare(general).session!!

        assertNull(activity.intentionId)
        assertEquals(0L, activity.durationSeconds)
        assertNull(activity.progress)
    }

    @Test
    fun updatingProgressRetainsTheHistoricalMetricAndTimingSegments() {
        val start = Instant.parse("2026-12-13T05:00:00Z").toEpochMilli()
        val end = start + 60_000
        val earlier = prepare(draft.copy(progress = "95", duration = "1"), metric = metric).session!!
            .copy(source = "TIMER", startMillis = start, endMillis = end, segments = "$start:$end")
        val changedPolicy = PolicyEntity(
            intentionId = 7, trackingMode = TrackingMode.QUANTITY,
            quantityUnit = "章", quantityMode = QuantityMode.DELTA,
        )
        val resolved = activityMetric(earlier.intentionId, earlier, changedPolicy)
        val edited = prepare(ActivityDraft.from(earlier).copy(progress = "88"), earlier, resolved).session!!

        assertEquals(earlier.copy(progress = "88"), edited)
    }

    @Test
    fun overlapUsesActualIntervalsAndExcludesCurrentRecord() {
        val a = prepare(draft.copy(start = "12:00", end = "12:30"), id = "a").session!!
        val sameTime = prepare(draft.copy(start = "12:10", end = "12:20"), id = "b").session!!
        val adjacent = prepare(draft.copy(start = "12:30", end = "12:35"), id = "c").session!!
        val durationOnly = prepare(draft.copy(duration = "30"), id = "d").session!!

        assertTrue(a.overlapsAny(listOf(sameTime)))
        assertFalse(a.overlapsAny(listOf(a, adjacent, durationOnly)))
        assertTrue(activitiesOverlapOn(LocalDate.parse(a.localDate), listOf(a, sameTime)))
        assertFalse(activitiesOverlapOn(LocalDate.parse(a.localDate).plusDays(1), listOf(a, sameTime)))
    }

    @Test
    fun overnightIntervalAllocatesEachDayUsingTheRecordTimeZone() {
        val overnight = draft.copy(start = "23:50", end = "00:10")
        val activity = prepare(overnight).session!!

        assertTrue(activityEndsNextDay(overnight))
        assertEquals(1_200L, activity.durationSeconds)
        assertEquals(
            mapOf(LocalDate.of(2026, 12, 13) to 600L, LocalDate.of(2026, 12, 14) to 600L),
            activity.dailySeconds(),
        )
    }

    @Test
    fun incompleteAndInconsistentTimingRequireCorrectionBeforeSaving() {
        assertEquals(ActivityInputIssue.TIMES, prepare(draft.copy(start = "12:00")).issue)
        assertEquals(
            ActivityInputIssue.DURATION_MISMATCH,
            prepare(draft.copy(start = "12:00", end = "12:30", duration = "25")).issue,
        )
        assertEquals(ActivityInputIssue.DURATION, prepare(draft.copy(duration = "25:61")).issue)
        assertEquals(ActivityInputIssue.DATE, prepare(draft.copy(date = "2026-02-30")).issue)
        assertEquals(ActivityInputIssue.PROGRESS, prepare(draft.copy(progress = "8")).issue)
    }

    private fun prepare(
        draft: ActivityDraft,
        original: ActivitySession? = null,
        metric: ActivityMetric? = null,
        id: String = "sample",
    ) = prepareActivity(draft, original, metric, zone, id, createdAt = 1)
}
