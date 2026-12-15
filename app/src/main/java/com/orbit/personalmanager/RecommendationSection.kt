package com.orbit.personalmanager

import androidx.compose.foundation.clickable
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
    var sort by rememberSaveable { mutableStateOf(RecommendationSort.SMART) }
    var minutes by rememberSaveable { mutableStateOf<Int?>(null) }
    var expanded by rememberSaveable(today.date) { mutableStateOf(false) }
    val items = screen.intentions
    val days = today.days
    val date = today.date
    val zone = ZoneId.systemDefault()
    val ready = screen.activitiesLoaded && !screen.activitiesFailed && !screen.readFailed && !today.readFailed
    val results by produceState<List<Recommendation>?>(
        null, items, days, screen.sessions, prefs.rows, date, zone, ready, sort, minutes,
    ) {
        val policies = prefs.rows
        if (!ready || items == null || days == null || policies == null) {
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
    items(if (suggestions.expanded) rows else rows.take(5), key = { "suggest-${it.intention.id}" }) { row ->
        SuggestionRow(row, today.writing, suggestions.minutes != null,
            review = { manager.review(row); open(row.intention.id) },
            play = { play(row) },
            log = { logModel.log(row.intention, today.date, row.codes()) },
            add = { manager.addRecommendation(today.date, row) },
            snooze = { manager.snoozeRecommendation(today.date, row, it) },
            policy = { manager.openPolicies(row.intention.id) },
        )
    }
    if (rows.size > 5) item(key = "suggest-more") {
        TextButton(onClick = suggestions.onExpand, modifier = Modifier.fillMaxWidth()) {
            Text(if (suggestions.expanded) "收合推薦" else "查看全部推薦（${rows.size}）")
        }
    }
}

@Composable
private fun SuggestionOptions(options: Suggestions) {
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("你可能想回來看看", Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        Box {
            val label = if (options.sort == RecommendationSort.SMART) "智慧排序" else "最久未活動"
            TextButton(onClick = { menu = true }) {
                Text(options.minutes?.let { "$label · ${it} 分" } ?: label)
                Spacer(Modifier.width(4.dp))
                OrbitIcon(Symbol.MORE, size = 16)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                RecommendationSort.entries.forEach { order ->
                    DropdownMenuItem(text = {
                        Text(if (order == RecommendationSort.SMART) "智慧排序" else "最久未活動")
                    }, onClick = { options.onSort(order); menu = false })
                }
                HorizontalDivider()
                listOf(null, 15, 30, 60).forEach { minutes ->
                    DropdownMenuItem(text = { Text(minutes?.let { "我有 $it 分鐘" } ?: "不限時間") },
                        onClick = { options.onMinutes(minutes); menu = false })
                }
            }
        }
    }
    if (options.minutes != null) {
        Text("依已記錄時長的中位數篩選，也保留時長未知的事項。",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuggestionRow(
    row: Recommendation, busy: Boolean, showDuration: Boolean, review: () -> Unit,
    play: () -> Unit, log: () -> Unit, add: () -> Unit, snooze: (Long) -> Unit, policy: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val title = row.intention.title
    var menu by remember { mutableStateOf(false) }
    val age = row.daysSinceReference
    val latest = row.latestActivity
    val recency = when {
        row.lastActivityDate == null -> if (age == 0L) "今天記下 · 尚無活動紀錄" else "$age 天前記下 · 尚無活動紀錄"
        age == 0L -> "今天已有活動紀錄"
        else -> "上次活動在 $age 天前"
    }
    val reason = if (RecommendationReason.PRIORITY in row.reasons) "$recency · 你設為較重要" else recency
    val note = latest?.let { record ->
        listOfNotNull(record.progress?.let { "$it${record.unit.orEmpty()}" }, record.note.takeIf { it.isNotBlank() })
            .joinToString(" · ").ifEmpty { durationText(record.durationSeconds) }
    }
    Surface(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).clickable(onClickLabel = "檢視事項", onClick = review)
                    .padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(reason, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (note != null) Text(note, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium)
                    if (showDuration) Text(row.typicalDurationSeconds?.let { "通常約 " + durationText(it) } ?: "時長未知",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                Box {
                    IconButton(onClick = { menu = true }, enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = "推薦選項，$title" }) {
                        OrbitIcon(Symbol.MORE, colors.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("今天暫不推薦") }, onClick = { menu = false; snooze(1) })
                        DropdownMenuItem(text = { Text("暫不推薦 7 天") }, onClick = { menu = false; snooze(7) })
                        DropdownMenuItem(text = { Text("管理策略") }, onClick = { menu = false; policy() })
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("直接開始" to play, "補登" to log, "加入今日" to add).forEach { (label, action) ->
                    TextButton(onClick = action, enabled = !busy,
                        modifier = Modifier.semantics { contentDescription = "$label，$title" }) { Text(label) }
                }
            }
        }
    }
}
