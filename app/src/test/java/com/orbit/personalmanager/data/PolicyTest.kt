package com.orbit.personalmanager.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyTest {
    @Test
    fun defaultPolicyHasNoAutomaticScheduleOrReminders() {
        val policy = PolicyEntity(intentionId = 1)

        assertEquals(TrackingMode.FREE, policy.trackingMode)
        assertEquals(ScheduleMode.MANUAL_ONLY, policy.scheduleMode)
        assertNull(policy.reminderLocalMinute)
        assertNull(policy.reminderIdleDays)
        assertTrue(policy.recommendationEnabled)
        assertTrue(policy.validationIssues().isEmpty())
    }

    @Test
    fun dailyTargetDoesNotRequireAnAutomaticScheduleOrRecommendation() {
        val policy = PolicyEntity(
            intentionId = 1,
            trackingMode = TrackingMode.DURATION,
            trackingPeriod = TrackingPeriod.DAILY,
            trackingTarget = "60",
            reminderLocalMinute = 19 * 60,
            reminderCondition = ReminderCondition.BELOW_TARGET,
            reminderIdleDays = 7,
            recommendationEnabled = false,
        )

        assertTrue(policy.validationIssues().isEmpty())
        assertEquals(ScheduleMode.MANUAL_ONLY, policy.scheduleMode)
        assertFalse(policy.recommendationEnabled)
    }

    @Test
    fun weeklyScheduleAndTimedReminderValidateTheirOwnWeekdays() {
        val policy = PolicyEntity(
            intentionId = 1,
            scheduleMode = ScheduleMode.WEEKLY,
            scheduleWeekdays = 0b1000001,
            reminderLocalMinute = 0,
            reminderWeekdays = 0,
        )

        assertEquals(setOf(PolicyIssue.REMINDER_WEEKDAYS), policy.validationIssues())
        assertEquals(
            setOf(PolicyIssue.SCHEDULE_WEEKDAYS),
            policy.copy(scheduleWeekdays = 0, reminderWeekdays = 0b0000010).validationIssues(),
        )
    }

    @Test
    fun quantityNeedsAUnitAndSupportsAPositiveFractionalTarget() {
        val policy = PolicyEntity(
            intentionId = 1,
            trackingMode = TrackingMode.QUANTITY,
            trackingPeriod = TrackingPeriod.TOTAL,
            trackingTarget = "2.5",
            quantityMode = QuantityMode.DELTA,
        )

        assertEquals(setOf(PolicyIssue.QUANTITY_UNIT), policy.validationIssues())
        assertTrue(policy.copy(quantityUnit = "公里").validationIssues().isEmpty())
        assertEquals(
            setOf(PolicyIssue.TARGET),
            policy.copy(quantityUnit = "公里", trackingTarget = "0.0").validationIssues(),
        )
    }

    @Test
    fun validatesReminderBoundsAndCalendarDate() {
        val policy = PolicyEntity(
            intentionId = 1,
            reminderLocalMinute = 1440,
            reminderCondition = ReminderCondition.BELOW_TARGET,
            reminderIdleDays = 0,
            recommendationSnoozedThrough = "2026-02-29",
        )

        assertEquals(
            setOf(
                PolicyIssue.REMINDER_TIME, PolicyIssue.REMINDER_CONDITION,
                PolicyIssue.IDLE_DAYS, PolicyIssue.SNOOZE_DATE,
            ),
            policy.validationIssues(),
        )
        assertTrue(policy.copy(
            reminderLocalMinute = 1439,
            reminderCondition = ReminderCondition.NO_ACTIVITY,
            reminderIdleDays = 1,
            recommendationSnoozedThrough = "2028-02-29",
        ).validationIssues().isEmpty())
    }

    @Test
    fun recommendationImportanceIsOptionalAndDoesNotChangeDailyPolicyVersions() = runBlocking {
        val dao = RecordingPolicyDao()
        val policy = PolicyEntity(intentionId = 1)
        assertNull(policy.recommendationImportance)
        assertTrue(policy.validationIssues().isEmpty())
        for (importance in listOf(1, 3, 5)) {
            dao.save(policy.copy(recommendationImportance = importance))
            assertEquals(importance, dao.get(1)?.recommendationImportance)
        }
        assertTrue(dao.versions.isEmpty())
        for (importance in listOf(0, 6)) {
            assertEquals(
                setOf(PolicyIssue.RECOMMENDATION_IMPORTANCE),
                policy.copy(recommendationImportance = importance).validationIssues(),
            )
        }
    }

    @Test
    fun rejectsInvalidSaveBeforeWriting() = runBlocking {
        val dao = RecordingPolicyDao()
        val policy = PolicyEntity(intentionId = 1)
        dao.save(policy)

        val failure = runCatching {
            dao.save(policy.copy(trackingTarget = "10"))
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
        assertEquals(listOf(policy), dao.writes)
    }

    @Test
    fun trackingAndScheduleStartTomorrowWhileOtherSettingsSaveImmediately() = runBlocking {
        val dao = RecordingPolicyDao()
        val today = java.time.LocalDate.parse("2026-12-14")
        val revised = PolicyEntity(
            intentionId = 1, trackingMode = TrackingMode.DURATION, trackingPeriod = TrackingPeriod.DAILY,
            trackingTarget = "60", scheduleMode = ScheduleMode.DAILY, reminderLocalMinute = 300,
        )

        dao.save(revised, today)
        assertEquals(null, dao.effectiveVersion(1, today.toString()))
        assertEquals(300, dao.get(1)?.reminderLocalMinute)
        assertEquals(revised.dailyVersion(today.plusDays(1)), dao.effectiveVersion(1, today.plusDays(1).toString()))

        dao.save(revised.copy(reminderLocalMinute = null), today.plusDays(1))
        assertEquals(1, dao.versions.size)
        assertEquals(null, dao.get(1)?.reminderLocalMinute)
    }

    @Test
    fun applyingTodayReplacesAChangeWaitingForTomorrow() = runBlocking {
        val dao = RecordingPolicyDao()
        val today = java.time.LocalDate.parse("2026-12-14")
        val daily = PolicyEntity(
            intentionId = 1, trackingMode = TrackingMode.DURATION, trackingPeriod = TrackingPeriod.DAILY,
            trackingTarget = "60", scheduleMode = ScheduleMode.DAILY,
        )
        dao.save(daily, today)
        val weekly = daily.copy(trackingPeriod = TrackingPeriod.WEEKLY, trackingTarget = "300")
        dao.save(weekly, today, applyToday = true)

        assertEquals(weekly.dailyVersion(today), dao.effectiveVersion(1, today.toString()))
        assertEquals(weekly.dailyVersion(today), dao.effectiveVersion(1, today.plusDays(1).toString()))
        assertEquals(1, dao.versions.size)
        // Yesterday's version is history and stays untouched.
        assertEquals(null, dao.effectiveVersion(1, today.minusDays(1).toString()))
    }

    private class RecordingPolicyDao : PolicyDao() {
        val writes = mutableListOf<PolicyEntity>()
        val versions = mutableListOf<DailyPolicyVersion>()

        override fun observe(id: Long): Flow<PolicyEntity?> = flowOf(null)

        override suspend fun get(id: Long): PolicyEntity? = writes.lastOrNull { it.intentionId == id }

        override suspend fun effectiveVersion(id: Long, date: String): DailyPolicyVersion? =
            versions.filter { it.intentionId == id && it.effectiveDate <= date }.maxByOrNull { it.effectiveDate }

        override suspend fun effectiveVersions(date: String): List<DailyPolicyVersion> =
            versions.map { it.intentionId }.distinct().mapNotNull { effectiveVersion(it, date) }

        override suspend fun upsert(policy: PolicyEntity) {
            writes += policy
        }

        override suspend fun deleteVersionsAfter(id: Long, date: String) {
            versions.removeAll { it.intentionId == id && it.effectiveDate > date }
        }

        override suspend fun upsertVersion(version: DailyPolicyVersion) {
            versions.removeAll { it.intentionId == version.intentionId && it.effectiveDate == version.effectiveDate }
            versions += version
        }
    }
}
