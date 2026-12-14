package com.orbit.personalmanager.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderSettingsTest {
    @Test
    fun missingPreferencesUseReminderDefaults() {
        assertEquals(
            ReminderSettings(quietStart = null, quietEnd = null, dailyLimit = 0, cooldownHours = 24),
            decodeReminderSettings(emptyMap<String, Int>()),
        )
    }

    @Test
    fun readsOvernightWindowAndUserLimits() {
        assertEquals(
            ReminderSettings(quietStart = 22 * 60, quietEnd = 0, dailyLimit = 3, cooldownHours = 0),
            decodeReminderSettings(
                mapOf("quiet_start" to 22 * 60, "quiet_end" to 0, "daily_limit" to 3, "cooldown_hours" to 0),
            ),
        )
    }

    @Test
    fun invalidStoredValuesFallBackIndependently() {
        assertEquals(
            ReminderSettings(dailyLimit = 2),
            decodeReminderSettings(
                mapOf("quiet_start" to 22 * 60, "quiet_end" to "07:00", "daily_limit" to 2, "cooldown_hours" to -1),
            ),
        )
    }

    @Test
    fun quietWindowRequiresDifferentValidTimesOrBothAbsent() {
        assertTrue(validQuietHours(null, null))
        assertTrue(validQuietHours(0, 1439))
        assertTrue(validQuietHours(1439, 0))
        assertFalse(validQuietHours(null, 360))
        assertFalse(validQuietHours(360, null))
        assertFalse(validQuietHours(360, 360))
        assertFalse(validQuietHours(-1, 1439))
        assertFalse(validQuietHours(0, 1440))
    }
}
