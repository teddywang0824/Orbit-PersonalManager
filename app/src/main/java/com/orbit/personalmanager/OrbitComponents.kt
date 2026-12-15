package com.orbit.personalmanager

import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Underlined tabs shared by density, appearance, Insights period and similar single choices (ADR 0012).
 * The selected option is bold and underlined, so the choice never relies on colour alone (NFR-07).
 */
@Composable
internal fun <T> SegmentedChoice(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    enabled: Boolean = true,
    /** A pager's live position (page plus offset): the underline then follows the finger instead of animating. */
    position: (() -> Float)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val index = options.indexOf(selected).coerceAtLeast(0)
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().height(height).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { option ->
                    val chosen = option == selected
                    Box(
                        Modifier.weight(1f).height(height)
                            .selectable(chosen, enabled = enabled, role = Role.RadioButton) { onSelect(option) }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(option),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                            color = (if (chosen) colors.onSurface else colors.onSurfaceVariant)
                                .let { if (enabled) it else it.copy(alpha = .5f) },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        // The divider and the sliding underline share one row so the underline sits on the divider.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 4.dp
            val width = (maxWidth - gap * (options.size - 1)) / options.size
            val start by animateDpAsState((width + gap) * index, tween(240), label = "segment")
            HorizontalDivider(Modifier.align(Alignment.Center), color = colors.outlineVariant)
            Box(Modifier.offset {
                val at = position?.let { (width + gap) * it().coerceIn(0f, (options.size - 1).toFloat()) } ?: start
                IntOffset(at.roundToPx(), 0)
            }.width(width).height(2.dp)
                .background(colors.primary, RoundedCornerShape(2.dp)))
        }
    }
}

/** Serif section title with an optional note on the right and a divider below (ADR 0012). */
@Composable
internal fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    top: Dp = 32.dp,
    trailing: (@Composable () -> Unit)? = null,
    /** False inside an [OrbitBlock], whose own edge already marks the group. */
    divider: Boolean = true,
) {
    Column(modifier.fillMaxWidth().padding(top = top)) {
        // A trailing control is taller than the text, so the row centres on it instead of sitting on the baseline.
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = if (trailing == null) Alignment.Bottom else Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = MaterialTheme.typography.titleLarge.fontFamily),
                fontWeight = FontWeight.SemiBold,
            )
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing?.let { Box(Modifier.align(Alignment.CenterVertically)) { it() } }
        }
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * One group of related content on a raised sheet: the page background shows between groups, so a page
 * reads as a few blocks instead of a run of separator lines. Use for a handful of groups, not every row.
 */
@Composable
internal fun OrbitBlock(
    modifier: Modifier = Modifier,
    spacing: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(colors.surface).border(1.dp, colors.outlineVariant, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/**
 * One row of a block that a lazy list draws row by row: the first row rounds the top, the last the bottom,
 * and each row after the first draws the line above it, so the rows read as one [OrbitBlock] while the
 * list keeps its per-row animation. The row pads its own content, so its ripple fills the block's width.
 */
internal fun Modifier.blockSegment(first: Boolean, last: Boolean, colors: ColorScheme): Modifier {
    val top = if (first) 16.dp else 0.dp
    val bottom = if (last) 16.dp else 0.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    return clip(shape).background(colors.surface).drawWithContent {
        drawContent()
        val line = 1.dp.toPx()
        val outline = shape.createOutline(Size(size.width - line, size.height - line), layoutDirection, this)
        // Without its bottom edge, the next row's top edge is the single line between them.
        clipRect(bottom = if (last) size.height else size.height - line) {
            translate(line / 2, line / 2) { drawOutline(outline, colors.outlineVariant, style = Stroke(line)) }
        }
    }
}

/**
 * Nothing recorded yet: an empty orbit with one small body waiting on its path, a plain statement and,
 * when it helps, what would fill the space. It never suggests the user has fallen behind.
 */
@Composable
internal fun EmptyState(title: String, modifier: Modifier = Modifier, body: String? = null) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EmptyOrbit(Modifier.padding(bottom = 8.dp).size(96.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, textAlign = TextAlign.Center)
        if (body != null) {
            Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun EmptyOrbit(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier.clearAndSetSemantics { }) {
        val middle = center
        val outer = size.minDimension / 2 - 6.dp.toPx()
        val inner = outer * 0.62f
        val line = 1.5.dp.toPx()
        // An empty centre, a quiet inner orbit and a dashed outer one.
        drawCircle(colors.surfaceVariant, outer * 0.3f, middle)
        drawCircle(colors.outlineVariant, inner, middle, style = Stroke(line))
        drawCircle(colors.outline.copy(alpha = .55f), outer, middle,
            style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx()))))
        fun on(radius: Float, degrees: Double) = Offset(
            middle.x + radius * kotlin.math.cos(Math.toRadians(degrees)).toFloat(),
            middle.y + radius * kotlin.math.sin(Math.toRadians(degrees)).toFloat(),
        )
        // The accent body on the outer path, and a hollow one on the inner path still to be filled.
        drawCircle(colors.primary, 5.dp.toPx(), on(outer, -40.0))
        val hollow = on(inner, 150.0)
        drawCircle(colors.background, 4.dp.toPx(), hollow)
        drawCircle(colors.onSurfaceVariant, 3.5.dp.toPx(), hollow, style = Stroke(line))
    }
}

