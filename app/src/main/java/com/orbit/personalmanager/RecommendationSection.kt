package com.orbit.personalmanager

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

import androidx.compose.runtime.LaunchedEffect

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.orbit.personalmanager.data.Disposition
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal fun Recommendation.codes() = reasons.map { it.name }

internal data class ObservedRows<T>(val rows: List<T>?, val failed: Boolean, val retry: () -> Unit)

@Composable
internal fun <T> observeRows(source: Flow<List<T>>): ObservedRows<T> {
    var attempt by remember { mutableIntStateOf(0) }
    return key(source, attempt) {
        val retry = remember { { attempt += 1 } }
        val rows by remember {
            source.map { ObservedRows(it, false, retry) }
                .catch { emit(ObservedRows(null, true, retry)) }
        }.collectAsStateWithLifecycle(initialValue = ObservedRows<T>(null, false, retry))
        rows
    }
}

internal data class Suggestions(
    val rows: List<Recommendation>?,
    val retry: (() -> Unit)?,
    val sort: RecommendationSort,
    val minutes: Int?,
    val expanded: Boolean,
    val onSort: (RecommendationSort) -> Unit,
    val onMinutes: (Int?) -> Unit,
    val onExpand: () -> Unit,
)

@Composable
internal fun rememberSuggestions(
    screen: IntentionScreenState,
    today: TodayScreenState,
    manager: IntentionViewModel,
): Suggestions {
    val prefs = observeRows(manager.recommendationPolicies)
    // Waited for, so the list is not drawn once without the penalty and then reordered.
    val history by manager.exposureHistory.collectAsStateWithLifecycle(initialValue = null)
    var sort by rememberSaveable { mutableStateOf(RecommendationSort.SMART) }
    var minutes by rememberSaveable { mutableStateOf<Int?>(null) }
    var expanded by rememberSaveable(today.date) { mutableStateOf(false) }
    val items = screen.intentions
    val days = today.days
    val date = today.date
    val zone = ZoneId.systemDefault()
    val ready = screen.activitiesLoaded && !screen.activitiesFailed && !screen.readFailed && !today.readFailed
    val results by produceState<List<Recommendation>?>(
        null, items, days, screen.sessions, prefs.rows, date, zone, ready, sort, minutes, history,
    ) {
        val policies = prefs.rows
        val exposures = history
        if (!ready || items == null || days == null || policies == null || exposures == null) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val byId = policies.associateBy { it.intentionId }
            val candidates = items.map { item ->
                val policy = byId[item.id]
                RecommendationInput(
                    item, policy?.recommendationEnabled ?: true,
                    policy?.recommendationSnoozedThrough?.let { LocalDate.parse(it) },
                    importance = policy?.recommendationImportance,
                    deadline = Deadline.parse(item.deadlineDate),
                    shownOn = exposures.shownOn[item.id].orEmpty(),
                    lastFeedback = exposures.lastFeedback[item.id],
                )
            }
            recommend(
                date, zone, candidates, screen.sessions,
                days.map { it.intention.id }.toSet(),
                days.filter { it.disposition == Disposition.SKIPPED }.map { it.intention.id }.toSet(),
                sort, minutes,
            )
        }
    }
    return Suggestions(results, prefs.retry.takeIf { prefs.failed }, sort, minutes, expanded,
        { sort = it }, { minutes = it }, { expanded = !expanded })
}

