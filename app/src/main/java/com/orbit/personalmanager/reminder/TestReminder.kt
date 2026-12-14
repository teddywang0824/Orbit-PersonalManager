package com.orbit.personalmanager.reminder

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
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.orbit.personalmanager.MainActivity
import com.orbit.personalmanager.R

internal enum class NotificationAccess {
    AVAILABLE,
    PERMISSION_REQUIRED,
    APP_DISABLED,
    CHANNEL_DISABLED,
}

internal class TestReminder(
    private val context: Context,
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
) {
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun notificationAccess(): NotificationAccess {
        notifications.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.test_reminder_section),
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

    fun settingsIntent(access: NotificationAccess): Intent =
        if (access == NotificationAccess.CHANNEL_DISABLED) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }

    fun schedule(): Int? {
        if (notificationAccess() != NotificationAccess.AVAILABLE) return null
        val intent = Intent(context, TestReminderReceiver::class.java).setAction(ALARM_ACTION)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
        if (PendingIntent.getBroadcast(context, 0, intent, flags or PendingIntent.FLAG_NO_CREATE) != null) {
            return R.string.test_reminder_already_scheduled
        }
        val pending = PendingIntent.getBroadcast(context, 0, intent, flags)
        return try {
            context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                elapsedRealtime() + TEST_DELAY_MILLIS,
                pending,
            )
            R.string.test_reminder_scheduled
        } catch (_: SecurityException) {
            pending.cancel()
            R.string.test_reminder_schedule_failed
        }
    }

    fun deliver() {
        if (notificationAccess() != NotificationAccess.AVAILABLE) return
        val openApp = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val contentIntent = PendingIntent.getActivity(context, 0, openApp, PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_test_reminder)
            .setContentTitle(context.getString(R.string.test_reminder_title))
            .setContentText(context.getString(R.string.test_reminder_body))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        try {
            notifications.notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Android can revoke permission after the check above.
        }
    }

    companion object {
        internal const val ALARM_ACTION = "com.orbit.personalmanager.TEST_REMINDER"
        private const val CHANNEL_ID = "test_reminders"
        private const val NOTIFICATION_ID = 1
        private const val TEST_DELAY_MILLIS = 10_000L
    }
}

class TestReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TestReminder.ALARM_ACTION) {
            TestReminder(context).deliver()
        }
    }
}
