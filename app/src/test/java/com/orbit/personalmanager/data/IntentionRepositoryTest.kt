package com.orbit.personalmanager.data

import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentionRepositoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-11T12:00:00Z"), ZoneOffset.UTC)

    @Test
    fun titleIsTrimmedBeforeInsert() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val id = repository.create("　想學 Docker \t")

        assertEquals(
            listOf(Intention(id, "想學 Docker", clock.millis(), IntentionStatus.ACTIVE)),
            repository.observeAll().first(),
        )
    }

    @Test
    fun blankTitleDoesNotWrite() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)

        for (title in listOf("", " \t", "　")) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repository.create(title) }
            }
        }
        assertEquals(emptyList<Intention>(), repository.observeAll().first())
    }

    @Test
    fun separatelySubmittedSameTitlesRemainIndependent() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val firstId = repository.create("Reading")
        val secondId = repository.create(" Reading ")

        assertNotEquals(firstId, secondId)
        assertEquals(
            listOf(Intention(secondId, "Reading", clock.millis()), Intention(firstId, "Reading", clock.millis())),
            repository.observeAll().first(),
        )
    }

    @Test
    fun insertFailureDoesNotBecomeASuccessfulReturn() = runBlocking {
        val failure = IllegalStateException("Synthetic insert failure")
        val repository = IntentionRepository(FakeIntentionDao(insertFailure = failure), clock)

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.create("Reading") }
        })
        assertEquals(emptyList<Intention>(), repository.observeAll().first())
    }

    @Test
    fun renameTrimsTitleAndUpdatesOnlyTheSelectedIntention() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val firstId = repository.create("Reading")
        repository.create("Reading")
        val original = repository.observeAll().first()

        assertTrue(repository.rename(firstId, "　讀書 \t"))
        assertEquals(
            listOf(original[0], original[1].copy(title = "讀書", updatedAtMillis = clock.millis())),
            repository.observeAll().first(),
        )
    }

    @Test
    fun blankRenameDoesNotWrite() = runBlocking {
        val dao = FakeIntentionDao(renameFailure = IllegalStateException("Unexpected write"))
        val repository = IntentionRepository(dao, clock)
        val id = repository.create("Reading")
        val original = repository.observeAll().first()

        for (title in listOf("", " \t", "　")) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repository.rename(id, title) }
            }
        }
        assertEquals(original, repository.observeAll().first())
    }

    @Test
    fun renameFailureDoesNotBecomeASuccessfulReturn() = runBlocking {
        val failure = IllegalStateException("Synthetic update failure")
        val repository = IntentionRepository(FakeIntentionDao(renameFailure = failure), clock)
        val id = repository.create("Reading")
        val original = repository.observeAll().first()

        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.rename(id, "Writing") }
        })
        assertEquals(original, repository.observeAll().first())
    }

    @Test
    fun renameReturnsFalseWhenIntentionIsMissing() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val id = repository.create("Reading")
        val original = repository.observeAll().first()

        assertFalse(repository.rename(id + 1, "Writing"))
        assertEquals(original, repository.observeAll().first())
    }

    @Test
    fun statusTransitionsFollowTheLifecycle() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val allowed = mapOf(
            IntentionStatus.ACTIVE to setOf(IntentionStatus.PAUSED, IntentionStatus.COMPLETED, IntentionStatus.ARCHIVED),
            IntentionStatus.PAUSED to setOf(IntentionStatus.ACTIVE, IntentionStatus.ARCHIVED),
            IntentionStatus.COMPLETED to setOf(IntentionStatus.ACTIVE, IntentionStatus.ARCHIVED),
            IntentionStatus.ARCHIVED to setOf(IntentionStatus.ACTIVE),
        )

        // Completion goes through complete(), which also records the time; the generic path refuses it.
        suspend fun move(id: Long, from: IntentionStatus, to: IntentionStatus) =
            if (to == IntentionStatus.COMPLETED) repository.complete(id, from, "") else repository.changeStatus(id, from, to)

        for (from in IntentionStatus.entries) {
            for (to in IntentionStatus.entries) {
                val id = repository.create("Reading")
                if (from != IntentionStatus.ACTIVE) {
                    assertTrue(move(id, IntentionStatus.ACTIVE, from))
                }
                assertFalse(repository.changeStatus(id, from, IntentionStatus.COMPLETED))
                val canChange = to in allowed.getValue(from)
                assertEquals("Transition $from → $to", canChange, move(id, from, to))
                val expected = if (canChange) to else from
                val completedAt = clock.millis().takeIf {
                    expected == IntentionStatus.COMPLETED || (expected == IntentionStatus.ARCHIVED && from == IntentionStatus.COMPLETED)
                }
                // Only a change that happened counts as an edit (moving into `from` above is one too).
                val modified = clock.millis().takeIf { canChange || from != IntentionStatus.ACTIVE }
                assertEquals(Intention(id, "Reading", clock.millis(), expected, completedAtMillis = completedAt,
                    updatedAtMillis = modified),
                    repository.observeAll().first().first())
            }
        }
    }

    @Test
    fun staleAndMissingStatusChangesReturnFalse() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val id = repository.create("Reading")

        assertTrue(repository.changeStatus(id, IntentionStatus.ACTIVE, IntentionStatus.PAUSED))
        assertFalse(repository.changeStatus(id, IntentionStatus.ACTIVE, IntentionStatus.COMPLETED))
        assertFalse(repository.changeStatus(id + 1, IntentionStatus.ACTIVE, IntentionStatus.ARCHIVED))
        assertEquals(IntentionStatus.PAUSED, repository.observeAll().first().single().status)
    }

    @Test
    fun completionKeepsOutcomeAcrossReopenAndArchive() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val id = repository.create("Git")

        assertTrue(repository.complete(id, IntentionStatus.ACTIVE, "  能獨立處理 rebase  "))
        val done = repository.observeAll().first().single()
        assertEquals(IntentionStatus.COMPLETED, done.status)
        assertEquals("能獨立處理 rebase", done.outcome)
        assertEquals(clock.millis(), done.completedAtMillis)

        assertTrue(repository.changeStatus(id, IntentionStatus.COMPLETED, IntentionStatus.ACTIVE))
        val reopened = repository.observeAll().first().single()
        assertEquals(null, reopened.completedAtMillis)
        assertEquals("能獨立處理 rebase", reopened.outcome)

        assertTrue(repository.complete(id, IntentionStatus.ACTIVE, ""))
        assertTrue(repository.changeStatus(id, IntentionStatus.COMPLETED, IntentionStatus.ARCHIVED))
        val archived = repository.observeAll().first().single()
        assertEquals(clock.millis(), archived.completedAtMillis)
        assertEquals("", archived.outcome)
    }

    @Test
    fun staleOrInvalidCompletionDoesNotWrite() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val id = repository.create("Git")
        assertTrue(repository.changeStatus(id, IntentionStatus.ACTIVE, IntentionStatus.ARCHIVED))
        val original = repository.observeAll().first()

        assertFalse(repository.complete(id, IntentionStatus.ACTIVE, "stale"))
        assertFalse(repository.complete(id, IntentionStatus.ARCHIVED, "archived cannot complete"))
        assertEquals(original, repository.observeAll().first())
    }

    @Test
    fun detailsSavePreservesOtherFieldsAndTagText() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val id = repository.create("Reading")
        val relatedId = repository.create("Writing")
        assertTrue(repository.changeStatus(id, IntentionStatus.ACTIVE, IntentionStatus.PAUSED))
        val original = repository.observeAll().first()
        val tags = listOf("語言,閱讀", "  \"雙引號\"\n", "📝")

        assertTrue(repository.updateDetails(id, "New details", tags, listOf(relatedId, relatedId)))
        assertEquals(
            listOf(original[0], original[1].copy(description = "New details", tags = tags, relatedIds = listOf(relatedId),
                updatedAtMillis = clock.millis())),
            repository.observeAll().first(),
        )
    }

    @Test
    fun invalidDetailsUpdatesDoNotWrite() = runBlocking {
        val repository = IntentionRepository(FakeIntentionDao(), clock)
        val id = repository.create("Reading")
        val original = repository.observeAll().first()
        val missingId = id + 1

        assertFalse(repository.updateDetails(id, "Self relation", emptyList(), listOf(id)))
        assertFalse(repository.updateDetails(id, "Missing relation", emptyList(), listOf(missingId)))
        assertFalse(repository.updateDetails(missingId, "Missing target", emptyList(), emptyList()))
        assertEquals(original, repository.observeAll().first())
    }

    @Test
    fun everyEditRecordsTheLastModifiedTimeButCreationDoesNot() = runBlocking {
        var now = Instant.parse("2026-12-11T12:00:00Z")
        val ticking = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId?) = this
            override fun instant() = now
        }
        val repository = IntentionRepository(FakeIntentionDao(), ticking)
        val id = repository.create("Reading")
        fun modified() = runBlocking { repository.observeAll().first().single { it.id == id }.updatedAtMillis }
        assertEquals(null, modified())

        val steps = listOf<suspend () -> Boolean>(
            { repository.rename(id, "Reading more") },
            { repository.updateDetails(id, "Chapter 3", listOf("書"), emptyList(), java.time.LocalDate.of(2026, 12, 20)) },
            { repository.changeStatus(id, IntentionStatus.ACTIVE, IntentionStatus.PAUSED) },
            { repository.changeStatus(id, IntentionStatus.PAUSED, IntentionStatus.ACTIVE) },
            { repository.complete(id, IntentionStatus.ACTIVE, "") },
        )
        for (step in steps) {
            now = now.plusSeconds(60)
            assertTrue(step())
            assertEquals(now.toEpochMilli(), modified())
        }
        // A refused change leaves the time alone.
        val before = modified()
        now = now.plusSeconds(60)
        assertFalse(repository.changeStatus(id, IntentionStatus.ACTIVE, IntentionStatus.PAUSED))
        assertEquals(before, modified())
    }

    private class FakeIntentionDao(
        private val insertFailure: IllegalStateException? = null,
        private val renameFailure: IllegalStateException? = null,
    ) : IntentionDao {
        private val rows = MutableStateFlow<List<Intention>>(emptyList())
        private var nextId = 1L

        override suspend fun insert(intention: Intention): Long {
            insertFailure?.let { throw it }
            val saved = intention.copy(id = nextId++)
            rows.value = listOf(saved) + rows.value
            return saved.id
        }

        override suspend fun rename(id: Long, title: String, now: Long): Int {
            renameFailure?.let { throw it }
            val current = rows.value
            if (current.none { it.id == id }) return 0
            rows.value = current.map { intention ->
                if (intention.id == id) intention.copy(title = title, updatedAtMillis = now) else intention
            }
            return 1
        }

        override suspend fun changeStatus(id: Long, from: IntentionStatus, to: IntentionStatus, now: Long): Int {
            val current = rows.value
            val target = current.find { it.id == id && it.status == from } ?: return 0
            val completedAt = if (to == IntentionStatus.ACTIVE) null else target.completedAtMillis
            rows.value = current.map { if (it.id == id) target.copy(status = to, completedAtMillis = completedAt, updatedAtMillis = now) else it }
            return 1
        }

        override suspend fun complete(id: Long, from: IntentionStatus, outcome: String, completedAt: Long): Int {
            val current = rows.value
            val target = current.find { it.id == id && it.status == from } ?: return 0
            rows.value = current.map {
                if (it.id == id) target.copy(status = IntentionStatus.COMPLETED, outcome = outcome,
                    completedAtMillis = completedAt, updatedAtMillis = completedAt) else it
            }
            return 1
        }

        override suspend fun countByIds(ids: List<Long>): Int = rows.value.count { it.id in ids }

        override suspend fun updateDetailsColumns(details: IntentionDetails): Int {
            val current = rows.value
            val target = current.find { it.id == details.id } ?: return 0
            val updated = target.copy(
                description = details.description,
                tags = details.tags,
                relatedIds = details.relatedIds,
                deadlineDate = details.deadlineDate,
                updatedAtMillis = details.updatedAtMillis,
            )
            rows.value = current.map { if (it.id == details.id) updated else it }
            return 1
        }

        override fun observeAll() = rows
    }
}
