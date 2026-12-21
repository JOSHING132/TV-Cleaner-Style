package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.ui.design.Appearance
import ru.tvCleaner.style.ui.design.ChromeInsetSpec
import ru.tvCleaner.style.ui.design.ChromeInsets
import ru.tvCleaner.style.ui.design.DEFAULT_APPEARANCE
import ru.tvCleaner.style.ui.design.Glass
import ru.tvCleaner.style.ui.design.GlassMode
import ru.tvCleaner.style.ui.design.Segment
import ru.tvCleaner.style.ui.design.SegmentLayout
import ru.tvCleaner.style.ui.design.SegmentPlan
import ru.tvCleaner.style.ui.design.TileLayout
import ru.tvCleaner.style.ui.design.TileSpan
import ru.tvCleaner.style.ui.design.appearanceFromId
import ru.tvCleaner.style.ui.design.segmentsOf

/** Чистая геометрия дизайн-системы: раскладка сегментов, инсеты, плитки, стекло. */
class DesignSystemTest {

    // --- Сегментированный контроль -----------------------------------------

    private val appearanceSegments = listOf(
        Segment("apple", "Apple"),
        Segment("anime", "Аниме"),
        Segment("aurora", "Аврора"),
        Segment("minimal", "Минимализм", shortLabel = "Мини")
    )

    @Test
    fun `narrow row uses short label instead of wrapping`() {
        // Ширина ряда 200dp на четыре сегмента: полный «Минимализм» не влезает.
        val plan = SegmentLayout.plan(appearanceSegments, rowWidthDp = 200f, fontSp = 12f)
        assertTrue("ряд должен прокручиваться", plan.scrollable)
        assertEquals("Мини", plan.labels[3])
        assertTrue("подписи обязаны быть однострочными", plan.singleLine)
        assertFalse(plan.labels.any { it.contains('\n') })
    }

    @Test
    fun `narrow row keeps all four segments`() {
        val plan = SegmentLayout.plan(appearanceSegments, rowWidthDp = 200f, fontSp = 12f)
        assertEquals(4, plan.labels.size)
        assertEquals(4, plan.cellWidthsDp.size)
    }

    @Test
    fun `wide row uses full labels and equal widths`() {
        val plan = SegmentLayout.plan(appearanceSegments, rowWidthDp = 420f, fontSp = 12f)
        assertFalse(plan.scrollable)
        assertEquals(listOf("Apple", "Аниме", "Аврора", "Минимализм"), plan.labels)
        assertEquals(plan.cellWidthsDp.first(), plan.cellWidthsDp.last(), 0.001f)
    }

    @Test
    fun `cells never narrower than the touch minimum when scrolling`() {
        val plan = SegmentLayout.plan(appearanceSegments, rowWidthDp = 120f, fontSp = 12f)
        assertTrue(plan.scrollable)
        plan.cellWidthsDp.forEach { width ->
            assertTrue("капсула $width уже минимума", width >= SegmentLayout.MIN_CELL_WIDTH_DP)
        }
    }

    @Test
    fun `scrollable total width exceeds the row`() {
        val plan = SegmentLayout.plan(appearanceSegments, rowWidthDp = 200f, fontSp = 12f)
        assertTrue(plan.totalWidthDp > 200f)
    }

    @Test
    fun `zero width row does not crash and stays single line`() {
        val plan = SegmentLayout.plan(appearanceSegments, rowWidthDp = 0f, fontSp = 12f)
        assertEquals(4, plan.labels.size)
        assertTrue(plan.singleLine)
    }

    @Test
    fun `empty segments produce an empty plan`() {
        val plan = SegmentLayout.plan(emptyList(), rowWidthDp = 300f, fontSp = 12f)
        assertTrue(plan.labels.isEmpty())
        assertFalse(plan.scrollable)
    }

