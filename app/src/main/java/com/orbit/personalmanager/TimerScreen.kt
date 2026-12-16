package com.orbit.personalmanager

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextAlign

import androidx.compose.foundation.layout.BoxWithConstraints

import android.Manifest
import android.content.Intent
import android.provider.Settings
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.orbit.personalmanager.data.DailyItem
import com.orbit.personalmanager.data.timerRing
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.orbit.personalmanager.data.Intention
import com.orbit.personalmanager.data.TimerEntity
import com.orbit.personalmanager.data.TimerReading
import com.orbit.personalmanager.data.reading
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val TimerShape = RoundedCornerShape(12.dp)

@Composable
internal fun TimerBanner(timer: TimerEntity, onOpen: () -> Unit) {
    val reading = rememberTimerReading(timer) ?: return
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        shape = TimerShape,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(timer.title, style = MaterialTheme.typography.titleSmall)
                Text(stringResource(timerStatus(timer, reading)), style = MaterialTheme.typography.bodySmall)
            }
            Text(
                timerClockText(reading),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}

/**
 * Where the last tap landed, on screen, so the timer can open from that button (ADR 0012). Screen coordinates
 * because sheets are windows of their own: a tap in the capture sheet must count as well.
 */
internal class TapOrigin {
    var position by mutableStateOf<Offset?>(null)
    var atMillis = 0L

    /** Only a tap from the last second counts; a timer opened from a notification has no origin. */
    fun recent(now: Long = SystemClock.uptimeMillis()): Offset? = position.takeIf { now - atMillis < 1_000 }
}

/** The tap origin of the window being drawn; null where no screen tracks taps (previews, tests). */
internal val LocalTapOrigin = staticCompositionLocalOf<TapOrigin?> { null }

/** Records every press inside this element into [origin], before children handle it. */
internal fun Modifier.trackTaps(origin: TapOrigin?): Modifier = this.then(if (origin == null) Modifier else TrackTaps(origin))

// Not a data class: its generated copy() returns a Modifier, which crashes the Compose lint check.
private class TrackTaps(val origin: TapOrigin) : ModifierNodeElement<TrackTapsNode>() {
    override fun create() = TrackTapsNode(origin)
    override fun update(node: TrackTapsNode) {
        node.origin = origin
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "trackTaps"
    }
    override fun equals(other: Any?) = other is TrackTaps && other.origin === origin
    override fun hashCode() = System.identityHashCode(origin)
}

private class TrackTapsNode(var origin: TapOrigin) : Modifier.Node(), PointerInputModifierNode, LayoutAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial || pointerEvent.type != PointerEventType.Press) return
        val corner = coordinates?.takeIf { it.isAttached }?.positionOnScreen() ?: return
        origin.position = corner + pointerEvent.changes.first().position
        origin.atMillis = SystemClock.uptimeMillis()
    }

    override fun onCancelPointerInput() = Unit
}

/**
 * The timer as a full screen that grows out of the button that opened it (360ms) and shrinks back when
 * closed. The data and actions are unchanged: it is the same TimerViewModel the sheet used.
 */
