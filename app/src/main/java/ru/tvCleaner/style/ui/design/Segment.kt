package ru.tvCleaner.style.ui.design

/**
 * Чистая геометрия сегментированного контроля. Никаких Compose-зависимостей:
 * это позволяет покрыть решения («какая подпись влезает», «нужна ли прокрутка»)
 * обычными JVM-тестами, без Robolectric и без реального измерения шрифта.
 */

/** Один сегмент: полная подпись и, при необходимости, сокращённая для узких экранов. */
data class Segment(
    val id: String,
    val label: String,
    val shortLabel: String? = null
)

/** Удобная фабрика для простых случаев без сокращений. */
fun segmentsOf(vararg labels: String): List<Segment> =
    labels.mapIndexed { index, label -> Segment(id = "seg$index", label = label) }

/** Измеренная (или оценённая) ширина подписей в dp. */
data class MeasuredSegment(
    val label: String,
    val labelWidthDp: Float,
    val shortLabel: String?,
    val shortWidthDp: Float
)

/**
 * Решение по раскладке. [singleLine] — инвариант: подписи никогда не переносятся,
 * поэтому в списке не может появиться подпись с переводом строки.
 */
data class SegmentPlan(
    val labels: List<String>,
    val cellWidthsDp: List<Float>,
    val scrollable: Boolean,
    val totalWidthDp: Float,
    val singleLine: Boolean = true
)

object SegmentLayout {
    /** Зазор между капсулами. */
    const val GAP_DP = 4f

    /** Внутреннее поле контейнера. */
    const val ROW_PADDING_DP = 4f

    /** Горизонтальный паддинг внутри каждой капсулы (симметричный). */
    const val CELL_H_PADDING_DP = 10f

    /** Минимальная ширина капсулы: меньше — уже неудобно нажимать. */
    const val MIN_CELL_WIDTH_DP = 44f

    /** Минимальная высота капсулы — одинаковая у всех, чтобы ряд не «дрожал». */
    const val MIN_CELL_HEIGHT_DP = 40f

    private const val NARROW = "iljIt.,:;'!|()[]"
    private const val WIDE = "mwMWШЩЮМЖФмшщю"

    /**
     * Оценка ширины строки в dp. Ширины символов — в долях em, с запасом в пользу
     * более широкого варианта: лучше выбрать сокращение, чем получить обрезку.
     */
    fun estimateTextWidthDp(text: String, fontSp: Float): Float {
        if (text.isEmpty() || fontSp <= 0f) return 0f
        var em = 0f
        for (ch in text) {
            em += when {
                ch == ' ' || ch == '\t' -> 0.28f
                NARROW.indexOf(ch) >= 0 -> 0.28f
                WIDE.indexOf(ch) >= 0 -> 0.86f
                ch.isUpperCase() -> 0.68f
                ch.isDigit() -> 0.58f
                else -> 0.54f
            }
        }
        return em * fontSp
    }

    fun measure(entries: List<Segment>, fontSp: Float): List<MeasuredSegment> =
        entries.map { entry ->
            MeasuredSegment(
                label = entry.label,
                labelWidthDp = estimateTextWidthDp(entry.label, fontSp),
                shortLabel = entry.shortLabel,
                shortWidthDp = entry.shortLabel?.let { estimateTextWidthDp(it, fontSp) } ?: 0f
            )
        }

    /** План по оценке ширин — для превью и тестов. */
    fun plan(
        entries: List<Segment>,
        rowWidthDp: Float,
        fontSp: Float,
        gapDp: Float = GAP_DP,
        rowPaddingDp: Float = ROW_PADDING_DP,
        cellPaddingDp: Float = CELL_H_PADDING_DP
    ): SegmentPlan = planMeasured(
        measured = measure(entries, fontSp),
        rowWidthDp = rowWidthDp,
        gapDp = gapDp,
        rowPaddingDp = rowPaddingDp,
        cellPaddingDp = cellPaddingDp
    )

    /**
     * План по уже измеренным ширинам. Логика:
     * 1. если все полные подписи влезают в равные доли — равномерная раскладка;
     * 2. иначе берём сокращённую подпись там, где она влезает;
     * 3. если и сокращённые не влезают — включаем горизонтальную прокрутку.
     * Перенос строки не рассматривается никогда.
     */
    fun planMeasured(
        measured: List<MeasuredSegment>,
        rowWidthDp: Float,
        gapDp: Float = GAP_DP,
        rowPaddingDp: Float = ROW_PADDING_DP,
        cellPaddingDp: Float = CELL_H_PADDING_DP
    ): SegmentPlan {
        val count = measured.size
        if (count == 0) return SegmentPlan(emptyList(), emptyList(), scrollable = false, totalWidthDp = 0f)

        val safeRow = if (rowWidthDp.isFinite() && rowWidthDp > 0f) rowWidthDp else 0f
        val usable = (safeRow - 2f * rowPaddingDp - gapDp * (count - 1)).coerceAtLeast(0f)
        val equalShare = usable / count
        val textBudget = equalShare - 2f * cellPaddingDp

        val chosen = measured.map { segment ->
            when {
                segment.labelWidthDp <= textBudget -> segment.label to segment.labelWidthDp
                segment.shortLabel != null && segment.shortWidthDp <= textBudget ->
                    segment.shortLabel to segment.shortWidthDp
                // Сокращение всё равно короче полной подписи: обрезка будет меньше.
                segment.shortLabel != null -> segment.shortLabel to segment.shortWidthDp
                else -> segment.label to segment.labelWidthDp
            }
        }

        val allFit = chosen.all { it.second <= textBudget }
        if (allFit) {
            return SegmentPlan(
                labels = chosen.map { it.first },
                cellWidthsDp = List(count) { equalShare },
                scrollable = false,
                totalWidthDp = safeRow
            )
        }

        val cellWidths = chosen.map { (it.second + 2f * cellPaddingDp).coerceAtLeast(MIN_CELL_WIDTH_DP) }
        return SegmentPlan(
            labels = chosen.map { it.first },
            cellWidthsDp = cellWidths,
            scrollable = true,
            totalWidthDp = cellWidths.sum() + gapDp * (count - 1) + 2f * rowPaddingDp
        )
    }
}