/** One recorded stretch on a day track, or a dot when the start is known but the duration is not. */
internal data class TrackMark(val start: Long, val end: Long?, val description: String)

/**
 * A day as a horizontal track from the day start to the next day start (ADR 0012). Known durations are
 * segments, unknown durations hollow dots, and the line marks the current time. Untracked time is left
 * as plain track: it is not labelled as wasted or missed.
 */
@Composable
internal fun DayTrack(
    dayStart: Long,
    dayEnd: Long,
    marks: List<TrackMark>,
    now: Long?,
    modifier: Modifier = Modifier,
    description: String,
    small: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val track = colors.outlineVariant
    val past = if (colors.background.luminance() < .5f) Color(0xFF4A433D) else Color(0xFFD3CABF)
    val span = (dayEnd - dayStart).coerceAtLeast(1L).toFloat()
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(if (small) 12.dp else 20.dp)
        .semantics { contentDescription = description }) {
        fun x(millis: Long) = ((millis - dayStart) / span).coerceIn(0f, 1f) * size.width
        val mid = size.height / 2
        val thin = 2.dp.toPx()
        drawLine(track, androidx.compose.ui.geometry.Offset(0f, mid), androidx.compose.ui.geometry.Offset(size.width, mid),
            thin, StrokeCap.Round)
        if (now != null) drawLine(past, androidx.compose.ui.geometry.Offset(0f, mid),
            androidx.compose.ui.geometry.Offset(x(now), mid), thin, StrokeCap.Round)
        val bar = (if (small) 8.dp else 10.dp).toPx()
        marks.forEach { mark ->
            val start = x(mark.start)
            if (mark.end == null) {
                val radius = (if (small) 4.dp else 5.dp).toPx()
                drawCircle(colors.background, radius, androidx.compose.ui.geometry.Offset(start, mid))
                drawCircle(colors.onSurfaceVariant, radius, androidx.compose.ui.geometry.Offset(start, mid),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(thin))
            } else {
                val end = maxOf(x(mark.end), start + bar)
                drawLine(colors.primary, androidx.compose.ui.geometry.Offset(start + bar / 2, mid),
                    androidx.compose.ui.geometry.Offset(end - bar / 2, mid), bar, StrokeCap.Round)
            }
        }
        if (now != null) {
            val at = x(now)
            drawLine(colors.onSurface, androidx.compose.ui.geometry.Offset(at, 0f),
                androidx.compose.ui.geometry.Offset(at, size.height), thin, StrokeCap.Round)
        }
    }
}

