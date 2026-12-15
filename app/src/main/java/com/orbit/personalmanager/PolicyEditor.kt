package com.orbit.personalmanager

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.orbit.personalmanager.data.PolicyEntity
import com.orbit.personalmanager.data.PolicyIssue
import com.orbit.personalmanager.data.QuantityMode
import com.orbit.personalmanager.data.ReminderCondition
import com.orbit.personalmanager.data.ScheduleMode
import com.orbit.personalmanager.data.dailyVersion
import com.orbit.personalmanager.data.TrackingMode
import com.orbit.personalmanager.data.TrackingPeriod
import com.orbit.personalmanager.data.validationIssues
import java.time.LocalDate
import java.util.Locale

private val TrackingChoices = listOf(
    TrackingMode.FREE to R.string.policy_tracking_free,
    TrackingMode.DURATION to R.string.policy_tracking_duration,
    TrackingMode.QUANTITY to R.string.policy_tracking_quantity,
    TrackingMode.FREQUENCY to R.string.policy_tracking_frequency,
    TrackingMode.COMPLETION to R.string.policy_tracking_completion,
)
private val PeriodChoices = listOf(
    TrackingPeriod.DAILY to R.string.policy_daily,
    TrackingPeriod.WEEKLY to R.string.policy_weekly,
    TrackingPeriod.TOTAL to R.string.policy_period_total,
)
private val QuantityChoices = listOf(
    QuantityMode.ABSOLUTE to R.string.policy_quantity_absolute,
    QuantityMode.DELTA to R.string.policy_quantity_delta,
)
private val ScheduleChoices = listOf(
    ScheduleMode.MANUAL_ONLY to R.string.policy_schedule_manual,
    ScheduleMode.DAILY to R.string.policy_daily,
    ScheduleMode.WEEKLY to R.string.policy_schedule_weekdays,
)
private val ReminderChoices = listOf(
    ReminderCondition.ALWAYS to R.string.policy_reminder_always,
    ReminderCondition.NO_ACTIVITY to R.string.policy_reminder_no_activity,
    ReminderCondition.BELOW_TARGET to R.string.policy_reminder_below_target,
)
private val WeekdayLabels = listOf(
    R.string.policy_monday, R.string.policy_tuesday, R.string.policy_wednesday,
    R.string.policy_thursday, R.string.policy_friday, R.string.policy_saturday,
    R.string.policy_sunday,
)
private val WeekdayShortLabels = listOf(
    R.string.policy_monday_short, R.string.policy_tuesday_short, R.string.policy_wednesday_short,
    R.string.policy_thursday_short, R.string.policy_friday_short, R.string.policy_saturday_short,
    R.string.policy_sunday_short,
)
private val TimePattern = Regex("[0-9]{2}:[0-9]{2}")

/**
 * The policy page (ADR 0012 item 19): a full screen of four sections. Tracking and schedule changes start
 * tomorrow unless the user picks "今天就套用" in the footer; reminders and recommendations apply on save.
 */
