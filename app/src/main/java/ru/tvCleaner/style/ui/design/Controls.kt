package ru.tvCleaner.style.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Навигация и выбор
// ---------------------------------------------------------------------------

/**
 * Сегментированный контроль. Гарантии:
 * - подпись никогда не переносится (`maxLines = 1`, `softWrap = false`, ellipsis);
 * - если полные подписи не влезают — берутся сокращённые (`Segment.shortLabel`);
 * - если не влезают и сокращённые — ряд прокручивается по горизонтали, но остаётся
 *   одной строкой и одной высоты;
 * - индикатор выбранного сегмента переезжает пружиной.
 */
@Composable
fun SegmentedPill(
    entries: List<Segment>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (entries.isEmpty()) return
    val d = LocalDesign.current
    val style = d.type.label
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val rowWidthDp = if (maxWidth.value.isFinite()) maxWidth.value else 0f
        val measured = remember(entries, rowWidthDp, style) {
            entries.map { entry ->
                MeasuredSegment(
                    label = entry.label,
                    labelWidthDp = measurer.textWidthDp(entry.label, style, density),
                    shortLabel = entry.shortLabel,
                    shortWidthDp = entry.shortLabel
                        ?.let { measurer.textWidthDp(it, style, density) }
                        ?: 0f
                )
            }
        }
        val plan = SegmentLayout.planMeasured(measured, rowWidthDp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(d.colors.surface2)
                .padding(SegmentLayout.ROW_PADDING_DP.dp)
        ) {
            if (plan.scrollable) {
                ScrollSegments(entries, plan, selectedIndex, onSelect)
            } else {
                EqualSegments(plan, selectedIndex, onSelect)
            }
        }
    }
}

/** Точная ширина строки в dp — единственный способ не гадать о переносе. */
private fun TextMeasurer.textWidthDp(
    text: String,
    style: TextStyle,
    density: Density
): Float = measure(
    text = AnnotatedString(text),
    style = style,
    softWrap = false,
    maxLines = 1
).size.width / density.density

/** Равные доли: индикатор переезжает пружиной под выбранной подписью. */
@Composable
private fun EqualSegments(
    plan: SegmentPlan,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val d = LocalDesign.current
    val density = LocalDensity.current
    val cellDp = plan.cellWidthsDp.firstOrNull() ?: 0f
    val targetOffset = (cellDp + SegmentLayout.GAP_DP) * selectedIndex
    val offsetX by animateDpAsState(
        targetValue = targetOffset.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "segIndicator"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val cellPx = cellDp * density.density
                if (cellPx > 0f) {
                    drawRoundRect(
                        color = d.colors.accent,
                        topLeft = Offset(offsetX.toPx(), 0f),
                        size = Size(cellPx, size.height),
                        cornerRadius = CornerRadius(size.height / 2f)
                    )
                }
            },
        horizontalArrangement = Arrangement.spacedBy(SegmentLayout.GAP_DP.dp)
    ) {
        plan.labels.forEachIndexed { index, label ->
            SegmentCell(
                label = label,
                selected = index == selectedIndex,
                width = cellDp.dp,
                onClick = { onSelect(index) }
            )
        }
    }
}

/** Прокручиваемый вариант: подписи любой длины, но всё ещё одна строка. */
@Composable
private fun ScrollSegments(
    entries: List<Segment>,
    plan: SegmentPlan,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val d = LocalDesign.current
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(SegmentLayout.GAP_DP.dp)
    ) {
        plan.labels.forEachIndexed { index, label ->
            val bg by animateColorAsState(
                targetValue = if (index == selectedIndex) d.colors.accent else Color.Transparent,
                animationSpec = tween(200),
                label = "segCellBg"
            )
            SegmentCell(
                label = label,
                selected = index == selectedIndex,
                width = (plan.cellWidthsDp.getOrNull(index) ?: 0f).dp,
                onClick = { onSelect(index) },
                modifier = Modifier.background(bg, CircleShape)
            )
        }
    }
}

@Composable
private fun SegmentCell(
    label: String,
    selected: Boolean,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val d = LocalDesign.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScale(pressed)
    val fg by animateColorAsState(
        targetValue = if (selected) d.colors.onAccent else d.colors.onSurfaceMuted,
        animationSpec = tween(200),
        label = "segFg"
    )
    Box(
        modifier = modifier
            .width(width)
            .heightIn(min = SegmentLayout.MIN_CELL_HEIGHT_DP.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = SegmentLayout.CELL_H_PADDING_DP.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = d.type.label,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: String? = null,
    showChevron: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val d = LocalDesign.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(d.colors.surface1)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = d.type.titleSmall,
                color = d.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = d.type.bodySmall,
                    color = d.colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.size(Spacing.s))
            Text(trailing, style = d.type.label, color = d.colors.onSurfaceFaint, maxLines = 1)
        }
        if (showChevron) {
            Spacer(Modifier.size(Spacing.xs))
            Text("›", style = d.type.title, color = d.colors.onSurfaceFaint)
        }
    }
}

enum class DeviceState { ONLINE, CONNECTING, BLOCKED, OFFLINE }

/** Строка найденного устройства: имя, тип, адрес, точка состояния, действие. */
@Composable
fun DeviceRow(
    name: String,
    kind: String,
    hostPort: String,
    state: DeviceState,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val d = LocalDesign.current
    val tone = when (state) {
        DeviceState.ONLINE -> Tone.SUCCESS
        DeviceState.CONNECTING -> Tone.ACCENT
        DeviceState.BLOCKED -> Tone.BLOCKED
        DeviceState.OFFLINE -> Tone.NEUTRAL
    }
    val color = tone.colorOf(d.colors)
    val pulse = rememberPulse()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(d.colors.surface1)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(Sizing.dot)
                .clip(CircleShape)
                .background(if (state == DeviceState.CONNECTING) color.copy(alpha = pulse) else color)
        )
        Spacer(Modifier.size(Spacing.s))
        Column(Modifier.weight(1f)) {
            Text(name, style = d.type.titleSmall, color = d.colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(kind, style = d.type.bodySmall, color = d.colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(hostPort, style = d.type.mono, color = d.colors.onSurfaceFaint, maxLines = 1)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.size(Spacing.xs))
            SmallAction(label = actionLabel, onClick = onAction)
        }
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    val d = LocalDesign.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScale(pressed)
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(d.colors.accent.copy(alpha = 0.16f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = Spacing.s, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = d.type.label, color = d.colors.accent, maxLines = 1)
    }
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.NEUTRAL) {
    val d = LocalDesign.current
    val color = tone.colorOf(d.colors)
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = Spacing.xs, vertical = 4.dp)
    ) {
        Text(text.uppercase(), style = d.type.labelCaps, color = color, maxLines = 1)
    }
}

@Composable
fun Chip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val d = LocalDesign.current
    val bg by animateColorAsState(
        targetValue = if (selected) d.colors.accent.copy(alpha = 0.18f) else d.colors.surface2,
        animationSpec = tween(180),
        label = "chipBg"
    )
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .then(
                if (selected) Modifier.border(1.dp, d.colors.accent.copy(alpha = 0.55f), CircleShape)
                else Modifier
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = Spacing.s, vertical = 7.dp)
    ) {
        Text(
            text = text,
            style = d.type.label,
            color = if (selected) d.colors.accent else d.colors.onSurfaceMuted,
            maxLines = 1
        )
    }
}
