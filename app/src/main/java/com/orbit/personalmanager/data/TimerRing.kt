package com.orbit.personalmanager.data

/**
 * How full the ring around the timer is (ADR 0012): a countdown fills by this session against its
 * planned length; a stopwatch for an item with a duration expectation fills by what is already recorded
 * in the period plus this session. Other expectations (quantity, frequency) cannot move while timing,
 * so they show their current fraction. No expectation means no progress: null.
 */
internal fun timerRing(item: DailyItem?, plannedSeconds: Long?, elapsedSeconds: Long): Float? {
    val fraction = when {
        plannedSeconds != null && plannedSeconds > 0 -> elapsedSeconds.toFloat() / plannedSeconds
        item?.targetSeconds != null && item.targetSeconds > 0 ->
            ((item.durationSeconds ?: 0L) + elapsedSeconds).toFloat() / item.targetSeconds
        else -> item?.fraction
    }
    return fraction?.coerceIn(0f, 1f)
}
