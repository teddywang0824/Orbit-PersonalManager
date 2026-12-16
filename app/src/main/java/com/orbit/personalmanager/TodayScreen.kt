package com.orbit.personalmanager

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.data.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val ShortDate = DateTimeFormatter.ofPattern("M 月 d 日", Locale.TAIWAN)
private val FullDate = DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日", Locale.TAIWAN)
private val MonthDay = DateTimeFormatter.ofPattern("M 月 d 日", Locale.TAIWAN)
private fun Intention.created(format: DateTimeFormatter) =
    Instant.ofEpochMilli(createdAtMillis).atZone(ZoneId.systemDefault()).format(format)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IntentionScreen(
    state: IntentionScreenState,
    today: TodayScreenState,
    detailId: Long?,
    widgetOpenCount: Int,
    manager: IntentionViewModel,
    page: OrbitPage,
    settings: Boolean,
    capture: Boolean,
    appearance: Appearance,
    logModel: ActivityLogViewModel,
    timer: TimerEntity?,
    onTimer: (Intention?) -> Unit,
    play: (Intention) -> Unit,
    playRecommendation: (Recommendation) -> Unit,
    onTab: (OrbitPage) -> Unit,
    onOpen: (Long?) -> Unit,
    onSettings: (Boolean) -> Unit,
    onCapture: (Boolean) -> Unit,
    onAppearance: (Appearance) -> Unit,
    dayStart: Int,
    onDayStart: (Int) -> Unit,
    reminderControls: @Composable () -> Unit,
) {
    val summaries by manager.summaries.collectAsStateWithLifecycle()
    val holder = rememberSaveableStateHolder()
    val snack = remember { SnackbarHostState() }
    val created = stringResource(R.string.capture_done)
    val view = stringResource(R.string.view_item)
    val colors = MaterialTheme.colorScheme
    val dailyIds = remember(today.days, today.readFailed) {
        today.days?.takeUnless { today.readFailed }?.map { it.intention.id }?.toSet()
    }
    val changeMembership: (Long, Boolean) -> Unit = { id, include ->
        manager.setTodayMembership(today.date, id, include)
    }
    val change = state.management
    val all = state.intentions.orEmpty()
    val showDock = !settings && detailId == null && !WindowInsets.isImeVisible
    // Shared by the pages and the dock, so the dock indicator moves with the finger instead of after the
    // swipe settles. Kept here so returning from a detail or Settings finds the pager where it was.
    val mainPager = rememberPagerState(initialPage = page.ordinal) { OrbitPage.entries.size }
    LaunchedEffect(state.createdId) {
        val id = state.createdId ?: return@LaunchedEffect
        onCapture(false)
        if (snack.showSnackbar(created, view, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) {
            onOpen(id)
        }
        manager.clearCaptureResult()
    }
    val checked by manager.quickCompleted.collectAsStateWithLifecycle()
    val oneOffIds by manager.oneOffIds.collectAsStateWithLifecycle()
    val importance by manager.importanceById.collectAsStateWithLifecycle()
    val checkedText = checked?.let { stringResource(R.string.checked_off, it.title) }
    val undo = stringResource(R.string.undo)
    LaunchedEffect(checked) {
        val item = checked ?: return@LaunchedEffect
        val result = snack.showSnackbar(checkedText!!, undo, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) manager.undoQuickComplete(item) else manager.clearQuickCompleted()
    }
    val edited by logModel.undo.collectAsStateWithLifecycle()
    val editedText = stringResource(R.string.tree_saved)
    LaunchedEffect(edited) {
        if (edited == null) return@LaunchedEffect
        val result = snack.showSnackbar(editedText, undo, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) logModel.undoInlineEdit() else logModel.clearUndo()
    }
    // Settings sub-pages: null is the main list. Back returns one level at a time.
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(settings) { if (!settings) settingsPage = null }
    BackHandler(settings && settingsPage != null && detailId == null) { settingsPage = null }
    val dataMessage by manager.dataMessage.collectAsStateWithLifecycle()
    val dataText = dataMessage?.let { stringResource(it) }
    LaunchedEffect(dataMessage) {
        if (dataText == null) return@LaunchedEffect
        snack.showSnackbar(dataText, duration = SnackbarDuration.Short)
        manager.clearDataMessage()
    }
    val cleaned by manager.cleanupCount.collectAsStateWithLifecycle()
    val cleanedText = cleaned?.let { stringResource(R.string.cleanup_done, it) }
    LaunchedEffect(cleaned) {
        if (cleanedText == null) return@LaunchedEffect
        snack.showSnackbar(cleanedText, duration = SnackbarDuration.Short)
        manager.clearCleanupCount()
    }
    LaunchedEffect(widgetOpenCount, page, detailId, settings) {
        snack.currentSnackbarData?.dismiss()
    }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.safeDrawingPadding()) {
            if (timer != null) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                TimerBanner(timer) { onTimer(null) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // Detail comes first so an item opened from the ended page returns there on back.
                val stack = when {
                    detailId != null -> StackPage(3, detailId)
                    settings && settingsPage != null -> StackPage(2, settingsPage)
                    settings -> StackPage(1)
                    else -> StackPage(0)
                }
                // Each branch reads the page it was given, not the current state, so a page sliding out keeps
                // what it showed instead of jumping to the page that replaces it (ADR 0016).
                AnimatedContent(stack, Modifier.fillMaxSize(), transitionSpec = { stackTransition() }, label = "page") { shown ->
                when {
                    shown.depth == 3 -> key(shown.key) {
                        val id = shown.key as Long
                        DetailPage(state, today, id, manager, logModel, onTimer, play, onOpen, changeMembership, summaries,
                            timing = timer?.intentionId == id)
                    }
                    shown.key == SETTINGS_REMINDERS ->
                        ReminderSettingsPage({ settingsPage = null }, reminderControls)
                    shown.key == SETTINGS_ENDED -> EndedIntentions(all, summaries.orEmpty(), oneOffIds,
                        state.sessions.mapNotNull { it.intentionId }.toSet()
                            .takeIf { state.activitiesLoaded && !state.activitiesFailed },
                        change.busy, { settingsPage = null }, onOpen, manager::openPolicies, manager::deleteFinished)
                    shown.key == SETTINGS_TAGS -> TagsPage(all, manager) { settingsPage = null }
                    shown.depth == 1 -> SettingsPage(appearance, onAppearance, dayStart, onDayStart, { onSettings(false) },
                        all.count { it.status.ended }, { settingsPage = SETTINGS_ENDED },
                        tagCount = allTags(LocalContext.current, all).size, openTags = { settingsPage = SETTINGS_TAGS },
                        activityCount = state.sessions.size, itemCount = all.size, timerRunning = timer != null,
                        clear = manager::clearData, afterRestore = manager::refreshSummaries) { settingsPage = SETTINGS_REMINDERS }
                    // The four main pages turn by swiping as well as from the dock (ADR 0012).
                    else -> MainPages(mainPager, page, onTab) { current -> holder.SaveableStateProvider(current.name) {
                        when (current) {
                            OrbitPage.TODAY -> TodayPage(state, today, manager, logModel, onTimer, play, playRecommendation, onOpen, changeMembership,
                                { onSettings(true) }, { onTab(OrbitPage.INTENTIONS) }, { onTab(OrbitPage.ACTIVITY) })
                            OrbitPage.INTENTIONS -> when {
                                state.readFailed -> ReadError(R.string.intention_read_failed, manager::retryRead)
                                state.intentions == null -> SecondaryText(R.string.intention_loading)
                                else -> Column {
                                    if (summaries == null) ReadError(R.string.summary_error, manager::refreshSummaries)
                                    if (state.activitiesFailed) ReadError(R.string.activity_read_error, manager::observeActivities)
                                    IntentionsList(all, summaries.orEmpty(), dailyIds, onOpen, manager::openPolicies,
                                        oneOffIds, manager::quickComplete, change.busy,
                                        onAdd = { changeMembership(it, true) },
                                        onPlay = play,
                                        onLog = { logModel.log(it, today.date) },
                                        today = today.date,
                                        importance = importance)
                                }
                            }
                            OrbitPage.ACTIVITY -> when {
                                state.activitiesFailed -> Column { ReadError(R.string.activity_read_error, manager::observeActivities) }
                                !state.activitiesLoaded -> SecondaryText(R.string.intention_loading)
                                else -> ActivityScreen(state.sessions, today.date, { logModel.log(null, it) },
                                    logModel::edit)
                            }
                            OrbitPage.INSIGHTS -> when {
                                state.readFailed -> Column { ReadError(R.string.intention_read_failed, manager::retryRead) }
                                state.activitiesFailed -> Column { ReadError(R.string.activity_read_error, manager::observeActivities) }
                                today.readFailed -> Column { ReadError(R.string.today_read_failed, manager::refreshToday) }
                                !state.activitiesLoaded || state.intentions == null || today.days == null ->
                                    SecondaryText(R.string.intention_loading)
                                else -> {
                                    val history = observeRows(manager.snapshots)
                                    when {
                                        history.failed -> Column { ReadError(R.string.insights_error, history.retry) }
                                        history.rows == null -> SecondaryText(R.string.intention_loading)
                                        else -> InsightsScreen(state.sessions, all, history.rows, today.date, onOpen)
                                    }
                                }
                            }
                        }
                    } }
                }
                }
                // The dock belongs to the main pages: it slides away under a page that covers them and back up after.
                androidx.compose.animation.AnimatedVisibility(showDock, Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(tween(PAGE_SLIDE_MS, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(240)),
                    exit = slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(120)),
                ) {
                  Box(Modifier.fillMaxWidth()) {
                    // Fade scrolling content into the floating dock, keeping the last row reachable.
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(98.dp)
                        .background(Brush.verticalGradient(
                            0f to colors.background.copy(alpha = 0f),
                            .55f to colors.background,
                        )))
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 16.dp)) {
                        OrbitDock(page, onTab, position = { mainPager.currentPage + mainPager.currentPageOffsetFraction }) {
                            manager.clearCaptureResult()
                            onCapture(true)
                        }
                    }
                  }
                }
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = if (showDock) 84.dp else 8.dp))
            }
        }
    }
    if (page == OrbitPage.INTENTIONS && detailId == null) {
        val error = today.message ?: when {
            change.failed && change.policy == null -> R.string.management_failed
            today.readFailed -> R.string.today_read_failed
            else -> null
        }
        val errorText = error?.let { stringResource(it) }
        LaunchedEffect(errorText) { if (errorText != null) snack.showSnackbar(errorText) }
    }
    when {
        capture -> {
            val close = {
                if (!state.saving) {
                    manager.changeTitle("")
                    onCapture(false)
                }
            }
            // Start first, sort later: both shortcuts record a general activity (ACT-04).
            CaptureSheet(state, manager, close,
                startTimer = { close(); onTimer(null) },
                logActivity = { close(); logModel.log(null, today.date) })
        }
        state.edit != null && state.edit.id == detailId ->
            TitleEditSheet(state.edit, manager::editTitle, manager::saveEdit)
        change.policy != null ->
            PolicyEditor(change.policy, change.todayPolicy, all.find { it.id == change.policy.intentionId }?.title,
                today.date, today.days.orEmpty().any { it.intention.id == change.policy.intentionId },
                change.busy, change.failed, manager::savePolicies, manager::dismissManagement,
                deadline = Deadline.parse(all.find { it.id == change.policy.intentionId }?.deadlineDate))
        change.details && change.id == detailId -> all.find { it.id == detailId }?.let { item ->
            DetailsEditor(item, all, change.busy, change.failed,
                { text, tags, related, deadline -> manager.saveDetails(item.id, text, tags, related, deadline) },
                manager::dismissManagement)
        }
    }
}

