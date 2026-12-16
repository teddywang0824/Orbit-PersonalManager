package com.orbit.personalmanager.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentionDeletionTest {
    @Test
    fun keepingActivitiesDetachesThemBeforeRemovingChildRowsAndTheIntention() = runBlocking {
        val dao = RecordingDeletionDao(relations = listOf(IntentionRelations(2, listOf(1, 3)), IntentionRelations(3, listOf(2))))

        assertEquals(DeleteResult.DELETED, dao.deletePermanently(1, keepActivities = true))

        assertEquals("detachActivities", dao.calls.first())
        assertTrue("deleteActivities" !in dao.calls)
        assertEquals("deleteRow", dao.calls.last())
        // Every RESTRICT child goes before the parent; decisions go before the snapshots they reference.
        assertEquals(CHILDREN.toSet(), dao.calls.filter { it in CHILDREN }.toSet())
        assertTrue(dao.calls.indexOf("deleteDecisions") < dao.calls.indexOf("deleteSnapshots"))
        // Only the intention that pointed at the deleted one is rewritten.
        assertEquals(mapOf(2L to listOf(3L)), dao.rewrittenRelations)
    }

    @Test
    fun deletingEverythingRemovesActivitiesInsteadOfDetaching() = runBlocking {
        val dao = RecordingDeletionDao()

        assertEquals(DeleteResult.DELETED, dao.deletePermanently(1, keepActivities = false))

        assertEquals("deleteActivities", dao.calls.first())
        assertTrue("detachActivities" !in dao.calls)
    }

    @Test
    fun runningTimerBlocksDeletionWithoutWrites() = runBlocking {
        val dao = RecordingDeletionDao(timers = 1)

        assertEquals(DeleteResult.TIMER_RUNNING, dao.deletePermanently(1, keepActivities = true))

        assertEquals(emptyList<String>(), dao.calls)
    }

    @Test
    fun missingIntentionReportsNotFound() = runBlocking {
        assertEquals(DeleteResult.NOT_FOUND, RecordingDeletionDao(deletedRows = 0).deletePermanently(9, keepActivities = true))
    }

    @Test
    fun clearingActivitiesKeepsItemsAndClearingEverythingRemovesAll() = runBlocking {
        val activities = RecordingDeletionDao()
        assertEquals(ClearResult.CLEARED, activities.clear(ClearScope.ACTIVITIES))
        assertEquals(listOf("all:activities"), activities.calls)
        val everything = RecordingDeletionDao()
        assertEquals(ClearResult.CLEARED, everything.clear(ClearScope.EVERYTHING))
        assertEquals("all:intentions", everything.calls.last())
        assertEquals(12, everything.calls.size)
    }

    @Test
    fun clearingIsRefusedWhileATimerRuns() = runBlocking {
        val dao = RecordingDeletionDao(timers = 1)
        assertEquals(ClearResult.TIMER_RUNNING, dao.clear(ClearScope.EVERYTHING))
        assertEquals(emptyList<String>(), dao.calls)
    }

    @Test
    fun aTagIsRenamedOrRemovedOnEveryItemThatHasIt() = runBlocking {
        val dao = RecordingDeletionDao()
        assertEquals(2, dao.changeTag("健康", "身體"))
        assertEquals(listOf("Study", "身體"), dao.tagRows[1])
        assertEquals(listOf("身體"), dao.tagRows[2])
        assertEquals(1, dao.changeTag("Study", null))
        assertEquals(listOf("身體"), dao.tagRows[1])
        assertEquals(emptyList<String>(), dao.tagRows[3])
    }

    private class RecordingDeletionDao(
        private val timers: Int = 0,
        private val relations: List<IntentionRelations> = emptyList(),
        private val deletedRows: Int = 1,
    ) : IntentionDeletionDao {
        val calls = mutableListOf<String>()
        val rewrittenRelations = mutableMapOf<Long, List<Long>>()

        override suspend fun timerCount(id: Long) = timers
        override suspend fun detachActivities(id: Long): Int { calls += "detachActivities"; return 1 }
        override suspend fun deleteActivities(id: Long): Int { calls += "deleteActivities"; return 1 }
        override suspend fun deleteDecisions(id: Long) { calls += "deleteDecisions" }
        override suspend fun deleteSnapshots(id: Long) { calls += "deleteSnapshots" }
        override suspend fun deleteMemberships(id: Long) { calls += "deleteMemberships" }
        override suspend fun deletePolicyVersions(id: Long) { calls += "deletePolicyVersions" }
        override suspend fun deletePolicies(id: Long) { calls += "deletePolicies" }
        override suspend fun deleteReminderDeliveries(id: Long) { calls += "deleteReminderDeliveries" }
        override suspend fun deleteReminderDayStates(id: Long) { calls += "deleteReminderDayStates" }
        override suspend fun deleteReminderActivations(id: Long) { calls += "deleteReminderActivations" }
        override suspend fun deleteRecommendationFeedback(id: Long) { calls += "deleteRecommendationFeedback" }
        override suspend fun deleteRecommendationExposures(id: Long) { calls += "deleteRecommendationExposures" }
        override suspend fun relations(id: Long) = relations
        override suspend fun setRelations(id: Long, relatedIds: List<Long>) {
            calls += "setRelations"
            rewrittenRelations[id] = relatedIds
        }
        override suspend fun deleteRow(id: Long): Int { calls += "deleteRow"; return deletedRows }
        override suspend fun runningTimers() = timers
        override suspend fun allIntentionIds() = listOf(1L, 2L)
        override suspend fun deleteAllActivities(): Int { calls += "all:activities"; return 3 }
        override suspend fun deleteAllDecisions() { calls += "all:decisions" }
        override suspend fun deleteAllSnapshots() { calls += "all:snapshots" }
        override suspend fun deleteAllMemberships() { calls += "all:memberships" }
        override suspend fun deleteAllPolicyVersions() { calls += "all:policyVersions" }
        override suspend fun deleteAllPolicies() { calls += "all:policies" }
        override suspend fun deleteAllReminderDeliveries() { calls += "all:reminderDeliveries" }
        override suspend fun deleteAllReminderDayStates() { calls += "all:reminderDayStates" }
        override suspend fun deleteAllReminderActivations() { calls += "all:reminderActivations" }
        override suspend fun deleteAllRecommendationFeedback() { calls += "all:recommendationFeedback" }
        override suspend fun deleteAllRecommendationExposures() { calls += "all:recommendationExposures" }
        override suspend fun deleteAllIntentions() { calls += "all:intentions" }
        val tagRows = mutableMapOf(1L to listOf("Study", "健康"), 2L to listOf("健康"), 3L to emptyList())
        override suspend fun allTags() = tagRows.map { IntentionTags(it.key, it.value) }
        override suspend fun setTags(id: Long, tags: List<String>): Int { tagRows[id] = tags; return 1 }
    }

    private companion object {
        val CHILDREN = listOf(
            "deleteDecisions", "deleteSnapshots", "deleteMemberships", "deletePolicyVersions", "deletePolicies",
            "deleteReminderDeliveries", "deleteReminderDayStates", "deleteReminderActivations",
            "deleteRecommendationFeedback",
            "deleteRecommendationExposures",
        )
    }
}
