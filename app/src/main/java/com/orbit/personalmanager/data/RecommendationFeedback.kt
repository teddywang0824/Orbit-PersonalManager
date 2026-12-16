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
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

enum class RecommendationAction {
    REVIEWED, STARTED_ACTIVITY, LOGGED_ACTIVITY, ADDED_TO_TODAY, SNOOZED,
}

@Entity(
    tableName = "recommendation_feedback",
    foreignKeys = [ForeignKey(
        entity = Intention::class,
        parentColumns = ["id"],
        childColumns = ["intention_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index(value = ["intention_id", "occurred_at"])],
)
data class RecommendationFeedback(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    val action: RecommendationAction,
    @ColumnInfo(name = "occurred_at") val occurredAtMillis: Long,
    @ColumnInfo(name = "reason_codes") val reasonCodes: List<String>,
    @ColumnInfo(name = "snoozed_through") val snoozedThrough: String? = null,
)

@Dao
interface RecommendationDao {
    @Query("SELECT * FROM intention_policies")
    fun observePolicies(): Flow<List<PolicyEntity>>

    @Query(
        """
        SELECT snapshot.* FROM daily_snapshots snapshot
        WHERE snapshot.scheduled = 1 OR snapshot.disposition != 'OPEN'
            OR EXISTS (
                SELECT 1 FROM today_memberships member
                WHERE member.intention_id = snapshot.intention_id
                    AND member.local_date = snapshot.local_date
            )
        ORDER BY snapshot.local_date DESC, snapshot.intention_id
        """,
    )
    fun observeDailySnapshots(): Flow<List<DailySnapshot>>

    @Query("SELECT * FROM recommendation_feedback ORDER BY id DESC")
    fun observeFeedback(): Flow<List<RecommendationFeedback>>

    @Insert
    suspend fun insert(feedback: RecommendationFeedback)

    /** A second exposure for the same item and day is ignored: the table keeps one row per item per day. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExposure(exposure: RecommendationExposure): Long

    @Query("DELETE FROM recommendation_exposures WHERE local_date < :before")
    suspend fun pruneExposures(before: String)

    @Query("SELECT * FROM recommendation_exposures")
    fun observeExposures(): Flow<List<RecommendationExposure>>

    /** The latest recommendation interaction per item: reviewing, starting, logging, adding or snoozing. */
    @Query("SELECT intention_id, MAX(occurred_at) AS occurred_at FROM recommendation_feedback GROUP BY intention_id")
    fun observeLastFeedback(): Flow<List<RecommendationTouch>>
}

data class RecommendationTouch(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "occurred_at") val occurredAtMillis: Long,
)

/** Exposures older than this are deleted; the penalty only looks at the last 7 days. */
internal const val EXPOSURE_KEEP_DAYS = 30L

internal class RecommendationFeedbackRepository(
    private val db: IntentionDatabase,
    private val clock: Clock = Clock.systemUTC(),
    zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val feedback = db.recommendations()
    private val today = TodayRepository(db, clock, zone)

    suspend fun record(intentionId: Long, action: RecommendationAction, reasonCodes: List<String>): Boolean =
        db.withTransaction {
            require(action != RecommendationAction.ADDED_TO_TODAY && action != RecommendationAction.SNOOZED)
            if (db.intentions().countByIds(listOf(intentionId)) != 1) return@withTransaction false
            save(intentionId, action, reasonCodes)
            true
        }

    suspend fun addToToday(date: LocalDate, intentionId: Long, reasonCodes: List<String>): Boolean =
        db.withTransaction {
            if (date != today.date()) return@withTransaction false
            val key = date.toString()
            val snapshot = db.daily().forDate(key).firstOrNull { it.intentionId == intentionId }
            if (snapshot != null && snapshot.disposition != Disposition.OPEN) return@withTransaction false
            if (snapshot?.scheduled == true || intentionId in db.today().members(key) ||
                db.policies().effectiveVersion(intentionId, key)?.matches(date) == true
            ) return@withTransaction false
            if (!today.setMembership(date, intentionId, included = true)) return@withTransaction false
            save(intentionId, RecommendationAction.ADDED_TO_TODAY, reasonCodes)
            true
        }

    suspend fun snooze(
        date: LocalDate,
        intentionId: Long,
        through: LocalDate,
        reasonCodes: List<String>,
    ): Boolean = db.withTransaction {
        if (date != today.date() || through < date || through.year !in 1..9999) return@withTransaction false
        if (intentionId !in db.today().activeIds()) return@withTransaction false
        val policies = db.policies()
        val policy = policies.get(intentionId) ?: PolicyEntity(intentionId)
        if (!policy.recommendationEnabled || date != today.date()) return@withTransaction false
        val throughKey = through.toString()
        if (policy.recommendationSnoozedThrough == throughKey) return@withTransaction true
        policies.save(policy.copy(recommendationSnoozedThrough = throughKey), today = date)
        save(intentionId, RecommendationAction.SNOOZED, reasonCodes, throughKey)
        true
    }

    /**
     * Notes that a recommendation card for [intentionId] was on screen today. Only for today's date and an
     * active item; repeated calls on the same day change nothing. Old rows are pruned at the same time.
     */
    suspend fun recordExposure(date: LocalDate, intentionId: Long): Boolean = db.withTransaction {
        if (date != today.date() || intentionId !in db.today().activeIds()) return@withTransaction false
        val inserted = feedback.insertExposure(RecommendationExposure(intentionId, date.toString(), clock.millis())) != -1L
        feedback.pruneExposures(date.minusDays(EXPOSURE_KEEP_DAYS).toString())
        inserted
    }

    private suspend fun save(
        intentionId: Long,
        action: RecommendationAction,
        reasonCodes: List<String>,
        snoozedThrough: String? = null,
    ) {
        feedback.insert(
            RecommendationFeedback(
                intentionId = intentionId,
                action = action,
                occurredAtMillis = clock.millis(),
                reasonCodes = reasonCodes,
                snoozedThrough = snoozedThrough,
            ),
        )
    }
}

/**
 * A recommendation card that was actually on screen, at most once per item and local day. Used to lower
 * the score of items shown repeatedly without any interaction (ADR 0014). Being shown is not a decision.
 */
@Entity(
    tableName = "recommendation_exposures",
    primaryKeys = ["intention_id", "local_date"],
    foreignKeys = [ForeignKey(
        entity = Intention::class,
        parentColumns = ["id"],
        childColumns = ["intention_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("local_date")],
)
data class RecommendationExposure(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "local_date") val localDate: String,
    @ColumnInfo(name = "shown_at") val shownAtMillis: Long,
)

internal fun createRecommendationFeedbackTable(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE recommendation_feedback (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            intention_id INTEGER NOT NULL,
            action TEXT NOT NULL,
            occurred_at INTEGER NOT NULL,
            reason_codes TEXT NOT NULL,
            snoozed_through TEXT,
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
    )
    db.execSQL(
        "CREATE INDEX index_recommendation_feedback_intention_id_occurred_at " +
            "ON recommendation_feedback(intention_id, occurred_at)",
    )
}
