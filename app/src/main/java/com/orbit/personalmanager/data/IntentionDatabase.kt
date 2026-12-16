package com.orbit.personalmanager.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import java.time.LocalDate

@Entity(tableName = "intentions")
data class Intention(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    @ColumnInfo(name = "created_at") val createdAtMillis: Long,
    @ColumnInfo(defaultValue = "'ACTIVE'") val status: IntentionStatus = IntentionStatus.ACTIVE,
    @ColumnInfo(defaultValue = "''") val description: String = "",
    @ColumnInfo(defaultValue = "'[]'") val tags: List<String> = emptyList(),
    @ColumnInfo(name = "related_ids", defaultValue = "'[]'") val relatedIds: List<Long> = emptyList(),
    /** Optional result or reflection written when marking complete; kept when reopened. */
    @ColumnInfo(defaultValue = "''") val outcome: String = "",
    /** Set when the user marks it complete; cleared on reopen. Null for items completed before v7. */
    @ColumnInfo(name = "completed_at") val completedAtMillis: Long? = null,
    /** Optional local date (YYYY-MM-DD) the user wants it done by. A soft marker, never an obligation. */
    @ColumnInfo(name = "deadline_date") val deadlineDate: String? = null,
    /** When the user last changed the item. Null for items not edited since v8; never backfilled. */
    @ColumnInfo(name = "updated_at") val updatedAtMillis: Long? = null,
)

enum class IntentionStatus {
    ACTIVE, PAUSED, COMPLETED, ARCHIVED;

    fun canTransitionTo(target: IntentionStatus): Boolean = when (this) {
        ACTIVE -> target != ACTIVE
        PAUSED, COMPLETED -> target == ACTIVE || target == ARCHIVED
        ARCHIVED -> target == ACTIVE
    }
}

data class IntentionDetails(
    val id: Long,
    val description: String,
    val tags: List<String>,
    @ColumnInfo(name = "related_ids") val relatedIds: List<Long>,
    @ColumnInfo(name = "deadline_date") val deadlineDate: String? = null,
    @ColumnInfo(name = "updated_at") val updatedAtMillis: Long? = null,
)

data class IntentionRelations(
    val id: Long,
    @ColumnInfo(name = "related_ids") val relatedIds: List<Long>,
)

enum class DeleteResult { DELETED, NOT_FOUND, TIMER_RUNNING }

/** What Settings → 資料 clears: every activity record, or everything the app has stored. */
enum class ClearScope { ACTIVITIES, EVERYTHING }

enum class ClearResult { CLEARED, TIMER_RUNNING }

data class IntentionTags(val id: Long, val tags: List<String>)

/** [from] renamed to [to] in a tag list, keeping its position and never leaving a duplicate. */
internal fun List<String>.renameTag(from: String, to: String): List<String> =
    map { if (it == from) to else it }.distinct()

internal fun List<Long>.withoutRelation(id: Long): List<Long> = filter { it != id }

class IntentionListConverters {
    @TypeConverter
    fun encodeTags(tags: List<String>): String = JSONArray(tags).toString()

    @TypeConverter
    fun decodeTags(encoded: String): List<String> {
        val array = JSONArray(encoded)
        return List(array.length()) { array.getString(it) }
    }

    @TypeConverter
    fun encodeRelatedIds(ids: List<Long>): String = JSONArray(ids).toString()

    @TypeConverter
    fun decodeRelatedIds(encoded: String): List<Long> {
        val array = JSONArray(encoded)
        return List(array.length()) { array.getLong(it) }
    }
}

@Dao
interface IntentionDao {
    @Insert
    suspend fun insert(intention: Intention): Long

    @Query("UPDATE intentions SET title = :title, updated_at = :now WHERE id = :id")
    suspend fun rename(id: Long, title: String, now: Long): Int

    /** Reopening clears the completion time; archiving a completed item keeps it. */
    @Query(
        """UPDATE intentions SET status = :to, updated_at = :now,
           completed_at = CASE WHEN :to = 'ACTIVE' THEN NULL ELSE completed_at END
           WHERE id = :id AND status = :from""",
    )
    suspend fun changeStatus(id: Long, from: IntentionStatus, to: IntentionStatus, now: Long): Int

    @Query(
        """UPDATE intentions SET status = 'COMPLETED', outcome = :outcome, completed_at = :completedAt,
           updated_at = :completedAt WHERE id = :id AND status = :from""",
    )
    suspend fun complete(id: Long, from: IntentionStatus, outcome: String, completedAt: Long): Int

    @Query("SELECT COUNT(*) FROM intentions WHERE id IN (:ids)")
    suspend fun countByIds(ids: List<Long>): Int

    @Update(entity = Intention::class)
    suspend fun updateDetailsColumns(details: IntentionDetails): Int

