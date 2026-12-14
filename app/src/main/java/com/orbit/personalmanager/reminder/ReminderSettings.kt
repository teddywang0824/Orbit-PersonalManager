package com.orbit.personalmanager.reminder

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.orbit.personalmanager.R
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ReminderSettings(
    val quietStart: Int? = null,
    val quietEnd: Int? = null,
    val dailyLimit: Int = 0,
    val cooldownHours: Int = 24,
)

private const val PREFS = "reminder_settings"
private const val QUIET_START = "quiet_start"
private const val QUIET_END = "quiet_end"
private const val DAILY_LIMIT = "daily_limit"
private const val COOLDOWN_HOURS = "cooldown_hours"
private const val MINUTES_PER_DAY = 24 * 60
private val preferencesLock = Any()

private fun reminderPreferences(context: Context) =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

internal fun reminderSettings(context: Context): ReminderSettings =
    synchronized(preferencesLock) { decodeReminderSettings(reminderPreferences(context).all) }

internal fun validQuietHours(start: Int?, end: Int?): Boolean =
    if (start == null || end == null) {
        start == null && end == null
    } else {
        start in 0 until MINUTES_PER_DAY && end in 0 until MINUTES_PER_DAY && start != end
    }

internal fun decodeReminderSettings(values: Map<String, *>): ReminderSettings {
    val defaults = ReminderSettings()
    val start = values[QUIET_START] as? Int
    val end = values[QUIET_END] as? Int
    val quietValid = validQuietHours(start, end)
    return ReminderSettings(
        quietStart = start.takeIf { quietValid },
        quietEnd = end.takeIf { quietValid },
        dailyLimit = (values[DAILY_LIMIT] as? Int)?.takeIf { it >= 0 } ?: defaults.dailyLimit,
        cooldownHours = (values[COOLDOWN_HOURS] as? Int)?.takeIf { it >= 0 } ?: defaults.cooldownHours,
    )
}

private fun saveReminderSettings(context: Context, settings: ReminderSettings): Boolean {
    require(validQuietHours(settings.quietStart, settings.quietEnd))
    require(settings.dailyLimit >= 0 && settings.cooldownHours >= 0)
    return synchronized(preferencesLock) {
        val preferences = reminderPreferences(context)
        val previous = decodeReminderSettings(preferences.all)
        val committed = preferences.writeSettings(settings).commit()
        if (!committed) {
            // A failed commit still changes the current process's preference values.
            preferences.writeSettings(previous).apply()
        }
        committed
    }
}

private fun SharedPreferences.writeSettings(settings: ReminderSettings): SharedPreferences.Editor {
    val editor = edit()
        .putInt(DAILY_LIMIT, settings.dailyLimit)
        .putInt(COOLDOWN_HOURS, settings.cooldownHours)
    return if (settings.quietStart != null && settings.quietEnd != null) {
        editor.putInt(QUIET_START, settings.quietStart).putInt(QUIET_END, settings.quietEnd)
    } else {
        editor.remove(QUIET_START).remove(QUIET_END)
    }
}

