package com.orbit.personalmanager.data

import com.orbit.personalmanager.reminder.ReminderDay
import com.orbit.personalmanager.reminder.ReminderRule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class DayBoundaryTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val day = LocalDate.of(2026, 12, 14)
    private fun at(date: LocalDate, hour: Int, minute: Int = 0) =
        LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    @After
    fun reset() = DayStart.set(0)

    @Test
    fun lateNightBelongsToThePreviousDayOnlyWhenTheDayStartsLater() {
        val night = at(day.plusDays(1), 1, 30)

        assertEquals(day.plusDays(1), logicalDate(night, zone, 0))
        assertEquals(day, logicalDate(night, zone, 240))
        assertEquals(day.plusDays(1), logicalDate(at(day.plusDays(1), 4), zone, 240))
        assertEquals(at(day, 4), day.dayStartMillis(zone, 240))
        assertEquals(day.plusDays(1), day.calendarDateOf(LocalTime.of(1, 0), 240))
        assertEquals(day, day.calendarDateOf(LocalTime.of(4, 0), 240))
    }

    @Test
    fun todayAndTheNextRolloverFollowTheDayStart() {
        DayStart.set(240)
        val calendar = DailyCalendar(Clock.fixed(Instant.ofEpochMilli(at(day.plusDays(1), 2)), zone)) { zone }

        assertEquals(day, calendar.date())
        assertEquals(at(day.plusDays(1), 4), calendar.nextDayStartMillis())
    }

    @Test
    fun anActivityAcrossMidnightStaysOnOneDayAndSplitsAtTheDayStart() {
        DayStart.set(240)
        val session = ActivitySession(
            id = "late", intentionId = 1, title = "閱讀", localDate = day.toString(), zoneId = zone.id,
            durationSeconds = 6 * 3600, startMillis = at(day, 23), endMillis = at(day.plusDays(1), 5), createdAt = 0,
        )

        assertEquals(mapOf(day to 5 * 3600L, day.plusDays(1) to 3600L), session.dailySeconds())
    }

    @Test
    fun changingTheDayStartNeverMovesASavedActivity() {
        // Saved at 01:00 while the day started at midnight, so it belongs to the 15th.
        val saved = ActivitySession(
            id = "old", intentionId = 1, title = "閱讀", localDate = day.plusDays(1).toString(), zoneId = zone.id,
            durationSeconds = 1800, startMillis = at(day.plusDays(1), 1), endMillis = at(day.plusDays(1), 1, 30),
            createdAt = 0,
        )
        DayStart.set(240)

        assertEquals(mapOf(day.plusDays(1) to 1800L), saved.dailySeconds())
    }

    @Test
    fun backfilledTimesBeforeTheDayStartLandAfterMidnight() {
        DayStart.set(240)
        val draft = ActivityDraft(intentionId = 1, title = "閱讀", date = day.toString(), start = "01:00", end = "02:00")
        val session = prepareActivity(draft, null, null, zone, "id", 0).session!!

        assertEquals(day.toString(), session.localDate)
        assertEquals(at(day.plusDays(1), 1), session.startMillis)
        assertEquals(mapOf(day to 3600L), session.dailySeconds())
    }

    @Test
    fun remindersBeforeTheDayStartFireAfterMidnightOfThatDay() {
        DayStart.set(240)
        val reminderDay = ReminderDay(at(day, 12), zone)
        val rule = ReminderRule(ReminderKind.TIMED, 60, 127, ReminderCondition.ALWAYS)

        assertEquals(day, reminderDay.date)
        assertEquals(at(day.plusDays(1), 4), reminderDay.midnight)
        assertEquals(at(day.plusDays(1), 1), rule.trigger(reminderDay, 0))
    }
}
