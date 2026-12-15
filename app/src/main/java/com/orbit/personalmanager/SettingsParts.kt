package com.orbit.personalmanager

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Settings → 外觀: three tiles, each a small picture of the theme, instead of tab-like segments. */
@Composable
internal fun ThemeChoice(selected: Appearance, onSelect: (Appearance) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Appearance.entries.forEach { option ->
            val chosen = option == selected
            val colors = MaterialTheme.colorScheme
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .selectable(chosen, role = Role.RadioButton) { onSelect(option) }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(12.dp))
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) colors.primary else colors.outlineVariant,
                            RoundedCornerShape(12.dp)),
                ) {
                    when (option) {
                        Appearance.LIGHT -> ThemeSketch(LightSketch, Modifier.weight(1f))
                        Appearance.DARK -> ThemeSketch(DarkSketch, Modifier.weight(1f))
                        Appearance.AUTO -> {
                            ThemeSketch(LightSketch, Modifier.weight(1f))
                            ThemeSketch(DarkSketch, Modifier.weight(1f))
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (chosen) OrbitIcon(Symbol.CHECK, colors.primary, 14)
                    Text(stringResource(option.label), style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (chosen) colors.onSurface else colors.onSurfaceVariant)
                }
            }
        }
    }
}

private class Sketch(val background: Color, val surface: Color, val line: Color, val accent: Color)

private val LightSketch = Sketch(Color(0xFFF8F5F0), Color(0xFFFFFDF9), Color(0xFFE5DED4), Color(0xFF17736B))
private val DarkSketch = Sketch(Color(0xFF171513), Color(0xFF201D1A), Color(0xFF3A3530), Color(0xFF6FCABF))

/** A tiny page: a title bar and one block with two rows, in the theme's own colours. */
@Composable
private fun ThemeSketch(sketch: Sketch, modifier: Modifier) {
    Column(modifier.fillMaxHeight().background(sketch.background).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.width(24.dp).height(4.dp).background(sketch.line, CircleShape))
        Column(Modifier.fillMaxWidth().weight(1f).background(sketch.surface, RoundedCornerShape(6.dp))
            .border(1.dp, sketch.line, RoundedCornerShape(6.dp)).padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(2) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(3.dp).background(sketch.line, CircleShape))
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(5.dp).background(sketch.accent, CircleShape))
                }
            }
        }
    }
}

/** Which data screen is open from Settings → 資料. */
internal enum class DataSheet { BACKUP, AUTOMATION }

/** Settings → 資料: the two entries that open their own options. */
@Composable
internal fun DataLinks(open: (DataSheet) -> Unit) {
    SettingsEntry(stringResource(R.string.backup_title), stringResource(R.string.backup_entry)) { open(DataSheet.BACKUP) }
    SettingsRule()
    SettingsEntry(stringResource(R.string.automation_title), stringResource(R.string.automation_entry)) { open(DataSheet.AUTOMATION) }
}

@Composable
private fun SettingsEntry(title: String, note: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).selectable(false, role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title)
            Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        OrbitIcon(Symbol.NEXT, colors.onSurfaceVariant, 16)
    }
}

/**
 * The options behind 本地備份與恢復 and 自動化. Only the interface exists so far: each option says what
 * it will do and is marked 規劃中; nothing here reads, writes or sends data yet (DAT-02, docs/automation.md).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DataOptionsSheet(sheet: DataSheet, dismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
            .navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val (title, note) = when (sheet) {
                DataSheet.BACKUP -> R.string.backup_title to R.string.backup_note
                DataSheet.AUTOMATION -> R.string.automation_title to R.string.automation_note
            }
            Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OrbitBlock(spacing = 0.dp) {
                val options = when (sheet) {
                    DataSheet.BACKUP -> listOf(
                        R.string.backup_create to R.string.backup_create_note,
                        R.string.backup_restore to R.string.backup_restore_note,
                    )
                    DataSheet.AUTOMATION -> listOf(
                        R.string.automation_links to R.string.automation_links_note,
                        R.string.automation_send to R.string.automation_send_note,
                        R.string.automation_format to R.string.automation_format_note,
                    )
                }
                options.forEachIndexed { index, (label, detail) ->
                    if (index > 0) SettingsRule()
                    PlannedOption(label, detail)
                }
            }
            if (sheet == DataSheet.AUTOMATION) {
                Text(stringResource(R.string.automation_vision), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PlannedOption(@StringRes label: Int, @StringRes detail: Int) {
    val colors = MaterialTheme.colorScheme
    val planned = stringResource(R.string.data_planned)
    val title = stringResource(label)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 12.dp)
        .semantics(mergeDescendants = true) { contentDescription = "$title，$planned" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = colors.onSurfaceVariant)
            Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Surface(shape = CircleShape, color = colors.surfaceVariant) {
            Text(planned, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant)
        }
    }
}

/**
 * Settings → 桌面小工具: a still picture of the 今日 widget on a wallpaper, with sample items, so the user
 * sees what they would add. It draws with the widget's own colours and does not read the user's data.
 */
@Composable
internal fun WidgetPreview() {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.widget_preview_description)
    Box(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(colors.primary.copy(alpha = .28f), colors.tertiary.copy(alpha = .18f),
                colors.secondaryContainer)))
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        val surface = colorResource(R.color.today_widget_surface)
        val primary = colorResource(R.color.today_widget_primary)
        val secondary = colorResource(R.color.today_widget_secondary)
        val line = colorResource(R.color.today_widget_line)
        val accent = colorResource(R.color.today_widget_accent)
        val accentSurface = colorResource(R.color.today_widget_accent_surface)
        Surface(shape = RoundedCornerShape(24.dp), color = surface, border = BorderStroke(1.dp, line), shadowElevation = 4.dp) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.widget_title_date, stringResource(R.string.widget_preview_date)),
                            color = primary, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(stringResource(R.string.widget_summary_recorded, 2, stringResource(R.string.widget_preview_recorded)),
                            color = secondary, fontSize = 12.sp)
                    }
                    Box(Modifier.size(40.dp).background(accentSurface, CircleShape), contentAlignment = Alignment.Center) {
                        OrbitIcon(Symbol.PLUS, accent, 18)
                    }
                }
                HorizontalDivider(color = line)
                PreviewRow(R.string.widget_preview_first, R.string.widget_preview_first_meta, primary, secondary, accent, accentSurface)
                HorizontalDivider(color = line)
                PreviewRow(R.string.widget_preview_second, R.string.widget_preview_second_meta, primary, secondary, accent, accentSurface)
                Text(stringResource(R.string.widget_updated, "09:41"), Modifier.padding(top = 4.dp, bottom = 4.dp),
                    color = secondary, fontSize = 11.sp)
            }
        }
    }
    Text(stringResource(R.string.widget_preview_size), Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
}

@Composable
private fun PreviewRow(
    @StringRes title: Int,
    @StringRes meta: Int,
    primary: Color,
    secondary: Color,
    accent: Color,
    accentSurface: Color,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(stringResource(title), color = primary, fontSize = 14.sp)
            Text(stringResource(meta), color = secondary, fontSize = 12.sp)
        }
        Box(Modifier.size(32.dp).background(accentSurface, CircleShape), contentAlignment = Alignment.Center) {
            OrbitIcon(Symbol.PLAY, accent, 14)
        }
        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.widget_skip), color = secondary, fontSize = 12.sp)
        }
    }
}
