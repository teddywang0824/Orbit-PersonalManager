package com.orbit.personalmanager.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.view.View
import android.os.Bundle
import com.orbit.personalmanager.reminder.ReminderReceiver
import android.widget.RemoteViews
import com.orbit.personalmanager.MainActivity
import com.orbit.personalmanager.R
import com.orbit.personalmanager.data.DailyItem
import com.orbit.personalmanager.data.Disposition
import kotlinx.coroutines.flow.first
import com.orbit.personalmanager.data.IntentionDatabase
import com.orbit.personalmanager.data.TodayRepository
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TodayWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            DATE_REFRESH -> refreshFromBroadcast(context)
            SKIP -> {
                val token = goAsync()
                val app = context.applicationContext
                scope.launch {
                    try {
                        val repo = TodayRepository(IntentionDatabase.get(app))
                        val date = repo.date()
                        val id = currentWidgetTarget(intent.data?.pathSegments.orEmpty(), date)
                        if (id != null &&
                            repo.observeDays(date).first().any {
                                it.intention.id == id && it.disposition == Disposition.OPEN && !it.reached
                            } && repo.decide(date, id, Disposition.OPEN, Disposition.SKIPPED, null)
                        ) ReminderReceiver.refresh(app)
                    } catch (_: SQLiteException) {
                        // Re-render the persisted state if a write could not be committed.
                    } catch (_: IllegalStateException) {
                        // The database may be unavailable while the user is unlocking the device.
                    } finally {
                        enqueueRefresh(app) { token.finish() }
                    }
                }
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        refreshFromBroadcast(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle,
    ) = refreshFromBroadcast(context)

    override fun onDisabled(context: Context) {
        refreshFromBroadcast(context)
    }

    private fun refreshFromBroadcast(context: Context) {
        val token = goAsync()
        enqueueRefresh(context) { token.finish() }
    }

    companion object {
        internal const val OPEN_TODAY = "com.orbit.personalmanager.OPEN_TODAY"
        internal const val OPEN_INTENTION = "com.orbit.personalmanager.OPEN_INTENTION"
        internal const val OPEN_CAPTURE = "com.orbit.personalmanager.OPEN_CAPTURE"
        private const val DATE_REFRESH = "com.orbit.personalmanager.WIDGET_DATE_REFRESH"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val refreshLock = Mutex()
        private const val SKIP = "com.orbit.personalmanager.WIDGET_SKIP"
        private val headerDateFormat = DateTimeFormatter.ofPattern("M/d EEE", Locale.TAIWAN)

        internal fun enqueueRefresh(context: Context, onDone: () -> Unit = {}) {
            val app = context.applicationContext
            scope.launch {
                try {
                    refreshLock.withLock { refresh(app) }
                } finally {
                    onDone()
                }
            }
        }

        private suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidgetProvider::class.java))
            val alarms = context.getSystemService(AlarmManager::class.java)
            val refreshIntent = Intent(context, TodayWidgetProvider::class.java).setAction(DATE_REFRESH)
            val pending = PendingIntent.getBroadcast(context, 0, refreshIntent, PendingIntent.FLAG_IMMUTABLE)
            if (ids.isEmpty()) {
                alarms.cancel(pending)
                pending.cancel()
                return
            }

            val repository = TodayRepository(IntentionDatabase.get(context))
            alarms.set(AlarmManager.RTC, repository.nextDayStartMillis(), pending)
            val snapshot = try {
                val date = repository.date()
                date to repository.observeDays(date).first().filter {
                    it.disposition == Disposition.OPEN && !it.reached
                }
            } catch (_: SQLiteException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
            ids.forEach { widgetId ->
                val size = manager.getAppWidgetOptions(widgetId)
                val height = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 220)
                val capacity = widgetCapacity(height, snapshot?.second?.size ?: 0)
                manager.updateAppWidget(widgetId,
                    render(context, snapshot?.first ?: repository.date(), snapshot?.second, capacity))
            }
        }

        private fun render(context: Context, date: LocalDate, intentions: List<DailyItem>?, capacity: Int): RemoteViews {
            return RemoteViews(context.packageName, R.layout.today_widget).apply {
                val formattedDate = date.format(headerDateFormat)
                val summary = if (intentions == null) {
                    formattedDate
                } else {
                    val count = context.getString(R.string.today_count, intentions.size)
                    context.getString(R.string.widget_header, formattedDate, count)
                }
                setTextViewText(R.id.widget_summary, summary)
                setContentDescription(R.id.widget_header, context.getString(R.string.widget_open_today, summary))
                setOnClickPendingIntent(R.id.widget_header, activityIntent(context, OPEN_TODAY))
                setOnClickPendingIntent(R.id.widget_capture, activityIntent(context, OPEN_CAPTURE))
                removeAllViews(R.id.widget_entries)
                intentions.orEmpty().take(capacity).forEach { item ->
                    val row = RemoteViews(context.packageName, R.layout.today_widget_entry).apply {
                        val label = context.getString(R.string.daily_widget_item, item.intention.title, item.progressLabel)
                        setTextViewText(R.id.widget_row, label)
                        setContentDescription(R.id.widget_row, context.getString(R.string.widget_open_intention, label))
                        setOnClickPendingIntent(R.id.widget_row, activityIntent(context, OPEN_INTENTION, item.intention.id))
                        val skip = Intent(context, TodayWidgetProvider::class.java).setAction(SKIP)
                            .setData(Uri.parse("orbit://skip/$date/${item.intention.id}"))
                        setContentDescription(R.id.widget_skip,
                            context.getString(R.string.widget_skip_for, item.intention.title))
                        setOnClickPendingIntent(R.id.widget_skip, PendingIntent.getBroadcast(
                            context, 0, skip, PendingIntent.FLAG_IMMUTABLE,
                        ))
                    }
                    addView(R.id.widget_entries, row)
                }
                val more = (intentions?.size ?: 0) - capacity
                val status = when {
                    intentions == null -> context.getString(R.string.today_read_failed)
                    intentions.isEmpty() -> context.getString(R.string.today_widget_empty)
                    more > 0 -> context.getString(R.string.widget_more, more)
                    else -> null
                }
                setViewVisibility(R.id.widget_status, if (status == null) View.GONE else View.VISIBLE)
                setTextViewText(R.id.widget_status, status.orEmpty())
                setOnClickPendingIntent(R.id.widget_status, activityIntent(context, OPEN_TODAY))
            }
        }

        private fun activityIntent(context: Context, action: String, id: Long? = null): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (id != null) intent.data = Uri.parse("orbit://intention/$id")
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }
    }
}


internal fun currentWidgetTarget(path: List<String>, today: LocalDate): Long? {
    if (path.size != 2 || path.first() != today.toString()) return null
    return path.last().toLongOrNull()?.takeIf { it > 0 }
}

internal fun widgetCapacity(heightDp: Int, total: Int): Int {
    // Reserve the footer only if some items must be hidden.
    val available = (heightDp - 68).coerceAtLeast(48)
    val slots = (available / 48).coerceIn(1, 5)
    return if (total <= slots) slots else ((available - 28) / 48).coerceIn(1, 5)
}