/** Hour labels under a day track, starting at the configured day start. */
@Composable
internal fun DayTrackAxis(dayStartMinutes: Int) {
    val first = dayStartMinutes / 60
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(0, 6, 12, 18, 24).forEachIndexed { index, step ->
            val hour = (first + step) % 24
            val label = when {
                index == 0 -> "%d:00".format(hour)
                index == 4 -> (if (hour == 0) 24 else hour).toString()
                else -> hour.toString()
            }
            Text(label, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The prototype's track tone (--trk): borders of chips, secondary buttons and inputs, and disabled icons. */
internal val ColorScheme.track: Color
    get() = if (background.luminance() > 0.5f) Color(0xFFD3CABF) else Color(0xFF4A433D)

/**
 * A bare icon action (prototype `.ib`): no fill, secondary text colour. IconButton keeps the 48dp touch target.
 */
@Composable
internal fun IconControl(symbol: Symbol, label: Int, enabled: Boolean = true, action: () -> Unit) {
    val description = stringResource(label)
    IconButton(onClick = action, enabled = enabled, modifier = Modifier.semantics { contentDescription = description }) {
        OrbitIcon(symbol, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else .38f), 24)
    }
}

/** A row's one start action (prototype `.ib.play`): a plain teal triangle with no fill. */
@Composable
internal fun PlayButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = label }) {
        OrbitIcon(Symbol.PLAY, if (enabled) colors.primary else colors.track, 20)
    }
}

/**
 * Sub-page heading (prototype `topBar`): back and a 22sp serif title on one line. The icon sits on the content
 * edge, so the button is pulled 12dp left of it.
 */
@Composable
internal fun SubPageTitle(title: String?, back: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.offset(x = (-12).dp)) { IconControl(Symbol.BACK, R.string.back, action = back) }
        if (title != null) {
            Text(title, Modifier.weight(1f).offset(x = (-8).dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Box(Modifier.weight(1f))
        }
        trailing()
    }
}

/** Secondary button (prototype `.btn.tonal`): 44dp pill, transparent with a thin border and body-coloured text. */
@Composable
internal fun OrbitOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(onClick, modifier.heightIn(min = 44.dp), enabled,
        border = BorderStroke(1.dp, if (enabled) colors.track else colors.track.copy(alpha = .5f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
        contentPadding = contentPadding, content = content)
}

/** Filter chip (prototype `.chip`): 32dp, 12dp corners, thin border; the selected one adds a check mark. */
@Composable
internal fun OrbitChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        modifier = modifier,
        enabled = enabled,
        leadingIcon = if (selected) {
            { OrbitIcon(Symbol.CHECK, colors.onPrimaryContainer, 16) }
        } else null,
        shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.onPrimaryContainer,
            selectedLeadingIconColor = colors.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled, selected = selected,
            borderColor = colors.track, selectedBorderColor = colors.primaryContainer,
            disabledBorderColor = colors.track.copy(alpha = .5f),
            borderWidth = 1.dp, selectedBorderWidth = 1.dp,
        ),
    )
}

/**
 * Text input (prototype `.field`): a small label above a 12dp-cornered box with a thin border. The label is also
 * the field's content description, because it is not drawn inside the box.
 */
@Composable
internal fun OrbitTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    placeholder: String? = null,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    readOnly: Boolean = false,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier) {
        if (label != null) {
            Text(label, Modifier.padding(bottom = 4.dp).clearAndSetSemantics {},
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) colors.error else colors.onSurfaceVariant)
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = fieldModifier.fillMaxWidth()
                .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            placeholder = placeholder?.let { { Text(it) } },
            supportingText = supportingText?.let { { Text(it) } },
            isError = isError,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            trailingIcon = trailingIcon,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = colors.track,
                disabledBorderColor = colors.track.copy(alpha = .5f),
                unfocusedContainerColor = Color.Transparent,
                focusedContainerColor = Color.Transparent,
            ),
        )
    }
}

/** Search (prototype `.search`): a magnifier and an underline, not a box. */
@Composable
internal fun OrbitSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = MaterialTheme.colorScheme
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.then(fieldModifier).fillMaxWidth().semantics { contentDescription = placeholder },
        singleLine = true,
        placeholder = { Text(placeholder) },
        leadingIcon = { OrbitIcon(Symbol.SEARCH, colors.onSurfaceVariant, 20) },
        trailingIcon = trailingIcon,
        keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
        keyboardActions = keyboardActions,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            unfocusedIndicatorColor = colors.track,
            focusedIndicatorColor = colors.primary,
        ),
    )
}
