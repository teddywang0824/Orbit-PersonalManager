package com.orbit.personalmanager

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
import com.orbit.personalmanager.data.IntentionDatabase
import com.orbit.personalmanager.data.TimerMoment
import com.orbit.personalmanager.data.TimerRepository
import com.orbit.personalmanager.data.reading
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class AndroidTimerClock(context: Context) {
    private val bootMarker = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    } catch (_: SecurityException) {
        -1
    }.takeIf { it >= 0 }?.toString() ?: fallbackMarker

    fun sample() = TimerMoment(System.currentTimeMillis(), SystemClock.elapsedRealtime(), bootMarker)

    companion object {
        private val fallbackMarker = UUID.randomUUID().toString()
    }
}

internal class TimerExpiry(private val context: Context, private val clock: AndroidTimerClock) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarmIntent = Intent(context, TimerExpiryReceiver::class.java).setAction(EXPIRE)

    fun permissionNeeded() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    fun notificationEnabled(): Boolean {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.timer_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        return !permissionNeeded() && notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    suspend fun synchronize(repository: TimerRepository) = lock.withLock {
        val timer = repository.current()
        val moment = clock.sample()
        val reading = timer?.reading(moment)
        val remaining = reading?.remainingMillis
        val validCountdown = timer != null && reading?.running == true && remaining != null
        if (!validCountdown || !notificationEnabled()) {
            cancelAlarm()
            notifications.cancel(OWNER, NOTIFICATION_ID)
            return@withLock
        }
        if (timer.expiryNotified) {
            cancelAlarm()
            return@withLock
        }
        val pending = PendingIntent.getBroadcast(
            context, REQUEST_CODE, alarmIntent.putExtra(TIMER_ID, timer.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, moment.elapsedMillis + remaining, pending)
        } catch (_: SecurityException) {
            pending.cancel()
        }
    }

    private fun cancelAlarm() {
        val pending = PendingIntent.getBroadcast(
            context, REQUEST_CODE, alarmIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        alarms.cancel(pending)
        pending.cancel()
    }

    suspend fun deliver(repository: TimerRepository, id: String) = lock.withLock {
        if (!notificationEnabled() || !repository.markExpiry(id) || appVisible) return@withLock
        val open = Intent(context, MainActivity::class.java)
            .setAction(TimerExpiryReceiver.OPEN_TIMER)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, REQUEST_CODE, open, PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_test_reminder)
            .setContentTitle(context.getString(R.string.timer_expired))
            .setContentText(context.getString(R.string.timer_expired_notification))
            .setContentIntent(pending)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        if (permissionNeeded()) return@withLock
        try {
            notifications.notify(OWNER, NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission may change immediately before Android posts the notification.
        }
    }

    companion object {
        const val EXPIRE = "com.orbit.personalmanager.TIMER_EXPIRED"
        const val TIMER_ID = "timer_id"
        private const val OWNER = "timer"
        private const val REQUEST_CODE = 24
        private const val NOTIFICATION_ID = 24
        private const val CHANNEL = "countdown_expiry"
        private val lock = Mutex()

        @Volatile
        var appVisible = false
    }
}

class TimerExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TimerExpiry.EXPIRE) return
        val id = intent.getStringExtra(TimerExpiry.TIMER_ID) ?: return
        val token = goAsync()
        scope.launch {
            try {
                val clock = AndroidTimerClock(context)
                val repository = TimerRepository(IntentionDatabase.get(context), clock::sample)
                TimerExpiry(context, clock).deliver(repository, id)
            } catch (_: android.database.sqlite.SQLiteException) {
                // If storage is temporarily unavailable, the timer's in-app state remains the source of truth.
            } finally {
                token.finish()
            }
        }
    }

    companion object {
        internal const val OPEN_TIMER = "com.orbit.personalmanager.OPEN_TIMER"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
