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
)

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

    @Query("UPDATE intentions SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String): Int

    /** Reopening clears the completion time; archiving a completed item keeps it. */
    @Query(
        """UPDATE intentions SET status = :to,
           completed_at = CASE WHEN :to = 'ACTIVE' THEN NULL ELSE completed_at END
           WHERE id = :id AND status = :from""",
    )
    suspend fun changeStatus(id: Long, from: IntentionStatus, to: IntentionStatus): Int

    @Query(
        """UPDATE intentions SET status = 'COMPLETED', outcome = :outcome, completed_at = :completedAt
           WHERE id = :id AND status = :from""",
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

@Database(
    entities = [
        Intention::class, TodayMembership::class, PolicyEntity::class,
        ActivitySession::class, TimerEntity::class,
        DailySnapshot::class, DailyDecision::class, DailyPolicyVersion::class,
        ReminderActivation::class, ReminderDayState::class, ReminderDelivery::class,
        RecommendationFeedback::class,
    ],
    version = 7,
)
@TypeConverters(IntentionListConverters::class)
abstract class IntentionDatabase : RoomDatabase() {
    abstract fun intentions(): IntentionDao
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

        @Synchronized
        fun get(context: Context): IntentionDatabase {
            return instance ?: Room.databaseBuilder(
                context.applicationContext,
                IntentionDatabase::class.java,
                "orbit.db",
            ).addMigrations(migration1To2, migration2To3, migration3To4, migration4To5, migration5To6, migration6To7)
                .build().also { instance = it }
        }
    }
}
