package ru.tvCleaner.style.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ---------------------------------------------------------------------------
// Каркас
// ---------------------------------------------------------------------------

/**
 * Корневой каркас экрана. Тонкая обёртка над [AppScreen] для обратной совместимости
 * прошлой волны: системные отступы и фон живут в одном месте.
 */
@Composable
fun AppScaffold(
    modifier: Modifier = Modifier,
    topBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    AppScreen(modifier = modifier, topBar = topBar, content = content)
}

/** Медленно дышащие пятна акцента. У MINIMAL пятен нет — только чистый чёрный. */
@Composable
internal fun GradientMesh() {
    val d = LocalDesign.current
    val mesh = d.colors.mesh
    if (mesh.isEmpty()) return
    val drift = rememberPulse(min = 0f, periodMs = 16000)
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val w = size.width
                val h = size.height
                val top = Offset(w * 0.88f, h * (0.06f + 0.05f * drift))
                val bottom = Offset(w * (0.08f + 0.04f * drift), h * 0.86f)
                val rTop = w * 0.95f
                val rBottom = w * 1.05f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(mesh[0].copy(alpha = 0.30f), Color.Transparent),
                        center = top,
                        radius = rTop
                    ),
                    radius = rTop,
                    center = top
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(mesh[1].copy(alpha = 0.22f), Color.Transparent),
                        center = bottom,
                        radius = rBottom
                    ),
                    radius = rBottom,
                    center = bottom
                )
                if (mesh.size > 2) {
                    val mid = Offset(w * 0.5f, h * 0.45f)
                    val rMid = w * 0.8f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(mesh[2].copy(alpha = 0.14f), Color.Transparent),
                            center = mid,
                            radius = rMid
                        ),
                        radius = rMid,
                        center = mid
                    )
                }
            }
    )
}

// ---------------------------------------------------------------------------
// Верхняя панель и индикатор подключения
// ---------------------------------------------------------------------------

enum class ConnectionState { CONNECTED, CONNECTING, BLOCKED, OFFLINE }

@Composable
fun TopBar(
    title: String,
    state: ConnectionState,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null
) {
    val d = LocalDesign.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(
                Modifier
                    .size(Sizing.iconBadge)
                    .clip(CircleShape)
                    .background(d.colors.surface2)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("‹", style = d.type.title, color = d.colors.onSurface) }
            Spacer(Modifier.size(Spacing.s))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = d.type.title,
                color = d.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = d.type.bodySmall,
                    color = d.colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actions != null) {
            Spacer(Modifier.size(Spacing.xs))
            actions()
        }
        Spacer(Modifier.size(Spacing.xs))
        ConnectionPill(state)
    }
}

/** Самая часто читаемая деталь интерфейса: состояние связи с ТВ. */
@Composable
fun ConnectionPill(state: ConnectionState, modifier: Modifier = Modifier) {
    val d = LocalDesign.current
    val tone = when (state) {
        ConnectionState.CONNECTED -> Tone.SUCCESS
        ConnectionState.CONNECTING -> Tone.ACCENT
        ConnectionState.BLOCKED -> Tone.BLOCKED
        ConnectionState.OFFLINE -> Tone.NEUTRAL
    }
    val label = when (state) {
        ConnectionState.CONNECTED -> "Подключено"
        ConnectionState.CONNECTING -> "Подключение…"
        ConnectionState.BLOCKED -> "Заблокировано"
        ConnectionState.OFFLINE -> "Не подключено"
    }
    val color = tone.colorOf(d.colors)
    val filled = state == ConnectionState.BLOCKED
    val pulse = rememberPulse()
    val bg by animateColorAsState(
        targetValue = if (filled) d.colors.blocked else d.colors.surface2,
        animationSpec = tween(220),
        label = "pillBg"
    )
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .then(
                if (filled) Modifier
                else Modifier.border(1.dp, d.colors.hairline, CircleShape)
            )
            .padding(horizontal = Spacing.s, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(Sizing.dot)
                .clip(CircleShape)
                .background(
                    if (filled) d.colors.onBlocked
                    else if (state == ConnectionState.CONNECTING) color.copy(alpha = pulse)
                    else color
                )
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            style = d.type.label,
            color = if (filled) d.colors.onBlocked else color,
            maxLines = 1
        )
    }
}

