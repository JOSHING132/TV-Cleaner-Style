package ru.tvCleaner.style.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Токены дизайн-системы. Ни один экран не должен хардкодить цвет, отступ или размер шрифта —
 * всё берётся из [LocalDesign]. Тёмная тема первична: светлых вариантов нет.
 */

// ---------------------------------------------------------------------------
// Цвета
// ---------------------------------------------------------------------------

/**
 * Цветовые роли. Пары «текст на фоне» проверены на WCAG AA (см. DESIGN.md):
 * onSurface/surface1 ≥ 15:1, muted/surface1 ≥ 9:1, accent/surface1 ≥ 6:1.
 *
 * [blocked] — отдельная роль для fail-closed состояний («изменения заблокированы»).
 * Она не является оттенком [danger]: danger — это действие, которое пользователь может
 * подтвердить, blocked — отказ системы, который подтвердить нельзя.
 */
@Immutable
data class TvColors(
    val backdrop: List<Color>,
    val mesh: List<Color>,
    val surface1: Color,
    val surface2: Color,
    val surface3: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val onSurfaceFaint: Color,
    val accent: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val blocked: Color,
    val onBlocked: Color,
    val hairline: Color,
    val glassTint: Color,
    val glassHighlight: Color,
    val shadow: Color,
    val glassEnabled: Boolean,
    val glowEnabled: Boolean
)

// ---------------------------------------------------------------------------
// Геометрия
// ---------------------------------------------------------------------------

/** Шкала отступов, кратная 4. Всё расстояние на экране — из неё. */
object Spacing {
    val xxs: Dp = 4.dp
    val xs: Dp = 8.dp
    val s: Dp = 12.dp
    val m: Dp = 16.dp
    val l: Dp = 20.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp

    /** Боковое поле экрана. 22dp — между «щедрыми» 20 и 24, комфортно на 360dp ширины. */
    val gutter: Dp = 22.dp

    /** Вертикальный ритм между смысловыми блоками. */
    val blockGap: Dp = 18.dp
}

/** Радиусы. Карточки 28–32dp, мелкие элементы 12–16dp. */
object Radius {
    val sm: Dp = 12.dp
    val md: Dp = 16.dp
    val lg: Dp = 20.dp
    val xl: Dp = 24.dp
    val card: Dp = 28.dp
    val hero: Dp = 32.dp
}

/** Высоты «мягкой» тени. Используются в Modifier.shadow, не в Material elevation. */
object Elevation {
    val level1: Dp = 6.dp
    val level2: Dp = 14.dp
    val level3: Dp = 26.dp
}

/** Фиксированные размеры, чтобы строки списков не «прыгали». */
object Sizing {
    val button: Dp = 54.dp
    val buttonSmall: Dp = 46.dp
    val rowMin: Dp = 56.dp
    val iconBadge: Dp = 40.dp
    val dot: Dp = 8.dp
    val stepMarker: Dp = 26.dp
    val progressBar: Dp = 4.dp
}

// ---------------------------------------------------------------------------
// Типографика
// ---------------------------------------------------------------------------

/**
 * Шкала с контрастом начертаний: крупные плотные числа для счётчиков, мелкие
 * разреженные КАПС-метки для служебного текста, спокойный body между ними.
 * Не позволять всем строкам быть bodyMedium — это и есть «старый» вид.
 */
@Immutable
data class TvType(
    val display: TextStyle,
    val displaySmall: TextStyle,
    val title: TextStyle,
    val titleSmall: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val labelCaps: TextStyle,
    val mono: TextStyle
)

val TvTypeSpec = TvType(
    display = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 46.sp,
        lineHeight = 48.sp,
        letterSpacing = (-0.01).em
    ),
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.em
    ),
    title = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.01).em
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.em
    ),
    body = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.em
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.005.em
    ),
    label = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.02.em
    ),
    labelCaps = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.06.em
    ),
    mono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.02.em
    )
)

// ---------------------------------------------------------------------------
// Токен-набор и CompositionLocal
// ---------------------------------------------------------------------------

@Immutable
data class TvTokens(
    val colors: TvColors,
    val type: TvType = TvTypeSpec
)

/** Текущая тема оформления. Задаётся через `TvDesign(appearance) { ... }`. */
val LocalDesign = staticCompositionLocalOf<TvTokens> {
    error("LocalDesign не предоставлен: оберните UI в TvDesign(appearance) { }")
}

/**
 * Семантическая «интонация» элемента: одна система на бейджи, чипы, баннеры и плитки.
 * [BLOCKED] — явный вариант fail-closed состояния, визуально несовместимый с успехом.
 */
enum class Tone { NEUTRAL, ACCENT, SUCCESS, WARNING, DANGER, BLOCKED }

fun Tone.colorOf(colors: TvColors): Color = when (this) {
    Tone.NEUTRAL -> colors.onSurfaceMuted
    Tone.ACCENT -> colors.accent
    Tone.SUCCESS -> colors.success
    Tone.WARNING -> colors.warning
    Tone.DANGER -> colors.danger
    Tone.BLOCKED -> colors.blocked
}
