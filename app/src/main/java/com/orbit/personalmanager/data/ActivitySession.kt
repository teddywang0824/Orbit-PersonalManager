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
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "activity_sessions",
    foreignKeys = [ForeignKey(
        entity = Intention::class,
        parentColumns = ["id"],
        childColumns = ["intention_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index(value = ["local_date"]), Index(value = ["intention_id", "local_date"])],
)
data class ActivitySession(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "intention_id") val intentionId: Long?,
    val title: String,
    @ColumnInfo(name = "local_date") val localDate: String,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Long?,
    @ColumnInfo(name = "start_millis") val startMillis: Long? = null,
    @ColumnInfo(name = "end_millis") val endMillis: Long? = null,
    // Each pair stores an actual, unpaused activity interval as startMillis:endMillis.
    val segments: String = "",
    val progress: String? = null,
    val unit: String? = null,
    @ColumnInfo(name = "quantity_mode") val quantityMode: QuantityMode? = null,
    val note: String = "",
    val source: String = "MANUAL",
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Dao
interface ActivityDao {
    @Query("SELECT * FROM activity_sessions ORDER BY local_date DESC, start_millis DESC, created_at DESC, id DESC")
    fun observeAll(): Flow<List<ActivitySession>>

    @Query("SELECT * FROM activity_sessions WHERE id = :id LIMIT 1")
    suspend fun find(id: String): ActivitySession?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(session: ActivitySession): Long

    @Update
    suspend fun update(session: ActivitySession): Int

    @Query("DELETE FROM activity_sessions WHERE id = :id")
    suspend fun delete(id: String): Int
}

internal fun createActivityTable(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE activity_sessions (
            id TEXT NOT NULL PRIMARY KEY,
            intention_id INTEGER,
            title TEXT NOT NULL,
            local_date TEXT NOT NULL,
            zone_id TEXT NOT NULL,
            duration_seconds INTEGER,
            start_millis INTEGER,
            end_millis INTEGER,
            segments TEXT NOT NULL,
            progress TEXT,
            unit TEXT,
            quantity_mode TEXT,
            note TEXT NOT NULL,
            source TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
    )
    db.execSQL("CREATE INDEX index_activity_sessions_local_date ON activity_sessions (local_date)")
    db.execSQL(
        "CREATE INDEX index_activity_sessions_intention_id_local_date ON activity_sessions (intention_id, local_date)",
    )
}