@Composable
internal fun TimerHost(
    model: TimerViewModel,
    origin: TapOrigin,
    intentions: List<Intention>,
    itemFor: (Long) -> DailyItem?,
) {
    val timer by model.timer.collectAsStateWithLifecycle()
    val panel by model.panel.collectAsStateWithLifecycle()
    val status by model.status.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val failed by model.failed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val reading = rememberTimerReading(timer)
    var lastForegroundPrompt by rememberSaveable { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> TimerExpiry.appVisible = true
                Lifecycle.Event.ON_RESUME -> model.refreshAlarm()
                Lifecycle.Event.ON_STOP -> TimerExpiry.appVisible = false
                else -> Unit
            }
        }
        TimerExpiry.appVisible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            TimerExpiry.appVisible = false
        }
    }
    val id = timer?.id
    LaunchedEffect(id, reading?.expired) {
        if (id != null && reading?.expired == true && id != lastForegroundPrompt && TimerExpiry.appVisible) {
            lastForegroundPrompt = id
            if (panel == null) Toast.makeText(context, R.string.timer_expired, Toast.LENGTH_SHORT).show()
        }
    }

    // Keep the last panel while the screen shrinks away, then drop it.
    var shown by remember { mutableStateOf<TimerPanel?>(null) }
    var center by remember { mutableStateOf<Offset?>(null) }
    // Where this host sits on screen, to turn the on-screen tap into a point on the timer surface.
    var corner by remember { mutableStateOf(Offset.Zero) }
    Spacer(Modifier.onGloballyPositioned { corner = it.positionOnScreen() })
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(panel) {
        val opening = panel
        if (opening != null) {
            if (shown == null) {
                center = origin.recent()?.minus(corner)
                reveal.snapTo(0f)
            }
            shown = opening
            // The first frame builds the whole timer screen and can be slow; start the clock after it so the
            // circle grows on screen instead of being nearly done by the time it first shows.
            withFrameNanos { }
            reveal.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        } else if (shown != null) {
            reveal.animateTo(0f, tween(240, easing = FastOutSlowInEasing))
            shown = null
        }
    }
    val requested = shown ?: return
    BackHandler(enabled = panel != null) { model.close() }
    val colors = MaterialTheme.colorScheme
    val progress = reveal.value
    Surface(
        Modifier.fillMaxSize()
            .graphicsLayer {
                clip = true
                shape = RevealShape(center, progress)
                // Without a tap to grow from, the screen rises from the bottom edge instead.
                alpha = if (center == null) progress else 1f
            },
        // Surface blocks touches, so nothing underneath reacts while the timer is open.
        color = colors.background,
    ) {
        val running = status == TimerLoadStatus.READY && timer != null && reading != null
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        // A running timer spreads over the screen like the prototype: status on top, the ring in the middle and
        // the buttons at the bottom. It still scrolls when hints or a large font need more room.
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = if (running) Arrangement.SpaceBetween else Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (running) {
                    // Prototype: a small "計時中" label instead of a heading; it also announces pause and expiry.
                    Text(
                        stringResource(timerStatus(timer!!, reading!!)),
                        Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    Text(
                        stringResource(R.string.timer_heading),
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                // Kept although the prototype has none: the timer keeps running in the background with a banner.
                TextButton(onClick = model::close, enabled = !busy) {
                    Text(stringResource(if (timer == null) R.string.intention_cancel else R.string.timer_close))
                }
            }
            when (status) {
                TimerLoadStatus.LOADING -> TimerHint(R.string.timer_loading)
                TimerLoadStatus.FAILED -> {
                    TimerHint(R.string.timer_read_failed, error = true)
                    TextButton(onClick = model::retry) { Text(stringResource(R.string.intention_read_retry)) }
                }
                TimerLoadStatus.READY -> {
                    val active = timer
                    if (active == null) {
                        TimerSetup(requested.requested, intentions, busy, onStart = model::start)
                    } else if (reading != null) {
                        ActiveTimer(active, reading, busy, model, active.intentionId?.let(itemFor))
                    }
                }
            }
            if (failed) TimerHint(R.string.timer_operation_failed, error = true)
        }
        }
    }
}

/** A circle around the tap that grows until it covers the whole screen. */
private class RevealShape(private val center: Offset?, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (center == null || progress >= 1f) return Outline.Rectangle(Rect(Offset.Zero, size))
        val far = listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height))
            .maxOf { (it - center).getDistance() }
        return Outline.Generic(Path().apply { addOval(Rect(center, far * progress)) })
    }
}

