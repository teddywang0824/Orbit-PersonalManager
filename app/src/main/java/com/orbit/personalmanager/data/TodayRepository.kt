package com.orbit.personalmanager.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.withTransaction
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi

@Entity(
    tableName = "today_memberships",
    primaryKeys = ["intention_id", "local_date"],
    foreignKeys = [
        ForeignKey(
            entity = Intention::class,
            parentColumns = ["id"],
            childColumns = ["intention_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("local_date")],
)
data class TodayMembership(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "local_date") val localDate: String,
)

@Dao
interface TodayDao {
    @Query("SELECT intention_id FROM today_memberships WHERE local_date = :date")
    fun observeMembers(date: String): Flow<List<Long>>

    @Query("SELECT intention_id FROM today_memberships WHERE local_date = :date")
    suspend fun members(date: String): List<Long>

    @Query("SELECT id FROM intentions WHERE status = 'ACTIVE'")
    suspend fun activeIds(): List<Long>

    /** Saving an item's policy counts as editing the item (its last-modified time). */
    @Query("UPDATE intentions SET updated_at = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(membership: TodayMembership)

    @Query("DELETE FROM today_memberships WHERE local_date = :date AND intention_id = :id")
    suspend fun remove(date: String, id: Long)
}

internal class TodayRepository(
    private val db: IntentionDatabase,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val dao = db.today()
    private val daily = db.daily()
    private val policies = db.policies()
    private val calendar = DailyCalendar(clock, zone)

    fun date(): LocalDate = calendar.date()

    fun nextDayStartMillis(): Long = calendar.nextDayStartMillis()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeDays(date: LocalDate): Flow<List<DailyItem>> {
        val key = date.toString()
        val intentions = db.intentions().observeAll()
        return intentions.map { list -> list.filter { it.status == IntentionStatus.ACTIVE }.map { it.id } }
            .distinctUntilChanged()
            .flatMapLatest {
                db.withTransaction { ensureToday(date) }
                combine(intentions, daily.observe(key), dao.observeMembers(key), db.activities().observeAll()) {
                        all, snapshots, members, activities ->
                    projectDailyItems(date, date == date(), all, snapshots, members, activities)
                }
            }
    }

    fun observe(date: LocalDate): Flow<List<Intention>> = observeDays(date).map { items ->
        items.filter { it.open }.map { it.intention }
    }

    suspend fun snapshot(): Pair<LocalDate, List<Intention>> {
        val date = date()
        return date to observe(date).first()
    }

    suspend fun setMembership(date: LocalDate, id: Long, included: Boolean): Boolean = db.withTransaction {
        if (date != date() || id !in dao.activeIds()) return@withTransaction false
        ensureToday(date)
        val key = date.toString()
        val snapshot = daily.forDate(key).firstOrNull { it.intentionId == id }
        if (snapshot != null && snapshot.disposition != Disposition.OPEN) return@withTransaction false
        if (date != date()) return@withTransaction false
        if (included) {
            dao.add(TodayMembership(id, key))
            if (snapshot == null) {
                val policy = policies.effectiveVersion(id, key)
                daily.insert(listOf(newDailySnapshot(id, date, zone(), policy, scheduled = false)))
            }
        } else {
            if (snapshot?.scheduled == true) return@withTransaction false
            dao.remove(key, id)
        }
        true
    }

    suspend fun decide(
        date: LocalDate,
        id: Long,
        from: Disposition,
        to: Disposition,
        reason: String?,
    ): Boolean = db.withTransaction {
        if (date != date() || !canDecide(from, to) || id !in dao.activeIds()) return@withTransaction false
        ensureToday(date)
        val key = date.toString()
        val item = daily.forDate(key).firstOrNull { it.intentionId == id } ?: return@withTransaction false
        if (!item.scheduled && id !in dao.members(key)) return@withTransaction false
        if (date != date()) return@withTransaction false
        val savedReason = if (to == Disposition.OPEN) null else reason?.trim()?.takeIf { it.isNotEmpty() }
        if (daily.updateDisposition(id, key, from, to, savedReason) != 1) return@withTransaction false
        daily.insertDecision(DailyDecision(
            intentionId = id, localDate = key, from = from, to = to,
            reason = savedReason, occurredAt = clock.millis(),
        ))
        true
    }

    fun observeDecisions(date: LocalDate, id: Long): Flow<List<DailyDecision>> =
        daily.observeDecisions(id, date.toString())

    /**
     * Saves settings. Tracking and schedule changes start tomorrow unless [applyToday]; then today's row takes
     * the new settings too, and is added if the new schedule includes today (ADR 0012 item 20, INT-06).
     */
    suspend fun savePolicy(policy: PolicyEntity, applyToday: Boolean) = db.withTransaction {
        val date = date()
        policies.save(policy, date, applyToday)
        dao.touch(policy.intentionId, clock.millis())
        if (applyToday && policy.intentionId in dao.activeIds()) {
            val prior = daily.forDate(date.toString()).firstOrNull { it.intentionId == policy.intentionId }
            revisedTodaySnapshot(prior, policy.dailyVersion(date), date, zone())?.let { daily.upsert(it) }
        }
    }

    suspend fun effectivePolicy(id: Long, date: LocalDate): PolicyEntity = db.withTransaction {
        val current = policies.get(id) ?: PolicyEntity(id)
        current.withDailyVersion(policies.effectiveVersion(id, date.toString()))
    }

    private suspend fun ensureToday(date: LocalDate) {
        val currentZone = zone()
        if (date != logicalDate(clock.millis(), currentZone)) return
        val key = date.toString()
        val active = dao.activeIds()
        val existing = daily.forDate(key).associateBy { it.intentionId }
        val manual = dao.members(key).toSet()
        val effective = policies.effectiveVersions(key).associateBy { it.intentionId }
        val fresh = mutableListOf<DailySnapshot>()
        for (id in active) {
            val policy = effective[id]
            val scheduled = policy?.matches(date) == true
            val prior = existing[id]
            if (prior == null && (scheduled || id in manual)) {
                fresh.add(newDailySnapshot(id, date, currentZone, policy, scheduled))
            } else if (scheduled && prior?.scheduled == false) {
                daily.markScheduled(id, key)
            }
        }
        if (fresh.isNotEmpty()) daily.insert(fresh)
    }
}

internal class DailyCalendar(
    private val clock: Clock,
    private val zone: () -> ZoneId,
) {
    fun date(): LocalDate = logicalDate(clock.millis(), zone())

    fun nextDayStartMillis(): Long {
        val currentZone = zone()
        return logicalDate(clock.millis(), currentZone).plusDays(1).dayStartMillis(currentZone)
    }
}