    @Transaction
    suspend fun updateDetails(details: IntentionDetails): Boolean {
        // Keep each query below SQLite's bind parameter limit on older devices.
        for (ids in details.relatedIds.chunked(900)) {
            if (countByIds(ids) != ids.size) return false
        }
        return updateDetailsColumns(details) == 1
    }

    @Query("SELECT * FROM intentions ORDER BY id DESC")
    fun observeAll(): Flow<List<Intention>>
}

/** Permanent deletion (INT-07). Every child table uses RESTRICT, so rows go child-first. */
@Dao
interface IntentionDeletionDao {
    @Query("SELECT COUNT(*) FROM active_timer WHERE intention_id = :id")
    suspend fun timerCount(id: Long): Int

    @Query("UPDATE activity_sessions SET intention_id = NULL WHERE intention_id = :id")
    suspend fun detachActivities(id: Long): Int

    @Query("DELETE FROM activity_sessions WHERE intention_id = :id")
    suspend fun deleteActivities(id: Long): Int

    @Query("DELETE FROM daily_decisions WHERE intention_id = :id")
    suspend fun deleteDecisions(id: Long)

    @Query("DELETE FROM daily_snapshots WHERE intention_id = :id")
    suspend fun deleteSnapshots(id: Long)

    @Query("DELETE FROM today_memberships WHERE intention_id = :id")
    suspend fun deleteMemberships(id: Long)

    @Query("DELETE FROM daily_policy_versions WHERE intention_id = :id")
    suspend fun deletePolicyVersions(id: Long)

    @Query("DELETE FROM intention_policies WHERE intention_id = :id")
    suspend fun deletePolicies(id: Long)

    @Query("DELETE FROM reminder_deliveries WHERE intention_id = :id")
    suspend fun deleteReminderDeliveries(id: Long)

    @Query("DELETE FROM reminder_day_states WHERE intention_id = :id")
    suspend fun deleteReminderDayStates(id: Long)

    @Query("DELETE FROM reminder_activations WHERE intention_id = :id")
    suspend fun deleteReminderActivations(id: Long)

    @Query("DELETE FROM recommendation_feedback WHERE intention_id = :id")
    suspend fun deleteRecommendationFeedback(id: Long)

    @Query("DELETE FROM recommendation_exposures WHERE intention_id = :id")
    suspend fun deleteRecommendationExposures(id: Long)

    @Query("SELECT id, related_ids FROM intentions WHERE id != :id")
    suspend fun relations(id: Long): List<IntentionRelations>

    @Query("UPDATE intentions SET related_ids = :relatedIds WHERE id = :id")
    suspend fun setRelations(id: Long, relatedIds: List<Long>)

    @Query("DELETE FROM intentions WHERE id = :id")
    suspend fun deleteRow(id: Long): Int

    @Query("SELECT COUNT(*) FROM active_timer")
    suspend fun runningTimers(): Int

    @Query("SELECT id FROM intentions")
    suspend fun allIntentionIds(): List<Long>

    @Query("DELETE FROM activity_sessions")
    suspend fun deleteAllActivities(): Int

    @Query("DELETE FROM daily_decisions")
    suspend fun deleteAllDecisions()

    @Query("DELETE FROM daily_snapshots")
    suspend fun deleteAllSnapshots()

    @Query("DELETE FROM today_memberships")
    suspend fun deleteAllMemberships()

    @Query("DELETE FROM daily_policy_versions")
    suspend fun deleteAllPolicyVersions()

    @Query("DELETE FROM intention_policies")
    suspend fun deleteAllPolicies()

    @Query("DELETE FROM reminder_deliveries")
    suspend fun deleteAllReminderDeliveries()

    @Query("DELETE FROM reminder_day_states")
    suspend fun deleteAllReminderDayStates()

    @Query("DELETE FROM reminder_activations")
    suspend fun deleteAllReminderActivations()

    @Query("DELETE FROM recommendation_feedback")
    suspend fun deleteAllRecommendationFeedback()

    @Query("DELETE FROM recommendation_exposures")
    suspend fun deleteAllRecommendationExposures()

    @Query("DELETE FROM intentions")
    suspend fun deleteAllIntentions()

    /**
     * Settings → 資料. [ClearScope.ACTIVITIES] removes every activity record and keeps the items and their
     * policies; [ClearScope.EVERYTHING] also removes every item, policy, daily, reminder and recommendation
     * row. One transaction, and refused while a timer runs so its pending session is never orphaned.
     */
    @Transaction
    suspend fun clear(scope: ClearScope): ClearResult {
        if (runningTimers() > 0) return ClearResult.TIMER_RUNNING
        deleteAllActivities()
        if (scope == ClearScope.EVERYTHING) {
            deleteAllDecisions()
            deleteAllSnapshots()
            deleteAllMemberships()
            deleteAllPolicyVersions()
            deleteAllPolicies()
            deleteAllReminderDeliveries()
            deleteAllReminderDayStates()
            deleteAllReminderActivations()
            deleteAllRecommendationFeedback()
            deleteAllRecommendationExposures()
            deleteAllIntentions()
        }
        return ClearResult.CLEARED
    }

