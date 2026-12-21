package ru.tvCleaner.style.ui.design

/**
 * Чистая геометрия bento-сетки главного экрана: сколько колонок и сколько колонок
 * занимает плитка. Без Compose — чтобы раскладка на узком экране проверялась тестами.
 */

/** Роль плитки в сетке. */
enum class TileSpan {
    /** Во всю ширину: подключение к ТВ. */
    HERO,

    /** Две трети на широком экране. */
    WIDE,

    /** Одна колонка. */
    SQUARE
}

object TileLayout {
    /** Зазор между плитками. */
    const val GAP_DP = 12f

    /** Уже этой ширины плитка начинает резать подписи — колонок должно быть меньше. */
    const val MIN_TILE_WIDTH_DP = 132f

    /** Ниже этой ширины экрана даже две колонки нечитаемы. */
    const val SINGLE_COLUMN_BELOW_DP = 300f

    /** С этой ширины хватает трёх колонок. */
    const val THREE_COLUMNS_FROM_DP = 560f

    /**
     * Число колонок для доступной ширины контента (уже без боковых полей).
     * Узкий телефон — 2 колонки, планшет/складной — 3, совсем узкий экран — 1.
     */
    fun columnCount(widthDp: Float): Int = when {
        !widthDp.isFinite() || widthDp <= 0f -> 1
        widthDp < SINGLE_COLUMN_BELOW_DP -> 1
        widthDp < THREE_COLUMNS_FROM_DP -> 2
        else -> 3
    }

    /** Сколько колонок занимает плитка при данном числе колонок сетки. */
    fun spanColumns(span: TileSpan, columns: Int): Int {
        val safeColumns = columns.coerceIn(1, 6)
        return when (span) {
            TileSpan.HERO -> safeColumns
            TileSpan.WIDE -> if (safeColumns >= 3) 2 else safeColumns
            TileSpan.SQUARE -> 1
        }
    }

    /** Ширина одной колонки в dp для [columns] колонок с зазором [gapDp]. */
    fun columnWidthDp(widthDp: Float, columns: Int, gapDp: Float = GAP_DP): Float {
        val safeColumns = columns.coerceIn(1, 6)
        val safeWidth = if (widthDp.isFinite() && widthDp > 0f) widthDp else 0f
        return ((safeWidth - gapDp * (safeColumns - 1)) / safeColumns).coerceAtLeast(0f)
    }

    /** Ширина плитки в dp. */
    fun tileWidthDp(
        widthDp: Float,
        span: TileSpan,
        columns: Int,
        gapDp: Float = GAP_DP
    ): Float {
        val occupied = spanColumns(span, columns)
        val unit = columnWidthDp(widthDp, columns, gapDp)
        return unit * occupied + gapDp * (occupied - 1)
    }
}

// ---------------------------------------------------------------------------
// Текст и бейдж внутри плитки
// ---------------------------------------------------------------------------

/** Прямоугольная зона внутри контента плитки, в dp от её левого верхнего угла. */
data class TileZone(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    /** Пересечение с ненулевой площадью. Касание краями пересечением не считается. */
    fun overlaps(other: TileZone): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}

/**
 * Решение по тексту плитки: размер и число строк заголовка, видимость подписи
 * и место бейджа. Все числа — в dp/sp, получены без Compose, поэтому проверяются JVM-тестами.
 */
data class TileTextPlan(
    val contentWidthDp: Float,
    val contentHeightDp: Float,
    val titleSizeSp: Float,
    val titleLineHeightSp: Float,
    val titleMaxLines: Int,
    val subtitleSizeSp: Float,
    val subtitleLineHeightSp: Float,
    val subtitleMaxLines: Int,
    val subtitleVisible: Boolean,
    val badgeLabel: String?,
    val badgeWidthDp: Float,
    val badgeHeightDp: Float,
    val iconZone: TileZone,
    val badgeZone: TileZone?,
    val titleZone: TileZone,
    val subtitleZone: TileZone?
) {
    /** Бейдж не наезжает на иконку. */
    val badgeOverlapsIcon: Boolean get() = badgeZone != null && badgeZone.overlaps(iconZone)

    /** Бейдж не наезжает на заголовок. */
    val badgeOverlapsTitle: Boolean get() = badgeZone != null && badgeZone.overlaps(titleZone)

    /** Бейдж не наезжает на подпись. */
    val badgeOverlapsSubtitle: Boolean
        get() = badgeZone != null && subtitleZone != null && badgeZone.overlaps(subtitleZone)

    /** Бейдж не вылезает за правый край контента. */
    val badgeFits: Boolean
        get() = badgeZone == null || badgeZone.right <= contentWidthDp + TileText.EPSILON_DP

    /** Итоговый инвариант: бейдж ничего не перекрывает и никуда не вылезает. */
    val badgeClean: Boolean
        get() = !badgeOverlapsIcon && !badgeOverlapsTitle && !badgeOverlapsSubtitle && badgeFits
}