@Composable
private fun TodayPage(
    state: IntentionScreenState,
    today: TodayScreenState,
    manager: IntentionViewModel,
    logModel: ActivityLogViewModel,
    onTimer: (Intention?) -> Unit,
    play: (Intention) -> Unit,
    playRecommendation: (Recommendation) -> Unit,
    open: (Long) -> Unit,
    membership: (Long, Boolean) -> Unit,
    settings: () -> Unit,
    browse: () -> Unit,
    openActivity: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val daily = today.days.orEmpty()
    val (pending, history) = daily.partition { it.pending }
    var showAll by rememberSaveable(today.date) { mutableStateOf(false) }
    var expanded by rememberSaveable(today.date) { mutableStateOf(false) }
    val suggestions = rememberSuggestions(state, today, manager)
    val oneOffIds by manager.oneOffIds.collectAsStateWithLifecycle()
    val recent = remember(state.intentions, daily) {
        val ids = daily.map { it.intention.id }.toSet()
        state.intentions.orEmpty().asSequence()
            .filter { it.status == IntentionStatus.ACTIVE && it.id !in ids }.take(3).toList()
    }
    // Rows the user saw waiting today; when one of them becomes done, its row strikes through and the
    // done group opens so the user sees where it went (ADR 0012 motion).
    val seenOpen = remember(today.date) { mutableSetOf<Long>() }
    var justDone by remember(today.date) { mutableStateOf(emptySet<Long>()) }
    LaunchedEffect(pending, history) {
        val moved = history.map { it.intention.id }.filter { it in seenOpen && it !in justDone }
        val struck = history.filter { it.intention.id in moved && it.disposition != Disposition.SKIPPED }
        if (struck.isNotEmpty()) expanded = true
        justDone += moved
        seenOpen += pending.map { it.intention.id }
    }
    val activity = remember(state.sessions, today.date, DayStart.minutes) {
        today.date?.let { dayActivity(it, state.sessions, java.time.ZoneId.systemDefault()) }
    }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = System.currentTimeMillis()
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PagePadding) {
        item(key = "today-header") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(today.date?.format(HeaderWeekday).orEmpty(), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium)
                    Text(today.date?.format(HeaderMonthDay).orEmpty(), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
                IconControl(Symbol.SETTINGS, R.string.settings_title, action = settings)
            }
            if (activity != null && state.activitiesLoaded && !state.activitiesFailed) {
                Text(todaySummary(activity), Modifier.padding(top = 16.dp), style = MaterialTheme.typography.bodyLarge)
                val description = dayTrackDescription(activity)
                val openLabel = stringResource(R.string.today_track_open)
                Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = openLabel, onClick = openActivity).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayTrack(activity.dayStart, activity.dayEnd,
                        activity.spans.map { TrackMark(it.start, it.end, it.title) },
                        now.takeIf { it in activity.dayStart until activity.dayEnd }, description = description)
                    DayTrackAxis(DayStart.minutes)
                }
            }
            SectionHeader(stringResource(R.string.today_wanted), Modifier.padding(bottom = 4.dp),
                note = if (pending.isNotEmpty()) stringResource(R.string.today_swipe_hint) else null, divider = false)
            TodayMessage(today, manager::refreshToday)
            when {
                today.readFailed -> Unit
                today.days == null -> SecondaryText(R.string.intention_loading)
                pending.isEmpty() -> Column(Modifier.padding(vertical = 12.dp)) {
                    SecondaryText(if (daily.isEmpty()) R.string.today_screen_empty else R.string.today_nothing_left)
                    TextButton(onClick = browse, contentPadding = PaddingValues(0.dp)) {
                        Text(stringResource(R.string.today_pick))
                    }
                }
            }
        }
        if (!today.readFailed) {
            val shown = if (showAll) pending else pending.take(5)
            itemsIndexed(shown, key = { _, it -> "today-${today.date}-${it.intention.id}" }) { index, item ->
                val oneOff = canCheckOff(item.intention, oneOffIds)
                Column(Modifier.animateItem().blockSegment(index == 0, index == shown.lastIndex, colors)) {
                    DailyRow(item, today, manager, logModel, onTimer, play, { open(item.intention.id) },
                        if (oneOff) {{ manager.quickComplete(item.intention) }} else null)
                }
            }
            if (pending.size > 5) item(key = "today-more") {
                TextButton(onClick = { showAll = !showAll }, modifier = Modifier.animateItem()) {
                    Text(if (showAll) stringResource(R.string.today_less)
                        else stringResource(R.string.today_more, pending.size - 5))
                }
            }
            if (history.isNotEmpty()) {
                item(key = "today-done-toggle") {
                    val turn by animateFloatAsState(if (expanded) 180f else 0f, tween(240), label = "chevron")
                    // The toggle heads its own block; opened, the reached and skipped rows join it.
                    Row(Modifier.fillMaxWidth().animateItem().padding(top = 16.dp)
                        .blockSegment(first = true, last = !expanded, colors).heightIn(min = 48.dp)
                        .clickable(onClickLabel = stringResource(if (expanded) R.string.today_done_hide else R.string.today_done_show)) {
                            expanded = !expanded
                        }.padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.today_done_title, history.size), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        Box(Modifier.graphicsLayer { rotationZ = turn + 90f }) {
                            OrbitIcon(Symbol.NEXT, colors.onSurfaceVariant, 20)
                        }
                    }
                }
                if (expanded) itemsIndexed(history, key = { _, it -> "history-${today.date}-${it.intention.id}" }) { index, item ->
                    Column(Modifier.animateItem().blockSegment(first = false, last = index == history.lastIndex, colors)) {
                        DoneRow(item, today, manager, animateStrike = item.intention.id in justDone) {
                            open(item.intention.id)
                        }
                    }
                }
            }
        }
        if (!today.readFailed && !state.readFailed && !state.activitiesFailed && today.days != null) {
            suggestionsSection(suggestions, today, manager, logModel, playRecommendation, open)
        }
        if (state.activitiesFailed) item { ReadError(R.string.activity_read_error, manager::observeActivities) }
        if (state.readFailed) item { ReadError(R.string.intention_read_failed, manager::retryRead) }
        if (!state.readFailed && !today.readFailed && today.days != null && recent.isNotEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    SectionHeader(stringResource(R.string.recent_title), divider = false)
                    TextButton(onClick = browse, Modifier.align(Alignment.BottomEnd).padding(bottom = 2.dp)) {
                        Text(stringResource(R.string.see_all))
                    }
                }
            }
            itemsIndexed(recent, key = { _, it -> "recent-${it.id}" }) { index, item ->
                Box(Modifier.blockSegment(index == 0, index == recent.lastIndex, colors)) {
                    RecentRow(item, today.writing, { open(item.id) }, { membership(item.id, true) })
                }
            }
        }
    }
}

