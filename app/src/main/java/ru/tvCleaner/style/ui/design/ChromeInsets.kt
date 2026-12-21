package ru.tvCleaner.style.ui.design

/**
 * Чистый расчёт системных отступов. Compose умеет отдавать инсеты, но правило
 * «что из них главнее и что делать, если система отдала мусор» должно быть
 * проверяемым без устройства — поэтому оно живёт здесь.
 */
data class ChromeInsetSpec(
    val topDp: Float,
    val bottomDp: Float,
    val leftDp: Float,
    val rightDp: Float
) {
    companion object {
        val Zero = ChromeInsetSpec(0f, 0f, 0f, 0f)
    }
}

object ChromeInsets {

    /**
     * Сводит инсеты разных источников в один набор.
     *
     * - сверху берётся максимум из статус-бара и выреза (на Pixel 10 Pro вырез выше
     *   статус-бара, и именно это давало наложение шапки на часы);
     * - снизу — максимум из навигационной панели, caption bar и выреза;
     * - по бокам — только вырез: боковые инсеты навигации в портрете нулевые.
     *
     * Отрицательные, NaN и бесконечные значения приводятся к 0: при выключенном
     * edge-to-edge (minSdk 28) система может не отдать ничего, и это не должно
     * ломать раскладку.
     */
    fun resolve(
        statusBarTopDp: Float,
        navigationBarBottomDp: Float,
        captionBarBottomDp: Float = 0f,
        cutoutTopDp: Float = 0f,
        cutoutBottomDp: Float = 0f,
        cutoutLeftDp: Float = 0f,
        cutoutRightDp: Float = 0f
    ): ChromeInsetSpec = ChromeInsetSpec(
        topDp = maxOf(sanitize(statusBarTopDp), sanitize(cutoutTopDp)),
        bottomDp = maxOf(
            sanitize(navigationBarBottomDp),
            sanitize(captionBarBottomDp),
            sanitize(cutoutBottomDp)
        ),
        leftDp = sanitize(cutoutLeftDp),
        rightDp = sanitize(cutoutRightDp)
    )

    private fun sanitize(value: Float): Float =
        if (value.isFinite() && value > 0f) value else 0f
}
