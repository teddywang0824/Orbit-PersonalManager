package com.orbit.personalmanager

import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class IntentionsListTest {
    private val duplicate = Intention(id = 3, title = "讀書", createdAtMillis = 0, tags = listOf("興趣"))
    private val archived = Intention(
        id = 2,
        title = "讀書",
        createdAtMillis = 0,
        status = IntentionStatus.ARCHIVED,
        description = " 舊的 Kotlin 教材",
        tags = listOf("興趣", "教材"),
    )
    private val completed = Intention(
        id = 1,
        title = "Kotlin 練習",
        createdAtMillis = 0,
        status = IntentionStatus.COMPLETED,
        tags = listOf("教材"),
    )
    private val intentions = listOf(duplicate, archived, completed)

    @Test
    fun searchMatchesTitleOrDescriptionAcrossStatuses() {
        assertEquals(listOf(2L, 1L), filterIntentions(intentions, " kOtLiN ", null, null).map { it.id })
    }

    @Test
    fun sameTitleResultsRemainSeparateAndKeepTheirIds() {
        assertEquals(listOf(3L, 2L), filterIntentions(intentions, "讀書", null, null).map { it.id })
    }

    @Test
    fun searchAndFiltersApplyTogether() {
        assertEquals(listOf(archived), filterIntentions(intentions, "讀書", IntentionStatus.ARCHIVED, "教材"))
        assertEquals(emptyList<Intention>(), filterIntentions(intentions, "讀書", IntentionStatus.ACTIVE, "教材"))
    }

    @Test
    fun blankSearchLeavesStatusAndExactTagFiltersInEffect() {
        assertEquals(intentions, filterIntentions(intentions, "  ", null, null))
        assertEquals(listOf(archived, completed), filterIntentions(intentions, "  ", null, "教材"))
        assertEquals(emptyList<Intention>(), filterIntentions(intentions, "", null, "教"))
    }

    @Test
    fun onlyRecordedDatesLeadEitherActivityOrder() {
        val unloaded = Intention(id = 4, title = "跑步", createdAtMillis = 300)
        val items = intentions + unloaded
        val summaries = mapOf(
            duplicate.id to summary(lastMillis = null),
            archived.id to summary(lastMillis = 100),
            completed.id to summary(lastMillis = 200),
        )

        assertEquals(listOf(1L, 2L, 4L, 3L), sortIntentions(items, summaries, IntentionSort.RECENT_ACTIVITY).map { it.id })
        assertEquals(listOf(2L, 1L, 4L, 3L), sortIntentions(items, summaries, IntentionSort.OLDEST_ACTIVITY).map { it.id })
    }

    @Test
    fun creationTimeSortsNewestFirstAndResolvesTiesById() {
        val earlierIdCreatedLater = completed.copy(createdAtMillis = 10)
        val items = listOf(archived, earlierIdCreatedLater, duplicate)

        assertEquals(listOf(1L, 3L, 2L), sortIntentions(items, emptyMap(), IntentionSort.CREATED_AT).map { it.id })
    }

    @Test
    fun recurringAndNoActivityFiltersCanBeCombinedWithSearchAndTags() {
        val summaries = mapOf(
            duplicate.id to summary(lastMillis = null, schedule = "每週二"),
            archived.id to summary(lastMillis = 100, schedule = "每日"),
            completed.id to summary(lastMillis = null),
        )

        assertEquals(
            listOf(duplicate, archived),
            filterIntentions(intentions, "讀書", null, "興趣", summaries, recurringOnly = true),
        )
        assertEquals(
            listOf(duplicate),
            filterIntentions(intentions, "讀書", null, "興趣", summaries, recurringOnly = true, withoutActivityOnly = true),
        )
        assertEquals(
            listOf(duplicate, completed),
            filterIntentions(intentions, "", null, null, summaries, withoutActivityOnly = true),
        )
    }

    @Test
    fun waitingForSummariesDoesNotClassifyItemsAsUnrecorded() {
        assertEquals(emptyList<Intention>(), filterIntentions(intentions, "", null, null, withoutActivityOnly = true))
    }

    private fun summary(lastMillis: Long?, schedule: String? = null) = IntentionSummary(
        lastMillis = lastMillis,
        lastLabel = if (lastMillis == null) "尚無活動紀錄" else "12/13",
        note = null,
        progress = null,
        schedule = schedule,
    )
}