private val HeaderWeekday = DateTimeFormatter.ofPattern("EEE", Locale.TAIWAN)
private val HeaderMonthDay = DateTimeFormatter.ofPattern("M 月 d 日", Locale.TAIWAN)

/** Minutes precision for summaries (SPEC §5.5). */
@Composable
internal fun summaryDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    return when {
        seconds in 1 until 60 -> stringResource(R.string.duration_under_minute)
        hours > 0 && minutes > 0 -> stringResource(R.string.duration_hours_minutes, hours, minutes)
        hours > 0 -> stringResource(R.string.duration_hours, hours)
        else -> stringResource(R.string.duration_minutes, minutes)
    }
}

/** The header sentence states facts only; numbers use the serif summary style. */
@Composable
private fun todaySummary(activity: DayActivity): AnnotatedString {
    val text = when {
        activity.knownSeconds > 0 && activity.unknownCount > 0 ->
            stringResource(R.string.today_summary_mixed, summaryDuration(activity.knownSeconds), activity.unknownCount)
        activity.knownSeconds > 0 -> stringResource(R.string.today_summary_known, summaryDuration(activity.knownSeconds))
        activity.unknownCount > 0 -> stringResource(R.string.today_summary_unknown, activity.unknownCount)
        else -> stringResource(R.string.today_summary_empty)
    }
    val number = MaterialTheme.typography.headlineSmall.toSpanStyle()
    return buildAnnotatedString {
        append(text)
        Regex("\\d+").findAll(text).forEach { addStyle(number, it.range.first, it.range.last + 1) }
    }
}

