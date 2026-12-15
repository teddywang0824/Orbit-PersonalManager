package com.orbit.personalmanager.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TodayActivityTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val date = LocalDate.parse("2026-12-15")
    private fun at(day: LocalDate, hour: Int, minute: Int = 0) =
        day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun session(id: String, day: LocalDate, seconds: Long?, start: Long? = null, end: Long? = null) =
        ActivitySession(id, null, id, day.toString(), zone.id, seconds, start, end, createdAt = 0)

    @Test
    fun summaryCountsKnownTimeAndUnknownRecordsSeparately() {
        val sessions = listOf(
            session("morning", date, 1800, at(date, 9), at(date, 9, 30)),
            session("open", date, null, at(date, 14)),
            session("dateOnly", date, null),
            // Crosses midnight: only the half hour after the day start belongs to today.
            session("late", date.minusDays(1), 3600, at(date.minusDays(1), 23, 30), at(date, 0, 30)),
            session("yesterday", date.minusDays(1), 600, at(date.minusDays(1), 10), at(date.minusDays(1), 10, 10)),
        )
        val day = dayActivity(date, sessions, zone, offset = 0)
        assertEquals(at(date, 0), day.dayStart)
        assertEquals(at(date.plusDays(1), 0), day.dayEnd)
        assertEquals(3600L, day.knownSeconds)
        // Unknown duration stays unknown: never counted as zero minutes, never given an invented time.
        assertEquals(2, day.unknownCount)
        assertEquals(listOf("late", "morning", "open"), day.spans.map { it.title })
        assertEquals(at(date, 0), day.spans[0].start)
        assertEquals(at(date, 0, 30), day.spans[0].end)
        assertNull(day.spans[2].end)
    }

    @Test
    fun trackFollowsTheConfiguredDayStart() {
        // With a 04:00 day start, an activity at 03:00 is saved under the previous Orbit day.
        val early = session("early", date.minusDays(1), 1800, at(date, 3), at(date, 3, 30))
        val later = session("later", date, 1800, at(date, 5), at(date, 5, 30))
        val day = dayActivity(date, listOf(early, later), zone, offset = 4 * 60)
        assertEquals(at(date, 4), day.dayStart)
        assertEquals(at(date.plusDays(1), 4), day.dayEnd)
        assertEquals(1800L, day.knownSeconds)
        assertEquals(listOf("later"), day.spans.map { it.title })
    }

    @Test
    fun shortLabelKeepsEveryFact() {
        val progress = DailyProgress("0 / 30 分", hasMetric = true)
        assertEquals("0 / 30 分 · 最近活動 3 天前", todayLabel(progress, 3))
        assertEquals("0 / 30 分 · 3 天前", todayShortLabel(progress, 3))
        assertEquals("昨天", todayShortLabel(DailyProgress("自由紀錄"), 1))
        assertEquals("尚無紀錄", todayShortLabel(DailyProgress("自由紀錄"), null))
    }

    @Test
    fun hourOfDaySplitsIntervalsAndSkipsRecordsWithoutTime() {
        val sessions = listOf(
            session("cross", date, 3600, at(date, 9, 30), at(date, 10, 30)),
            session("dateOnly", date, 1800),
            session("open", date, null, at(date, 14)),
            session("outside", date.plusDays(1), 600, at(date.plusDays(1), 9), at(date.plusDays(1), 9, 10)),
        )
        val hours = hourOfDay(sessions, date, date, zone, offset = 0)
        assertEquals(1800L, hours[9])
        assertEquals(1800L, hours[10])
        assertEquals(3600L, hours.sum())
        // With a 04:00 day start, 09:30 falls in the sixth hour of the Orbit day.
        val shifted = hourOfDay(sessions.take(1), date, date, zone, offset = 4 * 60)
        assertEquals(1800L, shifted[5])
        assertEquals(1800L, shifted[6])
    }
}
