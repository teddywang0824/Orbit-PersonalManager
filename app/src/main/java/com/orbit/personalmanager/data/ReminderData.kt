package com.orbit.personalmanager.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

internal enum class ReminderKind { TIMED, IDLE, DEADLINE }
internal enum class ReminderResult { RESERVED, FAILED, SENT, EXPIRED }

@Entity(
    tableName = "reminder_activations",
    primaryKeys = ["intention_id", "kind"],
    foreignKeys = [ForeignKey(Intention::class, ["id"], ["intention_id"], onDelete = ForeignKey.RESTRICT)],
)
internal data class ReminderActivation(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    val kind: ReminderKind,
    val fingerprint: String,
    @ColumnInfo(name = "active_since") val activeSince: Long,
)

@Entity(
    tableName = "reminder_day_states",
    primaryKeys = ["intention_id", "local_date"],
    foreignKeys = [ForeignKey(Intention::class, ["id"], ["intention_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("local_date")],
)
internal data class ReminderDayState(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "local_date") val localDate: String,
    @ColumnInfo(name = "muted_at") val mutedAt: Long? = null,
    @ColumnInfo(name = "resumed_at") val resumedAt: Long? = null,
    @ColumnInfo(name = "snoozed_until") val snoozedUntil: Long? = null,
    @ColumnInfo(name = "snooze_source_id") val snoozeSourceId: Long? = null,
)

@Entity(
    tableName = "reminder_deliveries",
    foreignKeys = [ForeignKey(Intention::class, ["id"], ["intention_id"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index(value = ["intention_id", "kind", "occurrence_key"], unique = true), Index("local_date")],
)
internal data class ReminderDelivery(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "local_date") val localDate: String,
    val kind: ReminderKind,
    val fingerprint: String,
    @ColumnInfo(name = "occurrence_key") val occurrenceKey: String,
    @ColumnInfo(name = "scheduled_at") val scheduledAt: Long,
    @ColumnInfo(name = "retry_at") val retryAt: Long?,
    @ColumnInfo(name = "sent_at") val sentAt: Long? = null,
    val result: ReminderResult = ReminderResult.RESERVED,
    @ColumnInfo(name = "possibly_visible") val possiblyVisible: Boolean = true,
)

internal data class ReminderIntention(
    @Embedded val policy: PolicyEntity,
    val title: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "deadline_date") val deadlineDate: String? = null,
)

internal data class ReminderTimestamp(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    val instant: Long,
)

@Dao
internal interface ReminderDao {
    @Query("""
        SELECT policy.*, intention.title, intention.created_at, intention.deadline_date FROM intention_policies policy
        JOIN intentions intention ON intention.id = policy.intention_id
        WHERE intention.status = 'ACTIVE' AND
        (policy.reminder_local_minute IS NOT NULL OR policy.reminder_idle_days IS NOT NULL OR
         (policy.deadline_reminder_days IS NOT NULL AND intention.deadline_date IS NOT NULL))
    """)
    suspend fun activePolicies(): List<ReminderIntention>

    @Query("SELECT EXISTS(SELECT 1 FROM intentions WHERE id = :id AND status = 'ACTIVE')")
    suspend fun isActive(id: Long): Boolean

    @Query("SELECT * FROM activity_sessions WHERE intention_id IN (:ids) AND local_date <= :date")
    suspend fun activities(ids: List<Long>, date: String): List<ActivitySession>

    @Query("SELECT * FROM reminder_activations")
    suspend fun activations(): List<ReminderActivation>

    @Upsert
    suspend fun saveActivation(activation: ReminderActivation)

    @Query("DELETE FROM reminder_activations WHERE intention_id = :id AND kind = :kind")
    suspend fun removeActivation(id: Long, kind: ReminderKind)

    @Query("SELECT * FROM reminder_day_states WHERE local_date = :date")
    suspend fun states(date: String): List<ReminderDayState>

    @Query("SELECT * FROM reminder_day_states WHERE intention_id = :id AND local_date = :date")
    suspend fun state(id: Long, date: String): ReminderDayState?

    @Query("SELECT * FROM reminder_day_states WHERE intention_id = :id AND local_date = :date")
    fun observeState(id: Long, date: String): Flow<ReminderDayState?>

    @Query("SELECT intention_id FROM reminder_day_states WHERE local_date = :date AND muted_at IS NOT NULL")
    fun observeMuted(date: String): Flow<List<Long>>

    @Upsert
    suspend fun saveState(state: ReminderDayState)

    @Query("""
        UPDATE reminder_day_states SET muted_at = NULL, resumed_at = :resumedAt
        WHERE intention_id = :id AND local_date = :date AND muted_at IS NOT NULL
    """)
    suspend fun unmute(id: Long, date: String, resumedAt: Long = System.currentTimeMillis())

    @Query("""
        SELECT intention_id, MAX(occurred_at) AS instant FROM daily_decisions
        WHERE local_date = :date AND to_disposition = 'OPEN' GROUP BY intention_id
    """)
    suspend fun restores(date: String): List<ReminderTimestamp>

    @Query("SELECT * FROM reminder_deliveries WHERE local_date = :date")
    suspend fun deliveries(date: String): List<ReminderDelivery>

    @Query("SELECT * FROM reminder_deliveries WHERE possibly_visible = 1")
    suspend fun possiblyVisible(): List<ReminderDelivery>

    @Query("""
        SELECT * FROM reminder_deliveries
        WHERE intention_id = :id AND local_date = :date AND sent_at IS NOT NULL AND possibly_visible = 1
        ORDER BY sent_at DESC, id DESC LIMIT 1
    """)
    suspend fun lastVisibleDelivery(id: Long, date: String): ReminderDelivery?

    @Query("""
        SELECT EXISTS(SELECT 1 FROM reminder_deliveries WHERE intention_id = :id AND local_date = :date
            AND sent_at IS NOT NULL AND possibly_visible = 1)
    """)
    fun observeSentToday(id: Long, date: String): Flow<Boolean>

    @Query("""
        SELECT intention_id, MAX(sent_at) AS instant FROM reminder_deliveries
        WHERE kind = 'IDLE' AND sent_at >= :cutoff GROUP BY intention_id
    """)
    suspend fun lastIdleSends(cutoff: Long): List<ReminderTimestamp>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun reserve(delivery: ReminderDelivery): Long

    @Query("""
        UPDATE reminder_deliveries SET possibly_visible = 1, retry_at = :retryAt, scheduled_at = :scheduledAt,
            result = 'RESERVED'
        WHERE id = :id AND result IN ('RESERVED', 'FAILED')
    """)
    suspend fun retry(id: Long, retryAt: Long, scheduledAt: Long)

    @Query("""
        UPDATE reminder_deliveries SET result = 'SENT', sent_at = :sentAt,
            retry_at = NULL, possibly_visible = 1 WHERE id = :id
    """)
    suspend fun markSent(id: Long, sentAt: Long)

    @Query("UPDATE reminder_deliveries SET result = 'FAILED' WHERE id = :id AND result = 'RESERVED'")
    suspend fun markFailed(id: Long)

    @Query("""
        UPDATE reminder_deliveries SET result = 'EXPIRED', retry_at = NULL
        WHERE id = :id AND result IN ('RESERVED', 'FAILED')
    """)
    suspend fun expire(id: Long)

    @Query("""
        UPDATE reminder_deliveries SET result = 'EXPIRED', retry_at = NULL
        WHERE local_date != :date AND result IN ('RESERVED', 'FAILED')
    """)
    suspend fun expireOtherDates(date: String)

    @Query("UPDATE reminder_deliveries SET possibly_visible = 0 WHERE intention_id = :id AND possibly_visible = 1")
    suspend fun clearVisible(id: Long)
}

internal fun createReminderTables(db: SupportSQLiteDatabase) {
    db.execSQL("""
        CREATE TABLE reminder_activations (
            intention_id INTEGER NOT NULL, kind TEXT NOT NULL, fingerprint TEXT NOT NULL,
            active_since INTEGER NOT NULL, PRIMARY KEY (intention_id, kind),
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
    """.trimIndent())
    db.execSQL("""
        CREATE TABLE reminder_day_states (
            intention_id INTEGER NOT NULL, local_date TEXT NOT NULL, muted_at INTEGER, resumed_at INTEGER,
            snoozed_until INTEGER, snooze_source_id INTEGER, PRIMARY KEY (intention_id, local_date),
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
    """.trimIndent())
    db.execSQL("CREATE INDEX index_reminder_day_states_local_date ON reminder_day_states(local_date)")
    db.execSQL("""
        CREATE TABLE reminder_deliveries (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, intention_id INTEGER NOT NULL,
            local_date TEXT NOT NULL, kind TEXT NOT NULL, fingerprint TEXT NOT NULL,
            occurrence_key TEXT NOT NULL, scheduled_at INTEGER NOT NULL, retry_at INTEGER, sent_at INTEGER,
            result TEXT NOT NULL, possibly_visible INTEGER NOT NULL,
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
    """.trimIndent())
    db.execSQL("CREATE INDEX index_reminder_deliveries_local_date ON reminder_deliveries(local_date)")
    db.execSQL("""
        CREATE UNIQUE INDEX index_reminder_deliveries_intention_id_kind_occurrence_key
        ON reminder_deliveries(intention_id, kind, occurrence_key)
    """.trimIndent())
}
