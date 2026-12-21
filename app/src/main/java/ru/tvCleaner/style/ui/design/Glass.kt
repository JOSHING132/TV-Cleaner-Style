package ru.tvCleaner.style.ui.design

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin

/**
 * Стекло приложения.
 *
 * Дорогое размытие выполняется ОДИН раз на экран — в [GlassBackdrop]. Панели поверх
 * него только тонируют и подсвечивают кромку: размывать каждую плитку отдельно значит
 * уронить прокрутку на списках из 200 пакетов.
 *
 * На API 31+ [Modifier.blur] рисует через `RenderEffect.createBlurEffect` (Compose
 * использует его изнутри). На API 28–30 RenderEffect нет, поэтому [GlassBackdrop]
 * переключается на многослойный градиент, детерминированный шум и виньетку — это
 * читается как матовое стекло, а не как плоский серый прямоугольник.
 */

/** Общий размытый фон экрана. Ставить один раз, до контента. */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier, intensity: Float = 1f) {
    val d = LocalDesign.current
    val reduced = LocalReducedMotion.current
    val mode = Glass.modeFor(Build.VERSION.SDK_INT, reduced)
    val mesh = d.colors.mesh
    val blurDp = Glass.blurRadiusDp(intensity)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(d.colors.backdrop))
            .then(
                if (mode == GlassMode.BLUR && mesh.isNotEmpty()) {
                    Modifier.blur(blurDp.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else Modifier
            )
    ) {
        if (mesh.isNotEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        val spots = listOf(
                            Offset(w * 0.86f, h * 0.10f) to (mesh[0] to w * 0.95f),
                            Offset(w * 0.10f, h * 0.84f) to (mesh.getOrElse(1) { mesh[0] } to w * 1.05f),
                            Offset(w * 0.5f, h * 0.46f) to (mesh.getOrElse(2) { mesh[0] } to w * 0.8f)
                        )
                        spots.forEach { (center, pair) ->
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(pair.first.copy(alpha = 0.28f), Color.Transparent),
                                    center = center,
                                    radius = pair.second
                                ),
                                radius = pair.second,
                                center = center
                            )
                        }
                    }
            )
        }
        if (mode == GlassMode.FAUX) {
            Box(Modifier.fillMaxSize().drawBehind { drawFauxGlass(this.size) })
        }
    }
}

/**
 * Декоративная имитация матового стекла для API 28–30: мягкие полосы, мелкий
 * детерминированный шум и виньетка по краям. Ничего не анимируется, поэтому
 * при reduced-motion выглядит так же, но не стоит ни одного кадра.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFauxGlass(size: Size) {
    val w = size.width
    val h = size.height
    drawRect(
        Brush.verticalGradient(
            0f to Color(0x0FFFFFFF),
            0.45f to Color(0x00FFFFFF),
            1f to Color(0x14FFFFFF)
        )
    )
    // Виньетка: гасит края, чтобы стекло не сливалось с фоном.
    drawRect(
        Brush.radialGradient(
            colors = listOf(Color.Transparent, Color(0x33000000)),
            center = Offset(w / 2f, h / 2f),
            radius = maxOf(w, h) * 0.75f
        )
    )
    // Шум: 96 точек с детерминированными координатами — без Random, без аллокаций на кадр.
    val step = 96
    for (i in 0 until step) {
        val fx = abs(sin(i * 12.9898f) * 43758.5453f) % 1f
        val fy = abs(sin((i + 31) * 78.233f) * 43758.5453f) % 1f
        drawCircle(
            color = Color(0x0DFFFFFF),
            radius = 0.9f,
            center = Offset(fx * w, fy * h)
        )
    }
}

/**
 * Стеклянная поверхность: тень снизу, тонировка, светящаяся кромка сверху.
 * Контура в 1dp нет — глубина делается тенью и подсветкой.
 *
 * Текст на такой поверхности проверен на контраст (см. DESIGN.md): худший случай
 * приглушённого текста — 4.99:1, основного — 12.4:1.
 */
@Composable
fun Modifier.appGlass(
    shape: Shape,
    intensity: Float = 1f,
    tint: Color? = null
): Modifier {
    val d = LocalDesign.current
    val reduced = LocalReducedMotion.current
    val mode = Glass.modeFor(Build.VERSION.SDK_INT, reduced)
    val base = tint ?: d.colors.glassTint
    val fill = base.copy(alpha = Glass.tintAlpha(base.alpha, mode))
    val highlight = d.colors.glassHighlight
    return this
        .shadow(
            elevation = if (d.colors.glassEnabled) Elevation.level2 else 0.dp,
            shape = shape,
            ambientColor = d.colors.shadow,
            spotColor = d.colors.shadow
        )
        .clip(shape)
        .background(fill)
        .drawBehind {
            if (!d.colors.glassEnabled) return@drawBehind
            val h = size.height
            val w = size.width
            // Светящаяся кромка сверху: узкий градиент, а не рамка по периметру.
            drawRect(
                Brush.verticalGradient(
                    colors = listOf(highlight, Color.Transparent),
                    startY = 0f,
                    endY = (h * 0.28f).coerceAtLeast(18f)
                )
            )
            // Мягкая внутренняя тень снизу — «толщина» стекла.
            drawRect(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, d.colors.shadow.copy(alpha = 0.18f)),
                    startY = h * 0.72f,
                    endY = h
                )
            )
            if (mode == GlassMode.FAUX) {
                // Тонкая диагональная полоса блика — дешёвая замена преломлению.
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(Color(0x0FFFFFFF), Color.Transparent),
                        start = Offset(0f, 0f),
                        end = Offset(w * 0.55f, h * 0.55f)
                    )
                )
            }
        }
}

/** Высота стеклянной плитки по её роли. */
fun tileHeightFor(span: TileSpan): Dp = when (span) {
    TileSpan.HERO -> 156.dp
    TileSpan.WIDE -> 150.dp
    TileSpan.SQUARE -> 150.dp
}
