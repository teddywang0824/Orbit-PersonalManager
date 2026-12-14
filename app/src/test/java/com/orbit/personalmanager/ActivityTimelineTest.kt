package com.orbit.personalmanager

import com.orbit.personalmanager.data.ActivitySession
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityTimelineTest {
    private val today = LocalDate.parse("2026-12-13")
    private val linked = ActivitySession(
        id = "linked", intentionId = 1, title = "科學筆記", localDate = "2026-12-12", zoneId = "Asia/Taipei",
        durationSeconds = null, note = "Kotlin 範例", createdAt = 3,
    )
    private val general = ActivitySession(
        id = "general", intentionId = null, title = "Kotlin 練習", localDate = today.toString(), zoneId = "Asia/Taipei",
        durationSeconds = 1_200L, createdAt = 2,
    )
    private val activityRows = activityTimeline(listOf(linked, general))

    @Test
    fun emptySearchShowsSelectedDate() {
        assertEquals(listOf(general.id), ids(today, ActivityTypeFilter.ALL, ""))
        assertEquals(listOf(linked.id), ids(today.minusDays(1), ActivityTypeFilter.ALL, "  "))
    }

    @Test
    fun searchFindsMatchingTitleOrNoteAcrossDatesWithTypeFilter() {
        assertEquals(listOf(general.id, linked.id), ids(today, ActivityTypeFilter.ALL, " kotlin "))
        assertEquals(listOf(linked.id), ids(today, ActivityTypeFilter.LINKED, "kotlin"))
        assertEquals(listOf(general.id), ids(today, ActivityTypeFilter.INDEPENDENT, "kotlin"))
    }

    private fun ids(date: LocalDate, filter: ActivityTypeFilter, query: String) =
        visibleActivityRecords(activityRows, date, filter, query).map { it.session.id }
}