@Composable
internal fun dayTrackDescription(activity: DayActivity): String {
    if (activity.spans.isEmpty()) return stringResource(R.string.today_track_empty)
    val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(java.time.ZoneId.systemDefault())
    val unknown = stringResource(R.string.activity_unknown_duration)
    val parts = activity.spans.map { span ->
        val length = span.end?.let { summaryDuration((it - span.start) / 1000) } ?: unknown
        "${clock.format(java.time.Instant.ofEpochMilli(span.start))} ${span.title} $length"
    }
    return stringResource(R.string.today_track_description, parts.joinToString("、"))
}

private val PagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp)

@Composable
private fun RecentRow(item: Intention, busy: Boolean, open: () -> Unit, membership: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.today_add)
    val action = stringResource(R.string.today_membership_action, label, item.title)
    Row(Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            val subtitle = item.description.ifBlank { item.tags.joinToString(" · ") }
                .ifBlank { stringResource(R.string.short_created, item.created(ShortDate)) }
            Text(subtitle, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = membership, enabled = !busy, modifier = Modifier.size(48.dp).semantics { contentDescription = action }) {
            Box(Modifier.size(36.dp).background(colors.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center) { OrbitIcon(Symbol.PLUS, colors.onPrimaryContainer, 16) }
        }
    }
}