@Composable
private fun TimerSetup(
    item: Intention?,
    intentions: List<Intention>,
    busy: Boolean,
    onStart: (Intention?, String, Long?) -> Unit,
) {
    var title by rememberSaveable(item?.id) { mutableStateOf("") }
    // Like 補登: pick which item the timer counts toward; only 一般活動 needs a name of its own.
    var chosenId by rememberSaveable(item?.id) { mutableStateOf(item?.id) }
    val chosen = chosenId?.let { id -> intentions.find { it.id == id } ?: item?.takeIf { it.id == id } }
    var countdown by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableStateOf("25") }
    val planned = minutes.trim().toIntOrNull()?.takeIf { it > 0 }?.toLong()?.times(60)
    val valid = (chosen != null || title.isNotBlank()) && (!countdown || planned != null)

    ActivityRelationPicker(intentions, chosen?.id, enabled = !busy) { chosenId = it?.id }
    if (chosen == null) {
        OrbitTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.timer_activity_title),
            singleLine = true,
            enabled = !busy,
        )
    }

    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TimerModeChoice(
            R.string.timer_stopwatch, !countdown, !busy, { countdown = false }, Modifier.weight(1f),
        )
        TimerModeChoice(
            R.string.timer_countdown, countdown, !busy, { countdown = true }, Modifier.weight(1f),
        )
    }

    if (countdown) {
        OrbitTextField(
            value = minutes,
            onValueChange = { minutes = it },
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.timer_countdown_minutes),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            isError = planned == null,
            supportingText = if (planned == null) stringResource(R.string.timer_invalid_minutes) else null,
            enabled = !busy,
        )
        TimerHint(R.string.timer_countdown_hint)
    }
    Button(
        onClick = { onStart(chosen, title, planned.takeIf { countdown }) },
        modifier = Modifier.fillMaxWidth(),
        enabled = valid && !busy,
    ) {
        Text(stringResource(R.string.timer_start))
    }
}

@Composable
private fun TimerModeChoice(label: Int, active: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.selectable(active, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        color = if (active) colors.primaryContainer else colors.surfaceVariant,
        contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
        shape = TimerShape,
    ) {
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun ActiveTimer(timer: TimerEntity, reading: TimerReading, busy: Boolean, model: TimerViewModel, item: DailyItem?) {
    var confirmDiscard by rememberSaveable(timer.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val elapsed = reading.elapsedMillis / 1_000
    val ring = timerRing(item, timer.plannedSeconds, elapsed)
    val expectation = when {
        timer.plannedSeconds != null -> stringResource(R.string.timer_ring_countdown, (timer.plannedSeconds / 60).toInt())
        item?.targetSeconds != null -> stringResource(R.string.timer_ring_duration,
            ((item.durationSeconds ?: 0L) + elapsed) / 60, item.targetSeconds / 60)
        ring != null -> item?.progressLabel
        else -> null
    }
    val planned = timer.plannedSeconds?.let { (it / 60).toInt() }
    val mode = when {
        planned == null -> stringResource(R.string.timer_mode_stopwatch)
        reading.expired -> stringResource(R.string.timer_mode_over, planned)
        else -> stringResource(R.string.timer_mode_countdown, planned)
    }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(timer.title, style = MaterialTheme.typography.titleLarge, color = colors.onSurface,
            textAlign = TextAlign.Center)
        Text(if (timer.intentionId == null) stringResource(R.string.timer_mode_general, mode) else mode,
            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        val ringDescription = expectation?.let { stringResource(R.string.timer_ring_description, it) }
        Box(
            Modifier.padding(vertical = 16.dp).size(232.dp).then(
                if (ringDescription != null) Modifier.semantics { contentDescription = ringDescription } else Modifier,
            ),
            contentAlignment = Alignment.Center,
        ) {
            // The ring moves once a second with the clock: it is the expectation, not decoration.
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 4.dp.toPx()
                val inset = stroke / 2
                val arc = Size(size.width - stroke, size.height - stroke)
                drawArc(colors.outlineVariant, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
                if (ring != null && ring > 0f) {
                    drawArc(colors.primary, -90f, 360f * ring, false, Offset(inset, inset), arc,
                        style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    (if (reading.expired && timer.plannedSeconds != null) "+" else "") + timerClockText(reading),
                    color = colors.onSurface,
                    style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                )
                Text(expectation ?: stringResource(R.string.timer_ring_none),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        TimerHint(when {
            reading.needsRecovery -> R.string.timer_recover_hint
            reading.interrupted -> R.string.timer_uncertain_hint
            reading.expired && reading.running -> R.string.timer_expired_hint
            else -> R.string.timer_stop_hint
        }, center = true)
        if (timer.plannedSeconds != null) {
            Text(
                stringResource(R.string.timer_elapsed, formatTimer(elapsed)),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (timer.plannedSeconds != null && reading.running && !reading.expired) CountdownNotifications(model)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OrbitOutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = { if (reading.running) model.pause(timer.id) else model.resume(timer.id) },
                enabled = !busy,
            ) {
                OrbitIcon(if (reading.running) Symbol.PAUSE else Symbol.PLAY, size = 16)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (reading.running) R.string.timer_pause else R.string.timer_resume))
            }
            Button(
                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                onClick = { model.stop(timer.id) },
                enabled = !busy,
            ) {
                Text(stringResource(if (reading.needsRecovery) R.string.timer_save_confirmed else R.string.timer_stop_save))
            }
        }
        TextButton(onClick = { confirmDiscard = true }, enabled = !busy, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.timer_discard))
        }
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.timer_discard_title)) },
            text = { Text(stringResource(R.string.timer_discard_description)) },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) {
                    Text(stringResource(R.string.intention_cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    model.discard(timer.id)
                }) {
                    Text(stringResource(R.string.timer_discard))
                }
            },
        )
    }
}

