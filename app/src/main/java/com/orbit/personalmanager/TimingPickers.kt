package com.orbit.personalmanager

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.orbit.personalmanager.data.activityDate
import com.orbit.personalmanager.data.activityTime
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PickedDate = DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日 EEE", Locale.TAIWAN)

/** A labelled field-sized button that shows the chosen value and opens a picker. */
@Composable
private fun PickerField(
    label: String,
    value: String,
    symbol: Symbol,
    enabled: Boolean,
    error: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (error) colors.error else colors.onSurfaceVariant)
        OrbitOutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            OrbitIcon(symbol, if (error) colors.error else colors.primary, 18)
            Spacer(Modifier.width(8.dp))
            Text(value, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The activity's date, picked from a calendar. The draft keeps ISO text, so typed and picked dates agree. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityDatePicker(text: String, enabled: Boolean, error: Boolean, onPick: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val date = activityDate(text)
    PickerField(stringResource(R.string.activity_date), date?.format(PickedDate) ?: stringResource(R.string.activity_pick_date),
        Symbol.CALENDAR, enabled, error, Modifier.fillMaxWidth()) { open = true }
    if (open) {
        // The calendar works in UTC midnights; convert at the edge so the local date never shifts.
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            // A retrospective log happened already, so days after today are not offered.
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(LocalDate.now())
                override fun isSelectableYear(year: Int) = year <= LocalDate.now().year
            },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    open = false
                }) { Text(stringResource(R.string.activity_picker_ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}

/** A start or end time, picked on a clock face. Clearing returns the field to unknown, not to midnight. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ActivityTimePicker(
    @StringRes label: Int,
    text: String,
    enabled: Boolean,
    error: Boolean,
    modifier: Modifier = Modifier,
    onPick: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val time = activityTime(text)
    PickerField(stringResource(label), time?.let(::clockLabel) ?: stringResource(R.string.activity_time_unset),
        Symbol.CLOCK, enabled, error, modifier) { open = true }
    if (open) {
        val now = LocalTime.now()
        val state = rememberTimePickerState(time?.hour ?: now.hour, time?.minute ?: now.minute, is24Hour = true)
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.padding(16.dp), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(label), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
                    TimePicker(state)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (time != null) TextButton(onClick = { onPick(""); open = false }) {
                            Text(stringResource(R.string.activity_time_clear))
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) }
                        TextButton(onClick = {
                            onPick(LocalTime.of(state.hour, state.minute).toString())
                            open = false
                        }) { Text(stringResource(R.string.activity_picker_ok)) }
                    }
                }
            }
        }
    }
}

private fun clockLabel(time: LocalTime): String =
    if (time.second == 0) "%02d:%02d".format(time.hour, time.minute) else "%02d:%02d:%02d".format(time.hour, time.minute, time.second)

/**
 * The item's optional deadline (ADR 0014). Any day can be picked, past ones included, because the date is
 * only the user's own marker. 清除 removes it; nothing else depends on having one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeadlineField(deadline: LocalDate?, enabled: Boolean, onChange: (LocalDate?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickerField(stringResource(R.string.deadline_label), deadline?.format(PickedDate) ?: stringResource(R.string.deadline_none),
            Symbol.CALENDAR, enabled, false, Modifier.weight(1f)) { open = true }
        if (deadline != null) {
            TextButton(onClick = { onChange(null) }, enabled = enabled) { Text(stringResource(R.string.deadline_clear)) }
        }
    }
    Text(stringResource(R.string.deadline_hint), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (deadline ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    open = false
                }) { Text(stringResource(R.string.activity_picker_ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}