/** The item page's three parts; records and policies each get a page so the overview stays short. */
private enum class DetailTab { OVERVIEW, RECORDS, POLICIES }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailPage(
    state: IntentionScreenState,
    today: TodayScreenState,
    id: Long,
    manager: IntentionViewModel,
    logModel: ActivityLogViewModel,
    onTimer: (Intention?) -> Unit,
    play: (Intention) -> Unit,
    open: (Long?) -> Unit,
    membership: (Long, Boolean) -> Unit,
    summaries: Map<Long, IntentionSummary>?,
    timing: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val item = state.intentions?.find { it.id == id }
    val change = state.management
    var more by rememberSaveable { mutableStateOf(false) }
    var completing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val ended = item != null && (item.status == IntentionStatus.COMPLETED || item.status == IntentionStatus.ARCHIVED)
    val tabs = if (ended) listOf(DetailTab.OVERVIEW, DetailTab.RECORDS) else DetailTab.entries
    // Pages turn by swiping or by tapping a tab; the page in view is kept per item.
    val pager = key(id) { rememberPagerState { tabs.size } }
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    // The title moves into the top bar once the page heading has scrolled out from under it.
    var titleBottom by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val titleInBar by remember {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > titleBottom }
    }
    val scrolled by remember { derivedStateOf { list.canScrollBackward } }
    // Turning a page while the tabs are pinned keeps them pinned instead of jumping back to the heading.
    LaunchedEffect(pager.currentPage) { if (list.firstVisibleItemIndex >= 1) list.scrollToItem(1) }
    // Each page is at least as tall as the space under the pinned tabs, so a short page can still pin them.
    val viewport by remember { derivedStateOf { list.layoutInfo.viewportSize.height } }
    val pageMin = (with(LocalDensity.current) { viewport.toDp() } - 48.dp).coerceAtLeast(0.dp)
    val own = remember(state.sessions, id) { state.sessions.filter { it.intentionId == id } }
    Column(Modifier.fillMaxSize()) {
        // Prototype: back and ⋯ only. Policies, today's list and status changes live in the menu.
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.offset(x = (-12).dp)) { IconControl(Symbol.BACK, R.string.back, action = { open(null) }) }
            Box(Modifier.weight(1f)) {
                androidx.compose.animation.AnimatedVisibility(item != null && titleInBar,
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 }) {
                    Text(item?.title.orEmpty(), Modifier.offset(x = (-8).dp), style = MaterialTheme.typography.titleMedium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (item != null && !state.readFailed && !change.busy) {
                IconControl(Symbol.MORE, R.string.intention_more) { more = true }
            }
        }
        HorizontalDivider(color = if (scrolled) colors.outlineVariant else Color.Transparent)
        // No side padding on the list: pages slide in from the screen edge, and each item pads itself.
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
            val side = Modifier.padding(horizontal = 16.dp)
            when {
                state.readFailed -> item("error") { Box(side) { ReadError(R.string.intention_read_failed, manager::retryRead) } }
                state.intentions == null -> item("loading") { Box(side) { SecondaryText(R.string.intention_loading) } }
                item == null -> item("missing") { Box(side) { SecondaryText(R.string.intention_unavailable) } }
                else -> {
                    val day = today.days?.find { it.intention.id == id }
                    val summary = summaries?.get(id)
                    item("head") {
                        Column(side.padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(item.title, Modifier.semantics { heading() }
                                    .onPlaced { titleBottom = it.boundsInParent().bottom.toInt() },
                                    style = MaterialTheme.typography.titleLarge)
                                val created = stringResource(R.string.created_date, item.created(MonthDay))
                                // Items edited before database v8, or never edited, have no time and show nothing.
                                val modified = item.updatedAtMillis?.let { millis ->
                                    stringResource(R.string.modified_date,
                                        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(MonthDay))
                                }
                                val schedule = summary?.schedule?.let { stringResource(R.string.policy_sum_schedule_days, it) }
                                Text(listOfNotNull(statusLabel(item.status).takeIf { item.status != IntentionStatus.ACTIVE },
                                    schedule, created, modified).joinToString(" · "),
                                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                                if (item.tags.isNotEmpty()) Text(item.tags.joinToString("   ") { "#$it" }, color = colors.primary)
                                // A plain fact, the same color as the other details: a passed date is not a warning.
                                Deadline.parse(item.deadlineDate)?.let { deadline ->
                                    Text(Deadline.label(deadline, today.date), style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSurfaceVariant)
                                }
                                if (item.description.isNotBlank()) Text(item.description, Modifier.padding(top = 4.dp),
                                    style = MaterialTheme.typography.bodyLarge)
                            }
                            if (summaries == null) ReadError(R.string.summary_error, manager::refreshSummaries)
                            if (ended) CompletionPanel(item)
                        }
                    }
                    stickyHeader("tabs") {
                        Surface(color = colors.background) {
                            SegmentedChoice(tabs, tabs.getOrElse(pager.currentPage) { DetailTab.OVERVIEW }, { option ->
                                when (option) {
                                    DetailTab.OVERVIEW -> stringResource(R.string.detail_tab_overview)
                                    DetailTab.RECORDS -> stringResource(R.string.detail_tab_records)
                                    DetailTab.POLICIES -> stringResource(R.string.detail_tab_policies)
                                }
                            }, { option -> scope.launch { pager.animateScrollToPage(tabs.indexOf(option)) } },
                                modifier = side, position = { pager.currentPage + pager.currentPageOffsetFraction })
                        }
                    }
                    item("pages") {
                        HorizontalPager(pager, Modifier.fillMaxWidth().heightIn(min = pageMin),
                            verticalAlignment = Alignment.Top, key = { tabs[it].name }) { page ->
                            Column(side.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                when (tabs[page]) {
                                    DetailTab.OVERVIEW -> {
                                        // Each part sits on its own block, so the page reads as a few groups, not a run of lines.
                                        OrbitBlock {
                                            if (summary != null) TrackingOverview(summary, item.status, day)
                                            if (item.status == IntentionStatus.ACTIVE) {
                                                QuickActions(summary?.mode, { play(item) }, { logModel.log(item, today.date) })
                                            }
                                        }
                                        if (summary != null && state.activitiesLoaded && !state.activitiesFailed) {
                                            val latest = remember(own, today.date) {
                                                own.filter { java.time.LocalDate.parse(it.localDate) <= today.date }
                                                    .maxWithOrNull(compareBy(ActivitySession::occurredAtMillis, ActivitySession::createdAt, ActivitySession::id))
                                            }
                                            OrbitBlock { LastActivity(summary, latest?.durationSeconds, latest != null) }
                                        }
                                        val showDay = day != null && !today.readFailed
                                        val showReminder = item.status == IntentionStatus.ACTIVE && today.days != null && !today.readFailed
                                        if (showDay || showReminder) OrbitBlock(spacing = 0.dp) {
                                            if (showDay) key(today.date) { DailyRow(day!!, today, manager, logModel, onTimer, play) }
                                            if (showReminder) key(id, today.date) { ReminderDetail(id, today, day, manager, Deadline.parse(item.deadlineDate)) }
                                        }
                                        if (state.activitiesLoaded && !state.activitiesFailed && !ended) {
                                            val dots = remember(own, today.date) { recentDots(own, today.date ?: java.time.LocalDate.now()) }
                                            OrbitBlock { RecentDots(dots) }
                                        }
                                        DecisionHistory(id, today.date, manager)
                                        if (item.relatedIds.isNotEmpty()) OrbitBlock(spacing = 0.dp) {
                                            Text(stringResource(R.string.intention_details_related),
                                                style = MaterialTheme.typography.titleSmall)
                                            state.intentions.filter { it.id in item.relatedIds }.forEach { related ->
                                                Row(Modifier.fillMaxWidth().clickable { open(related.id) }.padding(vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically) {
                                                    Text("${related.title} · #${related.id}", Modifier.weight(1f))
                                                    OrbitIcon(Symbol.NEXT, colors.onSurfaceVariant, 16)
                                                }
                                            }
                                        }
                                    }
                                    DetailTab.RECORDS ->
                                        if (state.activitiesFailed) ReadError(R.string.activity_read_error, manager::observeActivities)
                                        else if (state.activitiesLoaded) ActivityTree(own, logModel)
                                        else SecondaryText(R.string.intention_loading)
                                    DetailTab.POLICIES -> PolicyLinks(id, top = 0.dp) { manager.openPolicies(id) }
                                }
                                if (change.failed && !change.details && change.policy == null) StatusMessage(R.string.management_failed)
                            }
                        }
                    }
                }
            }
            item("message") { Box(side) { TodayMessage(today, manager::refreshToday) } }
        }
    }
    if (item != null) {
        val day = today.days?.find { it.intention.id == id }
        val canChangeToday = item.status == IntentionStatus.ACTIVE && today.days != null && !today.readFailed &&
            !today.writing && (day == null || (!day.scheduled && day.pending))
        if (more) MoreActions(item, manager, { completing = true }, { deleting = true },
            policies = { manager.openPolicies(id) }.takeUnless { ended },
            timerOptions = { onTimer(item) }.takeIf { item.status == IntentionStatus.ACTIVE },
            todayChange = if (canChangeToday) (day == null) else null,
            changeToday = { membership(id, day == null) }) { more = false }
        if (deleting) DeleteSheet(item, own.takeIf { state.activitiesLoaded },
            timing, manager, { deleting = false }) { open(null) }
        if (completing) CompleteSheet(item, manager) { completing = false }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreActions(item: Intention, manager: IntentionViewModel, complete: () -> Unit, delete: () -> Unit,
    policies: (() -> Unit)?, timerOptions: (() -> Unit)?, todayChange: Boolean?, changeToday: () -> Unit,
    dismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium)
            SecondaryText(R.string.archive_hint)
            policies?.let { Action(R.string.manage_policy) { dismiss(); it() } }
            // Adding or removing by hand; a scheduled item is added by its policy, so it is not offered here.
            todayChange?.let { add -> Action(if (add) R.string.today_add else R.string.today_remove) { dismiss(); changeToday() } }
            timerOptions?.let { Action(R.string.timer_options) { dismiss(); it() } }
            Action(R.string.intention_edit_title) { dismiss(); manager.editTitle(TitleEdit(item.id, item.title)) }
            Action(R.string.edit_details) { dismiss(); manager.openDetailsEditor(item.id) }
            IntentionStatus.entries.filter { item.status.canTransitionTo(it) }.forEach { target ->
                val label = when (target) {
                    IntentionStatus.ACTIVE -> if (item.status == IntentionStatus.COMPLETED) R.string.reopen_item else R.string.resume_item
                    IntentionStatus.PAUSED -> R.string.pause_item
                    IntentionStatus.COMPLETED -> R.string.complete_item
                    IntentionStatus.ARCHIVED -> R.string.archive_item
                }
                Action(label) {
                    dismiss()
                    if (target == IntentionStatus.COMPLETED) complete() else manager.changeStatus(item, target)
                }
            }
            Surface(onClick = { dismiss(); delete() }, shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer) {
                Text(stringResource(R.string.delete_item), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompleteSheet(item: Intention, manager: IntentionViewModel, dismiss: () -> Unit) {
    var outcome by rememberSaveable(item.id) { mutableStateOf(item.outcome) }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.complete_title, item.title), style = MaterialTheme.typography.titleMedium)
            SecondaryText(R.string.complete_hint)
            OrbitTextField(outcome, { outcome = it }, modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.complete_outcome),
                placeholder = stringResource(R.string.complete_outcome_example), minLines = 2, maxLines = 6)
            Button(onClick = { dismiss(); manager.complete(item, outcome) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.complete_item))
            }
        }
    }
}

