package com.orbit.personalmanager

import com.orbit.personalmanager.reminder.reminderRules

import com.orbit.personalmanager.data.ReminderKind

import java.time.LocalDate

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.data.*
import com.orbit.personalmanager.reminder.ReminderReceiver
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine

@Composable
internal fun ReminderDetail(id: Long, today: TodayScreenState, day: DailyItem?, manager: IntentionViewModel, deadline: LocalDate? = null) {
    val context = LocalContext.current
    val date = today.date
    val info by remember(id, date) {
        val db = IntentionDatabase.get(context.applicationContext)
        combine(
            db.policies().observe(id),
            db.reminders().observeState(id, date.toString()),
            db.reminders().observeSentToday(id, date.toString()),
        ) { policy, state, sent -> Triple(policy, state, sent) }.catch { emit(Triple(null, null, false)) }
    }.collectAsStateWithLifecycle(initialValue = null)
    val (policy, state, sent) = info ?: return
    val deadlineRule = policy?.reminderRules(deadline)?.firstOrNull { it.kind == ReminderKind.DEADLINE }
    if (policy == null || (policy.reminderLocalMinute == null && policy.reminderIdleDays == null && deadlineRule == null)) return
    val clock = DateTimeFormatter.ofPattern("HH:mm")
    // Today's reminder state as plain lines; the policy itself is summarised in the policy section below.
    val note = MaterialTheme.typography.bodyMedium
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val action = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp, vertical = 8.dp)
    Column(Modifier.fillMaxWidth()) {
        policy.reminderLocalMinute?.let {
            val condition = when (policy.reminderCondition) {
                ReminderCondition.ALWAYS -> R.string.policy_reminder_always
                ReminderCondition.NO_ACTIVITY -> R.string.policy_reminder_no_activity
                ReminderCondition.BELOW_TARGET -> R.string.policy_reminder_below_target
            }
            Text("提醒 · " + LocalTime.of(it / 60, it % 60).format(clock) + " · " + stringResource(condition),
                style = note, color = muted)
        }
        policy.reminderIdleDays?.let { Text("連續 ${it} 天無活動紀錄時提醒 · 每日 12:00 檢查", style = note, color = muted) }
        // Only an upcoming reminder day is listed; one that already passed will not fire again.
        deadlineRule?.deadlineDay?.takeIf { !it.isBefore(date) }?.let { remindOn ->
            val time = LocalTime.of(deadlineRule.localMinute / 60, deadlineRule.localMinute % 60).format(clock)
            Text("期限提醒 · ${Deadline.lead(deadlineRule.leadDays)} · ${Deadline.date(remindOn, date)} $time",
                style = note, color = muted)
        }
        when {
            day != null && day.disposition != Disposition.OPEN -> Text("今天已停止提醒", style = note, color = muted)
            state?.mutedAt != null -> TextButton(
                onClick = { manager.unmuteReminder(date, id) }, enabled = !today.writing, contentPadding = action,
            ) { Text("恢復今日提醒") }
            else -> {
                if (state?.snoozedUntil != null) {
                    val time = Instant.ofEpochMilli(state.snoozedUntil).atZone(ZoneId.systemDefault())
                    Text("已延後至 ${time.format(clock)}", style = MaterialTheme.typography.bodySmall)
                } else if (sent && LocalTime.now().isBefore(LocalTime.of(23, 45))) {
                    TextButton(onClick = { ReminderReceiver.snooze(context, id, date) }, contentPadding = action) { Text("稍後 15 分鐘") }
                }
                TextButton(onClick = { ReminderReceiver.mute(context, id, date) }, enabled = !today.writing,
                    contentPadding = action) {
                    Text(if (day == null) "今天停止提醒" else "今天先不做，停止提醒")
                }
            }
        }
    }
}
