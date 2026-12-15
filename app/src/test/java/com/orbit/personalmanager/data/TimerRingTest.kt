package com.orbit.personalmanager.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimerRingTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val intention = Intention(7, "閱讀", 0)

    private fun snapshot(mode: TrackingMode, period: TrackingPeriod, target: String?) = DailySnapshot(
        7, today.toString(), "Asia/Taipei", mode, period, target, null, null, scheduled = true,
    )

    private fun session(id: String, date: LocalDate, seconds: Long?) = ActivitySession(
        id = id, intentionId = 7, title = "閱讀", localDate = date.toString(), zoneId = "Asia/Taipei",
        durationSeconds = seconds, createdAt = 0,
    )

    private fun item(progress: DailyProgress) = DailyItem(
        intention, Disposition.OPEN, progress.reached, progress.label, null, true, progress.fraction, false,
        durationSeconds = progress.durationSeconds, targetSeconds = progress.targetSeconds,
    )

    @Test
    fun durationExpectationCountsKnownTimeInThePeriodAndIgnoresUnknown() {
        val progress = dailyProgress(today, snapshot(TrackingMode.DURATION, TrackingPeriod.DAILY, "30"),
            listOf(session("a", today, 600), session("b", today, null), session("c", today.minusDays(1), 900)))

        assertEquals(600L, progress.durationSeconds)
        assertEquals(1800L, progress.targetSeconds)
        // 10 minutes recorded plus 5 minutes on the running timer, of 30.
        assertEquals(0.5f, timerRing(item(progress), null, 300)!!, 0.0001f)
        assertEquals(1f, timerRing(item(progress), null, 3_600)!!, 0.0001f)
    }

    @Test
    fun durationLabelShowsWholeMinutesRoundedDown() {
        val target = snapshot(TrackingMode.DURATION, TrackingPeriod.DAILY, "30")
        assertEquals("0 / 30 分", dailyProgress(today, target, listOf(session("a", today, 11))).label)
        assertEquals("1 / 30 分", dailyProgress(today, target, listOf(session("a", today, 119))).label)
        assertEquals("29 / 30 分", dailyProgress(today, target, listOf(session("a", today, 1_799))).label)
        assertEquals("30 / 30 分", dailyProgress(today, target, listOf(session("a", today, 1_800))).label)
        val total = snapshot(TrackingMode.DURATION, TrackingPeriod.TOTAL, null)
        assertEquals("累計 2 分", dailyProgress(today, total, listOf(session("a", today, 150))).label)
    }

    @Test
    fun countdownUsesThisSessionAndNoExpectationMeansNoProgress() {
        assertEquals(0.25f, timerRing(null, 1_200, 300)!!, 0.0001f)
        assertNull(timerRing(null, null, 300))
        val free = dailyProgress(today, snapshot(TrackingMode.FREE, TrackingPeriod.NONE, null), emptyList())
        assertNull(free.targetSeconds)
        assertNull(timerRing(item(free), null, 300))
    }

    @Test
    fun frequencyExpectationKeepsItsCurrentFraction() {
        val progress = dailyProgress(today, snapshot(TrackingMode.FREQUENCY, TrackingPeriod.WEEKLY, "4"),
            listOf(session("a", today, 600)))

        assertNull(progress.targetSeconds)
        assertEquals(0.25f, timerRing(item(progress), null, 9_999)!!, 0.0001f)
    }
}
