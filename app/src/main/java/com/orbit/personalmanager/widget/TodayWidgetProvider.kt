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
import java.time.LocalTime
import java.time.ZoneId
import com.orbit.personalmanager.data.dayActivity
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
                                it.intention.id == id && it.open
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
        /** Opens the app and starts a stopwatch; the data carries the widget's date and the item id. */
        internal const val START_TIMER = "com.orbit.personalmanager.WIDGET_START"
        private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.TAIWAN)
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
                val sessions = IntentionDatabase.get(context).activities().observeAll().first()
                WidgetSnapshot(date, repository.observeDays(date).first().filter { it.open },
                    dayActivity(date, sessions, ZoneId.systemDefault()).knownSeconds)
            } catch (_: SQLiteException) {
                null
            } catch (_: IllegalStateException) {
                null
            }
            ids.forEach { widgetId ->
                val size = manager.getAppWidgetOptions(widgetId)
                val height = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 220)
                val capacity = widgetCapacity(height, snapshot?.items?.size ?: 0)
                manager.updateAppWidget(widgetId, render(context, snapshot?.date ?: repository.date(),
                    snapshot?.items, snapshot?.knownSeconds ?: 0L, capacity))
            }
        }

        private fun render(
            context: Context, date: LocalDate, intentions: List<DailyItem>?, knownSeconds: Long, capacity: Int,
        ): RemoteViews {
            return RemoteViews(context.packageName, R.layout.today_widget).apply {
                val formattedDate = date.format(headerDateFormat)
                val title = context.getString(R.string.widget_title_date, formattedDate)
                // What is already recorded today, so the widget also says what has been done (ADR 0012).
                val summary = when {
                    intentions == null -> ""
                    knownSeconds > 0 -> context.getString(R.string.widget_summary_recorded, intentions.size,
                        widgetDuration(knownSeconds, context::getString))
                    else -> context.getString(R.string.widget_summary_pending, intentions.size)
                }
                setTextViewText(R.id.widget_title, title)
                setTextViewText(R.id.widget_summary, summary)
                setViewVisibility(R.id.widget_summary, if (summary.isEmpty()) View.GONE else View.VISIBLE)
                setContentDescription(R.id.widget_header,
                    context.getString(R.string.widget_open_today, listOf(title, summary).filter { it.isNotEmpty() }
                        .joinToString("，")))
                setOnClickPendingIntent(R.id.widget_header, activityIntent(context, OPEN_TODAY))
                setOnClickPendingIntent(R.id.widget_capture, activityIntent(context, OPEN_CAPTURE))
                removeAllViews(R.id.widget_entries)
                intentions.orEmpty().take(capacity).forEach { item ->
                    val row = RemoteViews(context.packageName, R.layout.today_widget_entry).apply {
                        val label = context.getString(R.string.daily_widget_item, item.intention.title, item.progressLabel)
                        setTextViewText(R.id.widget_row_title, item.intention.title)
                        setTextViewText(R.id.widget_row_meta, item.progressShort)
                        setContentDescription(R.id.widget_row, context.getString(R.string.widget_open_intention, label))
                        setOnClickPendingIntent(R.id.widget_row, activityIntent(context, OPEN_INTENTION, item.intention.id))
                        setContentDescription(R.id.widget_start,
                            context.getString(R.string.widget_start_for, item.intention.title))
                        setOnClickPendingIntent(R.id.widget_start, activityIntent(context, START_TIMER, item.intention.id,
                            orbitUri("start", date.toString(), item.intention.id.toString())))
                        val skip = Intent(context, TodayWidgetProvider::class.java).setAction(SKIP)
                            .setData(orbitUri("skip", date.toString(), item.intention.id.toString()))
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
                val updated = if (intentions == null) null else
                    context.getString(R.string.widget_updated, LocalTime.now().format(clockFormat))
                setViewVisibility(R.id.widget_updated, if (updated == null) View.GONE else View.VISIBLE)
                setTextViewText(R.id.widget_updated, updated.orEmpty())
            }
        }

        private fun activityIntent(context: Context, action: String, id: Long? = null, data: Uri? = null): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (id != null) intent.data = data ?: orbitUri("intention", id.toString())
            return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        }
    }
}


/** orbit://<action>/<segments>; the path is read back with [currentWidgetTarget]. */
private fun orbitUri(action: String, vararg segments: String): Uri =
    Uri.Builder().scheme("orbit").authority(action).apply { segments.forEach(::appendPath) }.build()

private data class WidgetSnapshot(val date: LocalDate, val items: List<DailyItem>, val knownSeconds: Long)

/** Minute precision, as in the app's summaries: "不到 1 分", "25 分", "1 小時 5 分". */
internal fun widgetDuration(seconds: Long, string: (Int, Array<out Any>) -> String): String {
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    return when {
        seconds in 1 until 60 -> string(R.string.duration_under_minute, emptyArray())
        hours > 0 && minutes > 0 -> string(R.string.duration_hours_minutes, arrayOf(hours, minutes))
        hours > 0 -> string(R.string.duration_hours, arrayOf(hours))
        else -> string(R.string.duration_minutes, arrayOf(minutes))
    }
}

internal sealed interface WidgetStart {
    data class Start(val id: Long) : WidgetStart
    /** The widget was drawn for another day: refuse and redraw it (WID-04, T26). */
    data object Stale : WidgetStart
    /** Same day, but the item is no longer waiting (skipped, reached or removed meanwhile). */
    data object NotOpen : WidgetStart
}

internal fun widgetStart(path: List<String>, today: LocalDate, openIds: Collection<Long>): WidgetStart {
    val id = currentWidgetTarget(path, today) ?: return WidgetStart.Stale
    return if (id in openIds) WidgetStart.Start(id) else WidgetStart.NotOpen
}

internal fun currentWidgetTarget(path: List<String>, today: LocalDate): Long? {
    if (path.size != 2 || path.first() != today.toString()) return null
    return path.last().toLongOrNull()?.takeIf { it > 0 }
}

internal fun widgetCapacity(heightDp: Int, total: Int): Int {
    // Header 56, padding 16 and the "更新於" line 16; rows are 52. The "另有 N 項" line (28) is
    // reserved only if some items must be hidden.
    val available = (heightDp - 88).coerceAtLeast(52)
    val slots = (available / 52).coerceIn(1, 5)
    return if (total <= slots) slots else ((available - 28) / 52).coerceIn(1, 5)
}