@Composable
internal fun ReminderSettingsPanel(showTitle: Boolean = true) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var saved by remember(context) { mutableStateOf(reminderSettings(context)) }
    var quietEnabled by rememberSaveable { mutableStateOf(saved.quietStart != null) }
    var quietStart by rememberSaveable { mutableStateOf(saved.quietStart ?: 22 * 60) }
    var quietEnd by rememberSaveable { mutableStateOf(saved.quietEnd ?: 7 * 60) }
    var limit by rememberSaveable { mutableStateOf(saved.dailyLimit.toString()) }
    var cooldown by rememberSaveable { mutableStateOf(saved.cooldownHours.toString()) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    val start = quietStart.takeIf { quietEnabled }
    val end = quietEnd.takeIf { quietEnabled }
    val limitNumber = limit.trim().toIntOrNull()?.takeIf { it >= 0 }
    val cooldownNumber = cooldown.trim().toIntOrNull()?.takeIf { it >= 0 }
    val quietValid = validQuietHours(start, end)
    val draft = if (quietValid && limitNumber != null && cooldownNumber != null) {
        ReminderSettings(start, end, limitNumber, cooldownNumber)
    } else {
        null
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) Text(
            stringResource(R.string.reminder_settings_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        ReminderNotificationAccess()
        HorizontalDivider()
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(quietEnabled, enabled = !saving, role = Role.Switch) { quietEnabled = it },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.reminder_settings_quiet), modifier = Modifier.weight(1f))
            Switch(checked = quietEnabled, onCheckedChange = null, enabled = !saving)
        }
        if (quietEnabled) {
            ReminderHint(R.string.reminder_settings_quiet_hint)
            QuietTimePicker(R.string.reminder_settings_quiet_start, quietStart, !saving) { quietStart = it }
            QuietTimePicker(R.string.reminder_settings_quiet_end, quietEnd, !saving) { quietEnd = it }
            if (!quietValid) ReminderHint(R.string.reminder_settings_quiet_error, error = true)
        }
        ReminderNumberField(
            value = limit,
            title = R.string.reminder_settings_limit,
            hint = R.string.reminder_settings_limit_hint,
            valid = limitNumber != null,
            enabled = !saving,
            onChange = { limit = it },
        )
        ReminderNumberField(
            value = cooldown,
            title = R.string.reminder_settings_cooldown,
            hint = R.string.reminder_settings_cooldown_hint,
            valid = cooldownNumber != null,
            enabled = !saving,
            onChange = { cooldown = it },
        )
        if (saveError) ReminderHint(R.string.reminder_settings_save_error, error = true)
        Button(
            enabled = !saving && draft != null && (draft != saved || saveError),
            shape = RoundedCornerShape(12.dp),
            onClick = {
                val settings = draft ?: return@Button
                focus.clearFocus()
                saving = true
                saveError = false
                scope.launch {
                    val applied = withContext(Dispatchers.IO) {
                        val committed = saveReminderSettings(context, settings)
                        if (committed) ReminderReceiver.refresh(context)
                        committed
                    }
                    if (applied) saved = settings else saveError = true
                    saving = false
                }
            },
        ) {
            Text(stringResource(if (saving) R.string.intention_saving else R.string.reminder_settings_save))
        }
    }
}

@Composable
private fun ReminderNotificationAccess() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val platform = remember(context) { ReminderPlatform(context) }
    var access by remember(platform) { mutableStateOf(platform.notificationAccess()) }
    var settingsError by remember { mutableStateOf(false) }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        access = platform.notificationAccess()
        ReminderReceiver.refresh(context)
    }
    DisposableEffect(lifecycle, platform) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                access = platform.notificationAccess()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Text(
        stringResource(
            when (access) {
                NotificationAccess.AVAILABLE -> R.string.reminder_settings_available
                NotificationAccess.PERMISSION_REQUIRED -> R.string.reminder_settings_permission_required
                NotificationAccess.APP_DISABLED -> R.string.reminder_settings_app_disabled
                NotificationAccess.CHANNEL_DISABLED -> R.string.reminder_settings_channel_disabled
            },
        ),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    ReminderHint(R.string.reminder_settings_delivery)
    if (Build.VERSION.SDK_INT >= 33 && access == NotificationAccess.PERMISSION_REQUIRED) {
        TextButton(onClick = { requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
            Text(stringResource(R.string.reminder_settings_permission))
        }
    }
    TextButton(onClick = {
        settingsError = runCatching { context.startActivity(platform.settingsIntent()) }.isFailure
    }) {
        Text(stringResource(R.string.reminder_settings_system))
    }
    if (settingsError) ReminderHint(R.string.reminder_settings_system_error, error = true)
}

@Composable
private fun QuietTimePicker(
    @StringRes label: Int,
    minute: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val context = LocalContext.current
    val time = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)
    val title = stringResource(label, time)
    OutlinedButton(
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        onClick = {
            TimePickerDialog(
                context,
                { _, hour, minuteOfHour -> onSelect(hour * 60 + minuteOfHour) },
                minute / 60,
                minute % 60,
                true,
            ).show()
        },
    ) { Text(title) }
}

@Composable
private fun ReminderNumberField(
    value: String,
    @StringRes title: Int,
    @StringRes hint: Int,
    valid: Boolean,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(title)) },
        supportingText = {
            Text(stringResource(if (valid) hint else R.string.reminder_settings_number_error))
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(12.dp),
        isError = !valid,
        enabled = enabled,
        singleLine = true,
    )
}

@Composable
private fun ReminderHint(@StringRes label: Int, error: Boolean = false) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (error) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
    )
}
