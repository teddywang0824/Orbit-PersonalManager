package com.orbit.personalmanager.data

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionTimeTest {
    private val date = LocalDate.parse("2026-12-13")
    private val session = ActivitySession(
        id = "crossing", intentionId = null, title = "Walk", localDate = date.toString(),
        zoneId = "Asia/Taipei", durationSeconds = null, createdAt = 0L,
    )

    @Test fun noTimeIsUnknownAndDateOnlyIsNotSplit() {
        assertEquals(mapOf(date to null), session.dailySeconds())
        assertEquals(mapOf(date to 3600L), session.copy(durationSeconds = 3600).dailySeconds())
    }

    @Test fun splitAtMidnightPreservesOneSessionAndExcludesPause() {
        val midnight = Instant.parse("2026-12-13T16:00:00Z").toEpochMilli()
        val timed = session.copy(startMillis = midnight - 600000, endMillis = midnight + 600000, durationSeconds = 1200)
        assertEquals(mapOf(date to 600L, date.plusDays(1) to 600L), timed.dailySeconds())
        assertEquals(mapOf(date to null, date.plusDays(1) to null), timed.copy(durationSeconds = null).dailySeconds())
        val paused = timed.copy(durationSeconds = 900,
            segments = "${midnight - 600000}:${midnight - 120000},${midnight + 180000}:${midnight + 600000}")
        assertEquals(mapOf(date to 480L, date.plusDays(1) to 420L), paused.dailySeconds())
        assertEquals(mapOf(date to 600L), timed.copy(endMillis = midnight, durationSeconds = 600).dailySeconds())
    }

    @Test fun springForwardDayHasTwentyThreeHours() {
        val start = Instant.parse("2026-03-08T05:00:00Z").toEpochMilli()
        val dst = session.copy(zoneId = "America/New_York", startMillis = start,
            endMillis = start + 86400000, durationSeconds = 86400)
        assertEquals(listOf(82800L, 3600L), dst.dailySeconds().values.toList())
    }
}
