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
        assertEquals(2, widgetCapacity(204, 4))
        assertEquals(3, widgetCapacity(212, 3))
        assertEquals(5, widgetCapacity(340, 9))
        assertEquals(1, widgetCapacity(0, 2))
    }
}
