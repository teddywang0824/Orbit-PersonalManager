package com.orbit.personalmanager.data

import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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

/** Split on actual local midnights. Do not invent times for date-only entries. */
fun ActivitySession.dailySeconds(): Map<LocalDate, Long?> {
    val date = LocalDate.parse(localDate)
    val seconds = durationSeconds
    val spans = recordedIntervals()
    if (spans.isEmpty()) return mapOf(date to seconds)
    val zone = ZoneId.of(zoneId)
    val millis = sortedMapOf<LocalDate, Long>()
    for ((start, end) in spans) {
        var cursor = start
        while (cursor < end) {
            val day = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
            val midnight = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val next = minOf(end, midnight)
            millis[day] = (millis[day] ?: 0L) + (next - cursor)
            cursor = next
        }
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
