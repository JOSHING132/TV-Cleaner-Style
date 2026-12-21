package ru.tvCleaner.style.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sin

/**
 * Bento-сетка главного экрана. Плитки вместо строк списка: крупная иконка, короткое
 * название, одна строка пояснения. На узком телефоне — 2 колонки, на широком — 3.
 *
 * Ширину плитки задаёт вызывающий через вес в [FlowRowScope]:
 * `Modifier.weight(TileLayout.spanColumns(TileSpan.WIDE, columns).toFloat())`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TileGrid(
    modifier: Modifier = Modifier,
    columns: Int = 0,
    content: @Composable FlowRowScope.() -> Unit
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val resolved = if (columns > 0) columns else TileLayout.columnCount(maxWidth.value)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(TileLayout.GAP_DP.dp),
            verticalArrangement = Arrangement.spacedBy(TileLayout.GAP_DP.dp),
            maxItemsInEachRow = resolved,
            content = content
        )
    }
}

/** Набор иконок плиток. Рисуются кодом: без иконочных зависимостей и шрифтовых глифов. */
enum class TileGlyph { Plug, Palette, Database, Broom, Sparkle, Brush, Restore, Gear, Book }

/**
 * Плитка главного экрана. Пружинное сжатие при нажатии, подсветка акцентом,
 * опциональный счётчик в углу. Текст не режется: не больше двух строк с многоточием.
 */
