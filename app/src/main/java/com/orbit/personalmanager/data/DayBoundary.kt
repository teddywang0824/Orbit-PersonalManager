package com.orbit.personalmanager.data

import android.content.Context
import androidx.core.content.edit
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * When a day starts, in minutes after local midnight. Someone who stays up past midnight can set 04:00 so a late
 * evening still counts as the same day. Default 00:00 (SPEC §529). Saved activity dates are never re-assigned
 * when this changes; only new records and today's view follow the new boundary.
 */
object DayStart {
    const val MAX_MINUTES = 6 * 60
    private const val PREFS = "orbit_settings"
    private const val KEY = "day_start_minutes"

    @Volatile
    var minutes: Int = 0
        private set

    val choices: List<Int> = (0..MAX_MINUTES step 60).toList()

    fun load(context: Context) {
        minutes = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY, 0).coerceIn(0, MAX_MINUTES)
    }

    fun save(context: Context, value: Int) {
        val clamped = value.coerceIn(0, MAX_MINUTES)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putInt(KEY, clamped) }
        minutes = clamped
    }

    /** For tests only. */
    internal fun set(value: Int) {
        minutes = value.coerceIn(0, MAX_MINUTES)
    }
}

/** The Orbit day an instant belongs to: wall-clock time shifted back by the day start. */
fun logicalDate(millis: Long, zone: ZoneId, offset: Int = DayStart.minutes): LocalDate =
    Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime().minusMinutes(offset.toLong()).toLocalDate()

/** Wall-clock start of an Orbit day. A start time inside a DST gap moves to the next valid instant. */
fun LocalDate.dayStartMillis(zone: ZoneId, offset: Int = DayStart.minutes): Long =
    LocalDateTime.of(this, LocalTime.MIDNIGHT).plusMinutes(offset.toLong()).atZone(zone).toInstant().toEpochMilli()

/** Calendar date on which a clock time of the Orbit day [day] falls: times before the day start are after midnight. */
fun LocalDate.calendarDateOf(time: LocalTime, offset: Int = DayStart.minutes): LocalDate =
    if (time.toSecondOfDay() < offset * 60) plusDays(1) else this
