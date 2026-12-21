package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.ui.PlanBucket
import ru.tvCleaner.style.ui.TierKind
import ru.tvCleaner.style.ui.packageReason
import ru.tvCleaner.style.ui.splitPlan
import ru.tvCleaner.style.ui.tierKind
import ru.tvCleaner.style.ui.tierNextStep
import ru.tvCleaner.style.ui.tierSummary
import ru.tvCleaner.style.ui.tierTitle

/**
 * Экран плана очистки и экран совместимости: уровень доверия и корзины пакетов.
 * Проверяется то, что видит пользователь, — по-русски и без сырых имён статусов.
 */
class PlanLogicTest {

    private fun result(status: CompatibilityStatus, message: String = "пояснение") =
        CompatibilityResult(status = status, profile = null, identity = null, messageRu = message)

    // --- Уровень доверия -----------------------------------------------------

    @Test
    fun `exact statuses are full`() {
        assertEquals(TierKind.EXACT, tierKind(result(CompatibilityStatus.FULL_SUPPORTED)))
        assertEquals(TierKind.EXACT, tierKind(result(CompatibilityStatus.DB_CONFIRMED)))
    }

    @Test
    fun `tier statuses are partial`() {
        assertEquals(TierKind.PARTIAL, tierKind(result(CompatibilityStatus.FAMILY_CONFIRMED)))
        assertEquals(TierKind.PARTIAL, tierKind(result(CompatibilityStatus.SAFE_GENERIC)))
    }

    @Test
    fun `refusal statuses are refused`() {
        val refusals = listOf(
            CompatibilityStatus.IDENTITY_INCOMPLETE,
            CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED,
            CompatibilityStatus.AMBIGUOUS_PROFILE,
            CompatibilityStatus.REVIEW_REQUIRED,
            CompatibilityStatus.NO_EXACT_PROFILE,
            CompatibilityStatus.FIRMWARE_MISMATCH,
            CompatibilityStatus.PROFILE_RESTRICTED,
            CompatibilityStatus.INCOMPLETE_PROFILE,
            CompatibilityStatus.LAUNCHER_UNSUPPORTED
        )
        refusals.forEach { status ->
            assertEquals("$status", TierKind.REFUSED, tierKind(result(status)))
        }
    }

    @Test
    fun `no result is refused`() {
        assertEquals(TierKind.REFUSED, tierKind(null))
    }

    // --- Тексты --------------------------------------------------------------

    @Test
    fun `titles never leak raw status names`() {
        CompatibilityStatus.entries.forEach { status ->
            val title = tierTitle(result(status))
            assertTrue("пустой заголовок для $status", title.isNotBlank())
            assertFalse("сырое имя в заголовке: $title", title.contains(status.name))
            assertFalse("подчёркивание в заголовке: $title", title.contains('_'))
        }
    }

    @Test
    fun `summaries never leak raw status names`() {
        CompatibilityStatus.entries.forEach { status ->
            val summary = tierSummary(result(status))
            assertTrue("пустое пояснение для $status", summary.isNotBlank())
            assertFalse("сырое имя в пояснении: $summary", summary.contains(status.name))
            assertFalse("подчёркивание в пояснении: $summary", summary.contains('_'))
        }
    }

    @Test
    fun `null result still reads as plain russian`() {
        assertEquals("Телевизор не подключён", tierTitle(null))
        assertTrue(tierSummary(null).isNotBlank())
    }

    @Test
    fun `exact match needs no next step`() {
        assertEquals("", tierNextStep(result(CompatibilityStatus.DB_CONFIRMED)))
        assertEquals("", tierNextStep(result(CompatibilityStatus.FULL_SUPPORTED)))
    }

    @Test
    fun `refusals always explain what would change`() {
        val refusals = CompatibilityStatus.entries.filter {
            tierKind(result(it)) == TierKind.REFUSED
        }
        refusals.forEach { status ->
            assertTrue("нет подсказки для $status", tierNextStep(result(status)).isNotBlank())
        }
    }

    // --- Корзины -------------------------------------------------------------

