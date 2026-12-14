package com.orbit.personalmanager

import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.ui.unit.dp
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

private val Light = lightColorScheme(
    background = Color(0xFFF5F6F7), onBackground = Color(0xFF161B22),
    surface = Color.White, onSurface = Color(0xFF161B22),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEBEEF0),
    surfaceVariant = Color(0xFFEBEEF0), onSurfaceVariant = Color(0xFF566170),
    primary = Color(0xFF2C6B72), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEAEC), onPrimaryContainer = Color(0xFF24595F),
    secondary = Color(0xFF2C6B72), secondaryContainer = Color(0xFFDCEAEC),
    onSecondaryContainer = Color(0xFF24595F), outline = Color(0xFF839198), outlineVariant = Color(0xFFE1E5E9),
)

private val Dark = darkColorScheme(
    background = Color(0xFF0A0B0E), onBackground = Color(0xFFECEEF2),
    surface = Color(0xFF14161B), onSurface = Color(0xFFECEEF2),
    surfaceContainer = Color(0xFF14161B), surfaceContainerHigh = Color(0xFF1C1F25),
    surfaceVariant = Color(0xFF1C1F25), onSurfaceVariant = Color(0xFFA9B0BC),
    primary = Color(0xFF7CC4C0), onPrimary = Color(0xFF08100F),
    primaryContainer = Color(0xFF18302F), onPrimaryContainer = Color(0xFF99D6D2),
    secondary = Color(0xFF7CC4C0), secondaryContainer = Color(0xFF18302F),
    onSecondaryContainer = Color(0xFF99D6D2), outline = Color(0xFF727B88), outlineVariant = Color(0xFF2B2F36),
)

@Composable
internal fun OrbitTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(14.dp),
            extraLarge = RoundedCornerShape(22.dp)),
        content = content,
    )
}

internal enum class Symbol { LOGO, ORBIT, LIST, CLOCK, CHART, PLUS, BACK, SETTINGS, NEXT, PLAY, MORE, LOG }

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
                Symbol.SETTINGS -> {
                    line(4,8,14,8); line(18,8,20,8); line(4,16,6,16); line(10,16,20,16)
                    drawCircle(tint, 2f, Offset(16f,8f), style = pen)
                    drawCircle(tint, 2f, Offset(8f,16f), style = pen)
                }
            }
        }
    }
}

@Composable
internal fun OrbitDock(page: OrbitPage, navigate: (OrbitPage) -> Unit, capture: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val border = BorderStroke(1.dp, colors.outlineVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, border = border, shadowElevation = 6.dp) {
            Box(Modifier.padding(5.dp)) {
                val offset by animateDpAsState((page.ordinal * 52).dp, label = "tab")
                Box(Modifier.offset { IntOffset(offset.roundToPx(), 0) }.size(50.dp, 48.dp).background(colors.surfaceVariant, CircleShape))
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    OrbitPage.entries.forEach { tab ->
                        val label = stringResource(tab.label)
                        Box(
                            Modifier.size(50.dp, 48.dp).selectable(tab == page, role = Role.Tab) { navigate(tab) }
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) { OrbitIcon(tab.symbol, if (page == tab) colors.onSurface else colors.onSurfaceVariant) }
                    }
                }
            }
        }
        val label = stringResource(R.string.capture_open)
        Surface(onClick = capture, shape = CircleShape, border = border, shadowElevation = 6.dp,
            modifier = Modifier.size(56.dp).semantics { contentDescription = label }) {
            Box(contentAlignment = Alignment.Center) { OrbitIcon(Symbol.PLUS, size = 24) }
        }
    }
}
