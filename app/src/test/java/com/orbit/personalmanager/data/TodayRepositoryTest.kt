package com.orbit.personalmanager.data

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayRepositoryTest {
    private val monday = LocalDate.parse("2026-12-14")
    private val zone = ZoneId.of("Asia/Taipei")
    private val intention = Intention(id = 1, title = "TypingClub", createdAtMillis = 0)
    private val policy = PolicyEntity(
        intentionId = intention.id,
        trackingMode = TrackingMode.DURATION,
        trackingPeriod = TrackingPeriod.DAILY,
        trackingTarget = "60",
        scheduleMode = ScheduleMode.DAILY,
    )

    @Test
    fun dateTracksTimeZoneChangeAndNextRefreshTracksDaylightSaving() {
        val clock = Clock.fixed(Instant.parse("2026-12-11T16:15:00Z"), ZoneOffset.UTC)
        var currentZone: ZoneId = ZoneOffset.UTC
        val calendar = DailyCalendar(clock) { currentZone }
        assertEquals(LocalDate.parse("2026-12-11"), calendar.date())
        currentZone = zone
        assertEquals(LocalDate.parse("2026-12-12"), calendar.date())

        val beforeTransition = Clock.fixed(Instant.parse("2026-03-08T05:30:00Z"), ZoneOffset.UTC)
        val daylightSaving = DailyCalendar(beforeTransition) { ZoneId.of("America/New_York") }
        assertEquals(Instant.parse("2026-03-09T04:00:00Z").toEpochMilli(), daylightSaving.nextDayStartMillis())
    }

    @Test
    fun skipRetainsProgressRestoreReopensAndTomorrowStartsFresh() {
        val snapshot = newDailySnapshot(intention.id, monday, zone, policy.dailyVersion(monday), true)
        val recorded = listOf(activity("a", 25 * 60))
        val skipped = snapshot.copy(disposition = Disposition.SKIPPED, reason = "有事")
        val history = project(monday, skipped, recorded)
        assertEquals("25 / 60 分", history.progressLabel)
        assertEquals("有事", history.reason)
        assertEquals(Disposition.SKIPPED, history.disposition)
        assertTrue(history.reminderSuppressed)

        val restored = project(monday, snapshot, recorded)
        assertEquals("25 / 60 分", restored.progressLabel)
        assertEquals(Disposition.OPEN, restored.disposition)
        assertFalse(restored.reminderSuppressed)
        assertTrue(canDecide(Disposition.SKIPPED, Disposition.OPEN))
        assertFalse(canDecide(Disposition.SKIPPED, Disposition.CLOSED))

        val tomorrow = monday.plusDays(1)
        val fresh = project(tomorrow, newDailySnapshot(intention.id, tomorrow, zone, policy.dailyVersion(monday), true), recorded)
        assertEquals("0 / 60 分 · 最近活動 昨天", fresh.progressLabel)
        assertEquals(Disposition.OPEN, fresh.disposition)
        assertFalse(fresh.reminderSuppressed)
    }

    @Test
    fun repeatedActivityReachesDailyTargetAndKeepsExistingSnapshotAfterPolicyChanges() {
        val today = newDailySnapshot(intention.id, monday, zone, policy.dailyVersion(monday), true)
        val recorded = listOf(activity("a", 20 * 60), activity("b", 15 * 60), activity("c", 25 * 60))
        val reached = project(monday, today, recorded)
        assertEquals("60 / 60 分", reached.progressLabel)
        assertEquals(1f, reached.fraction)
        assertTrue(reached.reached)
        assertTrue(reached.reminderSuppressed)

        val tomorrow = monday.plusDays(1)
        val revised = newDailySnapshot(intention.id, tomorrow, zone, policy.copy(trackingTarget = "30").dailyVersion(tomorrow), true)
        assertEquals("0 / 30 分 · 最近活動 昨天", project(tomorrow, revised, recorded).progressLabel)
        assertEquals("60 / 60 分", project(monday, today, recorded).progressLabel)
    }

    @Test
    fun periodTargetsLeavePendingWithoutCompletingIntention() {
        val recorded = listOf(activity("a", 60 * 60))
        for (period in listOf(TrackingPeriod.WEEKLY, TrackingPeriod.TOTAL)) {
            val version = policy.copy(trackingPeriod = period).dailyVersion(monday)
            val item = project(monday, newDailySnapshot(intention.id, monday, zone, version, true), recorded)
            assertTrue(item.reached)
            assertTrue(item.reminderSuppressed)
            assertEquals(IntentionStatus.ACTIVE, item.intention.status)
            val nextWeek = monday.plusWeeks(1)
            val nextItem = project(nextWeek, newDailySnapshot(intention.id, nextWeek, zone, version, true), recorded)
            assertEquals(period == TrackingPeriod.TOTAL, nextItem.reached)
            assertEquals(1f, item.fraction)
        }
    }

    @Test
    fun membershipIsExplicitAndWeeklyPolicyUsesLocalWeekday() {
        val oneWeekday = policy.copy(scheduleMode = ScheduleMode.WEEKLY, scheduleWeekdays = 1).dailyVersion(monday)
        assertTrue(oneWeekday.matches(monday))
        assertFalse(oneWeekday.matches(monday.plusDays(1)))
        val manual = newDailySnapshot(intention.id, monday, zone, null, false)
        assertEquals(1, projectDailyItems(monday, true, listOf(intention), listOf(manual), listOf(1L), emptyList()).size)
        assertTrue(projectDailyItems(monday.plusDays(1), true, listOf(intention), emptyList(), emptyList(), emptyList()).isEmpty())
        assertTrue(projectDailyItems(monday, true, listOf(intention), listOf(manual), emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun oneOffCompletedTodayStaysOnTodayAsDoneButNotOpen() {
        val manual = newDailySnapshot(intention.id, monday, zone, null, false)
        val noon = monday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val doneToday = intention.copy(status = IntentionStatus.COMPLETED, completedAtMillis = noon)
        val item = projectDailyItems(monday, true, listOf(doneToday), listOf(manual), listOf(1L), emptyList(), zone).single()
        assertTrue(item.completedToday)
        // Done items never count as waiting, so the widget, reminders and Today's pending list skip them.
        assertFalse(item.open)
        assertTrue(item.reminderSuppressed)

        // Completed on an earlier day, or archived, it leaves today's list as before.
        val doneYesterday = doneToday.copy(completedAtMillis = noon - 86_400_000L)
        assertTrue(projectDailyItems(monday, true, listOf(doneYesterday), listOf(manual), listOf(1L), emptyList(), zone).isEmpty())
        val archived = intention.copy(status = IntentionStatus.ARCHIVED)
        assertTrue(projectDailyItems(monday, true, listOf(archived), listOf(manual), listOf(1L), emptyList(), zone).isEmpty())
    }

    @Test
    fun unknownDurationDoesNotResolveTheTarget() {
        val snapshot = newDailySnapshot(intention.id, monday, zone, policy.dailyVersion(monday), true)
        val item = project(monday, snapshot, listOf(activity("unknown", null)))
        assertEquals("時長未知 / 60 分", item.progressLabel)
        assertFalse(item.reached)
        assertEquals(null, item.fraction)
    }

    @Test
    fun absoluteProgressUsesLatestActualRecordAndRecomputesAfterEditsAndDeletion() {
        val quantity = policy.copy(
            trackingMode = TrackingMode.QUANTITY, trackingTarget = "120",
            quantityMode = QuantityMode.ABSOLUTE, quantityUnit = "頁",
        )
        val snapshot = newDailySnapshot(intention.id, monday, zone, quantity.dailyVersion(monday), true)
        val previous = activity("z", null).copy(progress = "84", unit = "頁", quantityMode = QuantityMode.ABSOLUTE)
        val latest = previous.copy(id = "a", progress = "95", createdAt = 1)
        val incompatible = latest.copy(id = "b", progress = "500", unit = "章", createdAt = 2)
        assertEquals("95 / 120 頁", project(monday, snapshot, listOf(latest, previous, incompatible)).progressLabel)
        assertTrue(project(monday, snapshot, listOf(latest.copy(progress = "120"), previous)).reached)
        assertEquals("84 / 120 頁", project(monday, snapshot, listOf(previous)).progressLabel)
    }

    private fun project(date: LocalDate, snapshot: DailySnapshot, sessions: List<ActivitySession>): DailyItem =
        projectDailyItems(date, true, listOf(intention), listOf(snapshot), emptyList(), sessions).single()

    @Test
    fun applyingTodayRevisesTargetButKeepsDecisionAndAddsOnlyWhenScheduledToday() {
        val skipped = newDailySnapshot(intention.id, monday, zone, policy.dailyVersion(monday), true)
            .copy(disposition = Disposition.SKIPPED, reason = "tired")
        val weekly = policy.copy(trackingPeriod = TrackingPeriod.WEEKLY, trackingTarget = "300").dailyVersion(monday)
        val revised = revisedTodaySnapshot(skipped, weekly, monday, zone)!!
        assertEquals(TrackingPeriod.WEEKLY, revised.trackingPeriod)
        assertEquals("300", revised.trackingTarget)
        assertEquals(Disposition.SKIPPED, revised.disposition)
        assertEquals("tired", revised.reason)

        // Not on today's list yet: added only when the new schedule includes today.
        val mondaysOnly = policy.copy(scheduleMode = ScheduleMode.WEEKLY, scheduleWeekdays = 1).dailyVersion(monday)
        assertTrue(revisedTodaySnapshot(null, mondaysOnly, monday, zone)!!.scheduled)
        assertEquals(null, revisedTodaySnapshot(null, mondaysOnly, monday.plusDays(1), zone))

        // A schedule that leaves out today keeps a manually added row and does not mark it scheduled.
        val manual = newDailySnapshot(intention.id, monday, zone, null, false)
        val manualOnly = policy.copy(scheduleMode = ScheduleMode.MANUAL_ONLY).dailyVersion(monday)
        val kept = revisedTodaySnapshot(manual, manualOnly, monday, zone)!!
        assertFalse(kept.scheduled)
        assertEquals("60", kept.trackingTarget)
    }

    @Test
    fun weeklyExpectationShowsTheWeekSoFarWithoutADailyShare() {
        val weekly = policy.copy(trackingPeriod = TrackingPeriod.WEEKLY, trackingTarget = "300").dailyVersion(monday)
        val wednesday = monday.plusDays(2)
        val snapshot = newDailySnapshot(intention.id, wednesday, zone, weekly, true)
        val item = project(wednesday, snapshot, listOf(activity("a", 60 * 60)))
        assertEquals("本週 60 / 300 分 · 最近活動 2 天前", item.progressLabel)
        assertFalse(item.reached)
    }

    private fun activity(id: String, duration: Long?) = ActivitySession(
        id = id, intentionId = intention.id, title = intention.title, localDate = monday.toString(),
        zoneId = zone.id, durationSeconds = duration, createdAt = 0,
    )
}
