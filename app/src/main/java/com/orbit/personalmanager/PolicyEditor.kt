package com.orbit.personalmanager

import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.data.IntentionDatabase
import kotlinx.coroutines.flow.catch
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.orbit.personalmanager.data.PolicyEntity
import com.orbit.personalmanager.data.PolicyIssue
import com.orbit.personalmanager.data.QuantityMode
import com.orbit.personalmanager.data.ReminderCondition
import com.orbit.personalmanager.data.ScheduleMode
import com.orbit.personalmanager.data.TrackingMode
import com.orbit.personalmanager.data.TrackingPeriod
import com.orbit.personalmanager.data.dailyVersion
import com.orbit.personalmanager.data.matches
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
private val ImportanceChoices = listOf(1 to R.string.priority_low, null to R.string.priority_default, 5 to R.string.priority_high)
private val IdleChoices = listOf(3, 7, 14, 30)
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
private const val DefaultReminderMinute = 19 * 60
private const val DefaultIdleDays = 7
private const val AllDays = 0b1111111

/** Duration and frequency goals. "No goal" is stored as a cumulative period without a target. */
private enum class Goal(val period: TrackingPeriod, val label: Int) {
    DAILY(TrackingPeriod.DAILY, R.string.policy_daily),
    WEEKLY(TrackingPeriod.WEEKLY, R.string.policy_weekly),
    TOTAL(TrackingPeriod.TOTAL, R.string.policy_period_total),
    NONE(TrackingPeriod.TOTAL, R.string.policy_no_goal),
}

/**
 * The policy page (ADR 0012 item 19), laid out like the prototype: four sections, each with an effective-date
 * badge and a bold one-line summary. Tracking and schedule changes start tomorrow unless the user picks
 * "今天就套用" in the footer; reminders and recommendations apply on save.
 */