    @Test
    fun `split follows the most careful bucket first`() {
        val split = splitPlan(
            candidates = listOf("a.safe", "b.ask", "c.guarded", "d.denied"),
            askPackages = listOf("b.ask"),
            guardedPackages = listOf("c.guarded"),
            denylistHits = setOf("d.denied")
        )
        assertEquals(listOf("a.safe"), split.safe)
        assertEquals(listOf("b.ask"), split.ask)
        assertTrue(split.deferred.isEmpty())
        assertEquals(listOf("c.guarded", "d.denied"), split.protected)
    }

    @Test
    fun `guarded wins over ask`() {
        val split = splitPlan(
            candidates = listOf("x.pkg"),
            askPackages = listOf("x.pkg"),
            guardedPackages = listOf("x.pkg"),
            denylistHits = emptySet()
        )
        assertEquals(PlanBucket.PROTECTED, split.bucketOf("x.pkg"))
        assertEquals(0, split.count(PlanBucket.ASK))
    }

    @Test
    fun `denylist wins over everything`() {
        val split = splitPlan(
            candidates = listOf("x.pkg"),
            askPackages = listOf("x.pkg"),
            guardedPackages = listOf("x.pkg"),
            denylistHits = setOf("x.pkg")
        )
        assertEquals(PlanBucket.PROTECTED, split.bucketOf("x.pkg"))
    }

    @Test
    fun `duplicates and blank names are dropped once`() {
        val split = splitPlan(
            candidates = listOf("a", "a", "  ", " a ", "b"),
            askPackages = emptyList(),
            guardedPackages = emptyList(),
            denylistHits = emptySet()
        )
        assertEquals(listOf("a", "b"), split.safe)
        assertEquals(2, split.total)
    }

    @Test
    fun `planned list is safe plus ask`() {
        val split = splitPlan(
            candidates = listOf("a", "b", "c", "d"),
            askPackages = listOf("b"),
            guardedPackages = listOf("c"),
            denylistHits = setOf("d")
        )
        assertEquals(listOf("a", "b"), split.planned)
        assertFalse(split.planned.contains("c"))
        assertFalse(split.planned.contains("d"))
    }

    @Test
    fun `ordered keeps bucket order and covers every package`() {
        val split = splitPlan(
            candidates = listOf("a", "b", "c", "d"),
            askPackages = listOf("b"),
            guardedPackages = listOf("c"),
            denylistHits = setOf("d")
        )
        assertEquals(
            listOf(
                "a" to PlanBucket.SAFE,
                "b" to PlanBucket.ASK,
                "c" to PlanBucket.PROTECTED,
                "d" to PlanBucket.PROTECTED
            ),
            split.ordered()
        )
        assertEquals(4, split.ordered().size)
    }

    @Test
    fun `unknown package has no bucket`() {
        val split = splitPlan(listOf("a"), emptyList(), emptyList(), emptySet())
        assertNull(split.bucketOf("nope"))
    }

    @Test
    fun `large plan stays linear`() {
        val candidates = (1..250).map { "com.example.app$it" }
        val split = splitPlan(
            candidates = candidates,
            askPackages = candidates.take(10),
            guardedPackages = candidates.drop(10).take(5),
            denylistHits = candidates.takeLast(5).toSet()
        )
        assertEquals(250, split.total)
        assertEquals(230, split.safe.size)
        assertEquals(10, split.ask.size)
        assertTrue(split.deferred.isEmpty())
        assertEquals(10, split.protected.size)
    }

    // --- Пояснения к строкам -------------------------------------------------

    @Test
    fun `every bucket has a human reason`() {
        PlanBucket.entries.forEach { bucket ->
            val reason = packageReason(bucket, alreadyDisabled = false)
            assertTrue("пустое пояснение для $bucket", reason.isNotBlank())
            assertFalse("подчёркивание в пояснении: $reason", reason.contains('_'))
        }
    }

    @Test
    fun `already disabled is reported first`() {
        assertEquals(
            "Уже отключён на телевизоре.",
            packageReason(PlanBucket.SAFE, alreadyDisabled = true)
        )
    }
}
