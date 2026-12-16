package com.orbit.personalmanager

import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/**
 * An item's optional deadline (ADR 0014): a date the user chose, shown as a plain fact. Wording never says
 * overdue or failed; a passed date reads "已過期限" and nothing else changes.
 */
internal object Deadline {
    /** Lead times offered for the deadline reminder: on the day, or 1, 3 or 7 days before. */
    val reminderChoices = listOf(0, 1, 3, 7)

    /** The deadline reminder uses the item's reminder time, or this one (09:00) when it has none. */
    const val DEFAULT_REMINDER_MINUTE = com.orbit.personalmanager.reminder.DEADLINE_REMINDER_MINUTE

    fun parse(text: String?): LocalDate? = text?.let {
        try {
            LocalDate.parse(it)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /** "12/20", with the year when it is not [today]'s. */
    fun date(deadline: LocalDate, today: LocalDate): String =
        if (deadline.year == today.year) "${deadline.monthValue}/${deadline.dayOfMonth}"
        else "${deadline.year}/${deadline.monthValue}/${deadline.dayOfMonth}"

    /** How far away it is: "還有 4 天", "就是今天" or "已過期限". */
    fun distance(deadline: LocalDate, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, deadline)
        return when {
            days > 0 -> "還有 $days 天"
            days == 0L -> "就是今天"
            else -> "已過期限"
        }
    }

    /** The detail line: "期限 12/20 · 還有 4 天". */
    fun label(deadline: LocalDate, today: LocalDate): String = "期限 ${date(deadline, today)} · ${distance(deadline, today)}"

    /** The reminder lead as the policy page names it: "期限當天" or "期限前 3 天". */
    fun lead(days: Int): String = if (days == 0) "期限當天" else "期限前 $days 天"
}
