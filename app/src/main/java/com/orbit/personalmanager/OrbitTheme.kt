package com.orbit.personalmanager

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset

internal enum class OrbitPage(val label: Int, val symbol: Symbol) {
    TODAY(R.string.today_screen_title, Symbol.ORBIT),
    INTENTIONS(R.string.intentions_list_title, Symbol.LIST),
    ACTIVITY(R.string.tab_activity, Symbol.CLOCK),
    INSIGHTS(R.string.tab_insights, Symbol.CHART),
}

internal enum class Appearance(val label: Int) {
    AUTO(R.string.theme_auto), LIGHT(R.string.theme_light), DARK(R.string.theme_dark),
}

// ADR 0012 "journal" tokens: warm neutrals and a single teal accent. Red is reserved for errors and deletion.
private val Light = lightColorScheme(
    background = Color(0xFFF8F5F0), onBackground = Color(0xFF231F1B),
    surface = Color(0xFFFFFDF9), onSurface = Color(0xFF231F1B),
    surfaceContainer = Color(0xFFFFFDF9), surfaceContainerHigh = Color(0xFFEFEAE2),
    surfaceVariant = Color(0xFFEFEAE2), onSurfaceVariant = Color(0xFF665D54),
    primary = Color(0xFF17736B), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEDE8), onPrimaryContainer = Color(0xFF105C55),
    secondary = Color(0xFF17736B), secondaryContainer = Color(0xFFDCEDE8),
    onSecondaryContainer = Color(0xFF105C55), outline = Color(0xFF857B71), outlineVariant = Color(0xFFE5DED4),
    inverseSurface = Color(0xFF2E2925), inverseOnSurface = Color(0xFFF5F0EA), inversePrimary = Color(0xFF8FD5CB),
    error = Color(0xFFB3261E), scrim = Color(0xFF231F1B),
)

private val Dark = darkColorScheme(
    background = Color(0xFF161412), onBackground = Color(0xFFEEE8E0),
    surface = Color(0xFF201D1A), onSurface = Color(0xFFEEE8E0),
    surfaceContainer = Color(0xFF201D1A), surfaceContainerHigh = Color(0xFF2A2622),
    surfaceVariant = Color(0xFF2A2622), onSurfaceVariant = Color(0xFFA89E94),
    primary = Color(0xFF6FCABF), onPrimary = Color(0xFF08201D),
    primaryContainer = Color(0xFF1E3532), onPrimaryContainer = Color(0xFF9EDDD4),
    secondary = Color(0xFF6FCABF), secondaryContainer = Color(0xFF1E3532),
    onSecondaryContainer = Color(0xFF9EDDD4), outline = Color(0xFF857B71), outlineVariant = Color(0xFF2E2A26),
    inverseSurface = Color(0xFFEEE8E0), inverseOnSurface = Color(0xFF231F1B), inversePrimary = Color(0xFF17736B),
    error = Color(0xFFF2B8B5), scrim = Color.Black,
)

// Headings and summary numbers use the system serif. On most Android builds it falls back to Noto Serif CJK
// for Chinese; where that font is missing the platform falls back to the sans face (ADR 0012 open item).
private val Serif = FontFamily.Serif

private fun style(size: Int, line: Int, weight: FontWeight, family: FontFamily? = null) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

/** Three weights only: 400, 500, 600 (SPEC §5.5). */
private val OrbitTypography = Typography(
    displayMedium = style(45, 52, FontWeight.Normal),
    displaySmall = style(36, 44, FontWeight.SemiBold, Serif),
    headlineMedium = style(28, 36, FontWeight.SemiBold, Serif),
    headlineSmall = style(24, 32, FontWeight.SemiBold, Serif),
    titleLarge = style(22, 28, FontWeight.SemiBold, Serif),
    titleMedium = style(16, 24, FontWeight.Medium),
    titleSmall = style(14, 20, FontWeight.Medium),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 16, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(11, 16, FontWeight.Medium),
)

@Composable
internal fun OrbitTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = OrbitTypography,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
            extraLarge = RoundedCornerShape(16.dp)),
        content = content,
    )
}

internal enum class Symbol { LOGO, ORBIT, LIST, CLOCK, CHART, PLUS, BACK, SETTINGS, NEXT, PLAY, MORE, LOG, SEARCH, PAUSE, CHECK, VIEW, CALENDAR }

