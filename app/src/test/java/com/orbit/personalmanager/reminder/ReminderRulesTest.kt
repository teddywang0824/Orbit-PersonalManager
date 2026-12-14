package com.orbit.personalmanager.reminder

import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.PolicyEntity
import com.orbit.personalmanager.data.ReminderCondition
import com.orbit.personalmanager.data.ReminderDelivery
import com.orbit.personalmanager.data.ReminderKind
import com.orbit.personalmanager.data.ReminderResult
import com.orbit.personalmanager.data.TrackingMode
import com.orbit.personalmanager.data.TrackingPeriod
import com.orbit.personalmanager.data.dailyProgress
import com.orbit.personalmanager.data.dailyVersion
import com.orbit.personalmanager.data.newDailySnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderRulesTest {
    private val taipei = ZoneId.of("Asia/Taipei")
    private val monday = LocalDate.parse("2026-12-14")
    private val settings = ReminderSettings(null, null, 0, 24)

    @Test
    fun weekdayAndActivationFilterDoNotDisableTheIndependentIdleRule() {
        val policy = PolicyEntity(1, reminderLocalMinute = 19 * 60, reminderWeekdays = 1, reminderIdleDays = 7)
        val (timed, idle) = policy.reminderRules()
        val before = day("2026-12-14T10:00:00Z")
        assertEquals(instant("2026-12-14T11:00:00Z"), timed.trigger(before, before.now))
        val after = day("2026-12-14T11:01:00Z")
        // A changed policy or resumed item cannot send the already elapsed occurrence.
        assertNull(timed.trigger(after, after.now))
        val tuesday = day("2026-12-15T02:00:00Z")
        assertNull(timed.trigger(tuesday, tuesday.now))
        assertEquals(instant("2026-12-15T04:00:00Z"), idle.trigger(tuesday, tuesday.now))
    }

    @Test
    fun belowTargetUsesStoredOrEffectiveGoalAndActualActivity() {
        val today = day("2026-12-14T11:00:00Z")
        val rule = ReminderRule(ReminderKind.TIMED, 19 * 60, 127, ReminderCondition.BELOW_TARGET)
        val policy = PolicyEntity(1, trackingMode = TrackingMode.DURATION, trackingPeriod = TrackingPeriod.DAILY,
            trackingTarget = "60")
        val snapshot = newDailySnapshot(1, today.date, taipei, policy.dailyVersion(today.date), scheduled = false)
        val partial = dailyProgress(today.date, snapshot, listOf(activity(monday, 25 * 60L)))
        val reached = dailyProgress(today.date, snapshot, listOf(activity(monday, 60 * 60L)))
        assertTrue(rule.message(today, 0, monday, partial).orEmpty().contains("25 / 60 分"))
        assertNull(rule.message(today, 0, monday, reached))
        assertNull(rule.message(today, 0, monday, null))
    }

    @Test
    fun unknownDurationCountsAsActivityAndBackfillUsesActualDate() {
        val today = day("2026-12-14T11:00:00Z")
        val idle = ReminderRule(ReminderKind.IDLE, 12 * 60, 127, ReminderCondition.ALWAYS, 7)
        val noActivity = ReminderRule(ReminderKind.TIMED, 19 * 60, 127, ReminderCondition.NO_ACTIVITY)
        val lastWeek = monday.minusDays(7)
        val backfill = activity(lastWeek, null).copy(createdAt = today.now)
        val last = lastReminderActivityDate(monday, listOf(backfill))
        assertEquals(lastWeek, last)
        assertTrue(idle.message(today, 0, last, null).orEmpty().contains("7 天"))
        assertNotNull(noActivity.message(today, 0, last, null))
        val current = lastReminderActivityDate(monday, listOf(backfill, activity(monday, null)))
        assertNull(idle.message(today, 0, current, null))
        assertNull(noActivity.message(today, 0, current, null))
        assertTrue(idle.message(today, today.now - 7 * 24 * REMINDER_HOUR, null, null)
            .orEmpty().contains("尚無活動紀錄"))
    }

    @Test
    fun delayAndIdleCooldownAreBoundedByExpiryAndMidnight() {
        val before = day("2026-12-14T10:58:00Z")
        val trigger = before.atMinute(19 * 60)
        val quiet = settings.copy(quietStart = 18 * 60, quietEnd = 20 * 60)
        assertEquals(instant("2026-12-14T12:00:00Z"), before.deliveryTime(trigger, quiet))
        assertNull(before.deliveryTime(trigger, quiet.copy(quietEnd = 21 * 60)))
        assertEquals(trigger + REMINDER_HOUR, before.deliveryTime(trigger, settings, cooldownThrough = trigger + REMINDER_HOUR))
        assertNull(before.deliveryTime(trigger, settings, cooldownThrough = trigger + 2 * REMINDER_HOUR))
        val nearMidnight = day("2026-12-14T15:55:00Z")
        assertNull(nearMidnight.snoozeTime())
        val overnightQuiet = settings.copy(quietStart = 23 * 60, quietEnd = 8 * 60)
        assertNull(nearMidnight.deliveryTime(nearMidnight.atMinute(23 * 60 + 55), overnightQuiet))
    }

    @Test
    fun retryChecksPersistedResultAndCurrentOccurrenceWindow() {
        val before = day("2026-12-14T11:00:03Z")
        val trigger = before.atMinute(19 * 60)
        val retryAt = before.now + REMINDER_RETRY
        val reserved = ReminderDelivery(intentionId = 1, localDate = before.key, kind = ReminderKind.TIMED,
            fingerprint = "timed", occurrenceKey = before.key, scheduledAt = trigger, retryAt = retryAt)
        assertEquals(before.now, before.nextAttempt(trigger, settings, reserved, justReserved = true, cooldownThrough = null))
        assertEquals(retryAt, before.nextAttempt(trigger, settings, reserved, justReserved = false, cooldownThrough = null))
        assertEquals(retryAt, before.nextAttempt(trigger, settings, reserved.copy(result = ReminderResult.FAILED), false, null))
        assertNull(before.nextAttempt(trigger, settings, reserved.copy(result = ReminderResult.SENT), false, null))
        val after = day("2026-12-14T13:00:00Z")
        assertNull(after.nextAttempt(trigger, settings, reserved, false, null))
        val tomorrow = day("2026-12-15T00:00:00Z")
        assertNull(tomorrow.nextAttempt(trigger, settings, reserved, false, null))
    }

    @Test
    fun daylightSavingGapStartsAtNextLegalTimeAndOverlapUsesFirstOccurrence() {
        val newYork = ZoneId.of("America/New_York")
        val spring = ReminderDay(instant("2026-03-08T06:00:00Z"), newYork)
        val fall = ReminderDay(instant("2026-11-01T04:00:00Z"), newYork)
        assertEquals(instant("2026-03-08T07:00:00Z"), spring.atMinute(2 * 60 + 30))
        assertEquals(instant("2026-11-01T05:30:00Z"), fall.atMinute(1 * 60 + 30))
        assertEquals(instant("2026-11-01T06:30:00Z"), fall.atMinute(1 * 60 + 30, after = instant("2026-11-01T06:10:00Z")))
    }

    private fun activity(date: LocalDate, seconds: Long?) = ActivitySession(
        id = date.toString(), intentionId = 1, title = "Synthetic", localDate = date.toString(), zoneId = taipei.id,
        durationSeconds = seconds, createdAt = 0,
    )

    private fun day(time: String) = ReminderDay(instant(time), taipei)

    private fun instant(time: String): Long = Instant.parse(time).toEpochMilli()
}