@Composable
internal fun PolicyEditor(
    policy: PolicyEntity,
    todayPolicy: PolicyEntity?,
    title: String?,
    saving: Boolean,
    error: Boolean,
    onSave: (PolicyEntity, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val id = policy.intentionId
    var applyToday by rememberSaveable(id) { mutableStateOf(false) }
    var tracking by rememberSaveable(id) { mutableStateOf(policy.trackingMode) }
    var period by rememberSaveable(id) { mutableStateOf(policy.trackingPeriod) }
    var target by rememberSaveable(id) { mutableStateOf(policy.trackingTarget.orEmpty()) }
    var quantityUnit by rememberSaveable(id) { mutableStateOf(policy.quantityUnit.orEmpty()) }
    var quantityMode by rememberSaveable(id) {
        mutableStateOf(policy.quantityMode ?: QuantityMode.ABSOLUTE)
    }
    var schedule by rememberSaveable(id) { mutableStateOf(policy.scheduleMode) }
    var scheduleDays by rememberSaveable(id) { mutableStateOf(policy.scheduleWeekdays) }
    var timeEnabled by rememberSaveable(id) { mutableStateOf(policy.reminderLocalMinute != null) }
    var time by rememberSaveable(id) {
        val label = policy.reminderLocalMinute?.let { minute ->
            String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)
        }
        mutableStateOf(label.orEmpty())
    }
    var reminderDays by rememberSaveable(id) { mutableStateOf(policy.reminderWeekdays) }
    var condition by rememberSaveable(id) { mutableStateOf(policy.reminderCondition) }
    var idleEnabled by rememberSaveable(id) { mutableStateOf(policy.reminderIdleDays != null) }
    var idleDays by rememberSaveable(id) { mutableStateOf(policy.reminderIdleDays?.toString().orEmpty()) }
    var recommendation by rememberSaveable(id) { mutableStateOf(policy.recommendationEnabled) }
    var importance by rememberSaveable(id) { mutableStateOf(policy.recommendationImportance) }
    var snoozeDate by rememberSaveable(id) { mutableStateOf(policy.recommendationSnoozedThrough.orEmpty()) }

    val quantity = tracking == TrackingMode.QUANTITY
    val draft = policy.copy(
        trackingMode = tracking,
        trackingPeriod = period,
        trackingTarget = target.trim().ifEmpty { null },
        quantityUnit = quantityUnit.trim().ifEmpty { null }.takeIf { quantity },
        quantityMode = quantityMode.takeIf { quantity },
        scheduleMode = schedule,
        scheduleWeekdays = scheduleDays.takeIf { schedule == ScheduleMode.WEEKLY } ?: 0,
        reminderLocalMinute = time.trim().toMinuteOfDay().takeIf { timeEnabled },
        reminderWeekdays = reminderDays,
        reminderCondition = condition,
        reminderIdleDays = idleDays.trim().toIntOrNull().takeIf { idleEnabled },
        recommendationEnabled = recommendation,
        recommendationImportance = importance,
        recommendationSnoozedThrough = snoozeDate.trim().ifEmpty { null },
    )
    val issues = draft.validationIssues()
    val invalidTime = timeEnabled && (draft.reminderLocalMinute == null || PolicyIssue.REMINDER_TIME in issues)
    val invalidIdle = idleEnabled && (draft.reminderIdleDays == null || PolicyIssue.IDLE_DAYS in issues)
    // Asked only when today's list would read differently: tracking or schedule, compared with what today uses.
    val changesToday = todayPolicy != null &&
        draft.dailyVersion(LocalDate.MIN) != todayPolicy.dailyVersion(LocalDate.MIN)
    val dailyNote = stringResource(
        if (changesToday && applyToday) R.string.policy_effective_today else R.string.policy_effective_tomorrow,
    )
    val immediateNote = stringResource(R.string.policy_effective_now)

    // Drawn over the whole app like the timer screen; Surface keeps touches from reaching the page underneath.
    BackHandler { if (!saving) onDismiss() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(R.string.policy_title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (title != null) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PolicySection(R.string.policy_tracking, dailyNote, first = true) {
                    PolicyChoices(TrackingChoices, tracking, !saving) {
                        if (tracking != it) {
                            tracking = it
                            period = if (it.hasMeasure) TrackingPeriod.TOTAL else TrackingPeriod.NONE
                            target = ""
                        }
                    }
                    if (tracking.hasMeasure) {
                        PolicyHint(R.string.policy_period)
                        PolicyChoices(PeriodChoices, period, !saving) { period = it }
                        val targetLabel = when (tracking) {
                            TrackingMode.DURATION -> R.string.policy_target_minutes
                            TrackingMode.FREQUENCY -> R.string.policy_target_times
                            else -> R.string.policy_target_quantity
                        }
                        PolicyField(
                            value = target,
                            label = targetLabel,
                            enabled = !saving,
                            keyboard = if (quantity) KeyboardType.Decimal else KeyboardType.Number,
                            error = R.string.policy_invalid_target.takeIf { PolicyIssue.TARGET in issues },
                        ) { target = it }
                    }
                    if (quantity) {
                        PolicyField(
                            value = quantityUnit,
                            label = R.string.policy_quantity_unit,
                            enabled = !saving,
                            error = R.string.policy_missing_unit.takeIf { PolicyIssue.QUANTITY_UNIT in issues },
                        ) { quantityUnit = it }
                        PolicyChoices(QuantityChoices, quantityMode, !saving) { quantityMode = it }
                    }
                }
                PolicySection(R.string.policy_schedule, dailyNote) {
                    PolicyChoices(ScheduleChoices, schedule, !saving) { schedule = it }
                    if (schedule == ScheduleMode.WEEKLY) {
                        WeekdayChoices(scheduleDays, !saving) { scheduleDays = it }
                        if (PolicyIssue.SCHEDULE_WEEKDAYS in issues) {
                            PolicyHint(R.string.policy_missing_weekdays, error = true)
                        }
                    }
                }
                PolicySection(R.string.policy_reminder, immediateNote) {
                    PolicyHint(R.string.policy_reminder_hint)
                    PolicyToggle(R.string.policy_timed_reminder, timeEnabled, !saving) { timeEnabled = it }
                    if (timeEnabled) {
                        PolicyField(
                            value = time,
                            label = R.string.policy_reminder_time,
                            enabled = !saving,
                            error = R.string.policy_invalid_time.takeIf { invalidTime },
                        ) { time = it }
                        PolicyHint(R.string.policy_reminder_days)
                        WeekdayChoices(reminderDays, !saving) { reminderDays = it }
                        if (PolicyIssue.REMINDER_WEEKDAYS in issues) {
                            PolicyHint(R.string.policy_missing_weekdays, error = true)
                        }
                        PolicyChoices(ReminderChoices, condition, !saving) { condition = it }
                        if (PolicyIssue.REMINDER_CONDITION in issues) {
                            PolicyHint(R.string.policy_reminder_needs_target, error = true)
                        }
                    }
                    PolicyToggle(R.string.policy_idle_reminder, idleEnabled, !saving) { idleEnabled = it }
                    if (idleEnabled) {
                        PolicyHint(R.string.policy_idle_hint)
                        PolicyField(
                            value = idleDays,
                            label = R.string.policy_idle_days,
                            enabled = !saving,
                            keyboard = KeyboardType.Number,
                            error = R.string.policy_invalid_idle_days.takeIf { invalidIdle },
                        ) { idleDays = it }
                    }
                    if (timeEnabled || idleEnabled) {
                        PolicyHint(R.string.policy_reminder_snooze_hint)
                    }
                }
                PolicySection(R.string.policy_recommendation, immediateNote) {
                    PolicyToggle(R.string.policy_allow_recommendation, recommendation, !saving) {
                        recommendation = it
                    }
                    PolicyHint(R.string.policy_priority)
                    PolicyChoices(
                        listOf(1 to R.string.priority_low, null to R.string.priority_default, 5 to R.string.priority_high),
                        importance, !saving && recommendation,
                    ) { importance = it }
                    PolicyField(
                        value = snoozeDate,
                        label = R.string.policy_snooze_date,
                        enabled = !saving,
                        error = R.string.policy_invalid_date.takeIf { PolicyIssue.SNOOZE_DATE in issues },
                    ) { snoozeDate = it }
                    PolicyHint(R.string.policy_snooze_hint)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
                if (changesToday) {
                    ApplyChoice(applyToday, !saving) { applyToday = it }
                }
                if (error) {
                    PolicyHint(R.string.policy_save_error, error = true)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, enabled = !saving) {
                        Text(stringResource(R.string.intention_cancel))
                    }
                    Button(
                        onClick = { onSave(draft, changesToday && applyToday) },
                        enabled = !saving && issues.isEmpty() && !invalidTime && !invalidIdle,
                    ) {
                        Text(stringResource(if (saving) R.string.intention_saving else R.string.intention_save))
                    }
                }
            }
        }
    }
}

