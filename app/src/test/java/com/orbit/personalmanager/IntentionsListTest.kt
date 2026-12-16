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
    fun endedItemsSortByCompletionThenCreation() {
        val older = completed.copy(id = 4, completedAtMillis = 100)
        val newer = completed.copy(id = 5, completedAtMillis = 300)
        val archivedLater = archived.copy(id = 6, createdAtMillis = 200)

        assertEquals(listOf(5L, 6L, 4L), sortEnded(listOf(older, archivedLater, newer)).map { it.id })
        assertEquals(listOf(false, false, true, true),
            listOf(IntentionStatus.ACTIVE, IntentionStatus.PAUSED, IntentionStatus.COMPLETED, IntentionStatus.ARCHIVED)
                .map { it.ended })
    }

    @Test
    fun cleanupOffersOnlyCompletedOneOffsWithoutActivity() {
        val milk = completed.copy(id = 10, title = "買牛奶")
        val logged = completed.copy(id = 11, title = "HW3")
        val longTerm = completed.copy(id = 12, title = "讀完一本書")
        val archivedOneOff = archived.copy(id = 13)
        val openOneOff = duplicate.copy(id = 14)
        val all = listOf(milk, logged, longTerm, archivedOneOff, openOneOff)

        assertEquals(listOf(milk), cleanupCandidates(all, oneOffIds = setOf(10, 11, 13, 14), withActivity = setOf(11)))
    }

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
    fun importanceSortsHighToLowWithUnsetAsNeutralThenRecentActivityThenNewerId() {
        val items = (1L..6L).map { Intention(id = it, title = "事項 $it", createdAtMillis = it) }
        // 1 high, 2 low, 3 and 4 unset (neutral) with 3 more recently active, 5 and 6 high with no activity.
        val importance = mapOf(1L to 5, 2L to 1, 5L to 5, 6L to 5)
        val summaries = mapOf(1L to summary(lastMillis = 50), 3L to summary(lastMillis = 300), 4L to summary(lastMillis = 100))

        assertEquals(listOf(1L, 6L, 5L, 3L, 4L, 2L),
            sortIntentions(items, summaries, IntentionSort.IMPORTANCE, importance).map { it.id })
        // No importance anywhere: everything is neutral, so the order falls back to activity, then id.
        assertEquals(listOf(3L, 4L, 1L, 6L, 5L, 2L),
            sortIntentions(items, summaries, IntentionSort.IMPORTANCE).map { it.id })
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