    @Test
    fun `three tabs fit on a phone width`() {
        val tabs = segmentsOf("Автопоиск", "По коду", "Вручную")
        val plan = SegmentLayout.plan(tabs, rowWidthDp = 316f, fontSp = 12f)
        assertFalse("три коротких вкладки должны влезать без прокрутки", plan.scrollable)
        assertEquals(listOf("Автопоиск", "По коду", "Вручную"), plan.labels)
    }

    @Test
    fun `estimate grows with text length`() {
        val short = SegmentLayout.estimateTextWidthDp("Apple", 12f)
        val long = SegmentLayout.estimateTextWidthDp("Минимализм", 12f)
        assertTrue(long > short)
        assertEquals(0f, SegmentLayout.estimateTextWidthDp("", 12f), 0.0001f)
    }

    @Test
    fun `plan is a data class usable in previews`() {
        val plan: SegmentPlan = SegmentLayout.plan(appearanceSegments, 320f, 12f)
        assertTrue(plan.totalWidthDp > 0f)
    }

    // --- Системные инсеты ---------------------------------------------------

    @Test
    fun `cutout taller than status bar wins`() {
        val spec = ChromeInsets.resolve(
            statusBarTopDp = 24f,
            navigationBarBottomDp = 24f,
            cutoutTopDp = 44f
        )
        assertEquals(44f, spec.topDp, 0.001f)
        assertEquals(24f, spec.bottomDp, 0.001f)
    }

    @Test
    fun `zero insets stay zero on old devices`() {
        val spec = ChromeInsets.resolve(0f, 0f)
        assertEquals(ChromeInsetSpec.Zero, spec)
    }

    @Test
    fun `garbage insets are sanitized`() {
        val spec = ChromeInsets.resolve(
            statusBarTopDp = Float.NaN,
            navigationBarBottomDp = -12f,
            cutoutLeftDp = Float.POSITIVE_INFINITY
        )
        assertEquals(0f, spec.topDp, 0.001f)
        assertEquals(0f, spec.bottomDp, 0.001f)
        assertEquals(0f, spec.leftDp, 0.001f)
    }

    @Test
    fun `caption bar counts as bottom inset`() {
        val spec = ChromeInsets.resolve(
            statusBarTopDp = 24f,
            navigationBarBottomDp = 16f,
            captionBarBottomDp = 48f
        )
        assertEquals(48f, spec.bottomDp, 0.001f)
    }

    // --- Оформление ---------------------------------------------------------

    @Test
    fun `default appearance is apple`() {
        assertEquals(Appearance.Apple, DEFAULT_APPEARANCE)
        assertEquals("APPLE", DEFAULT_APPEARANCE.id)
    }

    @Test
    fun `legacy ids are preserved`() {
        assertEquals(Appearance.Apple, appearanceFromId("APPLE"))
        assertEquals(Appearance.Anime, appearanceFromId("ANIME"))
        assertEquals(Appearance.Aurora, appearanceFromId("AURORA"))
        assertEquals(Appearance.Minimal, appearanceFromId("MINIMAL"))
    }

    @Test
    fun `unknown or empty appearance falls back to apple`() {
        assertEquals(Appearance.Apple, appearanceFromId(null))
        assertEquals(Appearance.Apple, appearanceFromId(""))
        assertEquals(Appearance.Apple, appearanceFromId("   "))
        assertEquals(Appearance.Apple, appearanceFromId("NEON"))
    }

    @Test
    fun `appearance parsing is case and whitespace tolerant`() {
        assertEquals(Appearance.Minimal, appearanceFromId(" minimal "))
        assertEquals(Appearance.Aurora, appearanceFromId("aurora"))
    }

    // --- Bento-сетка --------------------------------------------------------

    @Test
    fun `phone width gives two columns`() {
        assertEquals(2, TileLayout.columnCount(360f))
        assertEquals(2, TileLayout.columnCount(316f))
    }

    @Test
    fun `tablet width gives three columns`() {
        assertEquals(3, TileLayout.columnCount(600f))
        assertEquals(3, TileLayout.columnCount(560f))
    }