/**
 * Раскладка текста и бейджа плитки. Бейдж живёт в отдельной зоне справа сверху —
 * рядом с иконкой, а не поверх неё. Если места рядом с иконкой нет, бейдж не рисуется
 * вовсе: лучше без цифры, чем цифра поверх глифа или заголовка.
 */
object TileText {
    /** Поле плитки (совпадает с `Spacing.m`). */
    const val PADDING_DP = 16f

    /** Зазор между верхним рядом (иконка + бейдж) и блоком текста. */
    const val TEXT_GAP_DP = 12f

    /** Максимальная ширина бейджа: «79» и «6» влезают, «79 подтверждено» — уже нет. */
    const val BADGE_MAX_WIDTH_DP = 40f

    /** Высота бейджа. */
    const val BADGE_HEIGHT_DP = 22f

    /** Горизонтальное поле внутри бейджа. */
    const val BADGE_H_PADDING_DP = 6f

    /** Минимальный зазор между иконкой и бейджем. */
    const val BADGE_GAP_DP = 8f

    /** Шрифт бейджа — `labelCaps` = 11sp. */
    const val BADGE_FONT_SP = 11f

    const val EPSILON_DP = 0.5f

    private const val SQUARE_ICON_DP = 40f
    private const val HERO_ICON_DP = 48f

    /** Шкала заголовка плитки: (размер, межстрочный). Шаг вниз — прежде чем обрезать. */
    private val SQUARE_TITLE_SCALE = listOf(17f to 22f, 15f to 20f, 13f to 18f)
    private val HERO_TITLE_SCALE = listOf(22f to 27f, 19f to 24f, 17f to 22f)

    /** Шкала подписи. */
    private val SUBTITLE_SCALE = listOf(13f to 18f, 12f to 16f)

    /** Компактная метка бейджа: только число, без слова-пояснения. */
    fun badgeLabelFor(count: Int): String = when {
        count <= 0 -> ""
        count < 1000 -> count.toString()
        else -> "${count / 1000}к+"
    }

    /** Ширина бейджа под метку, ограниченная [BADGE_MAX_WIDTH_DP]. */
    fun badgeWidthFor(label: String): Float {
        if (label.isEmpty()) return 0f
        val text = SegmentLayout.estimateTextWidthDp(label, BADGE_FONT_SP)
        return (text + 2f * BADGE_H_PADDING_DP).coerceIn(24f, BADGE_MAX_WIDTH_DP)
    }

    /** Сколько строк займёт [text] при ширине [widthDp] и размере [fontSp] (1..2). */
    fun lineCountFor(text: String, widthDp: Float, fontSp: Float): Int {
        if (text.isBlank()) return 1
        if (widthDp <= 0f) return 2
        val measured = SegmentLayout.estimateTextWidthDp(text, fontSp)
        if (measured <= widthDp) return 1
        return if (measured <= widthDp * 2f) 2 else 2
    }

