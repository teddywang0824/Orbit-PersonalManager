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
        return dao.rename(id, validatedTitle(title)) == 1
    }

    suspend fun changeStatus(id: Long, from: IntentionStatus, to: IntentionStatus): Boolean {
        return from.canTransitionTo(to) && dao.changeStatus(id, from, to) == 1
    }

    suspend fun updateDetails(
        id: Long,
        description: String,
        tags: List<String>,
        relatedIds: List<Long>,
    ): Boolean {
        if (id in relatedIds) return false
        return dao.updateDetails(IntentionDetails(id, description, tags.toList(), relatedIds.distinct()))
    }

    private fun validatedTitle(title: String): String {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Title must not be blank" }
        return trimmedTitle
    }
}