/** The footer question for tracking and schedule changes: tomorrow is the default (INT-06). */
@Composable
private fun ApplyChoice(applyToday: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
      Row(Modifier.fillMaxWidth().selectableGroup()) {
        for ((value, label) in listOf(false to R.string.policy_apply_tomorrow, true to R.string.policy_apply_today)) {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .selectable(applyToday == value, enabled = enabled, role = Role.RadioButton) { onChange(value) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RadioButton(selected = applyToday == value, onClick = null, enabled = enabled)
                Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
            }
        }
      }
        PolicyHint(if (applyToday) R.string.policy_apply_today_hint else R.string.policy_apply_tomorrow_hint)
    }
}

private fun String.toMinuteOfDay(): Int? {
    if (!TimePattern.matches(this)) return null
    val hour = substring(0, 2).toInt()
    val minute = substring(3, 5).toInt()
    return if (hour in 0..23 && minute in 0..59) hour * 60 + minute else null
}

@Composable
private fun PolicySection(
    @StringRes title: Int,
    note: String,
    first: Boolean = false,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(title), note = note, top = if (first) 8.dp else 24.dp)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> PolicyChoices(
    choices: List<Pair<T, Int>>,
    selected: T,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, label) in choices) {
            FilterChip(
                shape = CircleShape,
                border = null,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                ),
                selected = selected == value,
                onClick = { onSelect(value) },
                label = { Text(stringResource(label)) },
                enabled = enabled,
            )
        }
    }
}

/** Seven round day buttons, Monday first; each fills its share of the row so the touch target stays 48dp tall. */
@Composable
private fun WeekdayChoices(mask: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth()) {
        WeekdayLabels.forEachIndexed { index, label ->
            val bit = 1 shl index
            val selected = mask and bit != 0
            val name = stringResource(label)
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .toggleable(selected, enabled = enabled, role = Role.Checkbox) { onChange(mask xor bit) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(WeekdayShortLabels[index]),
                        style = MaterialTheme.typography.labelLarge,
                        color = when {
                            !enabled -> colors.onSurfaceVariant.copy(alpha = 0.5f)
                            selected -> colors.onPrimary
                            else -> colors.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PolicyToggle(
    @StringRes label: Int,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun PolicyField(
    value: String,
    @StringRes label: Int,
    enabled: Boolean,
    keyboard: KeyboardType = KeyboardType.Text,
    @StringRes error: Int? = null,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        supportingText = if (error != null) {
            { Text(stringResource(error)) }
        } else {
            null
        },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
private fun PolicyHint(@StringRes text: Int, error: Boolean = false) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (error) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
    )
}
