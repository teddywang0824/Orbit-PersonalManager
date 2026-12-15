package com.orbit.personalmanager.data

import androidx.room.ColumnInfo
import androidx.room.Dao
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

enum class Disposition { OPEN, SKIPPED, CLOSED }

data class DailyItem(
    val intention: Intention,
    val disposition: Disposition,
    val reached: Boolean,
    val progressLabel: String,
    val reason: String?,
    val scheduled: Boolean,
    val fraction: Float?,
    val reminderSuppressed: Boolean,
    /** A one-off item on today's list that was completed today; it stays visible as done (ADR 0012). */
    val completedToday: Boolean = false,
    /** The same facts in fewer characters, for rows where the full label would be cut off. */
    val progressShort: String = progressLabel,
    /** Known seconds recorded in the expectation's period, when the expectation is a duration. */
    val durationSeconds: Long? = null,
    /** The duration expectation in seconds; null when there is none or it is not a duration. */
    val targetSeconds: Long? = null,
) {
    /** Still waiting on the user today: the shared definition for Today, the widget and reminders. */
    val open: Boolean get() = disposition == Disposition.OPEN && !reached && !completedToday
}

@Entity(
    tableName = "daily_snapshots",
    primaryKeys = ["intention_id", "local_date"],
    foreignKeys = [ForeignKey(
        entity = Intention::class,
        parentColumns = ["id"],
        childColumns = ["intention_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("local_date")],
)
data class DailySnapshot(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "local_date") val localDate: String,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    @ColumnInfo(name = "tracking_mode") val trackingMode: TrackingMode,
    @ColumnInfo(name = "tracking_period") val trackingPeriod: TrackingPeriod,
    @ColumnInfo(name = "tracking_target") val trackingTarget: String?,
    @ColumnInfo(name = "quantity_unit") val quantityUnit: String?,
    @ColumnInfo(name = "quantity_mode") val quantityMode: QuantityMode?,
    val scheduled: Boolean,
    val disposition: Disposition = Disposition.OPEN,
    val reason: String? = null,
)

@Entity(
    tableName = "daily_decisions",
    foreignKeys = [ForeignKey(
        entity = DailySnapshot::class,
        parentColumns = ["intention_id", "local_date"],
        childColumns = ["intention_id", "local_date"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index(value = ["intention_id", "local_date"])],
)
data class DailyDecision(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "local_date") val localDate: String,
    @ColumnInfo(name = "from_disposition") val from: Disposition,
    @ColumnInfo(name = "to_disposition") val to: Disposition,
    val reason: String?,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
)

@Dao
interface DailyDao {
    @Query("SELECT * FROM daily_snapshots WHERE local_date = :date")
    fun observe(date: String): Flow<List<DailySnapshot>>

    @Query("SELECT * FROM daily_snapshots WHERE local_date = :date")
    suspend fun forDate(date: String): List<DailySnapshot>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(snapshots: List<DailySnapshot>)

    @Query("UPDATE daily_snapshots SET scheduled = 1 WHERE intention_id = :id AND local_date = :date")
    suspend fun markScheduled(id: Long, date: String)

    @Upsert
    suspend fun upsert(snapshot: DailySnapshot)

    @Query(
        """
        UPDATE daily_snapshots SET disposition = :next, reason = :reason
        WHERE intention_id = :id AND local_date = :date AND disposition = :previous
        """,
    )
    suspend fun updateDisposition(
        id: Long,
        date: String,
        previous: Disposition,
        next: Disposition,
        reason: String?,
    ): Int

    @Insert
    suspend fun insertDecision(decision: DailyDecision)

    @Query("SELECT * FROM daily_decisions WHERE intention_id = :id AND local_date = :date ORDER BY id")
    fun observeDecisions(id: Long, date: String): Flow<List<DailyDecision>>
}

internal fun createDailyTables(db: SupportSQLiteDatabase, migrationDate: java.time.LocalDate) {
    db.execSQL(
        """
        CREATE TABLE daily_snapshots (
            intention_id INTEGER NOT NULL, local_date TEXT NOT NULL, zone_id TEXT NOT NULL,
            tracking_mode TEXT NOT NULL, tracking_period TEXT NOT NULL, tracking_target TEXT,
            quantity_unit TEXT, quantity_mode TEXT, scheduled INTEGER NOT NULL,
            disposition TEXT NOT NULL, reason TEXT,
            PRIMARY KEY (intention_id, local_date),
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
    )
    db.execSQL("CREATE INDEX index_daily_snapshots_local_date ON daily_snapshots(local_date)")
    db.execSQL(
        """
        CREATE TABLE daily_decisions (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            intention_id INTEGER NOT NULL, local_date TEXT NOT NULL,
            from_disposition TEXT NOT NULL, to_disposition TEXT NOT NULL,
            reason TEXT, occurred_at INTEGER NOT NULL,
            FOREIGN KEY (intention_id, local_date)
                REFERENCES daily_snapshots(intention_id, local_date) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
    )
    db.execSQL("CREATE INDEX index_daily_decisions_intention_id_local_date ON daily_decisions(intention_id, local_date)")
    createDailyPolicyVersions(db, migrationDate)
}
