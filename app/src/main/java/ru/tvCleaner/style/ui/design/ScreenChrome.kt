package ru.tvCleaner.style.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Системные отступы: статус-бар, вырез, навигационная панель.
 *
 * Причина появления файла: шапка рисовалась под системным статус-баром и часы
 * накладывались на заголовок. Здесь это решается один раз и для всех экранов.
 */

/** Текущие системные отступы в dp. Значения всегда ≥ 0, даже если система молчит. */
@Composable
fun rememberChromeInsets(): ChromeInsetSpec {
    val statusBar = WindowInsets.statusBars.asPaddingValues()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues()
    val captionBar = WindowInsets.captionBar.asPaddingValues()
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    return ChromeInsets.resolve(
        statusBarTopDp = statusBar.calculateTopPadding().value,
        navigationBarBottomDp = navigationBar.calculateBottomPadding().value,
        captionBarBottomDp = captionBar.calculateBottomPadding().value,
        cutoutTopDp = cutout.calculateTopPadding().value,
        cutoutBottomDp = cutout.calculateBottomPadding().value,
        cutoutLeftDp = cutout.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr).value,
        cutoutRightDp = cutout.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr).value
    )
}

/** Пустой отступ ровно на высоту статус-бара (с учётом выреза). */
@Composable
fun AppStatusBarSpace() {
    val insets = rememberChromeInsets()
    Spacer(Modifier.height(insets.topDp.dp))
}

/** Модификатор для мест, где контент размечается вручную: сдвигает вниз под часы. */
@Composable
fun Modifier.appStatusBar(): Modifier = this.appChromePadding(bottom = false)

/**
 * Сдвиг от системных элементов. [top] — статус-бар и вырез, [bottom] — навигация,
 * caption bar и вырез. Горизонтальные отступы берутся из выреза.
 */
@Composable
fun Modifier.appChromePadding(top: Boolean = true, bottom: Boolean = true): Modifier {
    val insets = rememberChromeInsets()
    return this.padding(
        start = insets.leftDp.dp,
        end = insets.rightDp.dp,
        top = if (top) insets.topDp.dp else 0.dp,
        bottom = if (bottom) insets.bottomDp.dp else 0.dp
    )
}

/**
 * Корень экрана: единый фон, отступ под статус-бар сверху и под системный жест снизу,
 * боковые отступы выреза. Работает при нулевых инсетах (minSdk 28 без edge-to-edge).
 *
 * [topBar] размещается уже под статус-баром — собственных отступов ему добавлять не нужно.
 */
@Composable
fun AppScreen(
    modifier: Modifier = Modifier,
    topBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val d = LocalDesign.current
    val insets = rememberChromeInsets()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(d.colors.backdrop))
    ) {
        GradientMesh()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = insets.leftDp.dp + Spacing.gutter,
                    end = insets.rightDp.dp + Spacing.gutter,
                    top = insets.topDp.dp,
                    bottom = insets.bottomDp.dp
                )
        ) {
            if (topBar != null) {
                Spacer(Modifier.height(Spacing.s))
                topBar()
                Spacer(Modifier.height(Spacing.blockGap))
            }
            content()
        }
    }
}

/**
 * Готовая шапка приложения: логотип, заголовок с подзаголовком, слот действий
 * и индикатор подключения справа.
 *
 * Размещать внутри [AppScreen] или под [AppStatusBarSpace] — шапка не добавляет
 * верхний отступ сама, чтобы не получить двойной сдвиг.
 */
@Composable
fun AppTopBar(
    title: String,
    state: ConnectionState,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    logoText: String? = "TV",
    onBack: (() -> Unit)? = null,
    actions: (@Composable () -> Unit)? = null
) {
    val d = LocalDesign.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .size(Sizing.iconBadge)
                    .clip(CircleShape)
                    .background(d.colors.surface2)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Text("‹", style = d.type.title, color = d.colors.onSurface) }
            Spacer(Modifier.size(Spacing.s))
        }
        if (logoText != null) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(Brush.linearGradient(listOf(d.colors.accent, d.colors.accent.copy(alpha = 0.55f)))),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = logoText,
                    color = d.colors.onAccent,
                    fontSize = 16.sp,
                    maxLines = 1
                )
            }
            Spacer(Modifier.size(Spacing.s))
        }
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