/**
 * INT-07 permanent delete. Shows what is at stake and offers archiving as the reversible alternative.
 * Kept activities become general activities under their recorded title.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeleteSheet(item: Intention, sessions: List<ActivitySession>?, timing: Boolean, manager: IntentionViewModel,
    dismiss: () -> Unit, deleted: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var keep by rememberSaveable(item.id) { mutableStateOf(true) }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.delete_title, item.title), style = MaterialTheme.typography.titleMedium)
            val impact = when {
                sessions == null -> stringResource(R.string.delete_records_unknown)
                sessions.isEmpty() -> stringResource(R.string.delete_no_records)
                else -> {
                    val known = sessions.mapNotNull { it.durationSeconds }
                    val total = if (known.isEmpty()) stringResource(R.string.activity_unknown_duration)
                        else activityDurationLabel(known.sum())
                    val unknown = sessions.size - known.size
                    stringResource(R.string.delete_records, sessions.size, total) +
                        if (unknown > 0 && known.isNotEmpty()) stringResource(R.string.delete_records_unknown_count, unknown) else ""
                }
            }
            Text(impact, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            if (!sessions.isNullOrEmpty()) {
                Column(Modifier.selectableGroup()) {
                    DeleteChoice(keep, R.string.delete_keep_activities, R.string.delete_keep_activities_hint) { keep = true }
                    DeleteChoice(!keep, R.string.delete_all_records, R.string.delete_all_records_hint) { keep = false }
                }
            }
            SecondaryText(R.string.delete_warning)
            // Checked here so the reason is visible; the DAO still refuses in case a timer starts meanwhile.
            if (timing) Text(stringResource(R.string.delete_timer_running), color = colors.error)
            Button(onClick = { dismiss(); manager.delete(item, keepActivities = sessions.isNullOrEmpty() || keep, deleted) },
                Modifier.fillMaxWidth(), enabled = !timing, colors = ButtonDefaults.buttonColors(containerColor = colors.error,
                    contentColor = colors.onError)) { Text(stringResource(R.string.delete_confirm)) }
            if (item.status.canTransitionTo(IntentionStatus.ARCHIVED)) {
                OrbitOutlinedButton(onClick = { dismiss(); manager.changeStatus(item, IntentionStatus.ARCHIVED) },
                    Modifier.fillMaxWidth()) { Text(stringResource(R.string.delete_archive_instead)) }
            }
        }
    }
}

@Composable
private fun DeleteChoice(selected: Boolean, label: Int, hint: Int, select: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .selectable(selected, role = Role.RadioButton, onClick = select).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(stringResource(label))
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Final state for completed or archived items: when it ended and what came of it. */
@Composable
private fun CompletionPanel(item: Intention) {
    val finished = item.completedAtMillis
    if (finished == null && item.outcome.isBlank()) return
    Panel {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SecondaryText(R.string.completion_heading)
            if (finished != null) Text(stringResource(R.string.completed_on,
                Instant.ofEpochMilli(finished).atZone(ZoneId.systemDefault()).format(FullDate)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(item.outcome.ifBlank { stringResource(R.string.completion_no_outcome) })
        }
    }
}

@Composable
private fun Action(label: Int, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(stringResource(label), Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp))
    }
}

