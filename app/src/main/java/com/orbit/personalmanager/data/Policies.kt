package com.orbit.personalmanager.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "intention_policies",
    foreignKeys = [ForeignKey(
        entity = Intention::class,
        parentColumns = ["id"],
        childColumns = ["intention_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
)
data class PolicyEntity(
    @PrimaryKey @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "tracking_mode") val trackingMode: TrackingMode = TrackingMode.FREE,
    @ColumnInfo(name = "tracking_period") val trackingPeriod: TrackingPeriod = TrackingPeriod.NONE,
    // DURATION is measured in whole minutes, FREQUENCY in whole occurrences, and QUANTITY in quantityUnit.
    @ColumnInfo(name = "tracking_target") val trackingTarget: String? = null,
    @ColumnInfo(name = "quantity_unit") val quantityUnit: String? = null,
    @ColumnInfo(name = "quantity_mode") val quantityMode: QuantityMode? = null,
    @ColumnInfo(name = "schedule_mode") val scheduleMode: ScheduleMode = ScheduleMode.MANUAL_ONLY,
    @ColumnInfo(name = "schedule_weekdays") val scheduleWeekdays: Int = 0,
    @ColumnInfo(name = "reminder_local_minute") val reminderLocalMinute: Int? = null,
    @ColumnInfo(name = "reminder_weekdays") val reminderWeekdays: Int = ALL_WEEKDAYS,
    @ColumnInfo(name = "reminder_condition") val reminderCondition: ReminderCondition = ReminderCondition.ALWAYS,
    @ColumnInfo(name = "reminder_idle_days") val reminderIdleDays: Int? = null,
    @ColumnInfo(name = "recommendation_enabled") val recommendationEnabled: Boolean = true,
    @ColumnInfo(name = "recommendation_snoozed_through") val recommendationSnoozedThrough: String? = null,
    @ColumnInfo(name = "recommendation_importance") val recommendationImportance: Int? = null,
    /** Days before the deadline to remind (0 = on the day). Null keeps the deadline reminder off. */
    @ColumnInfo(name = "deadline_reminder_days") val deadlineReminderDays: Int? = null,
)

@Entity(
    tableName = "daily_policy_versions",
    primaryKeys = ["intention_id", "effective_date"],
    foreignKeys = [ForeignKey(
        entity = Intention::class,
        parentColumns = ["id"],
        childColumns = ["intention_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
)
data class DailyPolicyVersion(
    @ColumnInfo(name = "intention_id") val intentionId: Long,
    @ColumnInfo(name = "effective_date") val effectiveDate: String,
    @ColumnInfo(name = "tracking_mode") val trackingMode: TrackingMode,
    @ColumnInfo(name = "tracking_period") val trackingPeriod: TrackingPeriod,
    @ColumnInfo(name = "tracking_target") val trackingTarget: String?,
    @ColumnInfo(name = "quantity_unit") val quantityUnit: String?,
    @ColumnInfo(name = "quantity_mode") val quantityMode: QuantityMode?,
    @ColumnInfo(name = "schedule_mode") val scheduleMode: ScheduleMode,
    @ColumnInfo(name = "schedule_weekdays") val scheduleWeekdays: Int,
)

internal fun PolicyEntity.dailyVersion(date: LocalDate) = DailyPolicyVersion(
    intentionId, date.toString(), trackingMode, trackingPeriod, trackingTarget,
    quantityUnit, quantityMode, scheduleMode, scheduleWeekdays,
)

internal fun PolicyEntity.withDailyVersion(version: DailyPolicyVersion?): PolicyEntity = copy(
    trackingMode = version?.trackingMode ?: TrackingMode.FREE,
    trackingPeriod = version?.trackingPeriod ?: TrackingPeriod.NONE,
    trackingTarget = version?.trackingTarget,
    quantityUnit = version?.quantityUnit,
    quantityMode = version?.quantityMode,
    scheduleMode = version?.scheduleMode ?: ScheduleMode.MANUAL_ONLY,
    scheduleWeekdays = version?.scheduleWeekdays ?: 0,
)

enum class TrackingMode {
    FREE, DURATION, QUANTITY, FREQUENCY, COMPLETION;

    val hasMeasure: Boolean get() = this != FREE && this != COMPLETION
}

enum class TrackingPeriod { NONE, DAILY, WEEKLY, TOTAL }
enum class QuantityMode { ABSOLUTE, DELTA }
enum class ScheduleMode { MANUAL_ONLY, DAILY, WEEKLY }
enum class ReminderCondition { ALWAYS, NO_ACTIVITY, BELOW_TARGET }

// The lowest bit represents Monday. The same mapping applies to both weekday settings.
internal const val ALL_WEEKDAYS = 0b1111111

internal enum class PolicyIssue {
    TRACKING_PERIOD, TARGET, QUANTITY_UNIT, QUANTITY_MODE,
    SCHEDULE_WEEKDAYS, REMINDER_TIME, REMINDER_WEEKDAYS, REMINDER_CONDITION,
    IDLE_DAYS, SNOOZE_DATE, RECOMMENDATION_IMPORTANCE,
}

private val DecimalTarget = Regex("[0-9]+(?:\\.[0-9]+)?")
private val LocalDateInput = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

internal fun PolicyEntity.validationIssues(): Set<PolicyIssue> = buildSet {
    if (trackingMode.hasMeasure == (trackingPeriod == TrackingPeriod.NONE)) {
        add(PolicyIssue.TRACKING_PERIOD)
    }
    if (trackingTarget != null && !trackingMode.acceptsTarget(trackingTarget)) {
        add(PolicyIssue.TARGET)
    }
    if (trackingMode == TrackingMode.QUANTITY) {
        if (quantityUnit.isNullOrBlank()) add(PolicyIssue.QUANTITY_UNIT)
        if (quantityMode == null) add(PolicyIssue.QUANTITY_MODE)
    } else {
        if (quantityUnit != null) add(PolicyIssue.QUANTITY_UNIT)
        if (quantityMode != null) add(PolicyIssue.QUANTITY_MODE)
    }
    if (scheduleMode == ScheduleMode.WEEKLY && scheduleWeekdays !in 1..ALL_WEEKDAYS) {
        add(PolicyIssue.SCHEDULE_WEEKDAYS)
    }
    if (reminderLocalMinute != null) {
        if (reminderLocalMinute !in 0..1439) add(PolicyIssue.REMINDER_TIME)
        if (reminderWeekdays !in 1..ALL_WEEKDAYS) add(PolicyIssue.REMINDER_WEEKDAYS)
        if (reminderCondition == ReminderCondition.BELOW_TARGET && trackingTarget == null) {
            add(PolicyIssue.REMINDER_CONDITION)
        }
    }
    if (reminderIdleDays != null && reminderIdleDays <= 0) add(PolicyIssue.IDLE_DAYS)
    if (recommendationSnoozedThrough != null && !isPolicyDate(recommendationSnoozedThrough)) {
        add(PolicyIssue.SNOOZE_DATE)
    }
    if (recommendationImportance != null && recommendationImportance !in 1..5) {
        add(PolicyIssue.RECOMMENDATION_IMPORTANCE)
    }
}

private fun TrackingMode.acceptsTarget(value: String): Boolean = when (this) {
    TrackingMode.DURATION, TrackingMode.FREQUENCY -> value.toIntOrNull()?.let { it > 0 } == true
    TrackingMode.QUANTITY -> DecimalTarget.matches(value) && value.any { it in '1'..'9' }
    TrackingMode.FREE, TrackingMode.COMPLETION -> false
}

private fun isPolicyDate(value: String): Boolean {
    if (!LocalDateInput.matches(value)) return false
    return try {
        LocalDate.parse(value).year > 0
    } catch (_: DateTimeParseException) {
        false
    }
}

@Dao
abstract class PolicyDao {
    @Query("SELECT * FROM intention_policies WHERE intention_id = :id")
    abstract fun observe(id: Long): Flow<PolicyEntity?>

    @Query("SELECT * FROM intention_policies WHERE intention_id = :id")
    abstract suspend fun get(id: Long): PolicyEntity?

    @Query(
        """
        SELECT * FROM daily_policy_versions
        WHERE intention_id = :id AND effective_date <= :date
        ORDER BY effective_date DESC LIMIT 1
        """,
    )
    abstract suspend fun effectiveVersion(id: Long, date: String): DailyPolicyVersion?

    @Query(
        """
        SELECT version.* FROM daily_policy_versions version
        WHERE version.effective_date = (
            SELECT MAX(candidate.effective_date) FROM daily_policy_versions candidate
            WHERE candidate.intention_id = version.intention_id AND candidate.effective_date <= :date
        )
        """,
    )
    abstract suspend fun effectiveVersions(date: String): List<DailyPolicyVersion>

    @Transaction
    open suspend fun save(
        policy: PolicyEntity,
        today: LocalDate = logicalDate(System.currentTimeMillis(), java.time.ZoneId.systemDefault()),
        applyToday: Boolean = false,
    ) {
        val issues = policy.validationIssues()
        require(issues.isEmpty()) { "Invalid policy settings: $issues" }
        if (applyToday) {
            // A change pending from an earlier "從明天開始" is replaced by this one, which starts today.
            deleteVersionsAfter(policy.intentionId, today.toString())
            upsertVersion(policy.dailyVersion(today))
        } else {
            val tomorrow = today.plusDays(1)
            val current = get(policy.intentionId) ?: PolicyEntity(policy.intentionId)
            val nextVersion = policy.dailyVersion(tomorrow)
            if (current.dailyVersion(tomorrow) != nextVersion) upsertVersion(nextVersion)
        }
        upsert(policy)
    }

    @Query("DELETE FROM daily_policy_versions WHERE intention_id = :id AND effective_date > :date")
    protected abstract suspend fun deleteVersionsAfter(id: Long, date: String)

    @Upsert
    protected abstract suspend fun upsert(policy: PolicyEntity)

    @Upsert
    protected abstract suspend fun upsertVersion(version: DailyPolicyVersion)
}

internal fun createDailyPolicyVersions(db: SupportSQLiteDatabase, migrationDate: LocalDate) {
    db.execSQL(
        """
        CREATE TABLE daily_policy_versions (
            intention_id INTEGER NOT NULL, effective_date TEXT NOT NULL,
            tracking_mode TEXT NOT NULL, tracking_period TEXT NOT NULL, tracking_target TEXT,
            quantity_unit TEXT, quantity_mode TEXT, schedule_mode TEXT NOT NULL,
            schedule_weekdays INTEGER NOT NULL,
            PRIMARY KEY (intention_id, effective_date),
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
    )
    db.execSQL(
        """
        INSERT INTO daily_policy_versions (
            intention_id, effective_date, tracking_mode, tracking_period, tracking_target,
            quantity_unit, quantity_mode, schedule_mode, schedule_weekdays
        )
        SELECT intention_id, ?, tracking_mode, tracking_period, tracking_target,
            quantity_unit, quantity_mode, schedule_mode, schedule_weekdays
        FROM intention_policies
        """.trimIndent(),
        arrayOf(migrationDate.toString()),
    )
}

internal fun createPolicyTable(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE intention_policies (
            intention_id INTEGER NOT NULL,
            tracking_mode TEXT NOT NULL,
            tracking_period TEXT NOT NULL,
            tracking_target TEXT,
            quantity_unit TEXT,
            quantity_mode TEXT,
            schedule_mode TEXT NOT NULL,
            schedule_weekdays INTEGER NOT NULL,
            reminder_local_minute INTEGER,
            reminder_weekdays INTEGER NOT NULL,
            reminder_condition TEXT NOT NULL,
            reminder_idle_days INTEGER,
            recommendation_enabled INTEGER NOT NULL,
            recommendation_snoozed_through TEXT,
            PRIMARY KEY (intention_id),
            FOREIGN KEY (intention_id) REFERENCES intentions(id) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
    )
}