// ---------------------------------------------------------------------------
// Поверхности
// ---------------------------------------------------------------------------

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    caption: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val d = LocalDesign.current
    val shape = RoundedCornerShape(Radius.card)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(Elevation.level1, shape, ambientColor = d.colors.shadow, spotColor = d.colors.shadow)
            .clip(shape)
            .background(d.colors.surface1)
            .then(
                if (d.colors.glassEnabled) Modifier
                else Modifier.border(1.dp, d.colors.hairline, shape)
            )
            .padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.s)
    ) {
        if (caption != null) {
            Text(caption.uppercase(), style = d.type.labelCaps, color = d.colors.onSurfaceFaint)
        }
        if (title != null) {
            Text(title, style = d.type.titleSmall, color = d.colors.onSurface)
        }
        content()
    }
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    content: @Composable ColumnScope.() -> Unit
) {
    val d = LocalDesign.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(Elevation.level2, shape, ambientColor = d.colors.shadow, spotColor = d.colors.shadow)
            .clip(shape)
            .background(if (d.colors.glassEnabled) d.colors.glassTint else d.colors.surface1)
            .drawBehind {
                if (d.colors.glassEnabled) {
                    drawRect(
                        Brush.verticalGradient(
                            colors = listOf(d.colors.glassHighlight, Color.Transparent),
                            endY = 56f
                        )
                    )
                }
            }
            .then(
                if (d.colors.glassEnabled) Modifier
                else Modifier.border(1.dp, d.colors.hairline, shape)
            )
            .padding(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.s)
    ) { content() }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    tone: Tone = Tone.NEUTRAL
) {
    val d = LocalDesign.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = d.type.bodySmall,
            color = d.colors.onSurfaceMuted,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.size(Spacing.s))
        Text(
            text = value,
            style = if (mono) d.type.mono else d.type.body,
            color = tone.colorOf(d.colors),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Крупное число + мелкая КАПС-метка. Основной способ показать счётчики. */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.NEUTRAL
) {
    val d = LocalDesign.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.lg))
            .background(d.colors.surface2)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
    ) {
        Text(
            text = label.uppercase(),
            style = d.type.labelCaps,
            color = d.colors.onSurfaceFaint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = d.type.displaySmall,
            color = tone.colorOf(d.colors),
            maxLines = 1
        )
    }
}

/** То же, но число «докручивается» — для баз моделей и количества пакетов. */
@Composable
fun AnimatedStatTile(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.NEUTRAL,
    suffix: String = ""
) {
    val d = LocalDesign.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.lg))
            .background(d.colors.surface2)
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
    ) {
        Text(
            text = label.uppercase(),
            style = d.type.labelCaps,
            color = d.colors.onSurfaceFaint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        AnimatedNumber(
            value = count,
            style = d.type.displaySmall,
            color = tone.colorOf(d.colors),
            suffix = suffix
        )
    }
}

// ---------------------------------------------------------------------------
// Кнопки
// ---------------------------------------------------------------------------

@Composable
private fun ButtonShell(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    loading: Boolean,
    container: Brush,
    contentColor: Color,
    shape: Shape,
    height: Dp,
    outlined: Boolean,
    glowColor: Color? = null
) {
    val d = LocalDesign.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val active = enabled && !loading
    val scale = rememberPressScale(pressed && active)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .then(
                if (glowColor != null && d.colors.glowEnabled) {
                    Modifier.shadow(Elevation.level2, shape, spotColor = glowColor)
                } else Modifier
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(if (active) Modifier.background(container) else Modifier.background(d.colors.surface2))
            .then(
                if (outlined && active) Modifier.border(1.dp, d.colors.hairline, shape)
                else Modifier
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = active,
                onClick = onClick
            )
            .padding(horizontal = Spacing.l),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = contentColor,
                strokeWidth = 2.dp
            )
            Spacer(Modifier.size(Spacing.s))
        }
        Text(
            text = text,
            style = d.type.titleSmall,
            color = if (active) contentColor else d.colors.onSurfaceFaint,
            maxLines = 1
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    val d = LocalDesign.current
    ButtonShell(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        loading = loading,
        container = SolidColor(d.colors.accent),
        contentColor = d.colors.onAccent,
        shape = RoundedCornerShape(Radius.lg),
        height = Sizing.button,
        outlined = false,
        glowColor = d.colors.accent
    )
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    val d = LocalDesign.current
    ButtonShell(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        loading = loading,
        container = SolidColor(d.colors.surface3),
        contentColor = d.colors.onSurface,
        shape = RoundedCornerShape(Radius.lg),
        height = Sizing.buttonSmall,
        outlined = true
    )
}

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    val d = LocalDesign.current
    ButtonShell(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        loading = loading,
        container = SolidColor(d.colors.danger),
        contentColor = d.colors.onBlocked,
        shape = RoundedCornerShape(Radius.lg),
        height = Sizing.button,
        outlined = false
    )
}
