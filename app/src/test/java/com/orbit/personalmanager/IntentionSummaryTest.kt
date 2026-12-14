package com.orbit.personalmanager

import com.orbit.personalmanager.data.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class IntentionSummaryTest {
    private val today = LocalDate.of(2026, 12, 13)
    private val book = Intention(12, "Book", 0)
    private val other = book.copy(id = 25)
    private val activity = ActivitySession(
        "a", book.id, book.title, today.minusDays(14).toString(), "Asia/Taipei", null,
        note = "Chapter 4", createdAt = 1,
    )
    private fun summary(policy: PolicyEntity, vararg sessions: ActivitySession) = intentionSummaries(
        today, listOf(book), listOf(policy.dailyVersion(today)), sessions.toList(),
    ).getValue(book.id)

    @Test fun usesActualDateEvenWhenBackfilledAndSeparatesDuplicatesAndUnlinkedActivities() {
        val backfill = activity.copy(id = "b", localDate = today.minusDays(20).toString(), createdAt = 99)
        val unrelated = activity.copy(id = "c", intentionId = null, localDate = today.toString())
        val items = intentionSummaries(today, listOf(book, other), emptyList(), listOf(activity, backfill, unrelated))
        assertEquals("14 天前", items.getValue(book.id).lastLabel)
        assertEquals("Chapter 4", items.getValue(book.id).note)
        assertNull(items.getValue(book.id).progress)
        assertNull(items.getValue(other.id).lastMillis)
        assertNull(items.getValue(other.id).fraction)
    }

    @Test fun quantityUsesCompatibleUnitsAndFallsBackAfterDeletion() {
        val tracking = PolicyEntity(book.id, TrackingMode.QUANTITY, TrackingPeriod.TOTAL,
            "320", "頁", QuantityMode.ABSOLUTE)
        val first = activity.copy(progress = "84", unit = "頁", quantityMode = QuantityMode.ABSOLUTE)
        val recent = first.copy(id = "later", progress = "95", localDate = today.toString())
        val incompatible = recent.copy(id = "other", progress = "8", unit = "章", createdAt = 5)
        assertEquals("累計 95 / 320 頁", summary(tracking, first, recent, incompatible).progress)
        assertEquals("累計 84 / 320 頁", summary(tracking, first).progress)
        assertNull(summary(tracking).lastMillis)
    }

    @Test fun splitWeekShowsUnknownSeparatelyFromZeroAndMissing() {
        val midnight = today.atStartOfDay(ZoneId.of(activity.zoneId)).toInstant().toEpochMilli()
        val overnight = activity.copy(localDate = today.minusDays(1).toString(),
            startMillis = midnight - 600000, endMillis = midnight + 600000, durationSeconds = 1200)
        val zero = activity.copy(id = "zero", localDate = today.minusDays(2).toString(), durationSeconds = 0)
        val missingTime = activity.copy(id = "unknown", localDate = today.toString())
        val data = summary(PolicyEntity(book.id, TrackingMode.DURATION, TrackingPeriod.DAILY,
            "30", scheduleMode = ScheduleMode.DAILY), overnight, missingTime, zero)
        assertEquals("每天", data.schedule)
        assertEquals("10 / 30 分", data.progress)
        assertEquals(7, data.week.size)
        assertEquals(listOf(null, 0L, 600L, 600L), data.week.takeLast(4).map { it.seconds })
        assertEquals(1, data.week.last().unknown)
        assertTrue(data.recordedToday)
    }

    @Test fun weeklyFrequencyCountsUnknownSessionsAndKeepsScheduleIndependent() {
        val policy = PolicyEntity(book.id, TrackingMode.FREQUENCY, TrackingPeriod.WEEKLY, "3",
            scheduleMode = ScheduleMode.WEEKLY, scheduleWeekdays = 5)
        val result = summary(policy, activity, activity.copy(id = "second", localDate = today.toString()))
        assertEquals("本週 1 / 3 次", result.progress)
        assertEquals("每週一、三", result.schedule)
        assertTrue(result.week.isEmpty())
        assertNull(summary(PolicyEntity(book.id, TrackingMode.COMPLETION), activity).progress)
    }

    @Test fun timerDoesNotHideUndatedTimeOfDayNotesOrMisstateTheirDate() {
        val policy = PolicyEntity(book.id)
        val midnight = today.atStartOfDay(ZoneId.of(activity.zoneId)).toInstant().toEpochMilli()
        val timer = activity.copy(id = "timer", localDate = today.toString(), note = "",
            startMillis = midnight + 100000, endMillis = midnight + 130000, durationSeconds = 30)
        val manual = activity.copy(id = "manual", localDate = today.toString(), note = "p. 84")
        val result = summary(policy, timer, manual, activity)
        assertEquals(timer.startMillis, result.lastMillis)
        assertEquals("p. 84", result.note)
        assertEquals(today.toString(), result.noteDate)
        val older = summary(policy, timer, activity)
        assertEquals("今天", older.lastLabel)
        assertEquals(activity.localDate, older.noteDate)
        assertEquals(activity.note, older.note)
        assertNull(summary(policy, timer).note)
    }

    @Test fun noTargetAndOnlyOldActivityDoesNotMislabelRecentWork() {
        val result = summary(PolicyEntity(book.id, TrackingMode.DURATION, TrackingPeriod.DAILY), activity)
        assertNull(result.progress)
        assertEquals("14 天前", result.lastLabel)
        assertFalse(result.recordedToday)
        assertTrue(result.week.all { it.seconds == null && it.unknown == 0 })
    }
}
