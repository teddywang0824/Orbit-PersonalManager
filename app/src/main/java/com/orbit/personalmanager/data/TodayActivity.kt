package com.orbit.personalmanager.data

import java.time.LocalDate
import java.time.ZoneId

/** Where an activity sits on a day track. A null end means the duration is unknown. */
internal data class TrackSpan(val start: Long, val end: Long?, val title: String, val seconds: Long?)

/** Facts for the Today header sentence and day track (ADR 0012). Missing records mean nothing more. */
internal data class DayActivity(
    val dayStart: Long,
    val dayEnd: Long,
    val knownSeconds: Long,
    val unknownCount: Int,
    val spans: List<TrackSpan>,
    val date: LocalDate = LocalDate.MIN,
)

internal fun dayActivity(
    date: LocalDate,
    sessions: List<ActivitySession>,
    zone: ZoneId,
    offset: Int = DayStart.minutes,
): DayActivity {
    val start = date.dayStartMillis(zone, offset)
    val end = date.plusDays(1).dayStartMillis(zone, offset)
    var known = 0L
    var unknown = 0
    val spans = mutableListOf<TrackSpan>()
    for (session in sessions) {
        val byDate = session.dailySeconds(offset)
        if (date !in byDate) continue
        val seconds = byDate[date]
        if (seconds == null) {
            unknown++
            // A date-only entry has no time of day, so it is counted but not placed on the track.
            session.startMillis?.takeIf { it in start until end }?.let { spans += TrackSpan(it, null, session.title, null) }
        } else {
            known += seconds
            session.recordedIntervals().forEach { (from, to) ->
                val clippedStart = maxOf(from, start)
                val clippedEnd = minOf(to, end)
                if (clippedStart < clippedEnd) spans += TrackSpan(clippedStart, clippedEnd, session.title, seconds)
            }
        }
    }
    return DayActivity(start, end, known, unknown, spans.sortedBy { it.start }, date)
}

/**
 * Recorded seconds per hour of the Orbit day (index 0 starts at the day start), for the dates given.
 * Only records with real clock intervals count: a date-only or unknown-duration record has no time of
 * day, so nothing is invented for it.
 */
internal fun hourOfDay(
    sessions: List<ActivitySession>,
    first: LocalDate,
    last: LocalDate,
    zone: ZoneId,
    offset: Int = DayStart.minutes,
): LongArray {
    val hours = LongArray(24)
    val from = first.dayStartMillis(zone, offset)
    val until = last.plusDays(1).dayStartMillis(zone, offset)
    for (session in sessions) {
        if (session.durationSeconds == null) continue
        for ((start, end) in session.recordedIntervals()) {
            var cursor = maxOf(start, from)
            val stop = minOf(end, until)
            while (cursor < stop) {
                val local = java.time.Instant.ofEpochMilli(cursor).atZone(zone)
                val hourStart = local.withMinute(0).withSecond(0).withNano(0)
                val next = minOf(stop, hourStart.plusHours(1).toInstant().toEpochMilli())
                // Shift by the day start so index 0 is the first hour of the Orbit day.
                val index = Math.floorMod(local.hour * 60 - offset, 24 * 60) / 60
                hours[index] += (next - cursor) / 1000
                cursor = next
            }
        }
    }
    return hours
}
