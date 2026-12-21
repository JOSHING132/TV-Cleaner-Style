package ru.tvCleaner.style.ui.design

import android.os.Build

/**
 * Чистые правила «настоящее стекло или дешёвый фоллбэк». Вынесено из Compose, чтобы
 * решение по SDK и режиму движения было проверяемо тестами, а не глазами на устройстве.
 */

enum class GlassMode {
    /** API 31+: настоящий размытый бэкдроп через RenderEffect. */
    BLUR,

    /** API 28–30: многослойный градиент, шум и виньетка вместо размытия. */
    FAUX
}

object Glass {

    /** Первый API с RenderEffect. */
    const val BLUR_MIN_SDK = Build.VERSION_CODES.S

    /** Базовая сила размытия, dp. */
    const val BASE_BLUR_DP = 22f

    /**
     * Режим отрисовки стекла.
     *
     * При включённом reduced-motion размытие отключается осознанно: анимированный
     * бэкдроп под размытием — лишняя нагрузка, а статичное матовое стекло выглядит
     * ровно так же. Поэтому [FAUX], а не [BLUR].
     */
    fun modeFor(sdkInt: Int, reducedMotion: Boolean): GlassMode =
        if (sdkInt >= BLUR_MIN_SDK && !reducedMotion) GlassMode.BLUR else GlassMode.FAUX

    /** Сила размытия в dp для [intensity] 0..1 с защитой от крайностей. */
    fun blurRadiusDp(intensity: Float): Float {
        val safe = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 0f
        return BASE_BLUR_DP * (0.35f + 0.65f * safe)
    }

    /**
     * Непрозрачность тонировки стекла. Фоллбэк плотнее: без размытия полупрозрачный
     * слой читается как «мусор под стеклом», а не как матовое стекло.
     */
    fun tintAlpha(baseAlpha: Float, mode: GlassMode): Float {
        val safe = if (baseAlpha.isFinite()) baseAlpha.coerceIn(0f, 1f) else 0f
        return when (mode) {
            GlassMode.BLUR -> safe
            GlassMode.FAUX -> (safe + (1f - safe) * 0.35f).coerceIn(0f, 0.95f)
        }
    }
}
