package com.orbit.personalmanager.reminder

import android.content.Context
import androidx.room.withTransaction
import com.orbit.personalmanager.data.Disposition
import com.orbit.personalmanager.data.IntentionDatabase
import com.orbit.personalmanager.data.ReminderActivation
import com.orbit.personalmanager.data.ReminderCondition
import com.orbit.personalmanager.data.ReminderDayState
import com.orbit.personalmanager.data.ReminderDelivery
import com.orbit.personalmanager.data.ReminderKind
import com.orbit.personalmanager.data.ReminderResult
import com.orbit.personalmanager.data.TodayRepository
import com.orbit.personalmanager.data.dailyProgress
import com.orbit.personalmanager.data.newDailySnapshot
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

internal class ReminderEngine(
    context: Context,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val db = IntentionDatabase.get(context)
    private val reminders = db.reminders()
    private val today = TodayRepository(db, clock, zone)
    private val platform = ReminderPlatform(context)
    private val settings = { reminderSettings(context) }

    suspend fun refresh() {
        val day = currentDay()
        val prepared = db.withTransaction {
            val plan = plan(day)
            val ready = plan.candidates.filter { it.readyAt <= day.now }.distinctBy { it.intentionId }
            PreparedRefresh(plan, ready.mapNotNull { reserve(it, day) })
        }
        if (prepared.reservations.isEmpty()) {
            platform.schedule(prepared.plan.nextWake())
            return
        }

        // Leave a recovery wake in place before calling into the notification service.
        val recovery = minOf(day.midnight, day.now + REMINDER_RETRY)
        platform.schedule(minOf(recovery, prepared.plan.nextWake(after = day.now) ?: recovery))
        db.withTransaction {
            val current = currentDay()
            val delivery = plan(current, prepared.reservations.toSet())
            var autonomousSends = delivery.autonomousSends
            for (candidate in delivery.candidates) {
                val prior = candidate.prior ?: continue
                if (prior.id !in prepared.reservations || candidate.readyAt > current.now) continue
                if (!candidate.snoozed && !delivery.settings.hasCapacity(autonomousSends)) continue
                val sent = currentDay()
                if (sent.date != current.date || sent.zone != current.zone || sent.now >= current.expiresAt(candidate.trigger)) {
                    break
                }
                if (sent.deliveryTime(candidate.trigger, settings()) != sent.now) continue
                if (send(candidate, sent)) {
                    if (!candidate.snoozed) autonomousSends++
                    if (candidate.snoozed) resolveSnooze(candidate.intentionId, sent, resume = true)
                    // Concurrently due rules for the same intention share one visible reminder.
                    for (other in delivery.candidates) {
                        if (other.intentionId == candidate.intentionId && other.rule.kind != candidate.rule.kind &&
                            other.readyAt <= current.now && !other.snoozed
                        ) {
                            val id = if (other.prior == null) reserve(other, current, mayPost = false) else other.prior.id
                            if (id != null) reminders.expire(id)
                        }
                    }
                    reminders.clearVisible(candidate.intentionId)
                    reminders.markSent(prior.id, sent.now)
                }
            }
        }
        platform.schedule(db.withTransaction { plan(currentDay()).nextWake() })
    }

    suspend fun snooze(id: Long, date: LocalDate) {
        val day = currentDay()
        if (date != day.date) return
        db.withTransaction {
            val prior = reminders.lastVisibleDelivery(id, day.key) ?: return@withTransaction
            val state = reminders.state(id, day.key) ?: ReminderDayState(id, day.key)
            if (state.mutedAt != null || state.snoozedUntil != null || !reminders.isActive(id)) return@withTransaction
            if (db.daily().forDate(day.key).any { it.intentionId == id && it.disposition != Disposition.OPEN }) {
                return@withTransaction
            }
            if (currentDay().date != date) return@withTransaction
            val until = day.snoozeTime()
            reminders.saveState(state.copy(snoozedUntil = until, snoozeSourceId = prior.id.takeIf { until != null }))
            cancel(id)
        }
    }

    suspend fun mute(id: Long, date: LocalDate) {
        val day = currentDay()
        if (date != day.date) return
        db.withTransaction {
            if (!reminders.isActive(id) || currentDay().date != date) return@withTransaction
            val decided = today.decide(date, id, Disposition.OPEN, Disposition.SKIPPED, null)
            if (currentDay().date != date) return@withTransaction
            val isTodayItem = decided || db.daily().forDate(day.key).any { it.intentionId == id && it.scheduled } ||
                id in db.today().members(day.key)
            val state = reminders.state(id, day.key)
            if (!isTodayItem) {
                reminders.saveState((state ?: ReminderDayState(id, day.key)).copy(
                    mutedAt = state?.mutedAt ?: day.now, snoozedUntil = null, snoozeSourceId = null,
                ))
            } else if (state?.snoozedUntil != null) {
                resolveSnooze(id, day, resume = false)
            }
            cancel(id)
        }
    }

    private fun currentDay() = ReminderDay(clock.millis(), zone())

    private suspend fun reserve(candidate: Candidate, day: ReminderDay, mayPost: Boolean = true): Long? {
        val retryAt = day.now + REMINDER_RETRY
        val previous = candidate.prior
        if (previous != null) {
            reminders.retry(previous.id, retryAt, candidate.trigger)
            return previous.id
        }
        return reminders.reserve(ReminderDelivery(
            intentionId = candidate.intentionId, localDate = day.key, kind = candidate.rule.kind,
            fingerprint = candidate.rule.fingerprint, occurrenceKey = candidate.key,
            scheduledAt = candidate.trigger, retryAt = retryAt, possiblyVisible = mayPost,
        )).takeIf { it != -1L }
    }

    private suspend fun send(candidate: Candidate, day: ReminderDay): Boolean {
        val id = requireNotNull(candidate.prior).id
        // A previous attempt could have posted before its database transaction was interrupted.
        if (!platform.available() || !platform.post(candidate.intentionId, day.date, candidate.title, candidate.message)) {
            reminders.markFailed(id)
            return false
        }
        return true
    }

    private suspend fun cancel(id: Long) {
        platform.cancel(id)
        reminders.clearVisible(id)
    }

    private suspend fun resolveSnooze(id: Long, day: ReminderDay, resume: Boolean) {
        val state = reminders.state(id, day.key) ?: return
        reminders.saveState(state.copy(
            snoozedUntil = null, snoozeSourceId = null, resumedAt = if (resume) day.now else state.resumedAt,
        ))
    }

    private suspend fun plan(day: ReminderDay, claimed: Set<Long> = emptySet()): Plan {
        val settings = settings()
        val available = platform.available()
        val intentions = reminders.activePolicies()
        val activations = reminders.activations().associateBy { it.intentionId to it.kind }.toMutableMap()
        val states = reminders.states(day.key).associateBy { it.intentionId }
        val restores = reminders.restores(day.key).associate { it.intentionId to it.instant }
        val snapshots = db.daily().forDate(day.key).associateBy { it.intentionId }
        val versions = db.policies().effectiveVersions(day.key).associateBy { it.intentionId }
        val relevantIds = intentions.filter { intention ->
            intention.policy.reminderIdleDays != null || intention.policy.reminderCondition != ReminderCondition.ALWAYS
        }.map { it.policy.intentionId }
        val sessions = relevantIds.chunked(900).flatMap { reminders.activities(it, day.key) }.groupBy { it.intentionId }
        val deliveries = reminders.deliveries(day.key)
        val deliveriesByKey = deliveries.associateBy { Triple(it.intentionId, it.kind, it.occurrenceKey) }
        val deliveriesById = deliveries.associateBy { it.id }
        val sentRules = deliveries.filter { it.sentAt != null && !it.occurrenceKey.contains(":snooze:") }
            .map { it.intentionId to it.kind }.toSet()
        val autonomousSends = deliveries.count { it.sentAt != null && !it.occurrenceKey.contains(":snooze:") }
        val cooldown = settings.cooldownHours * REMINDER_HOUR
        val lastIdleSends = if (cooldown > 0) reminders.lastIdleSends(day.now - cooldown)
            .associate { it.intentionId to it.instant } else emptyMap()
        val candidates = mutableListOf<Candidate>()
        val visibleRules = mutableSetOf<Triple<Long, ReminderKind, String>>()
        val usableSnoozes = mutableSetOf<Long>()

        for (intention in intentions) {
            val id = intention.policy.intentionId
            val snapshot = snapshots[id]
            val state = states[id]
            val suppressed = state?.mutedAt != null || (snapshot != null && snapshot.disposition != Disposition.OPEN)
            val resumedAt = maxOf(state?.resumedAt ?: Long.MIN_VALUE, restores[id] ?: Long.MIN_VALUE)
            val activity = sessions[id].orEmpty()
            val lastActivity = lastReminderActivityDate(day.date, activity)
            val tracking = snapshot ?: newDailySnapshot(id, day.date, day.zone, versions[id], scheduled = false)
            val progress = tracking.trackingTarget?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 }?.let {
                dailyProgress(day.date, tracking, activity)
            }
            val source = state?.snoozeSourceId?.let(deliveriesById::get)
            val deadline = intention.deadlineDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            for (rule in intention.policy.reminderRules(deadline)) {
                val old = activations.remove(id to rule.kind)
                val activeSince = old?.activeSince?.takeIf { old.fingerprint == rule.fingerprint && it <= day.now }
                    ?: day.now.also { reminders.saveActivation(ReminderActivation(id, rule.kind, rule.fingerprint, it)) }
                if (suppressed) continue
                val message = rule.message(day, intention.createdAt, lastActivity, progress) ?: continue
                visibleRules.add(Triple(id, rule.kind, rule.fingerprint))
                val snoozedUntil = state?.snoozedUntil
                val snoozed = snoozedUntil != null && source != null && source.kind == rule.kind &&
                    source.fingerprint == rule.fingerprint && source.sentAt != null && source.sentAt >= activeSince
                val trigger = if (snoozed) {
                    checkNotNull(snoozedUntil)
                } else {
                    if (id to rule.kind in sentRules || !settings.hasCapacity(autonomousSends)) continue
                    rule.trigger(day, maxOf(activeSince, resumedAt)) ?: continue
                }
                if (!snoozed && snoozedUntil != null && trigger <= snoozedUntil) continue
                val key = if (snoozed) "${day.key}:snooze:${source?.id}" else "${day.key}:${rule.fingerprint}"
                val prior = deliveriesByKey[Triple(id, rule.kind, key)]
                val cooldownThrough = if (!snoozed && rule.kind == ReminderKind.IDLE) lastIdleSends[id]?.plus(cooldown) else null
                val readyAt = day.nextAttempt(trigger, settings, prior, prior?.id in claimed, cooldownThrough) ?: continue
                candidates.add(Candidate(id, intention.title, rule, message, trigger, readyAt, key, prior, snoozed))
                if (snoozed) usableSnoozes.add(id)
            }
        }
        for ((key, _) in activations) reminders.removeActivation(key.first, key.second)

        val pending = candidates.mapNotNull { it.prior?.id }.toSet()
        val visible = reminders.possiblyVisible().groupBy { it.intentionId }
        for ((id, notifications) in visible) {
            val valid = notifications.any { delivery ->
                delivery.localDate == day.key && (delivery.id in pending || delivery.sentAt != null) &&
                    Triple(id, delivery.kind, delivery.fingerprint) in visibleRules
            }
            if (!available || !valid) cancel(id)
        }
        for (delivery in deliveries) {
            if (delivery.sentAt == null && delivery.result != ReminderResult.EXPIRED && delivery.id !in pending) {
                reminders.expire(delivery.id)
            }
        }
        reminders.expireOtherDates(day.key)
        for (state in states.values) {
            if (state.snoozedUntil != null && state.intentionId !in usableSnoozes) resolveSnooze(state.intentionId, day, resume = false)
        }
        val ordered = candidates.sortedWith(compareBy<Candidate>({ it.readyAt }, { !it.snoozed }, { it.trigger },
            { it.intentionId }, { it.rule.kind }))
        return Plan(day, settings, autonomousSends, available && intentions.isNotEmpty(), if (available) ordered else emptyList())
    }
}

private data class Candidate(
    val intentionId: Long,
    val title: String,
    val rule: ReminderRule,
    val message: String,
    val trigger: Long,
    val readyAt: Long,
    val key: String,
    val prior: ReminderDelivery?,
    val snoozed: Boolean,
)

private data class Plan(
    val day: ReminderDay,
    val settings: ReminderSettings,
    val autonomousSends: Int,
    val needsTomorrow: Boolean,
    val candidates: List<Candidate>,
) {
    fun nextWake(after: Long = day.now - 1): Long? = candidates.firstOrNull { it.readyAt > after }?.let {
        maxOf(it.readyAt, day.now + 1_000)
    } ?: day.midnight.takeIf { needsTomorrow }
}

private data class PreparedRefresh(val plan: Plan, val reservations: List<Long>)

private fun ReminderSettings.hasCapacity(autonomousSends: Int): Boolean =
    dailyLimit <= 0 || autonomousSends < dailyLimit
