package com.orbit.personalmanager.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TimingDerivationTest {
    private val blank = ActivityDraft(intentionId = null, title = "閱讀", date = "2026-12-16")

    @Test
    fun startAndEndGiveTheDurationAcrossMidnight() {
        assertEquals("45", blank.copy(start = "09:15", end = "10:00").deriveTiming(TimingField.END).duration)
        assertEquals("90", blank.copy(start = "23:30", end = "01:00").deriveTiming(TimingField.START).duration)
    }

    @Test
    fun durationMovesTheEndFromTheStartOrTheStartFromTheEnd() {
        assertEquals("09:25", blank.copy(start = "09:00", duration = "25").deriveTiming(TimingField.DURATION).end)
        assertEquals("09:35", blank.copy(end = "10:00", duration = "25").deriveTiming(TimingField.DURATION).start)
        // Leftover seconds stay on the clock so saving never sees a mismatch.
        assertEquals("09:25:30", blank.copy(start = "09:00", duration = "25:30").deriveTiming(TimingField.DURATION).end)
    }

    @Test
    fun aNewStartFillsAnEmptyEndButNeverOverwritesOne() {
        assertEquals("09:30", blank.copy(start = "09:00", duration = "30").deriveTiming(TimingField.START).end)
        val both = blank.copy(start = "09:00", end = "11:00", duration = "30").deriveTiming(TimingField.START)
        assertEquals("11:00", both.end)
        assertEquals("120", both.duration)
    }

    @Test
    fun unknownStaysUnknown() {
        val onlyStart = blank.copy(start = "09:00").deriveTiming(TimingField.START)
        assertEquals("", onlyStart.duration)
        assertEquals("", onlyStart.end)
        assertEquals(blank, blank.copy(duration = "abc").deriveTiming(TimingField.DURATION).copy(duration = ""))
    }

    @Test
    fun renamingATagKeepsItsPlaceAndNeverDuplicates() {
        assertEquals(listOf("學習", "健康"), listOf("Study", "健康").renameTag("Study", "學習"))
        assertEquals(listOf("學習", "健康"), listOf("Study", "學習", "健康").renameTag("Study", "學習"))
    }
}
