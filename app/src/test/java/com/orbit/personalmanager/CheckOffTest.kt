package com.orbit.personalmanager

import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.IntentionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckOffTest {
    @Test
    fun onlyActiveOneOffItemsShowACheckbox() {
        val expected = mapOf(
            IntentionStatus.ACTIVE to true,
            IntentionStatus.PAUSED to false,
            IntentionStatus.COMPLETED to false,
            IntentionStatus.ARCHIVED to false,
        )
        expected.forEach { (status, allowed) ->
            assertEquals("$status", allowed, canCheckOff(Intention(1, "買牛奶", 0, status), setOf(1L)))
        }
    }

    @Test
    fun itemsWithOtherTrackingModesCompleteOnlyThroughMore() {
        val item = Intention(1, "閱讀", 0, IntentionStatus.ACTIVE)
        assertEquals(false, canCheckOff(item, emptySet()))
        assertEquals(false, canCheckOff(item, setOf(2L)))
    }
}