internal fun LazyListScope.suggestionsSection(
    suggestions: Suggestions,
    today: TodayScreenState,
    manager: IntentionViewModel,
    logModel: ActivityLogViewModel,
    play: (Recommendation) -> Unit,
    open: (Long) -> Unit,
) {
    item(key = "suggestion-options") {
        SuggestionOptions(suggestions)
        when {
            suggestions.retry != null -> ReadError(R.string.recommendations_error, suggestions.retry)
            suggestions.rows == null -> Text("正在整理推薦…")
            suggestions.rows.isEmpty() -> Text(
                if (suggestions.minutes == null) "目前沒有其他推薦事項" else "這段時間內沒有符合的事項，試試其他時長。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val rows = suggestions.rows ?: return
    val shownRows = if (suggestions.expanded) rows else rows.take(5)
    itemsIndexed(shownRows, key = { _, it -> "suggest-${it.intention.id}" }) { index, row ->
        Box(Modifier.animateItem().trackExposure(row.intention.id, today.date, manager::recordExposure).blockSegment(index == 0, index == shownRows.lastIndex, MaterialTheme.colorScheme)) { SuggestionRow(row, today.date, today.writing, suggestions.minutes != null,
            review = { manager.review(row); open(row.intention.id) },
            play = { play(row) },
            log = { logModel.log(row.intention, today.date, row.codes()) },
            add = { manager.addRecommendation(today.date, row) },
            snooze = { manager.snoozeRecommendation(today.date, row, it) },
            policy = { manager.openPolicies(row.intention.id) },
        ) }
    }
    if (rows.size > 5) item(key = "suggest-more") {
        TextButton(onClick = suggestions.onExpand, modifier = Modifier.fillMaxWidth()) {
            Text(if (suggestions.expanded) "收合推薦" else "查看全部推薦（${rows.size}）")
        }
    }
}

/**
 * Prototype: a plain "可以回來看看" heading. Sorting and the time filter (REC-02) sit behind a view icon on the
 * heading; the note names the order only when it is not the default.
 */
@Composable
private fun SuggestionOptions(options: Suggestions) {
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val custom = listOfNotNull(
        "最久未活動".takeIf { options.sort != RecommendationSort.SMART },
        options.minutes?.let { "我有 $it 分鐘" },
    ).joinToString(" · ").ifEmpty { null }
    SectionHeader("可以回來看看", Modifier.padding(bottom = 4.dp), note = custom, divider = false, trailing = {
        Box {
            IconControl(Symbol.VIEW, R.string.recommendation_options) { menu = true }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                RecommendationSort.entries.forEach { order ->
                    val name = if (order == RecommendationSort.SMART) "智慧排序" else "最久未活動"
                    DropdownMenuItem(text = { Text(name) }, onClick = { options.onSort(order); menu = false },
                        trailingIcon = if (order == options.sort) { { OrbitIcon(Symbol.CHECK, colors.primary, 18) } } else null)
                }
                HorizontalDivider()
                listOf(null, 15, 30, 60).forEach { minutes ->
                    DropdownMenuItem(text = { Text(minutes?.let { "我有 $it 分鐘" } ?: "不限時間") },
                        onClick = { options.onMinutes(minutes); menu = false },
                        trailingIcon = if (minutes == options.minutes) { { OrbitIcon(Symbol.CHECK, colors.primary, 18) } } else null)
                }
            }
        }
    })
    if (options.minutes != null) {
        Text("依已記錄時長的中位數篩選，也保留時長未知的事項。", Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun SuggestionRow(
    row: Recommendation, today: java.time.LocalDate, busy: Boolean, showDuration: Boolean, review: () -> Unit,
    play: () -> Unit, log: () -> Unit, add: () -> Unit, snooze: (Long) -> Unit, policy: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val title = row.intention.title
    var menu by remember { mutableStateOf(false) }
    val age = row.daysSinceReference
    val latest = row.latestActivity
    // Prototype `recs`: the second line says how recent, the third why it is suggested (REC-01, REC-06).
    val recency = when {
        row.lastActivityDate == null -> "尚無活動紀錄"
        age == 0L -> "最近活動 今天"
        age == 1L -> "最近活動 昨天"
        else -> "最近活動 $age 天前"
    }
    val note = latest?.let { record ->
        listOfNotNull(record.progress?.let { "$it${record.unit.orEmpty()}" }, record.note.takeIf { it.isNotBlank() })
            .joinToString(" · ").ifEmpty { durationText(record.durationSeconds) }
    }
    // A list row like Today's: one main action (start), everything else in ⋯ (ADR 0012).
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "檢視事項", onClick = review).heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(recency, note.takeIf { row.lastActivityDate != null }).joinToString(" · "),
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            // States only what the records show: no record or no recent record, never that the user forgot.
            val reason = when {
                row.lastActivityDate == null -> if (age == 0L) "尚無紀錄，今天建立" else "尚無紀錄，建立於 $age 天前"
                RecommendationReason.PRIORITY in row.reasons -> "你標示為重要"
                age == 0L -> "今天已有活動紀錄"
                else -> "$age 天沒有活動紀錄"
            }
            val deadline = Deadline.parse(row.intention.deadlineDate)?.takeIf {
                RecommendationReason.DEADLINE_SOON in row.reasons || RecommendationReason.DEADLINE_PASSED in row.reasons
            }?.let { Deadline.label(it, today) }
            val why = listOfNotNull(reason, deadline,
                if (showDuration) row.typicalDurationSeconds?.let { "通常約 " + durationText(it) } ?: "時長未知" else null)
            Text(why.joinToString(" · "), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        PlayButton("直接開始，$title", enabled = !busy, onClick = play)
        Box {
            IconButton(onClick = { menu = true }, enabled = !busy,
                modifier = Modifier.semantics { contentDescription = "推薦選項，$title" }) {
                OrbitIcon(Symbol.MORE, colors.onSurfaceVariant, 20)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("加入今日") }, onClick = { menu = false; add() })
                DropdownMenuItem(text = { Text("補登活動") }, onClick = { menu = false; log() })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("今天暫不推薦") }, onClick = { menu = false; snooze(1) })
                DropdownMenuItem(text = { Text("暫不推薦 7 天") }, onClick = { menu = false; snooze(7) })
                DropdownMenuItem(text = { Text("管理策略") }, onClick = { menu = false; policy() })
            }
        }
    }
}

/**
 * Records an exposure once the card has been at least half visible for a second (ADR 0014). A card that is
 * only composed ahead of scrolling, or swiped past, is not counted. Being shown is not a decision by the user.
 */
@Composable
private fun Modifier.trackExposure(id: Long, date: java.time.LocalDate, record: (java.time.LocalDate, Long) -> Unit): Modifier {
    var visible by remember(id, date) { mutableStateOf(false) }
    LaunchedEffect(id, date, visible) {
        if (!visible) return@LaunchedEffect
        kotlinx.coroutines.delay(1_000)
        record(date, id)
    }
    return onGloballyPositioned { coordinates ->
        val height = coordinates.size.height
        val shown = coordinates.boundsInWindow().height
        visible = height > 0 && coordinates.isAttached && shown >= height / 2f
    }
}