@Composable
internal fun OrbitIcon(symbol: Symbol, tint: Color = LocalContentColor.current, size: Int = 22) {
    Canvas(Modifier.size(size.dp)) {
        val pen = Stroke(1.7f, cap = StrokeCap.Round)
        fun line(x: Int, y: Int, endX: Int, endY: Int) =
            drawLine(tint, Offset(x.toFloat(), y.toFloat()), Offset(endX.toFloat(), endY.toFloat()), pen.width, StrokeCap.Round)
        scale(this.size.width / 24f, pivot = Offset.Zero) {
            val origin = Offset(12f, 12f)
            when (symbol) {
                Symbol.LOGO, Symbol.ORBIT -> {
                    val logo = symbol == Symbol.LOGO
                    drawCircle(tint, if (logo) 9f else 2.5f, origin, if (logo) .35f else 1f, style = pen)
                    rotate(-28f, origin) { drawOval(tint, Offset(2f, 7.5f), Size(20f, 9f), style = pen) }
                    if (logo) drawCircle(tint, 2f, Offset(19f, 8.6f))
                }
                Symbol.LIST -> { line(4,6,20,6); line(4,12,20,12); line(4,18,14,18) }
                Symbol.CLOCK -> {
                    drawCircle(tint, 9f, origin, style = pen)
                    line(12,7,12,12); line(12,12,15,14)
                }
                Symbol.CHART -> { line(5,20,5,11); line(12,20,12,4); line(19,20,19,14) }
                Symbol.PLUS -> { line(12,5,12,19); line(5,12,19,12) }
                Symbol.BACK -> { line(15,5,8,12); line(8,12,15,19) }
                Symbol.PLAY -> {
                    val triangle = androidx.compose.ui.graphics.Path().apply {
                        moveTo(7f, 4f)
                        lineTo(20f, 12f)
                        lineTo(7f, 20f)
                        close()
                    }
                    drawPath(triangle, tint)
                }
                Symbol.MORE -> listOf(5f, 12f, 19f).forEach { drawCircle(tint, 1.7f, Offset(it, 12f)) }
                Symbol.LOG -> {
                    line(4, 6, 19, 6); line(4, 12, 11, 12); line(4, 18, 10, 18)
                    line(17, 12, 17, 20); line(13, 16, 21, 16)
                }
                Symbol.NEXT -> { line(9,5,16,12); line(16,12,9,19) }
                Symbol.SEARCH -> { drawCircle(tint, 6f, Offset(10.5f, 10.5f), style = pen); line(15, 15, 20, 20) }
                Symbol.VIEW -> { line(4, 7, 20, 7); line(7, 12, 17, 12); line(10, 17, 14, 17) }
                Symbol.PAUSE -> { line(9, 6, 9, 18); line(15, 6, 15, 18) }
                Symbol.CALENDAR -> {
                    line(4, 6, 20, 6); line(20, 6, 20, 20); line(20, 20, 4, 20); line(4, 20, 4, 6)
                    line(4, 10, 20, 10); line(8, 4, 8, 8); line(16, 4, 16, 8)
                }
                Symbol.CHECK -> { line(5, 12, 10, 17); line(10, 17, 19, 7) }
                Symbol.SETTINGS -> {
                    line(4,8,14,8); line(18,8,20,8); line(4,16,6,16); line(10,16,20,16)
                    drawCircle(tint, 2f, Offset(16f,8f), style = pen)
                    drawCircle(tint, 2f, Offset(8f,16f), style = pen)
                }
            }
        }
    }
}

/**
 * Floating text tabs with a sliding teal indicator, and a solid capture button (ADR 0012). The selected tab
 * is also bold, so the choice does not rely on colour alone.
 */
@Composable
internal fun OrbitDock(
    page: OrbitPage,
    navigate: (OrbitPage) -> Unit,
    /** The pager's position in pages (2.5 is halfway between the third and fourth); read only while laying out. */
    position: (() -> Float)? = null,
    capture: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.weight(1f).height(56.dp), shape = CircleShape, color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant), shadowElevation = 2.dp) {
            BoxWithConstraints(Modifier.padding(horizontal = 8.dp)) {
                val tab = maxWidth / OrbitPage.entries.size
                val animated by animateDpAsState(tab * page.ordinal + tab / 2, tween(240), label = "tab")
                // Bold follows whichever page fills most of the screen, so it changes halfway through a swipe.
                val nearest by remember(position) {
                    derivedStateOf { position?.let { OrbitPage.entries.getOrNull(kotlin.math.round(it()).toInt()) } }
                }
                val shownPage = nearest ?: page
                Row(Modifier.fillMaxSize().selectableGroup()) {
                    OrbitPage.entries.forEach { option ->
                        val chosen = option == shownPage
                        Box(Modifier.weight(1f).fillMaxHeight().selectable(chosen, role = Role.Tab) { navigate(option) },
                            contentAlignment = Alignment.Center) {
                            Text(stringResource(option.label), style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (chosen) colors.onSurface else colors.onSurfaceVariant)
                        }
                    }
                }
                Box(Modifier.align(Alignment.BottomStart).padding(bottom = 10.dp)
                    // Following the pager is read in the layout phase only: no recomposition per frame.
                    .offset {
                        val center = position?.let { tab * it() + tab / 2 } ?: animated
                        IntOffset((center - 8.dp).roundToPx(), 0)
                    }
                    .size(16.dp, 2.dp).background(colors.primary, RoundedCornerShape(2.dp)))
            }
        }
        val label = stringResource(R.string.capture_open)
        Surface(onClick = capture, shape = CircleShape, color = colors.inverseSurface,
            contentColor = colors.inverseOnSurface, shadowElevation = 2.dp,
            modifier = Modifier.size(56.dp).semantics { contentDescription = label }) {
            Box(contentAlignment = Alignment.Center) { OrbitIcon(Symbol.PLUS, size = 24) }
        }
    }
}