    @Test
    fun `very narrow width collapses to one column`() {
        assertEquals(1, TileLayout.columnCount(280f))
        assertEquals(1, TileLayout.columnCount(0f))
        assertEquals(1, TileLayout.columnCount(Float.NaN))
    }

    @Test
    fun `hero tile always spans the full grid`() {
        listOf(1, 2, 3).forEach { columns ->
            assertEquals(columns, TileLayout.spanColumns(TileSpan.HERO, columns))
        }
    }

    @Test
    fun `wide tile spans two columns only on a three column grid`() {
        assertEquals(2, TileLayout.spanColumns(TileSpan.WIDE, 3))
        assertEquals(2, TileLayout.spanColumns(TileSpan.WIDE, 2))
        assertEquals(1, TileLayout.spanColumns(TileSpan.WIDE, 1))
        assertEquals(1, TileLayout.spanColumns(TileSpan.SQUARE, 3))
    }

    @Test
    fun `two column phone keeps tiles wide enough for text`() {
        // Контентная ширина телефона 360dp минус боковые поля 22dp с каждой стороны.
        val content = 360f - 2 * 22f
        val columns = TileLayout.columnCount(content)
        val width = TileLayout.tileWidthDp(content, TileSpan.SQUARE, columns)
        assertTrue("плитка $width dp слишком узкая", width >= TileLayout.MIN_TILE_WIDTH_DP)
    }

    @Test
    fun `column width accounts for gaps`() {
        // 316dp, 2 колонки, зазор 12dp → (316 - 12) / 2 = 152dp.
        assertEquals(152f, TileLayout.columnWidthDp(316f, 2), 0.001f)
        // Плитка на 2 колонки из 3 = 2 * unit + 1 зазор.
        val unit = TileLayout.columnWidthDp(360f, 3)
        assertEquals(unit * 2 + TileLayout.GAP_DP, TileLayout.tileWidthDp(360f, TileSpan.WIDE, 3), 0.001f)
    }

    // --- Стекло -------------------------------------------------------------

    @Test
    fun `blur only on api 31 and above`() {
        assertEquals(GlassMode.FAUX, Glass.modeFor(28, reducedMotion = false))
        assertEquals(GlassMode.FAUX, Glass.modeFor(30, reducedMotion = false))
        assertEquals(GlassMode.BLUR, Glass.modeFor(31, reducedMotion = false))
        assertEquals(GlassMode.BLUR, Glass.modeFor(35, reducedMotion = false))
    }

    @Test
    fun `reduced motion disables blur`() {
        assertEquals(GlassMode.FAUX, Glass.modeFor(34, reducedMotion = true))
    }

    @Test
    fun `blur radius is clamped`() {
        assertEquals(Glass.BASE_BLUR_DP * 0.35f, Glass.blurRadiusDp(0f), 0.001f)
        assertEquals(Glass.BASE_BLUR_DP, Glass.blurRadiusDp(1f), 0.001f)
        assertEquals(Glass.BASE_BLUR_DP, Glass.blurRadiusDp(9f), 0.001f)
        assertEquals(Glass.BASE_BLUR_DP * 0.35f, Glass.blurRadiusDp(Float.NaN), 0.001f)
    }

    @Test
    fun `faux glass is denser than real blur`() {
        val real = Glass.tintAlpha(0.70f, GlassMode.BLUR)
        val faux = Glass.tintAlpha(0.70f, GlassMode.FAUX)
        assertTrue("фоллбэк обязан быть плотнее, иначе текст поплывёт", faux > real)
        assertTrue("фоллбэк не должен становиться непрозрачным", faux <= 0.95f)
    }

    @Test
    fun `tint alpha never leaves valid range`() {
        assertEquals(0f, Glass.tintAlpha(-1f, GlassMode.BLUR), 0.0001f)
        assertEquals(1f, Glass.tintAlpha(5f, GlassMode.BLUR), 0.0001f)
        assertTrue(Glass.tintAlpha(1f, GlassMode.FAUX) <= 0.95f)
    }
}