@Composable
private fun CountdownNotifications(model: TimerViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val expiry = remember(context) { TimerExpiry(context, AndroidTimerClock(context)) }
    var permissionNeeded by remember { mutableStateOf(expiry.permissionNeeded()) }
    var available by remember { mutableStateOf(false) }
    fun readAccess() {
        permissionNeeded = expiry.permissionNeeded()
        available = expiry.notificationEnabled()
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        readAccess()
        model.refreshAlarm()
    }
    DisposableEffect(lifecycle, expiry) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) readAccess()
        }
        lifecycle.addObserver(observer)
        readAccess()
        onDispose { lifecycle.removeObserver(observer) }
    }
    TimerHint(if (available) R.string.timer_notifications_enabled else R.string.timer_notifications_disabled)
    if (!available) {
        TextButton(onClick = {
            if (permissionNeeded && android.os.Build.VERSION.SDK_INT >= 33) {
                askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }) {
            Text(stringResource(R.string.timer_enable_notifications))
        }
    }
}

@Composable
private fun TimerHint(resource: Int, error: Boolean = false, center: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(resource),
        textAlign = if (center) TextAlign.Center else null,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) colors.error else colors.onSurfaceVariant,
        modifier = if (error) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
    )
}

@Composable
private fun rememberTimerReading(timer: TimerEntity?): TimerReading? {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clock = remember(context) { AndroidTimerClock(context) }
    val reading by produceState(timer?.reading(clock.sample()), timer, lifecycle) {
        if (timer == null) {
            value = null
            return@produceState
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val snapshot = timer.reading(clock.sample())
                value = snapshot
                if (!snapshot.running) break
                delay(1_000 - snapshot.elapsedMillis % 1_000)
            }
        }
    }
    return reading
}

private fun timerClockText(reading: TimerReading): String {
    val remaining = reading.remainingMillis
    val seconds = if (remaining == null) {
        reading.elapsedMillis / 1_000
    } else {
        remaining / 1_000 + if (remaining % 1_000 == 0L) 0 else 1
    }
    return formatTimer(seconds)
}

private fun timerStatus(timer: TimerEntity, reading: TimerReading): Int = when {
    reading.needsRecovery -> R.string.timer_needs_recovery
    !reading.running -> R.string.timer_paused
    reading.expired -> R.string.timer_expired
    timer.plannedSeconds == null -> R.string.timer_running
    else -> R.string.timer_counting_down
}

private fun formatTimer(seconds: Long): String {
    val hours = seconds / 3_600
    val minutes = (seconds % 3_600) / 60
    val rest = seconds % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, rest)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, rest)
    }
}