@Composable
internal fun PolicyEditor(
    policy: PolicyEntity,
    todayPolicy: PolicyEntity?,
    title: String?,
    today: LocalDate,
    onTodayList: Boolean,
    saving: Boolean,
    error: Boolean,
    onSave: (PolicyEntity, Boolean) -> Unit,
    onDismiss: () -> Unit,
    deadline: LocalDate? = null,
) {
    val id = policy.intentionId
    var applyToday by rememberSaveable(id) { mutableStateOf(false) }
    var tracking by rememberSaveable(id) { mutableStateOf(policy.trackingMode) }
    var period by rememberSaveable(id) { mutableStateOf(policy.trackingPeriod) }
    var target by rememberSaveable(id) { mutableStateOf(policy.trackingTarget.orEmpty()) }
    var noGoal by rememberSaveable(id) {
        mutableStateOf(policy.trackingPeriod == TrackingPeriod.TOTAL && policy.trackingTarget == null)
    }
    var quantityUnit by rememberSaveable(id) { mutableStateOf(policy.quantityUnit.orEmpty()) }
    var quantityMode by rememberSaveable(id) { mutableStateOf(policy.quantityMode ?: QuantityMode.ABSOLUTE) }
    var schedule by rememberSaveable(id) { mutableStateOf(policy.scheduleMode) }
    var scheduleDays by rememberSaveable(id) { mutableIntStateOf(policy.scheduleWeekdays) }
    var timeEnabled by rememberSaveable(id) { mutableStateOf(policy.reminderLocalMinute != null) }
    var minute by rememberSaveable(id) { mutableIntStateOf(policy.reminderLocalMinute ?: DefaultReminderMinute) }
    var reminderDays by rememberSaveable(id) { mutableIntStateOf(policy.reminderWeekdays) }
    var condition by rememberSaveable(id) { mutableStateOf(policy.reminderCondition) }
    var idleEnabled by rememberSaveable(id) { mutableStateOf(policy.reminderIdleDays != null) }
    var idleDays by rememberSaveable(id) { mutableIntStateOf(policy.reminderIdleDays ?: DefaultIdleDays) }
    var deadlineEnabled by rememberSaveable(id) { mutableStateOf(policy.deadlineReminderDays != null) }
    var deadlineLead by rememberSaveable(id) { mutableIntStateOf(policy.deadlineReminderDays ?: Deadline.reminderChoices[1]) }
    var reminderOn by rememberSaveable(id) { mutableStateOf(timeEnabled || idleEnabled || deadlineEnabled) }
    var recommendation by rememberSaveable(id) { mutableStateOf(policy.recommendationEnabled) }
    var importance by rememberSaveable(id) { mutableStateOf(policy.recommendationImportance) }
    // An expired pause no longer does anything, so the page starts from "不暫停".
    var snoozeDate by rememberSaveable(id) {
        mutableStateOf(policy.recommendationSnoozedThrough?.takeIf { it >= today.toString() }.orEmpty())
    }

    val quantity = tracking == TrackingMode.QUANTITY
    val measured = tracking == TrackingMode.DURATION || tracking == TrackingMode.FREQUENCY
    val draft = policy.copy(
        trackingMode = tracking,
        trackingPeriod = period,
        trackingTarget = target.trim().ifEmpty { null }.takeUnless { measured && noGoal },
        quantityUnit = quantityUnit.trim().ifEmpty { null }.takeIf { quantity },
        quantityMode = quantityMode.takeIf { quantity },
        scheduleMode = schedule,
        scheduleWeekdays = scheduleDays.takeIf { schedule == ScheduleMode.WEEKLY } ?: 0,
        reminderLocalMinute = minute.takeIf { reminderOn && timeEnabled },
        reminderWeekdays = reminderDays,
        reminderCondition = condition,
        reminderIdleDays = idleDays.takeIf { reminderOn && idleEnabled },
        deadlineReminderDays = deadlineLead.takeIf { reminderOn && deadlineEnabled },
        recommendationEnabled = recommendation,
        recommendationImportance = importance,
        recommendationSnoozedThrough = snoozeDate.ifEmpty { null },
    )
    val issues = draft.validationIssues()
    // Asked only when today's list would read differently: tracking or schedule, compared with what today uses.
    val changesToday = todayPolicy != null &&
        draft.dailyVersion(LocalDate.MIN) != todayPolicy.dailyVersion(LocalDate.MIN)
    val nowToday = changesToday && applyToday
    val dailyBadge = if (nowToday) R.string.policy_effective_today else R.string.policy_effective_tomorrow
    val enabled = !saving

    // Drawn over the whole app like the timer screen; Surface keeps touches from reaching the page underneath.
    BackHandler { if (!saving) onDismiss() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)) {
                SubPageTitle(stringResource(R.string.policy_title), { if (!saving) onDismiss() })
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            ) {
                if (title != null) {
                    Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(stringResource(R.string.policy_intro), Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                PolicySection(R.string.policy_tracking, dailyBadge, now = nowToday, first = true)
                Group {
                    SegmentedChoice(TrackingChoices.map { it.first }, tracking, { labelOf(TrackingChoices, it) }, {
                        if (tracking != it) {
                            tracking = it
                            period = when {
                                it == TrackingMode.QUANTITY -> TrackingPeriod.TOTAL
                                it.hasMeasure -> TrackingPeriod.DAILY
                                else -> TrackingPeriod.NONE
                            }
                            noGoal = false
                            target = ""
                        }
                    }, enabled = enabled)
                }
                if (measured) {
                    val goal = if (noGoal) Goal.NONE else Goal.entries.firstOrNull { it.period == period } ?: Goal.NONE
                    Group(R.string.policy_period) {
                        SegmentedChoice(Goal.entries, goal, { stringResource(it.label) }, {
                            noGoal = it == Goal.NONE
                            period = it.period
                        }, enabled = enabled)
                    }
                    if (!noGoal) {
                        val minutes = tracking == TrackingMode.DURATION
                        Group {
                            PolicyField(
                                value = target,
                                label = if (minutes) R.string.policy_target_minutes else R.string.policy_target_times,
                                placeholder = if (minutes) R.string.policy_target_minutes_example
                                else R.string.policy_target_times_example,
                                enabled = enabled,
                                keyboard = KeyboardType.Number,
                                error = R.string.policy_invalid_target.takeIf { PolicyIssue.TARGET in issues },
                            ) { target = it }
                        }
                    }
                }
                if (quantity) {
                    Group {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PolicyField(
                                value = quantityUnit,
                                label = R.string.policy_quantity_unit,
                                placeholder = R.string.policy_quantity_unit_example,
                                enabled = enabled,
                                modifier = Modifier.weight(1f),
                                error = R.string.policy_missing_unit.takeIf { PolicyIssue.QUANTITY_UNIT in issues },
                            ) { quantityUnit = it }
                            PolicyField(
                                value = target,
                                label = R.string.policy_target_quantity,
                                placeholder = R.string.policy_target_quantity_example,
                                enabled = enabled,
                                modifier = Modifier.weight(1f),
                                keyboard = KeyboardType.Decimal,
                                error = R.string.policy_invalid_target.takeIf { PolicyIssue.TARGET in issues },
                            ) { target = it }
                        }
                    }
                    // Older quantity items may count per day or week; keep that visible instead of changing it.
                    if (period != TrackingPeriod.TOTAL) {
                        Group(R.string.policy_period) {
                            SegmentedChoice(PeriodChoices.map { it.first }, period, { labelOf(PeriodChoices, it) },
                                { period = it }, enabled = enabled)
                        }
                    }
                    Group(R.string.policy_quantity_mode) {
                        SegmentedChoice(QuantityChoices.map { it.first }, quantityMode, { labelOf(QuantityChoices, it) },
                            { quantityMode = it }, enabled = enabled)
                    }
                }
                Summary(trackingSummary(draft), trackingNote(draft))

                PolicySection(R.string.policy_schedule, dailyBadge, now = nowToday)
                Group {
                    SegmentedChoice(ScheduleChoices.map { it.first }, schedule, { labelOf(ScheduleChoices, it) },
                        { schedule = it }, enabled = enabled)
                }
                if (schedule == ScheduleMode.WEEKLY) {
                    Group(R.string.policy_which_days) {
                        WeekdayChoices(scheduleDays, enabled) { scheduleDays = it }
                        if (PolicyIssue.SCHEDULE_WEEKDAYS in issues) PolicyHint(R.string.policy_missing_weekdays, error = true)
                    }
                }
                Summary(scheduleSummary(draft), stringResource(
                    if (schedule == ScheduleMode.MANUAL_ONLY) R.string.policy_note_schedule_manual
                    else R.string.policy_note_schedule_auto,
                ))

                PolicySection(R.string.policy_reminder, R.string.policy_effective_now, now = true)
                PolicyToggle(R.string.policy_reminder_on, R.string.policy_reminder_on_hint, reminderOn, enabled) {
                    reminderOn = it
                }
                if (reminderOn) {
                    PolicyToggle(R.string.policy_timed_reminder, R.string.policy_timed_reminder_hint, timeEnabled, enabled) {
                        timeEnabled = it
                    }
                    if (timeEnabled) SubBlock {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TimeField(minute, enabled, Modifier.weight(1f)) { minute = it }
                            Box(Modifier.weight(1f))
                        }
                        Group(R.string.policy_which_days) {
                            WeekdayChoices(reminderDays, enabled) { reminderDays = it }
                            if (PolicyIssue.REMINDER_WEEKDAYS in issues) PolicyHint(R.string.policy_missing_weekdays, error = true)
                        }
                        Group(R.string.policy_reminder_when) {
                            val hasTarget = draft.trackingTarget != null
                            Column(Modifier.selectableGroup()) {
                                // "Below the expectation" needs one; it stays listed only if it is already chosen.
                                ReminderChoices
                                    .filter { hasTarget || it.first != ReminderCondition.BELOW_TARGET || condition == it.first }
                                    .forEach { (value, label) ->
                                        RadioRow(condition == value, stringResource(label), null, enabled) { condition = value }
                                    }
                            }
                            if (!hasTarget) {
                                PolicyHint(R.string.policy_reminder_needs_target,
                                    error = PolicyIssue.REMINDER_CONDITION in issues)
                            }
                        }
                    }
                    PolicyToggle(R.string.policy_idle_reminder, R.string.policy_idle_hint, idleEnabled, enabled) {
                        idleEnabled = it
                    }
                    if (idleEnabled) SubBlock {
                        val choices = (IdleChoices + idleDays).distinct().sorted()
                        ChipRow(choices, idleDays, { stringResource(R.string.policy_days_count, it) }, enabled) { idleDays = it }
                    }
                    PolicyToggle(R.string.policy_deadline_reminder, R.string.policy_deadline_reminder_hint, deadlineEnabled, enabled) {
                        deadlineEnabled = it
                    }
                    if (deadlineEnabled) SubBlock {
                        ChipRow(Deadline.reminderChoices, deadlineLead, { Deadline.lead(it) }, enabled) { deadlineLead = it }
                        // Saved either way; it starts working once the item has a deadline.
                        if (deadline == null) PolicyHint(R.string.policy_deadline_needs_date)
                    }
                }
                Summary(reminderSummary(draft, reminderOn), null)

                PolicySection(R.string.policy_recommendation, R.string.policy_effective_now, now = true)
                PolicyToggle(R.string.policy_allow_recommendation, R.string.policy_allow_recommendation_hint,
                    recommendation, enabled) { recommendation = it }
                if (recommendation) {
                    Group(R.string.policy_priority) {
                        SegmentedChoice(ImportanceChoices.map { it.first }, importance, { labelOf(ImportanceChoices, it) },
                            { importance = it }, enabled = enabled)
                    }
                    Group(R.string.policy_snooze) {
                        // Seven days means today and the six after it, like the snooze on a recommendation.
                        val choices = listOf("", today.plusDays(6).toString(), today.plusDays(29).toString())
                        ChipRow((choices + snoozeDate).distinct(), snoozeDate, { snoozeLabel(it, today) }, enabled) {
                            snoozeDate = it
                        }
                    }
                }
                Summary(recommendationSummary(draft), null)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                if (changesToday) {
                    val adds = draft.dailyVersion(today).matches(today) && !onTodayList
                    ApplyChoice(applyToday, adds, enabled) { applyToday = it }
                }
                if (error) {
                    PolicyHint(R.string.policy_save_error, error = true)
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OrbitOutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), enabled = enabled) {
                        Text(stringResource(R.string.intention_cancel))
                    }
                    Button(
                        onClick = { onSave(draft, nowToday) },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        enabled = enabled && issues.isEmpty(),
                    ) {
                        Text(stringResource(if (saving) R.string.intention_saving else R.string.intention_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> labelOf(choices: List<Pair<T, Int>>, value: T): String =
    stringResource(choices.first { it.first == value }.second)

/** The footer question for tracking and schedule changes: tomorrow is the default (INT-06). */
@Composable
private fun ApplyChoice(applyToday: Boolean, adds: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).selectableGroup()) {
        Text(stringResource(R.string.policy_apply_heading), style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        RadioRow(!applyToday, stringResource(R.string.policy_apply_tomorrow),
            stringResource(R.string.policy_apply_tomorrow_hint), enabled) { onChange(false) }
        RadioRow(applyToday, stringResource(R.string.policy_apply_today),
            stringResource(if (adds) R.string.policy_apply_today_adds_hint else R.string.policy_apply_today_hint),
            enabled) { onChange(true) }
    }
}

@Composable
private fun RadioRow(selected: Boolean, label: String, hint: String?, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Section title with the prototype's small effective-date badge (`.lag`): outlined for tomorrow, filled when now. */
@Composable
private fun PolicySection(@StringRes title: Int, @StringRes badge: Int, now: Boolean, first: Boolean = false) {
    SectionHeader(stringResource(title), top = if (first) 16.dp else 32.dp, trailing = {
        val colors = MaterialTheme.colorScheme
        Surface(
            shape = CircleShape,
            color = if (now) colors.surfaceVariant else colors.background,
            border = if (now) null else BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Text(stringResource(badge), Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    })
}

/** A group of controls 16dp below the previous one, with an optional small label (prototype `.grp2`). */
@Composable
private fun Group(@StringRes label: Int? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
        if (label != null) {
            Text(stringResource(label), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

/** Settings that belong to the switch above, indented and closed by a line (prototype `.sub`). */
@Composable
private fun SubBlock(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 12.dp)) { content() }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** The bold current setting and a plain explanation after it (prototype `.psum`). */
@Composable
private fun Summary(value: String, note: String?) {
    val colors = MaterialTheme.colorScheme
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = colors.onSurface)) { append(value) }
            if (note != null) append("　" + note)
        },
        Modifier.fillMaxWidth().padding(top = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(
    choices: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (value in choices) {
            OrbitChip(selected == value, { onSelect(value) }, label(value), enabled = enabled)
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
                        .background(if (selected) colors.primary else colors.background)
                        .then(if (selected) Modifier else Modifier.border(1.dp, colors.track, CircleShape)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(WeekdayShortLabels[index]),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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

/** A field-shaped button that opens the system time picker, so a time never has to be typed. */
@Composable
private fun TimeField(minute: Int, enabled: Boolean, modifier: Modifier, onSelect: (Int) -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.policy_reminder_time)
    val text = clockText(minute)
    Column(modifier) {
        Text(label, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        Surface(
            onClick = {
                TimePickerDialog(context, { _, hour, minuteOfHour -> onSelect(hour * 60 + minuteOfHour) },
                    minute / 60, minute % 60, true).show()
            },
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            color = colors.background,
            border = BorderStroke(1.dp, colors.track),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "$label $text" },
        ) {
            Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun PolicyToggle(
    @StringRes label: Int,
    @StringRes hint: Int,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun PolicyField(
    value: String,
    @StringRes label: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    @StringRes placeholder: Int? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    @StringRes error: Int? = null,
    onChange: (String) -> Unit,
) {
    OrbitTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = stringResource(label),
        placeholder = placeholder?.let { stringResource(it) },
        supportingText = if (error != null) stringResource(error) else null,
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
        Modifier.padding(top = 4.dp).then(if (error) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun clockText(minute: Int) = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)

private fun shortDate(date: LocalDate) = "${date.monthValue}/${date.dayOfMonth}"

@Composable
private fun snoozeLabel(through: String, today: LocalDate): String {
    if (through.isEmpty()) return stringResource(R.string.policy_snooze_none)
    val date = runCatching { LocalDate.parse(through) }.getOrNull() ?: return through
    return when (date) {
        today.plusDays(6) -> stringResource(R.string.policy_days_count, 7)
        today.plusDays(29) -> stringResource(R.string.policy_days_count, 30)
        else -> stringResource(R.string.policy_snooze_until, shortDate(date))
    }
}

/** Day names like the prototype: every day, weekdays, weekend, or "週一、三、五". */
@Composable
private fun dayNames(mask: Int): String = when (mask and AllDays) {
    AllDays -> stringResource(R.string.policy_days_all)
    0b0011111 -> stringResource(R.string.policy_days_weekdays)
    0b1100000 -> stringResource(R.string.policy_days_weekend)
    else -> stringResource(
        R.string.policy_days_prefix,
        WeekdayShortLabels.filterIndexed { index, _ -> mask and (1 shl index) != 0 }
            .map { stringResource(it) }.joinToString("、"),
    )
}

@Composable
private fun periodWord(period: TrackingPeriod) = stringResource(
    when (period) {
        TrackingPeriod.DAILY -> R.string.policy_daily
        TrackingPeriod.WEEKLY -> R.string.policy_weekly
        else -> R.string.policy_period_total
    },
)

@Composable
internal fun trackingSummary(policy: PolicyEntity): String {
    val target = policy.trackingTarget
    return when (policy.trackingMode) {
        TrackingMode.FREE -> stringResource(R.string.policy_sum_free)
        TrackingMode.COMPLETION -> stringResource(R.string.policy_sum_completion)
        TrackingMode.DURATION -> if (target == null) stringResource(R.string.policy_sum_minutes_open)
        else stringResource(R.string.policy_sum_minutes, periodWord(policy.trackingPeriod), target)
        TrackingMode.FREQUENCY -> if (target == null) stringResource(R.string.policy_sum_times_open)
        else stringResource(R.string.policy_sum_times, periodWord(policy.trackingPeriod), target)
        TrackingMode.QUANTITY -> if (target == null) {
            stringResource(R.string.policy_sum_quantity_open,
                policy.quantityUnit ?: stringResource(R.string.policy_sum_quantity_unknown))
        } else {
            stringResource(R.string.policy_sum_quantity, target, policy.quantityUnit.orEmpty()).trim()
        }
    }
}

@Composable
private fun trackingNote(policy: PolicyEntity): String {
    val target = policy.trackingTarget != null
    val total = policy.trackingPeriod == TrackingPeriod.TOTAL
    return stringResource(
        when (policy.trackingMode) {
            TrackingMode.FREE -> R.string.policy_note_free
            TrackingMode.COMPLETION -> R.string.policy_note_completion
            TrackingMode.QUANTITY -> R.string.policy_note_quantity
            TrackingMode.DURATION -> when {
                !target -> R.string.policy_note_minutes_open
                total -> R.string.policy_note_total
                else -> R.string.policy_note_soft
            }
            TrackingMode.FREQUENCY -> when {
                !target -> R.string.policy_note_times_open
                total -> R.string.policy_note_total
                else -> R.string.policy_note_times
            }
        },
    )
}

@Composable
internal fun scheduleSummary(policy: PolicyEntity): String = when (policy.scheduleMode) {
    ScheduleMode.DAILY -> stringResource(R.string.policy_sum_schedule_daily)
    ScheduleMode.WEEKLY -> if (policy.scheduleWeekdays == 0) stringResource(R.string.policy_sum_schedule_manual)
    else stringResource(R.string.policy_sum_schedule_days, dayNames(policy.scheduleWeekdays))
    ScheduleMode.MANUAL_ONLY -> stringResource(R.string.policy_sum_schedule_manual)
}

@Composable
internal fun reminderSummary(policy: PolicyEntity, on: Boolean): String {
    if (!on) return stringResource(R.string.policy_sum_reminder_off)
    val parts = mutableListOf<String>()
    policy.reminderLocalMinute?.let { minute ->
        val condition = when (policy.reminderCondition) {
            ReminderCondition.ALWAYS -> ""
            ReminderCondition.NO_ACTIVITY -> stringResource(R.string.policy_sum_reminder_no_activity)
            ReminderCondition.BELOW_TARGET -> stringResource(R.string.policy_sum_reminder_below_target)
        }
        parts += stringResource(R.string.policy_sum_reminder_time, dayNames(policy.reminderWeekdays), clockText(minute)) +
            condition
    }
    policy.reminderIdleDays?.let { parts += stringResource(R.string.policy_sum_reminder_idle, it) }
    policy.deadlineReminderDays?.let { parts += Deadline.lead(it) }
    return if (parts.isEmpty()) stringResource(R.string.policy_sum_reminder_empty) else parts.joinToString("；")
}

@Composable
internal fun recommendationSummary(policy: PolicyEntity): String {
    if (!policy.recommendationEnabled) return stringResource(R.string.policy_sum_recommendation_off)
    val importance = stringResource(
        ImportanceChoices.firstOrNull { it.first == policy.recommendationImportance }?.second ?: R.string.priority_default,
    )
    val through = policy.recommendationSnoozedThrough?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    return if (through == null) stringResource(R.string.policy_sum_recommendation, importance)
    else stringResource(R.string.policy_sum_recommendation_snoozed, importance, shortDate(through))
}

/**
 * The detail page's policy section (prototype `polLink`): one row per policy with its current setting, each
 * opening the policy page. Reads the stored policy, so it shows what is saved, not a draft.
 */
@Composable
internal fun PolicyLinks(id: Long, top: Dp = 32.dp, open: () -> Unit) {
    val context = LocalContext.current
    val policy by remember(id) {
        IntentionDatabase.get(context.applicationContext).policies().observe(id).catch { emit(null) }
    }.collectAsStateWithLifecycle(initialValue = null)
    val current = policy ?: PolicyEntity(id)
    Column(Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.policy_links_title), note = stringResource(R.string.policy_links_note),
            top = top, divider = false)
        // The four links are one group: a block around them, lines only between them.
        OrbitBlock(Modifier.padding(top = 4.dp), spacing = 0.dp) {
            PolicyLink(R.string.policy_tracking, trackingSummary(current), open)
            PolicyLink(R.string.policy_schedule, scheduleSummary(current), open)
            PolicyLink(R.string.policy_reminder,
                reminderSummary(current, current.reminderLocalMinute != null || current.reminderIdleDays != null ||
                    current.deadlineReminderDays != null), open)
            PolicyLink(R.string.policy_recommendation, recommendationSummary(current), open, last = true)
        }
    }
}

@Composable
private fun PolicyLink(@StringRes title: Int, value: String, open: () -> Unit, last: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = open).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge)
            }
            OrbitIcon(Symbol.NEXT, colors.onSurfaceVariant, 20)
        }
        if (!last) HorizontalDivider(color = colors.outlineVariant)
    }
}
