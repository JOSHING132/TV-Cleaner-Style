package ru.tvCleaner.style.ui.design

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/**
 * Мotion-словарь приложения. Все анимации живут здесь, чтобы поведение было одинаковым
 * на всех экранах и чтобы [LocalReducedMotion] учитывался в одном месте.
 */
object TvMotion {

    /** Нажатие: быстро вниз, мягкий возврат. */
    val Press: SpringSpec<Float> = spring(dampingRatio = 0.55f, stiffness = 900f)

    /** Обычное появление/смена состояния. */
    val Standard: SpringSpec<Float> = spring(dampingRatio = 0.9f, stiffness = 420f)

    /** Спокойные, «дорогие» переходы (большие панели, счётчики). */
    val Gentle: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 260f)

    /** Быстрый отклик для мелких элементов (чипы, точки). */
    val Snappy: SpringSpec<Float> = spring(dampingRatio = 0.75f, stiffness = 700f)

    const val PRESS_SCALE = 0.97f
    const val STAGGER_STEP_MS = 40
    const val MAX_STAGGERED_ITEMS = 8
    const val ENTER_MS = 320
    const val EXIT_MS = 180

    /** Сколько ждать перед появлением элемента с индексом [index] в списке. */
    fun staggerDelayMs(index: Int): Int =
        index.coerceIn(0, MAX_STAGGERED_ITEMS) * STAGGER_STEP_MS
}

/**
 * Глобальный флаг «уменьшить движение». Ставится один раз в корне (системная настройка
 * или пользовательский переключатель). Все анимированные компоненты обязаны его читать.
 */
val LocalReducedMotion = compositionLocalOf { false }

/** Масштаб нажатия для кнопок и плиток: 1.0 → [TvMotion.PRESS_SCALE] → 1.0. */
@Composable
fun rememberPressScale(pressed: Boolean): Float {
    val reduced = LocalReducedMotion.current
    val target = if (pressed && !reduced) TvMotion.PRESS_SCALE else 1f
    val scale by animateFloatAsState(
        targetValue = target,
        animationSpec = TvMotion.Press,
        label = "pressScale"
    )
    return if (reduced) 1f else scale
}

/** Мягкая пульсация для «живых» индикаторов (точка подключения, скелетоны). */
@Composable
fun rememberPulse(min: Float = 0.35f, periodMs: Int = 900): Float {
    if (LocalReducedMotion.current) return 1f
    val transition = rememberInfiniteTransition(label = "pulse")
    val value by transition.animateFloat(
        initialValue = min,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = periodMs, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseValue"
    )
    return value
}

/**
 * Модификатор каскадного появления элемента списка: alpha 0→1 и подъём на 12dp.
 * Применять к содержимому элемента, а не к самому LazyColumn.
 */
@Composable
fun rememberStagger(index: Int): Modifier {
    if (LocalReducedMotion.current) return Modifier
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(index) { started = true }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(
            durationMillis = TvMotion.ENTER_MS,
            delayMillis = TvMotion.staggerDelayMs(index),
            easing = FastOutSlowInEasing
        ),
        label = "stagger"
    )
    return Modifier
        .alpha(progress)
        .offset(y = ((1f - progress) * 12f).dp)
}

/**
 * Переход между экранами. Вызывать так:
 * `AnimatedContent(targetState = screen, transitionSpec = { slideFade(reducedMotion) })`.
 */
fun <S> AnimatedContentTransitionScope<S>.slideFade(reducedMotion: Boolean): ContentTransform =
    if (reducedMotion) {
        fadeIn(tween(120)) togetherWith fadeOut(tween(120))
    } else {
        (fadeIn(tween(TvMotion.ENTER_MS, easing = FastOutSlowInEasing)) +
            slideInHorizontally(tween(TvMotion.ENTER_MS, easing = FastOutSlowInEasing)) { it / 12 }) togetherWith
            (fadeOut(tween(TvMotion.EXIT_MS)) +
                slideOutHorizontally(tween(TvMotion.EXIT_MS)) { -it / 24 })
    }

/** Число, которое «докручивается» до нового значения. Для счётчиков моделей и пакетов. */
@Composable
fun AnimatedNumber(
    value: Int,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    suffix: String = ""
) {
    val reduced = LocalReducedMotion.current
    val animated = remember { Animatable(0f) }
    LaunchedEffect(value, reduced) {
        if (reduced) animated.snapTo(value.toFloat())
        else animated.animateTo(value.toFloat(), TvMotion.Gentle)
    }
    val shown = if (reduced) value else animated.value.toInt()
    Text(text = "$shown$suffix", style = style, color = color, modifier = modifier)
}
