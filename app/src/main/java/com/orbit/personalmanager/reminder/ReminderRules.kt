package com.orbit.personalmanager.reminder

import com.orbit.personalmanager.data.ActivitySession
import com.orbit.personalmanager.data.DailyProgress
import com.orbit.personalmanager.data.PolicyEntity
import com.orbit.personalmanager.data.ReminderCondition
import com.orbit.personalmanager.data.ReminderDelivery
import com.orbit.personalmanager.data.ReminderKind
import com.orbit.personalmanager.data.ReminderResult
import com.orbit.personalmanager.data.dailySeconds
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal const val REMINDER_MINUTE = 60_000L
internal const val REMINDER_HOUR = 60 * REMINDER_MINUTE
internal const val REMINDER_RETRY = 5 * REMINDER_MINUTE

internal data class ReminderRule(
    val kind: ReminderKind,
    val localMinute: Int,
    val weekdays: Int,
    val condition: ReminderCondition,
    val idleDays: Int? = null,
) {
    val fingerprint: String
        get() = "$localMinute:$weekdays:${condition.name}:${idleDays ?: 0}"

    fun trigger(day: ReminderDay, eligibleSince: Long): Long? = day.atMinute(localMinute).takeIf {
        it >= eligibleSince && weekdays and (1 shl (day.date.dayOfWeek.value - 1)) != 0
    }
}

internal fun PolicyEntity.reminderRules(): List<ReminderRule> = buildList {
    if (reminderLocalMinute != null && reminderLocalMinute in 0..1439 && reminderWeekdays in 1..127) {
        add(ReminderRule(ReminderKind.TIMED, reminderLocalMinute, reminderWeekdays, reminderCondition))
    }
    if (reminderIdleDays != null && reminderIdleDays > 0) {
        add(ReminderRule(ReminderKind.IDLE, 12 * 60, 127, ReminderCondition.ALWAYS, reminderIdleDays))
    }
}

internal class ReminderDay(val now: Long, val zone: ZoneId) {
    val date: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val key: String = date.toString()
    val midnight: Long = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun snoozeTime(): Long? = (now + 15 * REMINDER_MINUTE).takeIf { it < midnight }

    fun atMinute(minute: Int, day: LocalDate = date, after: Long? = null): Long {
        val local = day.atStartOfDay().plusMinutes(minute.toLong())
        val offsets = zone.rules.getValidOffsets(local)
        if (offsets.isEmpty()) return zone.rules.getTransition(local)!!.instant.toEpochMilli()
        val instants = offsets.map { local.toInstant(it).toEpochMilli() }
        return instants.firstOrNull { after == null || it > after } ?: instants.last()
    }

    fun expiresAt(trigger: Long): Long = minOf(trigger + 2 * REMINDER_HOUR, midnight)

    fun deliveryTime(
        trigger: Long,
        settings: ReminderSettings,
        retryAt: Long? = null,
        cooldownThrough: Long? = null,
    ): Long? {
        val first = maxOf(now, trigger, retryAt ?: trigger, cooldownThrough ?: trigger)
        if (first >= expiresAt(trigger)) return null
        val quietEnd = quietUntil(first, settings)
        return (quietEnd ?: first).takeIf { it < expiresAt(trigger) }
    }

    private fun quietUntil(at: Long, settings: ReminderSettings): Long? {
        val start = settings.quietStart ?: return null
        val end = settings.quietEnd ?: return null
        if (start == end) return null
        val local = Instant.ofEpochMilli(at).atZone(zone)
        val minute = local.hour * 60 + local.minute
        return when {
            start < end && minute in start until end -> atMinute(end, after = at)
            start > end && minute < end -> atMinute(end, after = at)
            start > end && minute >= start -> atMinute(end, date.plusDays(1), after = at)
            else -> null
        }
    }
}

internal fun lastReminderActivityDate(date: LocalDate, sessions: List<ActivitySession>): LocalDate? =
    sessions.asSequence().flatMap { it.dailySeconds().keys.asSequence() }.filter { it <= date }.maxOrNull()

internal fun ReminderDay.nextAttempt(
    trigger: Long,
    settings: ReminderSettings,
    previous: ReminderDelivery?,
    justReserved: Boolean,
    cooldownThrough: Long?,
): Long? {
    if (previous?.result == ReminderResult.EXPIRED || previous?.result == ReminderResult.SENT) return null
    val retryAt = previous?.retryAt?.takeIf { !justReserved && previous.scheduledAt == trigger }
    return deliveryTime(trigger, settings, retryAt, cooldownThrough)
}

internal fun ReminderRule.message(
    day: ReminderDay,
    createdAt: Long,
    lastActivity: LocalDate?,
    progress: DailyProgress?,
): String? {
    if (idleDays != null) {
        val created = Instant.ofEpochMilli(createdAt).atZone(day.zone).toLocalDate()
        val since = ChronoUnit.DAYS.between(lastActivity ?: created, day.date)
        if (since < idleDays) return null
        return if (lastActivity == null) "尚無活動紀錄。想回來看看這件事嗎？"
        else "距上次活動紀錄 $since 天。想回來看看這件事嗎？"
    }
    return when (condition) {
        ReminderCondition.ALWAYS -> "有空時，可以回來看看這件事。"
        ReminderCondition.NO_ACTIVITY -> "今天尚無活動紀錄。有空時，可以回來看看。"
            .takeIf { lastActivity != day.date }
        ReminderCondition.BELOW_TARGET -> progress?.takeUnless { it.reached }?.let {
            "目前已記錄進度 ${it.label}。有空時，可以繼續。"
        }
    }
}