    /**
     * План текста плитки. [contentWidthDp] и [contentHeightDp] — уже без поля плитки.
     */
    fun plan(
        contentWidthDp: Float,
        contentHeightDp: Float,
        span: TileSpan,
        title: String,
        subtitle: String? = null,
        badge: String? = null
    ): TileTextPlan {
        val w = if (contentWidthDp.isFinite() && contentWidthDp > 0f) contentWidthDp else 0f
        val h = if (contentHeightDp.isFinite() && contentHeightDp > 0f) contentHeightDp else 0f
        val hero = span == TileSpan.HERO
        val iconDp = if (hero) HERO_ICON_DP else SQUARE_ICON_DP

        val label = badge?.takeIf { it.isNotBlank() }
        val badgeW = label?.let { badgeWidthFor(it) } ?: 0f
        val badgeFitsBesideIcon = label != null && badgeW > 0f &&
            iconDp + BADGE_GAP_DP + badgeW <= w + EPSILON_DP

        val badgeZone = if (badgeFitsBesideIcon) {
            TileZone(
                left = w - badgeW,
                top = 0f,
                right = w,
                bottom = BADGE_HEIGHT_DP
            )
        } else null

        val iconZone = TileZone(0f, 0f, iconDp.coerceAtMost(w), iconDp)
        val textTop = maxOf(iconDp, if (badgeZone != null) BADGE_HEIGHT_DP else 0f) + TEXT_GAP_DP
        val textBudget = (h - textTop).coerceAtLeast(0f)

        val scale = if (hero) HERO_TITLE_SCALE else SQUARE_TITLE_SCALE
        val chosen = chooseTitle(scale, title, w, textBudget, subtitle)
        val titleLines = chosen.third
        val titleHeight = titleLines * chosen.second

        val subtitleZone: TileZone?
        val subtitleVisible: Boolean
        if (chosen.fourth != null) {
            val (subSize, subLine) = chosen.fourth
            val subLines = lineCountFor(subtitle ?: "", w, subSize)
            val subTop = textTop + titleHeight + 4f
            val subHeight = subLines * subLine
            subtitleZone = TileZone(0f, subTop, w, subTop + subHeight)
            subtitleVisible = true
            return TileTextPlan(
                contentWidthDp = w,
                contentHeightDp = h,
                titleSizeSp = chosen.first,
                titleLineHeightSp = chosen.second,
                titleMaxLines = titleLines,
                subtitleSizeSp = subSize,
                subtitleLineHeightSp = subLine,
                subtitleMaxLines = subLines,
                subtitleVisible = subtitleVisible,
                badgeLabel = if (badgeZone != null) label else null,
                badgeWidthDp = if (badgeZone != null) badgeW else 0f,
                badgeHeightDp = if (badgeZone != null) BADGE_HEIGHT_DP else 0f,
                iconZone = iconZone,
                badgeZone = badgeZone,
                titleZone = TileZone(0f, textTop, w, textTop + titleHeight),
                subtitleZone = subtitleZone
            )
        }
        subtitleZone = null
        subtitleVisible = false
        return TileTextPlan(
            contentWidthDp = w,
            contentHeightDp = h,
            titleSizeSp = chosen.first,
            titleLineHeightSp = chosen.second,
            titleMaxLines = titleLines,
            subtitleSizeSp = SUBTITLE_SCALE.first().first,
            subtitleLineHeightSp = SUBTITLE_SCALE.first().second,
            subtitleMaxLines = 0,
            subtitleVisible = subtitleVisible,
            badgeLabel = if (badgeZone != null) label else null,
            badgeWidthDp = if (badgeZone != null) badgeW else 0f,
            badgeHeightDp = if (badgeZone != null) BADGE_HEIGHT_DP else 0f,
            iconZone = iconZone,
            badgeZone = badgeZone,
            titleZone = TileZone(0f, textTop, w, textTop + titleHeight),
            subtitleZone = subtitleZone
        )
    }

    /**
     * Подбор размера заголовка: берём самый крупный шаг шкалы, при котором заголовок
     * занимает не больше двух строк и вместе с подписью влезает в [textBudget].
     * Четвёртый элемент — выбранная шкала подписи или null, если подпись не помещается.
     */
    private fun chooseTitle(
        scale: List<Pair<Float, Float>>,
        title: String,
        widthDp: Float,
        textBudget: Float,
        subtitle: String?
    ): ChosenTitle {
        var fallback: ChosenTitle? = null
        scale.forEach { (size, lineHeight) ->
            val lines = lineCountFor(title, widthDp, size)
            val titleHeight = lines * lineHeight
            if (titleHeight > textBudget) return@forEach
            val fit = pickSubtitle(subtitle, widthDp, textBudget - titleHeight)
            val candidate = ChosenTitle(size, lineHeight, lines, fit)
            if (fallback == null) fallback = candidate
            if (fit != null) return candidate
        }
        return fallback ?: ChosenTitle(
            scale.last().first,
            scale.last().second,
            2,
            null
        )
    }

    /** Подпись: сначала две строки, потом одна, иначе не показываем. */
    private fun pickSubtitle(
        subtitle: String?,
        widthDp: Float,
        budget: Float
    ): Pair<Float, Float>? {
        if (subtitle.isNullOrBlank()) return null
        val usable = budget - 4f
        SUBTITLE_SCALE.forEach { (size, lineHeight) ->
            val lines = lineCountFor(subtitle, widthDp, size)
            if (lines * lineHeight <= usable) return size to lineHeight
        }
        return null
    }
}

/** Выбранный размер заголовка: размер, межстрочный, число строк, шкала подписи. */
private data class ChosenTitle(
    val first: Float,
    val second: Float,
    val third: Int,
    val fourth: Pair<Float, Float>?
)
