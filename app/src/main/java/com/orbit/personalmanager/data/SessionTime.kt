package com.orbit.personalmanager.data

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Half-open wall-clock intervals. Timers omit pauses and keep a single session ID. */
fun ActivitySession.recordedIntervals(): List<Pair<Long, Long>> {
    if (segments.isBlank()) {
        val start = startMillis ?: return emptyList()
        val end = endMillis ?: return emptyList()
        return if (end > start) listOf(start to end) else emptyList()
    }
    return segments.split(',').map { interval ->
        val start = interval.substringBefore(':').toLong()
        val end = interval.substringAfter(':').toLong()
        require(end >= start)
        start to end
    }.filter { (start, end) -> end > start }
}

fun ActivitySession.occurredAtMillis(): Long = startMillis
    ?: LocalDate.parse(localDate).atStartOfDay(ZoneId.of(zoneId)).toInstant().toEpochMilli()

/** Split on Orbit day starts (local midnight by default). Do not invent times for date-only entries. */
fun ActivitySession.dailySeconds(offset: Int = DayStart.minutes): Map<LocalDate, Long?> {
    val date = LocalDate.parse(localDate)
    val seconds = durationSeconds
    val spans = recordedIntervals()
    if (spans.isEmpty()) return mapOf(date to seconds)
    val zone = ZoneId.of(zoneId)
    val millis = sortedMapOf<LocalDate, Long>()
    for ((start, end) in spans) {
        var cursor = start
        while (cursor < end) {
            val day = logicalDate(cursor, zone, offset)
            val midnight = day.plusDays(1).dayStartMillis(zone, offset)
            val next = minOf(end, midnight)
            millis[day] = (millis[day] ?: 0L) + (next - cursor)
            cursor = next
        }
    }
    // The saved date wins: changing the day start later must not move an existing activity to another day.
    val shift = ChronoUnit.DAYS.between(millis.firstKey(), date)
    if (shift != 0L) {
        val moved = millis.mapKeys { it.key.plusDays(shift) }
        millis.clear()
        millis.putAll(moved)
    }
    if (seconds == null) return millis.mapValues { null }
    if (millis.size == 1) return mapOf(millis.firstKey() to seconds)
    // Allocate cumulative elapsed seconds so rounding can never lose or duplicate a second.
    val total = BigInteger.valueOf(millis.values.sum())
    var elapsed = 0L
    var allocated = 0L
    return millis.mapValues { (_, length) ->
        elapsed += length
        val throughDay = (BigInteger.valueOf(seconds) * BigInteger.valueOf(elapsed) / total).toLong()
        val result = throughDay - allocated
        allocated = throughDay
        result
    }
}