@Composable
fun AppTile(
    glyph: TileGlyph,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    span: TileSpan = TileSpan.SQUARE,
    badge: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val d = LocalDesign.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale = rememberPressScale(pressed && enabled)
    val shape = RoundedCornerShape(Radius.card)
    val highlight by animateColorAsState(
        targetValue = if (pressed && enabled) d.colors.accent.copy(alpha = 0.12f) else Color.Transparent,
        animationSpec = tween(160),
        label = "tileHighlight"
    )
    val height = tileHeightFor(span)

    Box(
        modifier = modifier
            .heightIn(min = height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .appGlass(shape = shape, intensity = if (span == TileSpan.HERO) 1f else 0.8f)
            .then(
                if (onClick != null && enabled) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
            .background(highlight, shape)
            .padding(Spacing.m)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                GlyphBadge(glyph = glyph, emphasized = span == TileSpan.HERO)
                if (badge != null) {
                    Text(
                        text = badge,
                        modifier = Modifier
                            .padding(start = Spacing.xxs)
                            .clip(CircleShape)
                            .background(d.colors.surface3.copy(alpha = 0.85f))
                            .padding(horizontal = Spacing.xs, vertical = 4.dp),
                        style = d.type.labelCaps,
                        color = d.colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(Spacing.s))
            Text(
                text = title,
                style = if (span == TileSpan.HERO) d.type.title else d.type.titleSmall,
                color = d.colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(Modifier.height(Spacing.xxs))
                Text(
                    text = subtitle,
                    style = d.type.bodySmall,
                    color = d.colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun GlyphBadge(glyph: TileGlyph, emphasized: Boolean) {
    val d = LocalDesign.current
    val box = if (emphasized) 48.dp else 40.dp
    Box(
        modifier = Modifier
            .size(box)
            .clip(RoundedCornerShape(if (emphasized) Radius.md else Radius.sm))
            .background(d.colors.accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        GlyphIcon(
            glyph = glyph,
            color = d.colors.accent,
            size = if (emphasized) 26.dp else 22.dp
        )
    }
}

/** Минималистичные иконки: линии и окружности, единая толщина штриха. */
@Composable
fun GlyphIcon(glyph: TileGlyph, color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = w * 0.09f
        when (glyph) {
            TileGlyph.Plug -> drawPlug(color, stroke)
            TileGlyph.Palette -> drawPalette(color, stroke)
            TileGlyph.Database -> drawDatabase(color, stroke)
            TileGlyph.Broom -> drawBroom(color, stroke)
            TileGlyph.Sparkle -> drawSparkle(color, stroke)
            TileGlyph.Brush -> drawBrush(color, stroke)
            TileGlyph.Restore -> drawRestore(color, stroke)
            TileGlyph.Gear -> drawGear(color, stroke)
            TileGlyph.Book -> drawBook(color, stroke)
        }
    }
}

private fun DrawScope.drawPlug(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawRoundRect(
        color = color,
        topLeft = Offset(w * 0.28f, h * 0.38f),
        size = Size(w * 0.44f, h * 0.34f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f, w * 0.12f),
        style = Stroke(stroke)
    )
    drawLine(color, Offset(w * 0.38f, h * 0.20f), Offset(w * 0.38f, h * 0.38f), stroke, StrokeCap.Round)
    drawLine(color, Offset(w * 0.62f, h * 0.20f), Offset(w * 0.62f, h * 0.38f), stroke, StrokeCap.Round)
    drawLine(color, Offset(w * 0.5f, h * 0.72f), Offset(w * 0.5f, h * 0.86f), stroke, StrokeCap.Round)
}

private fun DrawScope.drawPalette(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawCircle(color, radius = w * 0.32f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(stroke))
    listOf(
        Offset(w * 0.40f, h * 0.40f),
        Offset(w * 0.62f, h * 0.44f),
        Offset(w * 0.52f, h * 0.64f)
    ).forEach { drawCircle(color, radius = w * 0.05f, center = it) }
}

private fun DrawScope.drawDatabase(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawOval(
        color = color,
        topLeft = Offset(w * 0.26f, h * 0.22f),
        size = Size(w * 0.48f, h * 0.20f),
        style = Stroke(stroke)
    )
    drawLine(color, Offset(w * 0.26f, h * 0.32f), Offset(w * 0.26f, h * 0.74f), stroke)
    drawLine(color, Offset(w * 0.74f, h * 0.32f), Offset(w * 0.74f, h * 0.74f), stroke)
    drawArc(
        color = color,
        startAngle = 0f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(w * 0.26f, h * 0.64f),
        size = Size(w * 0.48f, h * 0.20f),
        style = Stroke(stroke)
    )
    drawLine(color, Offset(w * 0.26f, h * 0.53f), Offset(w * 0.74f, h * 0.53f), stroke * 0.8f)
}

private fun DrawScope.drawBroom(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawLine(color, Offset(w * 0.72f, h * 0.20f), Offset(w * 0.42f, h * 0.56f), stroke, StrokeCap.Round)
    val path = Path().apply {
        moveTo(w * 0.42f, h * 0.52f)
        lineTo(w * 0.22f, h * 0.84f)
        lineTo(w * 0.56f, h * 0.74f)
        close()
    }
    drawPath(path, color, style = Stroke(stroke))
    drawLine(color, Offset(w * 0.32f, h * 0.68f), Offset(w * 0.42f, h * 0.74f), stroke * 0.8f)
}

private fun DrawScope.drawSparkle(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    val big = Path().apply {
        moveTo(w * 0.46f, h * 0.14f)
        lineTo(w * 0.56f, h * 0.44f)
        lineTo(w * 0.84f, h * 0.52f)
        lineTo(w * 0.56f, h * 0.62f)
        lineTo(w * 0.46f, h * 0.90f)
        lineTo(w * 0.36f, h * 0.62f)
        lineTo(w * 0.10f, h * 0.52f)
        lineTo(w * 0.36f, h * 0.44f)
        close()
    }
    drawPath(big, color, style = Stroke(stroke))
    drawCircle(color, radius = w * 0.05f, center = Offset(w * 0.78f, h * 0.24f))
}

private fun DrawScope.drawBrush(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawLine(color, Offset(w * 0.74f, h * 0.24f), Offset(w * 0.34f, h * 0.64f), stroke, StrokeCap.Round)
    drawRoundRect(
        color = color,
        topLeft = Offset(w * 0.20f, h * 0.66f),
        size = Size(w * 0.18f, h * 0.18f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.06f, w * 0.06f),
        style = Stroke(stroke)
    )
    drawLine(color, Offset(w * 0.60f, h * 0.22f), Offset(w * 0.76f, h * 0.38f), stroke, StrokeCap.Round)
}

private fun DrawScope.drawRestore(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawArc(
        color = color,
        startAngle = 40f,
        sweepAngle = 290f,
        useCenter = false,
        topLeft = Offset(w * 0.24f, h * 0.24f),
        size = Size(w * 0.52f, h * 0.52f),
        style = Stroke(stroke, cap = StrokeCap.Round)
    )
    val path = Path().apply {
        moveTo(w * 0.22f, h * 0.30f)
        lineTo(w * 0.34f, h * 0.22f)
        lineTo(w * 0.30f, h * 0.44f)
        close()
    }
    drawPath(path, color, style = Stroke(stroke))
    drawCircle(color, radius = w * 0.045f, center = Offset(w * 0.5f, h * 0.5f))
}

private fun DrawScope.drawGear(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawCircle(color, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(stroke))
    repeat(6) { index ->
        val angle = Math.toRadians((index * 60).toDouble())
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r1 = w * 0.26f
        val r2 = w * 0.40f
        drawLine(
            color = color,
            start = Offset(cx + (r1 * kotlin.math.cos(angle)).toFloat(), cy + (r1 * kotlin.math.sin(angle)).toFloat()),
            end = Offset(cx + (r2 * kotlin.math.cos(angle)).toFloat(), cy + (r2 * kotlin.math.sin(angle)).toFloat()),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawBook(color: Color, stroke: Float) {
    val w = size.width
    val h = size.height
    drawRoundRect(
        color = color,
        topLeft = Offset(w * 0.16f, h * 0.22f),
        size = Size(w * 0.68f, h * 0.56f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.08f, w * 0.08f),
        style = Stroke(stroke)
    )
    drawLine(color, Offset(w * 0.5f, h * 0.24f), Offset(w * 0.5f, h * 0.76f), stroke * 0.8f)
    drawLine(color, Offset(w * 0.26f, h * 0.40f), Offset(w * 0.42f, h * 0.40f), stroke * 0.7f)
    drawLine(color, Offset(w * 0.58f, h * 0.40f), Offset(w * 0.74f, h * 0.40f), stroke * 0.7f)
}
