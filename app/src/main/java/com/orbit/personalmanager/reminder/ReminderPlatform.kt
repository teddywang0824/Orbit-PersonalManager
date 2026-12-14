package com.orbit.personalmanager.reminder

import java.time.ZoneId
import com.orbit.personalmanager.data.logicalDate
import com.orbit.personalmanager.data.dayStartMillis
import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.orbit.personalmanager.MainActivity
import com.orbit.personalmanager.R
import com.orbit.personalmanager.widget.TodayWidgetProvider
import java.time.DateTimeException
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class ReminderPlatform(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun notificationAccess(): NotificationAccess {
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.intention_reminders_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED -> NotificationAccess.PERMISSION_REQUIRED
            !notifications.areNotificationsEnabled() -> NotificationAccess.APP_DISABLED
            notifications.getNotificationChannel(CHANNEL_ID)?.importance ==
                NotificationManager.IMPORTANCE_NONE -> NotificationAccess.CHANNEL_DISABLED
            else -> NotificationAccess.AVAILABLE
        }
    }

    fun available(): Boolean = notificationAccess() == NotificationAccess.AVAILABLE

    fun settingsIntent(): Intent =
        if (notificationAccess() == NotificationAccess.CHANNEL_DISABLED) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }

    fun post(id: Long, date: LocalDate, title: String, message: String): Boolean {
        val now = ZonedDateTime.now()
        if (date != logicalDate(now.toInstant().toEpochMilli(), now.zone) || !available()) return false
        val timeout = (date.plusDays(1).dayStartMillis(now.zone) - now.toInstant().toEpochMilli()).coerceAtLeast(1)
        val target = Uri.parse("orbit://reminder/$id/$date")
        val open = Intent(context, MainActivity::class.java)
            .setAction(OPEN_REMINDER)
            .setData(target)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_test_reminder)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setGroup(CHANNEL_ID)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .addAction(action(SNOOZE_REMINDER, target, R.string.intention_reminder_snooze))
            .addAction(action(MUTE_REMINDER, target, R.string.intention_reminder_mute))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(timeout)
            .build()
        return try {
            notifications.notify(notificationTag(id), NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false // Notification permission can change between checking and posting.
        }
    }

    fun cancel(id: Long) {
        notifications.cancel(notificationTag(id), NOTIFICATION_ID)
    }

    fun schedule(atMillis: Long?) {
        val wake = Intent(context, ReminderReceiver::class.java).setAction(REMINDER_ALARM)
        val flags = PendingIntent.FLAG_IMMUTABLE
        if (atMillis == null) {
            val pending = PendingIntent.getBroadcast(context, 0, wake, flags or PendingIntent.FLAG_NO_CREATE)
                ?: return
            alarms.cancel(pending)
            pending.cancel()
            return
        }
        val pending = PendingIntent.getBroadcast(context, 0, wake, flags)
        try {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } catch (_: SecurityException) {
            pending.cancel()
        }
    }

    private fun action(command: String, target: Uri, label: Int): Notification.Action {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(command).setData(target)
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
        )
        return Notification.Action.Builder(null, context.getString(label), pending).build()
    }

    private fun notificationTag(id: Long) = "intention-reminder:$id"

    private companion object {
        const val CHANNEL_ID = "intention_reminders"
        const val NOTIFICATION_ID = 1
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            SNOOZE_REMINDER, MUTE_REMINDER -> {
                val (id, date) = intent.reminderTarget() ?: return
                val token = goAsync()
                enqueueAction(context, id, date, intent.action == SNOOZE_REMINDER, token::finish)
            }
            REMINDER_ALARM,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_DATE_CHANGED -> {
                val token = goAsync()
                enqueue(context, token::finish) { refresh() }
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val lock = Mutex()

        fun refresh(context: Context) {
            enqueue(context) { refresh() }
        }

        fun snooze(context: Context, id: Long, date: LocalDate) {
            enqueueAction(context, id, date, shouldSnooze = true)
        }

        fun mute(context: Context, id: Long, date: LocalDate) {
            enqueueAction(context, id, date, shouldSnooze = false)
        }

        fun openedId(intent: Intent): Long? =
            if (intent.action == OPEN_REMINDER) intent.reminderTarget()?.first else null

        private fun enqueueAction(
            context: Context,
            id: Long,
            date: LocalDate,
            shouldSnooze: Boolean,
            onDone: () -> Unit = {},
        ) {
            val app = context.applicationContext
            enqueue(app, onDone) {
                if (date != logicalDate(System.currentTimeMillis(), ZoneId.systemDefault())) return@enqueue
                if (shouldSnooze) snooze(id, date) else mute(id, date)
                try {
                    refresh()
                } finally {
                    TodayWidgetProvider.enqueueRefresh(app)
                }
            }
        }

        private fun enqueue(
            context: Context,
            onDone: () -> Unit = {},
            work: suspend ReminderEngine.() -> Unit,
        ) {
            val app = context.applicationContext
            scope.launch {
                try {
                    lock.withLock { ReminderEngine(app).work() }
                } catch (_: SQLiteException) {
                    Log.w("ReminderReceiver", "Reminder state is temporarily unavailable")
                } finally {
                    onDone()
                }
            }
        }
    }
}

private const val REMINDER_ALARM = "com.orbit.personalmanager.REMINDER_ALARM"
private const val OPEN_REMINDER = "com.orbit.personalmanager.OPEN_REMINDER"
private const val SNOOZE_REMINDER = "com.orbit.personalmanager.SNOOZE_REMINDER"
private const val MUTE_REMINDER = "com.orbit.personalmanager.MUTE_REMINDER"

private fun Intent.reminderTarget(): Pair<Long, LocalDate>? {
    val uri = data ?: return null
    if (uri.scheme != "orbit" || uri.host != "reminder" || uri.pathSegments.size != 2) return null
    val id = uri.pathSegments[0].toLongOrNull()?.takeIf { it > 0 } ?: return null
    val date = try {
        LocalDate.parse(uri.pathSegments[1])
    } catch (_: DateTimeException) {
        return null
    }
    return id to date
}
