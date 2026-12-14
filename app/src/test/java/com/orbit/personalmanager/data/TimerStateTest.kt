package com.orbit.personalmanager.data

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerStateTest {
    private val start = Instant.parse("2026-12-12T15:50:00Z").toEpochMilli()
    private val bootElapsed = 100_000L

    @Test
    fun readingAndSavedSegmentsExcludeTimeSpentPaused() {
        val started = timer()
        val paused = started.paused(at(20))
        assertEquals(20_000L, paused.reading(at(42)).elapsedMillis)
        assertFalse(paused.reading(at(42)).running)

        val restored = paused.copy().resumed(at(45))
        val saved = restored.asActivity(at(65))
        assertEquals("synthetic-timer", saved.id)
        assertEquals(40L, saved.durationSeconds)
        assertEquals("$start:${start + 20_000},${start + 45_000}:${start + 65_000}", saved.segments)
    }

    @Test
    fun earlyCountdownStopUsesActualTimeAndExpiryDoesNotStopElapsedTime() {
        val active = timer(countdownSeconds = 3_600)
        val early = active.asActivity(at(900))
        assertEquals(900L, early.durationSeconds)
        assertEquals("COUNTDOWN", early.source)
        assertEquals(2_700_000L, active.reading(at(900)).remainingMillis)

        val afterExpiry = active.reading(at(3_610))
        assertTrue(afterExpiry.expired)
        assertTrue(afterExpiry.running)
        assertEquals(3_610_000L, afterExpiry.elapsedMillis)
    }

    @Test
    fun afterRebootAnUncheckpointedRunSavesUnknownDuration() {
        val active = timer()
        val rebooted = at(900).copy(bootMarker = "new-boot")
        val reading = active.reading(rebooted)
        assertTrue(reading.needsRecovery)
        assertFalse(reading.running)
        assertNull(active.asActivity(rebooted).durationSeconds)
        assertTrue(active.asActivity(rebooted).segments.isEmpty())
    }

    @Test
    fun rebootPreservesCompletedSegmentsAndStartsANewMonotonicAnchor() {
        val active = timer().paused(at(30)).resumed(at(40))
        val rebooted = at(600).copy(bootMarker = "new-boot", elapsedMillis = 1_000)
        val reading = active.reading(rebooted)
        assertTrue(reading.needsRecovery)
        assertEquals(30_000L, reading.elapsedMillis)

        val recovered = active.resumed(rebooted)
        val later = rebooted.copy(wallMillis = rebooted.wallMillis + 15_000, elapsedMillis = 16_000)
        assertTrue(recovered.reading(later).interrupted)
        assertEquals(45L, recovered.asActivity(later).durationSeconds)
    }

    @Test
    fun wallClockJumpDuringTheSameBootPreservesElapsedDuration() {
        val now = at(600).copy(wallMillis = start + 3_600_000)
        val activity = timer().asActivity(now)
        assertFalse(timer().reading(now).needsRecovery)
        assertEquals(600L, activity.durationSeconds)
        assertEquals(start + 600_000, activity.endMillis)
    }

    @Test
    fun spanningMidnightKeepsOneActivityWithItsExactInterval() {
        val activity = timer().asActivity(at(1_200))
        assertEquals("2026-12-12", activity.localDate)
        assertEquals("Asia/Taipei", activity.zoneId)
        assertEquals(1_200L, activity.durationSeconds)
        assertEquals(start, activity.startMillis)
        assertEquals(start + 1_200_000, activity.endMillis)
        assertEquals("$start:${start + 1_200_000}", activity.segments)
        assertEquals(
            mapOf(LocalDate.of(2026, 12, 12) to 600L, LocalDate.of(2026, 12, 13) to 600L),
            activity.dailySeconds(),
        )
    }

    private fun at(seconds: Long) =
        TimerMoment(start + seconds * 1_000, bootElapsed + seconds * 1_000, "first-boot")

    private fun timer(countdownSeconds: Long? = null) = TimerEntity(
        id = "synthetic-timer",
        intentionId = null,
        title = "合成活動",
        plannedSeconds = countdownSeconds,
        startedAt = start,
        zoneId = "Asia/Taipei",
        runningWall = start,
        runningElapsed = bootElapsed,
        runningBoot = "first-boot",
    )
}