@Composable
private fun SettingsPage(
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    dayStart: Int,
    onDayStart: (Int) -> Unit,
    back: () -> Unit,
    endedCount: Int,
    openEnded: () -> Unit,
    tagCount: Int,
    openTags: () -> Unit,
    activityCount: Int,
    itemCount: Int,
    timerRunning: Boolean,
    clear: (ClearScope) -> Unit,
    afterRestore: () -> Unit,
    openReminders: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    // Re-read on every visit so the summary reflects what was just saved on the sub-page.
    val reminder = remember { com.orbit.personalmanager.reminder.reminderSettings(context) }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SubPageTitle(stringResource(R.string.settings_title), back)
        // Each group is a heading on the page and one block of rows, so the parts read apart at a glance.
        SettingsGroup(stringResource(R.string.settings_manage)) {
            SettingsLink(stringResource(R.string.reminder_settings_title), reminderSummary(reminder), openReminders)
            SettingsRule()
            SettingsLink(stringResource(R.string.ended_title), stringResource(R.string.ended_entry, endedCount), openEnded)
            SettingsRule()
            SettingsLink(stringResource(R.string.tags_title), stringResource(R.string.tags_entry, tagCount), openTags)
        }
        SettingsGroup(stringResource(R.string.appearance_title)) {
            ThemeChoice(appearance, onAppearance)
        }
        SettingsGroup(stringResource(R.string.day_start_section)) { DayStartSetting(dayStart, onDayStart) }
        var clearing by rememberSaveable { mutableStateOf<ClearScope?>(null) }
        var dataSheet by rememberSaveable { mutableStateOf<DataSheet?>(null) }
        SettingsGroup(stringResource(R.string.data_title)) {
            Text(stringResource(R.string.data_note), Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            SettingsRule()
            DataLinks { dataSheet = it }
            SettingsRule()
            ClearDataRows(activityCount, itemCount) { clearing = it }
        }
        dataSheet?.let { sheet ->
            DataOptionsSheet(sheet, DataCounts(itemCount, activityCount, timerRunning), { dataSheet = null }) {
                // Settings kept outside the database came back with the backup: apply them like a user change.
                val theme = context.getSharedPreferences("appearance", android.content.Context.MODE_PRIVATE).getString("theme", null)
                onAppearance(Appearance.entries.find { it.name == theme } ?: Appearance.AUTO)
                com.orbit.personalmanager.data.DayStart.load(context)
                onDayStart(com.orbit.personalmanager.data.DayStart.minutes)
                afterRestore()
            }
        }
        SettingsGroup(stringResource(R.string.widget_title)) {
            WidgetPreview()
            Text(stringResource(R.string.widget_help), Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        clearing?.let { scope ->
            ClearSheet(scope, activityCount, itemCount, timerRunning, { clearing = null }) { clear(scope) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptureSheet(
    state: IntentionScreenState,
    manager: IntentionViewModel,
    dismiss: () -> Unit,
    startTimer: () -> Unit,
    logActivity: () -> Unit,
) {
    val busy by rememberUpdatedState(state.saving)
    val focus = remember { FocusRequester() }
    val canSave = !busy && state.title.isNotBlank()
    var oneOff by rememberSaveable { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true) { it != SheetValue.Hidden || !busy }
    val scope = rememberCoroutineScope()
    // The sheet slides away before the timer grows from the tapped button: the sheet's window sits above the
    // timer, so opening both at once hides the reveal behind the sheet fading out (ADR 0016).
    val focusManager = LocalFocusManager.current
    val startAfterSheet: () -> Unit = {
        // Releasing the name field closes the keyboard, which would otherwise stay over the timer.
        focusManager.clearFocus(force = true)
        scope.launch { sheet.hide() }.invokeOnCompletion { startTimer() }
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // The sheet is a window of its own; its taps tell the timer where to grow from.
        Column(Modifier.fillMaxWidth().trackTaps(LocalTapOrigin.current).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CaptureShortcut(Symbol.CLOCK, R.string.activity_start_timer, !busy, startAfterSheet, Modifier.weight(1f))
                CaptureShortcut(Symbol.LOG, R.string.log_general, !busy, logActivity, Modifier.weight(1f))
            }
            // Prototype: the two shortcuts, a rule, then capture; no extra line about general activities.
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Text(stringResource(R.string.capture_heading), style = MaterialTheme.typography.titleMedium)
            SecondaryText(R.string.capture_hint)
            OrbitTextField(
                value = state.title, onValueChange = manager::changeTitle, singleLine = true,
                fieldModifier = Modifier.focusRequester(focus),
                placeholder = stringResource(R.string.capture_placeholder),
                label = stringResource(R.string.capture_name),
                enabled = !busy,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canSave) manager.saveTitle(oneOff) }),
            )
            // Optional preset only; capture still needs nothing but a title (INT-01). A checkbox row like the
            // prototype, with the note that says it is optional.
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .toggleable(oneOff, enabled = !busy, role = Role.Checkbox) { oneOff = it }
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = oneOff, onCheckedChange = null, enabled = !busy,
                    modifier = Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.capture_one_off), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.capture_one_off_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (state.saveMessage == R.string.intention_save_failed) StatusMessage(state.saveMessage)
            Button(onClick = { manager.saveTitle(oneOff) }, modifier = Modifier.fillMaxWidth(), enabled = canSave) {
                Text(stringResource(if (busy) R.string.intention_saving else R.string.capture_submit))
            }
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TitleEditSheet(edit: TitleEdit, onEdit: (TitleEdit?) -> Unit, onSave: () -> Unit) {
    val canSave = !edit.saving && edit.draft.isNotBlank()
    val sheet = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !edit.saving },
    )
    ModalBottomSheet(
        onDismissRequest = { onEdit(null) },
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionHeading(R.string.intention_edit_title)
            OrbitTextField(
                value = edit.draft,
                onValueChange = { onEdit(edit.copy(draft = it, error = null)) },
                enabled = !edit.saving,
                singleLine = true,
                label = stringResource(R.string.intention_title),
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (canSave) onSave() }),
            )
            edit.error?.let { StatusMessage(it) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                TextButton(onClick = { onEdit(null) }, enabled = !edit.saving) {
                    Text(stringResource(R.string.intention_cancel))
                }
                Button(onClick = onSave, enabled = canSave) {
                    Text(stringResource(if (edit.saving) R.string.intention_saving else R.string.intention_save_changes))
                }
            }
        }
    }
}

