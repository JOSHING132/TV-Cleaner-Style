package ru.tvCleaner.style.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// ---------------------------------------------------------------------------
// Состояния
// ---------------------------------------------------------------------------

/**
 * Баннер состояния. [Tone.BLOCKED] — особый случай: заливка предельно яркая,
 * тёмный текст, замок и левая полоса. Его нельзя спутать с успехом.
 */
@Composable
fun StatusBanner(
    tone: Tone,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val d = LocalDesign.current
    val color = tone.colorOf(d.colors)
    val blocked = tone == Tone.BLOCKED
    val shape = RoundedCornerShape(Radius.card)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (blocked) d.colors.blocked else d.colors.surface2)
            .then(
                if (blocked) Modifier
                else Modifier.border(1.dp, color.copy(alpha = 0.35f), shape)
            )
            .padding(Spacing.m),
        verticalAlignment = Alignment.Top
    ) {
        if (blocked) {
            LockGlyph(color = d.colors.onBlocked)
            Spacer(Modifier.size(Spacing.s))
        } else {
            Box(
                Modifier
                    .size(Sizing.dot)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.size(Spacing.s))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(
                text = title,
                style = d.type.titleSmall,
                color = if (blocked) d.colors.onBlocked else d.colors.onSurface
            )
            if (message != null) {
                Text(
                    text = message,
                    style = d.type.bodySmall,
                    color = if (blocked) d.colors.onBlocked.copy(alpha = 0.86f) else d.colors.onSurfaceMuted
                )
            }
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.size(Spacing.xxs))
                Text(
                    text = actionLabel,
                    style = d.type.label,
                    color = if (blocked) d.colors.onBlocked else color,
                    modifier = Modifier.clickable(onClick = onAction)
                )
            }
        }
    }
}

/** Замок рисуется кодом: не зависит от иконочных библиотек и шрифтовых глифов. */
@Composable
private fun LockGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.14f, h * 0.42f),
            size = Size(w * 0.72f, h * 0.50f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
        )
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.27f, h * 0.12f),
            size = Size(w * 0.46f, h * 0.52f),
            style = Stroke(width = w * 0.13f)
        )
    }
}

@Composable
fun EmptyState(
    glyph: String,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val d = LocalDesign.current
    Column(
        modifier = modifier.fillMaxWidth().padding(Spacing.l),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.s)
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(d.colors.surface2),
            contentAlignment = Alignment.Center
        ) {
            Text(glyph, style = d.type.title, color = d.colors.onSurfaceFaint)
        }
        Text(title, style = d.type.titleSmall, color = d.colors.onSurface)
        Text(
            text = message,
            style = d.type.bodySmall,
            color = d.colors.onSurfaceMuted,
            modifier = Modifier.padding(horizontal = Spacing.s)
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.size(Spacing.xxs))
            Chip(text = actionLabel, onClick = onAction)
        }
    }
}

/** Скелетон загрузки: пульсирующие полосы. При reduced-motion просто статичные. */
@Composable
fun LoadingBlock(lines: Int = 3, modifier: Modifier = Modifier) {
    val d = LocalDesign.current
    val pulse = rememberPulse(min = 0.35f)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        repeat(lines.coerceAtLeast(1)) { index ->
            Box(
                Modifier
                    .fillMaxWidth(if (index == lines - 1) 0.6f else 1f)
                    .height(16.dp)
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(d.colors.surface3.copy(alpha = 0.5f + 0.5f * pulse))
            )
        }
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val d = LocalDesign.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = d.type.body.copy(color = d.colors.onSurface),
        cursorBrush = SolidColor(d.colors.accent),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(Radius.md))
                    .background(d.colors.surface2)
                    .padding(horizontal = Spacing.m, vertical = Spacing.s),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchGlyph(color = d.colors.onSurfaceFaint)
                Spacer(Modifier.size(Spacing.xs))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = d.type.body, color = d.colors.onSurfaceFaint)
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Text(
                        text = "×",
                        style = d.type.label,
                        color = d.colors.onSurfaceMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onValueChange("") }
                            .padding(Spacing.xxs)
                    )
                }
            }
        }
    )
}

// ---------------------------------------------------------------------------
// Подтверждение опасного действия
// ---------------------------------------------------------------------------

/**
 * Нижний лист подтверждения. В режиме [destructive] его нельзя закрыть тапом мимо
 * или кнопкой «назад» — только явным нажатием кнопки. Это осознанное ограничение.
 */
@Composable
fun ConfirmSheet(
    visible: Boolean,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelLabel: String = "Отмена",
    destructive: Boolean = false
) {
    if (!visible) return
    val d = LocalDesign.current
    Dialog(
        onDismissRequest = { if (!destructive) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !destructive,
            dismissOnClickOutside = !destructive,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(d.colors.shadow.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = null,
                    indication = null,
                    enabled = !destructive,
                    onClick = onDismiss
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(Spacing.s),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = Radius.hero, topEnd = Radius.hero, bottomStart = Radius.xl, bottomEnd = Radius.xl))
                    .background(d.colors.surface1)
                    .padding(Spacing.l),
                verticalArrangement = Arrangement.spacedBy(Spacing.m)
            ) {
                Box(
                    Modifier
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(d.colors.surface3)
                )
                Text(
                    text = title,
                    style = d.type.title,
                    color = if (destructive) d.colors.danger else d.colors.onSurface
                )
                Text(
                    message,
                    modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                    style = d.type.body,
                    color = d.colors.onSurfaceMuted
                )
                if (destructive) {
                    StatusBanner(
                        tone = Tone.BLOCKED,
                        title = "Подтверждение обязательно",
                        message = "Случайное закрытие отключено: подтвердите кнопкой ниже."
                    )
                }
                if (destructive) {
                    DangerButton(text = confirmLabel, onClick = onConfirm)
                } else {
                    PrimaryButton(text = confirmLabel, onClick = onConfirm)
                }
                SecondaryButton(text = cancelLabel, onClick = onDismiss)
            }
        }
    }
}
