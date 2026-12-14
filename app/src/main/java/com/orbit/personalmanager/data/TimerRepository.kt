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
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "active_timer",
    foreignKeys = [ForeignKey(
        entity = Intention::class,
        parentColumns = ["id"],
        childColumns = ["intention_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index(value = ["intention_id"])],
)
data class TimerEntity(
    val id: String,
    @ColumnInfo(name = "intention_id") val intentionId: Long?,
    val title: String,
    @ColumnInfo(name = "planned_seconds") val plannedSeconds: Long?,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "zone_id") val zoneId: String,
    @ColumnInfo(name = "running_wall") val runningWall: Long?,
    @ColumnInfo(name = "running_elapsed") val runningElapsed: Long?,
    @ColumnInfo(name = "running_boot") val runningBoot: String?,
    @ColumnInfo(name = "segments") val segments: String = "",
    @ColumnInfo(name = "interrupted") val interrupted: Boolean = false,
    @ColumnInfo(name = "expiry_notified") val expiryNotified: Boolean = false,
    @PrimaryKey val slot: Int = 1,
)

@Dao
interface TimerDao {
    @Query("SELECT * FROM active_timer WHERE slot = 1")
    fun observe(): Flow<TimerEntity?>

    @Query("SELECT * FROM active_timer WHERE slot = 1")
    suspend fun current(): TimerEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(timer: TimerEntity): Long

    @Update
    suspend fun update(timer: TimerEntity): Int

    @Query("DELETE FROM active_timer WHERE slot = 1 AND id = :id")
    suspend fun delete(id: String): Int
}

internal fun createTimerTable(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE active_timer (
            id TEXT NOT NULL,
            intention_id INTEGER,
            title TEXT NOT NULL,
            planned_seconds INTEGER,
            started_at INTEGER NOT NULL,
            zone_id TEXT NOT NULL,
            running_wall INTEGER,
            running_elapsed INTEGER,
            running_boot TEXT,
            segments TEXT NOT NULL,
            interrupted INTEGER NOT NULL,
            expiry_notified INTEGER NOT NULL,
            slot INTEGER NOT NULL,
            PRIMARY KEY (slot),
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
    )
    db.execSQL("CREATE INDEX index_active_timer_intention_id ON active_timer(intention_id)")
}

internal data class TimerMoment(
    val wallMillis: Long,
    val elapsedMillis: Long,
    val bootMarker: String,
)

internal data class TimerReading(
    val elapsedMillis: Long,
    val remainingMillis: Long?,
    val running: Boolean,
    val needsRecovery: Boolean,
    val interrupted: Boolean,
) {
    val expired: Boolean get() = remainingMillis == 0L
}

private data class TimerSpan(val start: Long, val end: Long) {
    val durationMillis: Long get() = end - start

    fun encode(): String = "$start:$end"
}

private fun String.timerSpans(): List<TimerSpan> = if (isEmpty()) {
    emptyList()
} else {
    split(',').map { span ->
        TimerSpan(span.substringBefore(':').toLong(), span.substringAfter(':').toLong())
    }
}

private fun TimerEntity.runningSpan(now: TimerMoment): TimerSpan? {
    val wall = runningWall ?: return null
    val elapsed = runningElapsed ?: return null
    if (runningBoot != now.bootMarker || now.elapsedMillis < elapsed) return null
    // Anchor the interval to its original wall time and measure its length monotonically.
    return TimerSpan(wall, wall + (now.elapsedMillis - elapsed))
}

internal fun TimerEntity.reading(now: TimerMoment): TimerReading {
    val active = runningSpan(now)
    val elapsed = segments.timerSpans().sumOf(TimerSpan::durationMillis) + (active?.durationMillis ?: 0L)
    val needsRecovery = active == null && runningWall != null
    return TimerReading(
        elapsedMillis = elapsed,
        remainingMillis = plannedSeconds?.let { (it * 1_000 - elapsed).coerceAtLeast(0) },
        running = active != null,
        needsRecovery = needsRecovery,
        interrupted = needsRecovery || interrupted,
    )
}

internal fun TimerEntity.paused(now: TimerMoment): TimerEntity {
    if (runningWall == null) return this
    val span = runningSpan(now)
    return copy(
        runningWall = null,
        runningElapsed = null,
        runningBoot = null,
        segments = when {
            span == null -> segments
            segments.isEmpty() -> span.encode()
            else -> "$segments,${span.encode()}"
        },
        interrupted = interrupted || span == null,
    )
}

internal fun TimerEntity.resumed(now: TimerMoment): TimerEntity {
    if (runningSpan(now) != null) return this
    return copy(
        runningWall = now.wallMillis,
        runningElapsed = now.elapsedMillis,
        runningBoot = now.bootMarker,
        interrupted = interrupted || runningWall != null,
    )
}

internal fun TimerEntity.asActivity(now: TimerMoment): ActivitySession {
    val paused = paused(now)
    val spans = paused.segments.timerSpans()
    val zone = ZoneId.of(zoneId)
    return ActivitySession(
        id = id,
        intentionId = intentionId,
        title = title,
        localDate = Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate().toString(),
        zoneId = zoneId,
        durationSeconds = if (spans.isEmpty() && paused.interrupted) {
            null
        } else {
            spans.sumOf(TimerSpan::durationMillis) / 1_000
        },
        startMillis = spans.minOfOrNull { it.start },
        endMillis = spans.maxOfOrNull { it.end },
        segments = paused.segments,
        source = if (plannedSeconds == null) "STOPWATCH" else "COUNTDOWN",
        createdAt = now.wallMillis,
    )
}

internal class TimerRepository(
    private val database: IntentionDatabase,
    private val now: () -> TimerMoment,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val dao = database.timers()

    fun observe(): Flow<TimerEntity?> = dao.observe()

    suspend fun current(): TimerEntity? = dao.current()

    suspend fun start(intentionId: Long?, title: String, plannedSeconds: Long?) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty())
        require(plannedSeconds == null || plannedSeconds in 1..(Long.MAX_VALUE / 1_000))
        database.withTransaction {
            val moment = now()
            dao.insert(TimerEntity(
                id = UUID.randomUUID().toString(),
                intentionId = intentionId,
                title = cleanTitle,
                plannedSeconds = plannedSeconds,
                startedAt = moment.wallMillis,
                zoneId = zone().id,
                runningWall = moment.wallMillis,
                runningElapsed = moment.elapsedMillis,
                runningBoot = moment.bootMarker,
            ))
        }
    }

    suspend fun pause(id: String) = update(id) { it.paused(now()) }

    suspend fun resume(id: String) = update(id) { it.resumed(now()) }

    suspend fun stop(id: String): Boolean = database.withTransaction {
        val timer = dao.current()?.takeIf { it.id == id } ?: return@withTransaction false
        database.activities().insert(timer.asActivity(now()))
        dao.delete(id)
        true
    }

    suspend fun discard(id: String): Boolean = dao.delete(id) > 0

    suspend fun markExpiry(id: String): Boolean = database.withTransaction {
        val timer = dao.current()?.takeIf { it.id == id && !it.expiryNotified }
            ?: return@withTransaction false
        val reading = timer.reading(now())
        if (!reading.running || !reading.expired) return@withTransaction false
        dao.update(timer.copy(expiryNotified = true)) == 1
    }

    private suspend fun update(id: String, change: (TimerEntity) -> TimerEntity) {
        database.withTransaction {
            dao.current()?.takeIf { it.id == id }?.let { timer ->
                val next = change(timer)
                if (next != timer) dao.update(next)
            }
        }
    }
}