    @Query("SELECT id, tags FROM intentions")
    suspend fun allTags(): List<IntentionTags>

    @Query("UPDATE intentions SET tags = :tags WHERE id = :id")
    suspend fun setTags(id: Long, tags: List<String>): Int

    /** Renames a tag on every item, or removes it when [to] is null. Items themselves are untouched. */
    @Transaction
    suspend fun changeTag(from: String, to: String?): Int {
        val affected = allTags().filter { from in it.tags }
        affected.forEach { row -> setTags(row.id, if (to == null) row.tags - from else row.tags.renameTag(from, to)) }
        return affected.size
    }

    /**
     * Removes the intention and its per-day, policy, reminder and recommendation rows in one transaction.
     * Activities are kept as general activities (their title is already a snapshot) unless [keepActivities]
     * is false. Refuses while a timer for it is running, so a pending session is never orphaned.
     */
    @Transaction
    suspend fun deletePermanently(id: Long, keepActivities: Boolean): DeleteResult {
        if (timerCount(id) > 0) return DeleteResult.TIMER_RUNNING
        if (keepActivities) detachActivities(id) else deleteActivities(id)
        deleteDecisions(id)
        deleteSnapshots(id)
        deleteMemberships(id)
        deletePolicyVersions(id)
        deletePolicies(id)
        deleteReminderDeliveries(id)
        deleteReminderDayStates(id)
        deleteReminderActivations(id)
        deleteRecommendationFeedback(id)
        deleteRecommendationExposures(id)
        relations(id).forEach { row ->
            if (id in row.relatedIds) setRelations(row.id, row.relatedIds.withoutRelation(id))
        }
        return if (deleteRow(id) == 1) DeleteResult.DELETED else DeleteResult.NOT_FOUND
    }
}

@Database(
    entities = [
        Intention::class, TodayMembership::class, PolicyEntity::class,
        ActivitySession::class, TimerEntity::class,
        DailySnapshot::class, DailyDecision::class, DailyPolicyVersion::class,
        ReminderActivation::class, ReminderDayState::class, ReminderDelivery::class,
        RecommendationFeedback::class, RecommendationExposure::class,
    ],
    version = 8,
)
@TypeConverters(IntentionListConverters::class)
abstract class IntentionDatabase : RoomDatabase() {
    abstract fun intentions(): IntentionDao
    abstract fun deletion(): IntentionDeletionDao
    abstract fun today(): TodayDao
    abstract fun policies(): PolicyDao
    abstract fun daily(): DailyDao
    abstract fun activities(): ActivityDao
    abstract fun timers(): TimerDao
    internal abstract fun reminders(): ReminderDao
    abstract fun recommendations(): RecommendationDao

    companion object {
        private var instance: IntentionDatabase? = null
        private val migration1To2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE today_memberships (
                        intention_id INTEGER NOT NULL,
                        local_date TEXT NOT NULL,
                        PRIMARY KEY (intention_id, local_date),
                        FOREIGN KEY (intention_id) REFERENCES intentions(id) ON DELETE RESTRICT
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX index_today_memberships_local_date ON today_memberships(local_date)")
            }
        }
        internal val migration2To3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE intentions ADD COLUMN description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE intentions ADD COLUMN tags TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE intentions ADD COLUMN related_ids TEXT NOT NULL DEFAULT '[]'")
                createPolicyTable(db)
            }
        }

        private val migration3To4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                createActivityTable(db)
                createTimerTable(db)
                createDailyTables(db, LocalDate.now())
            }
        }

        internal val migration4To5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = createReminderTables(db)
        }

        internal val migration5To6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE intention_policies ADD COLUMN recommendation_importance INTEGER")
                createRecommendationFeedbackTable(db)
            }
        }

        internal val migration6To7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE intentions ADD COLUMN outcome TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE intentions ADD COLUMN completed_at INTEGER")
            }
        }

        internal val migration7To8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) = SchemaV8.migrationFrom7.forEach(db::execSQL)
        }

        @Synchronized
        fun get(context: Context): IntentionDatabase {
            return instance ?: Room.databaseBuilder(
                context.applicationContext,
                IntentionDatabase::class.java,
                "orbit.db",
            ).addMigrations(migration1To2, migration2To3, migration3To4, migration4To5, migration5To6, migration6To7, migration7To8)
                .build().also { instance = it }
        }
    }
}
