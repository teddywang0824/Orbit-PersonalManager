package com.orbit.personalmanager.widget

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WidgetActionTest {
    @Test fun onlyAcceptSameDateAndPositiveLong() {
        val date = LocalDate.of(2026, 12, 13)
        val path = listOf(date.toString(), "4294967296")
        assertEquals(4294967296L, currentWidgetTarget(path, date))
        assertNull(currentWidgetTarget(path, date.plusDays(1)))
        assertNull(currentWidgetTarget(path, date.minusDays(1)))
        assertNull(currentWidgetTarget(emptyList(), date))
        listOf("0", "-1", "bad").forEach { assertNull(currentWidgetTarget(listOf(date.toString(), it), date)) }
    }

    @Test fun sizeReservesMoreLinkOnlyWhenNecessary() {
        assertEquals(2, widgetCapacity(204, 2))
        assertEquals(1, widgetCapacity(204, 4))
        assertEquals(3, widgetCapacity(250, 3))
        assertEquals(5, widgetCapacity(400, 9))
        assertEquals(1, widgetCapacity(0, 2))
    }

    @Test fun startIsRefusedForAnotherDayOrAnItemNoLongerOpen() {
        val date = LocalDate.of(2026, 12, 15)
        val path = listOf(date.toString(), "7")
        assertEquals(WidgetStart.Start(7), widgetStart(path, date, listOf(3L, 7L)))
        // Drawn yesterday: nothing starts, even though id 7 is open today.
        assertEquals(WidgetStart.Stale, widgetStart(listOf(date.minusDays(1).toString(), "7"), date, listOf(7L)))
        assertEquals(WidgetStart.Stale, widgetStart(emptyList(), date, listOf(7L)))
        // Skipped or reached since the widget was drawn.
        assertEquals(WidgetStart.NotOpen, widgetStart(path, date, listOf(3L)))
    }

    @Test fun durationUsesMinutePrecision() {
        val text = { id: Int, args: Array<out Any> -> "$id:${args.joinToString(",")}" }
        assertEquals("${com.orbit.personalmanager.R.string.duration_under_minute}:", widgetDuration(30, text))
        assertEquals("${com.orbit.personalmanager.R.string.duration_minutes}:25", widgetDuration(25 * 60 + 59, text))
        assertEquals("${com.orbit.personalmanager.R.string.duration_hours}:2", widgetDuration(7200, text))
        assertEquals("${com.orbit.personalmanager.R.string.duration_hours_minutes}:1,5", widgetDuration(3900, text))
    }
}
