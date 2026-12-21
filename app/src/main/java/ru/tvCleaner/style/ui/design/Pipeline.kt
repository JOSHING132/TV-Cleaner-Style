package ru.tvCleaner.style.ui.design

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Пайплайн очистки
// ---------------------------------------------------------------------------

enum class StepState { PENDING, ACTIVE, DONE, FAILED, BLOCKED }

@Immutable
data class Step(
    val label: String,
    val state: StepState,
    val detail: String? = null
)

@Composable
fun StepList(steps: List<Step>, modifier: Modifier = Modifier) {
    val d = LocalDesign.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        steps.forEachIndexed { index, step ->
            val color = when (step.state) {
                StepState.PENDING -> d.colors.surface3
                StepState.ACTIVE -> d.colors.accent
                StepState.DONE -> d.colors.success
                StepState.FAILED -> d.colors.danger
                StepState.BLOCKED -> d.colors.blocked
            }
            val pulse = rememberPulse()
            Row(Modifier.fillMaxWidth().then(rememberStagger(index)), verticalAlignment = Alignment.Top) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(Sizing.stepMarker)
                            .clip(CircleShape)
                            .background(color.copy(alpha = if (step.state == StepState.ACTIVE) pulse else 1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        when (step.state) {
                            StepState.DONE -> CheckGlyph(color = d.colors.onAccent, size = 12.dp)
                            StepState.FAILED -> Text("!", style = d.type.label, color = d.colors.onAccent)
                            StepState.BLOCKED -> Text("×", style = d.type.label, color = d.colors.onAccent)
                            else -> Text("${index + 1}", style = d.type.label, color = d.colors.onAccent)
                        }
                    }
                    if (index != steps.lastIndex) {
                        Box(
                            Modifier
                                .size(width = 2.dp, height = 18.dp)
                                .background(d.colors.hairline)
                        )
                    }
                }
                Spacer(Modifier.size(Spacing.s))
                Column(Modifier.weight(1f).padding(top = 2.dp)) {
                    Text(
                        text = step.label,
                        style = d.type.body,
                        color = if (step.state == StepState.PENDING) d.colors.onSurfaceFaint else d.colors.onSurface
                    )
                    if (step.detail != null) {
                        Text(step.detail, style = d.type.bodySmall, color = d.colors.onSurfaceMuted)
                    }
                }
            }
        }
    }
}

@Composable
fun ProgressSteps(current: Int, total: Int, modifier: Modifier = Modifier) {
    val d = LocalDesign.current
    val safeTotal = total.coerceAtLeast(1)
    val done = current.coerceIn(0, safeTotal)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            repeat(safeTotal) { index ->
                val filled = index < done
                Box(
                    Modifier
                        .weight(1f)
                        .height(Sizing.progressBar)
                        .clip(CircleShape)
                        .background(if (filled) d.colors.accent else d.colors.surface3)
                )
            }
        }
        Spacer(Modifier.size(Spacing.s))
        Text("$done / $safeTotal", style = d.type.mono, color = d.colors.onSurfaceMuted)
    }
}

// ---------------------------------------------------------------------------
// Список пакетов
// ---------------------------------------------------------------------------

@Immutable
data class PackageItemUi(
    val packageName: String,
    val title: String,
    val section: String,
    val checked: Boolean,
    val blocked: Boolean = false,
    val blockedReason: String? = null,
    val disabled: Boolean = false,
    val subtitle: String? = null
)

/**
 * Список пакетов для экрана плана очистки. Виртуализированный: 200+ строк
 * остаются прокручиваемыми, сгруппированными и с явным состоянием каждой строки.
 */
@Composable
fun PackageList(
    items: List<PackageItemUi>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null
) {
    val groups = remember(items) { items.groupBy { it.section } }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        contentPadding = PaddingValues(bottom = Spacing.xl)
    ) {
        groups.forEach { (section, rows) ->
            item(key = "section-$section") {
                PackageSectionHeader(
                    title = section,
                    selected = rows.count { it.checked },
                    total = rows.size
                )
            }
            itemsIndexed(items = rows, key = { _, row -> row.packageName }) { index, row ->
                PackageRow(
                    item = row,
                    index = index,
                    onToggle = onToggle
                )
            }
        }
        if (footer != null) {
            item(key = "footer") { footer() }
        }
    }
}