@Composable
private fun SectionHeading(label: Int, modifier: Modifier = Modifier) {
    // Callers space their children by 12–16dp, so a 16dp top margin keeps the 32dp section rhythm of ADR 0012.
    SectionHeader(stringResource(label), modifier, top = 16.dp)
}

@Composable
private fun SecondaryText(label: Int) {
    Text(
        stringResource(label),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun StatusMessage(label: Int) {
    Text(stringResource(label), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun ReadError(label: Int, onRetry: () -> Unit) {
    StatusMessage(label)
    TextButton(onClick = onRetry) { Text(stringResource(R.string.intention_read_retry)) }
}

@Composable
private fun TodayMessage(today: TodayScreenState, onRetry: () -> Unit) {
    if (today.readFailed) ReadError(R.string.today_read_failed, onRetry)
    today.message?.let { StatusMessage(it) }
}

/** "每天開始於": lets a late night count as the same day. Only new records and today's view follow a change. */
@Composable
private fun DayStartSetting(minutes: Int, onChange: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { open = true }
        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.day_start_label))
            Text(stringResource(R.string.day_start_note), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        // The menu is anchored to the value so the choices open next to what they change.
        Box {
            Text(dayStartText(minutes), color = colors.primary, fontWeight = FontWeight.Medium)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            com.orbit.personalmanager.data.DayStart.choices.forEach { option ->
                    DropdownMenuItem(text = { Text(dayStartText(option)) }, onClick = {
                        open = false
                        if (option != minutes) onChange(option)
                    })
                }
            }
        }
    }
}

private fun dayStartText(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

@Composable
private fun CaptureShortcut(symbol: Symbol, label: Int, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    OrbitOutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)) {
        OrbitIcon(symbol, if (enabled) colors.primary else colors.onSurfaceVariant, 18)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(label))
    }
}

private const val SETTINGS_ENDED = "ended"
private const val SETTINGS_REMINDERS = "reminders"
private const val SETTINGS_TAGS = "tags"

/**
 * Today, Intentions, Activity and Insights side by side: a swipe turns to the next page and the dock
 * follows; a dock tap or a link from Today turns the pager. Each page keeps its own saved state.
 */
@Composable
private fun MainPages(
    pager: androidx.compose.foundation.pager.PagerState,
    page: OrbitPage,
    onTab: (OrbitPage) -> Unit,
    content: @Composable (OrbitPage) -> Unit,
) {
    val pages = OrbitPage.entries
    val shown by rememberUpdatedState(page)
    val select by rememberUpdatedState(onTab)
    LaunchedEffect(page) { if (pager.settledPage != page.ordinal) pager.animateScrollToPage(page.ordinal) }
    // Only a page the pager settled on counts, so passing over a page during an animation changes nothing.
    // Both values are read together: settledPage can change while the scroll is still winding down, and
    // checking the scroll state afterwards missed that page, leaving the dock on the old tab.
    LaunchedEffect(pager) {
        snapshotFlow { if (pager.isScrollInProgress) null else pager.settledPage }.collect {
            if (it != null && it != shown.ordinal) select(pages[it])
        }
    }
    // The neighbouring page is composed ahead of time, so a swipe does not build it in its first frames.
    HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { pages[it].name },
        verticalAlignment = Alignment.Top) {
        content(pages[it])
    }
}

/** A settings row that opens a sub-page: title, current value underneath, and a chevron. */
@Composable
private fun SettingsLink(title: String, value: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title)
            Text(value, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        OrbitIcon(Symbol.NEXT, colors.onSurfaceVariant, 16)
    }
}

@Composable
private fun reminderSummary(settings: com.orbit.personalmanager.reminder.ReminderSettings): String {
    val quiet = if (settings.quietStart != null && settings.quietEnd != null) {
        stringResource(R.string.reminder_summary_quiet, dayStartText(settings.quietStart), dayStartText(settings.quietEnd))
    } else stringResource(R.string.reminder_summary_quiet_off)
    val limit = if (settings.dailyLimit > 0) stringResource(R.string.reminder_summary_limit, settings.dailyLimit)
        else stringResource(R.string.reminder_summary_unlimited)
    return "$quiet · $limit"
}

/** Notification access, quiet hours, limits and the one-off test notification, kept off the main settings list. */
@Composable
private fun ReminderSettingsPage(back: () -> Unit, testControls: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SubPageTitle(stringResource(R.string.reminder_settings_title), back)
        com.orbit.personalmanager.reminder.ReminderSettingsPanel(showTitle = false)
        var showTest by rememberSaveable { mutableStateOf(false) }
        TextButton(onClick = { showTest = !showTest }) {
            Text(stringResource(if (showTest) R.string.reminder_test_hide else R.string.reminder_test_show))
        }
        if (showTest) Panel { testControls() }
    }
}
