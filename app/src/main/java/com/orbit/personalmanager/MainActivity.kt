package com.orbit.personalmanager

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.core.view.WindowCompat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.orbit.personalmanager.data.DayStart
import com.orbit.personalmanager.reminder.ReminderReceiver
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.orbit.personalmanager.reminder.NotificationAccess
import com.orbit.personalmanager.reminder.TestReminder
import com.orbit.personalmanager.widget.TodayWidgetProvider

// Android Activity 的進入點(設定於xml)、取得 ViewModel、建立 UI
class MainActivity : ComponentActivity() { // kolin表示繼承的語法
    private val viewModel: IntentionViewModel by viewModels() // 管理畫面狀態與處理操作
    private val timerModel: TimerViewModel by viewModels()
    private val logModel: ActivityLogViewModel by viewModels()
    private val testReminder by lazy { TestReminder(applicationContext) }
    private var notificationAccess by mutableStateOf(NotificationAccess.PERMISSION_REQUIRED)
    private var scheduleMessage by mutableStateOf<Int?>(null)
    private var selectedId by mutableStateOf<Long?>(null)
    private var page by mutableStateOf(OrbitPage.TODAY)
    private var settings by mutableStateOf(false)
    private var capture by mutableStateOf(false)
    private var appearance by mutableStateOf(Appearance.AUTO)
    private var widgetOpenCount by mutableStateOf(0)
    private var dayStart by mutableIntStateOf(DayStart.minutes)
    private var dayWatch: Job? = null
    private val dateChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            viewModel.refreshToday()
            refreshOrbitSurfaces(context)
            // A clock or zone change invalidates the pending wait for the next day start.
            watchDayStart()
        }
    }
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        refreshNotificationAccess()
        ReminderReceiver.refresh(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        appearance = Appearance.entries.find { it.name == preferences.getString("theme", null) } ?: Appearance.AUTO
        page = OrbitPage.entries.find { it.name == savedInstanceState?.getString("page") } ?: OrbitPage.TODAY
        settings = savedInstanceState?.getBoolean("settings") == true
        capture = savedInstanceState?.getBoolean("capture") ?: (intent.action == TodayWidgetProvider.OPEN_CAPTURE)
        selectedId = if (savedInstanceState != null) {
            savedInstanceState.getLong("selected_id").takeIf { it > 0 }
        } else {
            intentionFrom(intent)
        }
        refreshNotificationAccess()
        if (savedInstanceState == null && intent.action == TimerExpiryReceiver.OPEN_TIMER) timerModel.open(null)
        if (savedInstanceState == null && intent.action == TodayWidgetProvider.START_TIMER) startFromWidget(intent)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val today by viewModel.today.collectAsStateWithLifecycle()
            val timer by timerModel.timer.collectAsStateWithLifecycle()
            val dark = when (appearance) {
                Appearance.AUTO -> isSystemInDarkTheme()
                Appearance.DARK -> true
                Appearance.LIGHT -> false
            }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            BackHandler(settings || selectedId != null || page != OrbitPage.TODAY) {
                viewModel.dismissManagement()
                when {
                    selectedId != null -> selectedId = null
                    settings -> settings = false
                    else -> page = OrbitPage.TODAY
                }
            }
            val tapOrigin = remember { TapOrigin() }
            OrbitTheme(dark) {
              CompositionLocalProvider(LocalTapOrigin provides tapOrigin) {
              Box(Modifier.fillMaxSize().trackTaps(tapOrigin)) {
                IntentionScreen(
                    state, today, selectedId, widgetOpenCount, viewModel, page, settings, capture, appearance,
                    logModel, timer, timerModel::open, { timerModel.play(it) }, { timerModel.play(it.intention, it.codes()) },
                    onTab = {
                        viewModel.dismissManagement()
                        settings = false
                        selectedId = null
                        page = it
                    },
                    onOpen = {
                        viewModel.dismissManagement()
                        // Settings stays underneath: detail draws on top, so back returns to the ended page.
                        selectedId = it
                    },
                    onSettings = { settings = it },
                    onCapture = { capture = it },
                    onAppearance = {
                        appearance = it
                        preferences.edit().putString("theme", it.name).apply()
                    },
                    dayStart = dayStart,
                    onDayStart = {
                        DayStart.save(applicationContext, it)
                        dayStart = it
                        viewModel.refreshToday()
                        refreshOrbitSurfaces(applicationContext)
                        watchDayStart()
                    },
                ) {
                    TestReminderControls(
                        access = notificationAccess,
                        scheduleMessage = scheduleMessage,
                        onSchedule = {
                            scheduleMessage = testReminder.schedule()
                            refreshNotificationAccess()
                        },
                        onRequestPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onOpenSettings = { startActivity(testReminder.settingsIntent(notificationAccess)) },
                    )
                }
                ActivityLogHost(logModel, state.intentions.orEmpty(), state.sessions)
                TimerHost(timerModel, tapOrigin, state.intentions.orEmpty()) { id -> today.days?.firstOrNull { it.intention.id == id } }
              }
              }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == TimerExpiryReceiver.OPEN_TIMER) timerModel.open(null)
        logModel.dismiss()
        if (intent.action != TimerExpiryReceiver.OPEN_TIMER && intent.action != TodayWidgetProvider.START_TIMER) {
            timerModel.close()
        }
        if (intent.action == TodayWidgetProvider.START_TIMER) startFromWidget(intent)
        viewModel.editTitle(null)
        viewModel.dismissManagement()
        page = OrbitPage.TODAY
        settings = false
        capture = intent.action == TodayWidgetProvider.OPEN_CAPTURE
        selectedId = intentionFrom(intent)
        if (intent.action == TodayWidgetProvider.OPEN_TODAY ||
            intent.action == TodayWidgetProvider.OPEN_INTENTION
        ) {
            widgetOpenCount++
        }
    }

    private fun startFromWidget(intent: Intent) {
        timerModel.startFromWidget(intent.data?.pathSegments.orEmpty()) {
            Toast.makeText(this, it, Toast.LENGTH_LONG).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("page", page.name)
        outState.putBoolean("settings", settings)
        outState.putBoolean("capture", capture)
        selectedId?.let { outState.putLong("selected_id", it) }
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(this, dateChanges, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        watchDayStart()
    }

    /** The system only announces calendar midnight; a later day start needs its own wake-up while visible. */
    private fun watchDayStart() {
        dayWatch?.cancel()
        dayWatch = lifecycleScope.launch {
            while (true) {
                delay((viewModel.nextDayStartMillis() - System.currentTimeMillis()).coerceAtLeast(1_000))
                viewModel.refreshToday()
                refreshOrbitSurfaces(applicationContext)
            }
        }
    }

    override fun onStop() {
        dayWatch?.cancel()
        unregisterReceiver(dateChanges)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshNotificationAccess()
        timerModel.refreshAlarm()
        viewModel.refreshToday()
        refreshOrbitSurfaces(applicationContext)
    }

    private fun intentionFrom(intent: Intent): Long? =
        ReminderReceiver.openedId(intent) ?: intent.data?.lastPathSegment?.toLongOrNull()?.takeIf {
            intent.action == TodayWidgetProvider.OPEN_INTENTION && it > 0
        }

    private fun refreshNotificationAccess() {
        notificationAccess = testReminder.notificationAccess()
        if (notificationAccess != NotificationAccess.AVAILABLE) scheduleMessage = null
    }
}

@Composable
private fun TestReminderControls(
    access: NotificationAccess,
    scheduleMessage: Int?,
    onSchedule: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Text(
        text = stringResource(R.string.test_reminder_section),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    val description = when (access) {
        NotificationAccess.AVAILABLE -> R.string.test_reminder_description
        NotificationAccess.PERMISSION_REQUIRED -> R.string.test_reminder_permission_required
        NotificationAccess.APP_DISABLED -> R.string.test_reminder_notifications_disabled
        NotificationAccess.CHANNEL_DISABLED -> R.string.test_reminder_channel_disabled
    }
    Text(stringResource(description), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    if (access == NotificationAccess.AVAILABLE) {
        Button(onClick = onSchedule) { Text(stringResource(R.string.test_reminder_schedule)) }
        scheduleMessage?.let {
            Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    } else {
        if (access == NotificationAccess.PERMISSION_REQUIRED) {
            Button(onClick = onRequestPermission) {
                Text(stringResource(R.string.test_reminder_request_permission))
            }
        }
        TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.test_reminder_open_settings)) }
    }
}