@Composable
private fun PackageSectionHeader(title: String, selected: Int, total: Int) {
    val d = LocalDesign.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = Spacing.m, bottom = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            style = d.type.labelCaps,
            color = d.colors.onSurfaceFaint,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text("$selected / $total", style = d.type.mono, color = d.colors.onSurfaceFaint)
    }
}

@Composable
private fun PackageRow(item: PackageItemUi, index: Int, onToggle: (String) -> Unit) {
    val d = LocalDesign.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(rememberStagger(index))
            .clip(RoundedCornerShape(Radius.md))
            .background(d.colors.surface1)
            .clickable(enabled = !item.blocked && !item.disabled) { onToggle(item.packageName) }
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CheckMark(checked = item.checked, enabled = !item.blocked && !item.disabled)
        Spacer(Modifier.size(Spacing.s))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = d.type.titleSmall,
                color = if (item.blocked) d.colors.onSurfaceFaint else d.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.packageName,
                style = d.type.mono,
                color = d.colors.onSurfaceFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            item.subtitle?.let { Text(it, style = d.type.bodySmall, color = d.colors.onSurfaceMuted) }
            if (item.blocked && item.blockedReason != null) {
                Text(item.blockedReason, style = d.type.bodySmall, color = d.colors.blocked)
            }
        }
        when {
            item.blocked -> {
                Spacer(Modifier.size(Spacing.xs))
                Badge("заблокирован", tone = Tone.BLOCKED)
            }
            item.disabled -> {
                Spacer(Modifier.size(Spacing.xs))
                Badge("отключён", tone = Tone.WARNING)
            }
        }
    }
}

@Composable
private fun CheckMark(checked: Boolean, enabled: Boolean) {
    val d = LocalDesign.current
    val bg by animateColorAsState(
        targetValue = if (checked && enabled) d.colors.accent else Color.Transparent,
        animationSpec = tween(160),
        label = "checkBg"
    )
    val scale by animateFloatAsState(
        targetValue = if (checked) 1f else 0.9f,
        animationSpec = TvMotion.Snappy,
        label = "checkScale"
    )
    Box(
        Modifier
            .size(24.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(Radius.sm))
            .background(bg)
            .then(
                if (checked && enabled) Modifier
                else Modifier.border(1.dp, if (enabled) d.colors.hairline else d.colors.surface3, RoundedCornerShape(Radius.sm))
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            CheckGlyph(color = d.colors.onAccent, size = 12.dp)
        }
    }
}

/** Галочка рисуется линиями — не зависит от наличия глифа в системном шрифте. */
@Composable
private fun CheckGlyph(color: Color, size: Dp = 14.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.16f
        drawLine(
            color = color,
            start = Offset(w * 0.16f, h * 0.55f),
            end = Offset(w * 0.42f, h * 0.80f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.42f, h * 0.80f),
            end = Offset(w * 0.86f, h * 0.24f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

/** Лупа для поля поиска — тоже нарисована, чтобы не зависеть от шрифта. */
@Composable
internal fun SearchGlyph(color: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawCircle(
            color = color,
            radius = w * 0.30f,
            center = Offset(w * 0.42f, h * 0.42f),
            style = Stroke(width = w * 0.13f)
        )
        drawLine(
            color = color,
            start = Offset(w * 0.64f, h * 0.64f),
            end = Offset(w * 0.90f, h * 0.90f),
            strokeWidth = w * 0.14f,
            cap = StrokeCap.Round
        )
    }
}

// ---------------------------------------------------------------------------
// Эффекты
// ---------------------------------------------------------------------------

/**
 * Размытие подложки. На API 31+ — настоящий RenderEffect; на API 28–30 размытия
 * нет, поэтому подкладывается полупрозрачный градиент, чтобы «стекло» не стало
 * просто дыркой в контенте. Применять к декоративным слоям, а не к тексту.
 */
@Composable
fun Modifier.frost(radius: Dp = 24.dp): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        this.background(
            Brush.verticalGradient(listOf(Color(0x14FFFFFF), Color(0x08FFFFFF)))
        )
    }
