package com.orbit.personalmanager

import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionStatus
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class IntentionDistanceTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private val today = LocalDate.parse("2026-12-15")
    private fun noon(daysAgo: Long) = today.minusDays(daysAgo).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private fun summary(last: Long?) = IntentionSummary(last, "", null, null, null)

    @Test
    fun distanceUsesThreeAndThirtyDaysAndPausedIsSeparate() {
        assertEquals(Distance.NEAR, distanceOf(IntentionStatus.ACTIVE, noon(0), today, zone))
        assertEquals(Distance.NEAR, distanceOf(IntentionStatus.ACTIVE, noon(3), today, zone))
        assertEquals(Distance.MONTH, distanceOf(IntentionStatus.ACTIVE, noon(4), today, zone))
        assertEquals(Distance.MONTH, distanceOf(IntentionStatus.ACTIVE, noon(30), today, zone))
        assertEquals(Distance.FAR, distanceOf(IntentionStatus.ACTIVE, noon(31), today, zone))
        // Never started is "far", not overdue.
        assertEquals(Distance.FAR, distanceOf(IntentionStatus.ACTIVE, null, today, zone))
        assertEquals(Distance.PAUSED, distanceOf(IntentionStatus.PAUSED, noon(0), today, zone))
    }

    @Test
    fun groupsRunNearToFarWithRecentFirstAndUnstartedLast() {
        val items = (1L..5L).map { Intention(id = it, title = "#$it", createdAtMillis = it) }
        val paused = Intention(id = 6, title = "#6", createdAtMillis = 6, status = IntentionStatus.PAUSED)
        val summaries = mapOf(
            1L to summary(noon(10)), 2L to summary(noon(1)), 3L to summary(null),
            4L to summary(noon(2)), 5L to summary(noon(40)), 6L to summary(noon(0)),
        )
        val groups = groupByDistance(items + paused, summaries, today, zone)
        assertEquals(listOf(Distance.NEAR, Distance.MONTH, Distance.FAR, Distance.PAUSED), groups.map { it.first })
        assertEquals(listOf(2L, 4L), groups[0].second.map { it.id })
        assertEquals(listOf(5L, 3L), groups[2].second.map { it.id })
    }

    @Test
    fun recentDotsKeepUnknownDurationsAndDropOlderActivity() {
        fun session(id: String, daysAgo: Long, seconds: Long?) = ActivitySession(
            id, 1, "x", today.minusDays(daysAgo).toString(), zone.id, seconds, createdAt = 0)
        val dots = recentDots(listOf(session("a", 0, 600), session("b", 3, null), session("c", 55, 60),
            session("d", 56, 60), session("e", 0, null)), today)
        assertEquals(listOf(ActivityDot(55, true), ActivityDot(3, false), ActivityDot(0, true)), dots)
    }
}
