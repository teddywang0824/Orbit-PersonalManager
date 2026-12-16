package com.orbit.personalmanager.data

import java.time.Clock

class IntentionRepository(
    private val dao: IntentionDao,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun observeAll() = dao.observeAll()

    suspend fun create(title: String): Long {
        return dao.insert(Intention(title = validatedTitle(title), createdAtMillis = clock.millis()))
    }

    suspend fun rename(id: Long, title: String): Boolean {
        return dao.rename(id, validatedTitle(title), clock.millis()) == 1
    }

    suspend fun changeStatus(id: Long, from: IntentionStatus, to: IntentionStatus): Boolean {
        // Completion also records time and outcome, so it only goes through complete().
        if (to == IntentionStatus.COMPLETED) return false
        return from.canTransitionTo(to) && dao.changeStatus(id, from, to, clock.millis()) == 1
    }

    /** Marks complete with an optional outcome; blank text is stored as empty, never required. */
    suspend fun complete(id: Long, from: IntentionStatus, outcome: String): Boolean {
        return from.canTransitionTo(IntentionStatus.COMPLETED) &&
            dao.complete(id, from, outcome.trim(), clock.millis()) == 1
    }

    suspend fun updateDetails(
        id: Long,
        description: String,
        tags: List<String>,
        relatedIds: List<Long>,
        deadline: java.time.LocalDate? = null,
    ): Boolean {
        if (id in relatedIds) return false
        return dao.updateDetails(IntentionDetails(id, description, tags.toList(), relatedIds.distinct(), deadline?.toString(), clock.millis()))
    }

    private fun validatedTitle(title: String): String {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Title must not be blank" }
        return trimmedTitle
    }
}
