package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.data.Registry
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.FingerprintParts
import ru.tvCleaner.style.model.TvFamily
import ru.tvCleaner.style.model.TvIdentity
import java.io.File

/**
 * Уровни доверия на реальных данных. Замерено по корпусу: `stepup` и `holargos` не встречаются
 * ни в одном примере и не входят ни в одну семью, поэтому оба настоящих ТВ попадают в
 * SAFE_GENERIC. Тест фиксирует именно этот факт, а не ожидание «пусть будет FAMILY».
 */
class CompatibilityTiersTest {

    private fun assetText(name: String): String {
        val candidates = listOf(
            "src/main/assets/$name",
            "app/src/main/assets/$name"
        )
        val file = candidates.map(::File).firstOrNull { it.exists() }
            ?: error("$name не найден, cwd=" + File(".").absolutePath)
        return file.readText(Charsets.UTF_8)
    }

    private val families by lazy { Registry.parseFamilies(assetText("families.json")) }
    private val universal by lazy { Registry.parseUniversalSafe(assetText("universal_safe.json")) }
    private val catalog by lazy { Registry.parseProfiles(assetText("profiles.json")) }

    /** Реальный Xiaomi со стенда: MiTV-MZTU1 / stepup / Android 14. */
    private fun xiaomi(sdk: Int? = 34) = TvIdentity(
        manufacturer = "Xiaomi",
        brand = "Xiaomi",
        model = "MiTV-MZTU1",
        device = "stepup",
        product = "stepup",
        hardware = "mt5896",
        fingerprintRaw = "Xiaomi/stepup/stepup:14/UKN1.240806.017/V816.0.26.6.8.3.UZTMBTV:user/release-keys",
        displayId = "UKN1.240806.017.V816.0.26.6.8.3.UZTMBTV",
        release = "14",
        sdk = sdk,
        incremental = "V816.0.26.6.8.3.UZTMBTV",
        characteristics = "tv",
        leanback = true
    )

    /** Реальный Haier со стенда: HR9676EUR / holargos / Android 14. */
    private fun haier(sdk: Int? = 34) = TvIdentity(
        manufacturer = "Haier",
        brand = "Haier",
        model = "HR9676EUR",
        device = "holargos",
        product = "HR9676EUR",
        hardware = "mt5896",
        fingerprintRaw = "Haier/HR9676EUR/holargos:14/UKN7.260716.063/20261012:user/release-keys",
        displayId = "UKN7.260716.063",
        release = "14",
        sdk = sdk,
        incremental = "20261012",
        characteristics = "tv",
        leanback = true
    )

    /** Синтетический Xiaomi, который действительно входит в семью xiaomi-mitv. */
    private fun xiaomiInFamily() = xiaomi().copy(
        model = "MiTV-ONEDAY",
        device = "oneday",
        product = "oneday",
        fingerprintRaw = "Xiaomi/oneday/oneday:14/UKQ1.240101.001/V1.0.0:user/release-keys",
        displayId = "UKQ1.240101.001",
        incremental = "V1.0.0"
    )

    @Test
    fun `реальный Xiaomi stepup попадает в SAFE_GENERIC`() {
        val r = CompatibilityEngine.evaluate(xiaomi(), catalog, families, universal)
        assertEquals(CompatibilityStatus.SAFE_GENERIC, r.status)
        assertNull(r.profile)
        assertTrue(r.isSupported)
        assertEquals(universal.autoSafe, r.scopePackages)
        assertEquals(11, r.scopePackages.size)
        assertEquals(universal.askFirst, r.askPackages)
    }

    @Test
    fun `реальный Haier holargos попадает в SAFE_GENERIC`() {
        val r = CompatibilityEngine.evaluate(haier(), catalog, families, universal)
        assertEquals(CompatibilityStatus.SAFE_GENERIC, r.status)
        assertNull(r.profile)
        assertTrue(r.isSupported)
        assertEquals(universal.autoSafe, r.scopePackages)
    }

    @Test
    fun `в универсальном списке нет лаунчеров, setupwraith и ядра`() {
        val scope = universal.autoSafe.toSet()
        universal.knownLaunchers.forEach { assertFalse("лаунчер в allowlist: $it", it in scope) }
        assertFalse("com.google.android.tungsten.setupwraith" in scope)
        scope.forEach { assertFalse("ядро в allowlist: $it", ru.tvCleaner.style.adb.PackageGuard.isCore(it)) }
    }

    @Test
    fun `android 7 и ниже отказ прямо в evaluate`() {
        listOf(25, 21, 19).forEach { sdk ->
            val r = CompatibilityEngine.evaluate(xiaomi(sdk), catalog, families, universal)
            assertEquals("SDK $sdk", CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED, r.status)
            assertFalse(r.isSupported)
        }
        val unknown = CompatibilityEngine.evaluate(xiaomi(sdk = null), catalog, families, universal)
        assertEquals(CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED, unknown.status)
        assertFalse(unknown.isSupported)
    }

    @Test
    fun `совпадение с семьёй даёт FAMILY_CONFIRMED и список семьи`() {
        val family = families.first { it.familyId == "xiaomi-mitv" }
        val r = CompatibilityEngine.evaluate(xiaomiInFamily(), emptyList(), families, universal)
        assertEquals(CompatibilityStatus.FAMILY_CONFIRMED, r.status)
        assertEquals("xiaomi-mitv", r.familyId)
        assertTrue(r.isSupported)
        assertEquals(family.autoSafe, r.scopePackages)
        assertEquals(family.askFirst, r.askPackages)
        assertEquals(family.guarded, r.guardedPackages)
    }

    // ---- Чистый предикат семейства: четыре формы списков productExact/deviceExact ----

    private fun fp(brand: String, product: String, device: String, release: String = "14") =
        FingerprintParts(
            brand = brand,
            product = product,
            device = device,
            release = release,
            buildId = "UKN1.240806.017",
            incremental = "V1",
            buildType = "user",
            tags = "release-keys",
            raw = "$brand/$product/$device:$release/UKN1.240806.017/V1:user/release-keys"
        )

    private fun family(
        brandExact: List<String>,
        productExact: List<String>,
        deviceExact: List<String>,
        releases: Set<Int> = setOf(14)
    ) = TvFamily(
        familyId = "synthetic",
        brand = brandExact.firstOrNull() ?: "brand",
        brandExact = brandExact,
        productExact = productExact,
        deviceExact = deviceExact,
        releases = releases,
        evidenceLevel = "ok",
        autoSafe = listOf("com.android.printspooler"),
        askFirst = emptyList(),
        guarded = emptyList(),
        notes = ""
    )

    @Test
    fun `форма оба списка заполнены требует совпадения обоих`() {
        val f = family(listOf("Xiaomi"), listOf("oneday"), listOf("oneday"))
        assertTrue(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "oneday", "oneday"), 14))
        // product совпал, device — нет: семья не подтверждена.
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "oneday", "other"), 14))
        // device совпал, product — нет: тоже нет.
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "other", "oneday"), 14))
    }

    @Test
    fun `оба списка, один не совпал — не FAMILY_CONFIRMED через evaluate`() {
        // brand и product совпадают, device чужой: движок обязан уйти в SAFE_GENERIC.
        val f = family(listOf("Xiaomi"), listOf("oneday"), listOf("oneday"))
        val identity = xiaomi().copy(
            product = "oneday",
            device = "other",
            fingerprintRaw = "Xiaomi/oneday/other:14/UKQ1.240101.001/V1.0.0:user/release-keys",
            displayId = "UKQ1.240101.001",
            incremental = "V1.0.0"
        )
        val r = CompatibilityEngine.evaluate(identity, emptyList(), listOf(f), universal)
        assertEquals(CompatibilityStatus.SAFE_GENERIC, r.status)
        assertNull(r.familyId)
    }

    @Test
    fun `форма заполнен только product требует только product`() {
        val f = family(listOf("Xiaomi"), listOf("oneday"), emptyList())
        assertTrue(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "oneday", "anything"), 14))
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "other", "anything"), 14))
    }

    @Test
    fun `форма заполнен только device требует только device`() {
        val f = family(listOf("Xiaomi"), emptyList(), listOf("oneday"))
        assertTrue(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "anything", "oneday"), 14))
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "anything", "other"), 14))
    }

    @Test
    fun `форма оба списка пусты не совпадает никогда`() {
        val f = family(listOf("Xiaomi"), emptyList(), emptyList())
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "oneday", "oneday"), 14))
    }

    @Test
    fun `бренд или major-версия не совпали — семья отклонена`() {
        val f = family(listOf("Xiaomi"), listOf("oneday"), listOf("oneday"))
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Haier", "oneday", "oneday"), 14))
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "oneday", "oneday"), 13))
        assertFalse(CompatibilityEngine.matchesFamily(f, fp("Xiaomi", "oneday", "oneday"), null))
    }

    @Test
    fun `семья без autoSafe не даёт FAMILY_CONFIRMED`() {        // У семьи haier пустые productExact и deviceExact: предикат невыполним по построению.
        val family = families.first { it.familyId == "haier" }
        assertTrue(family.productExact.isEmpty() && family.deviceExact.isEmpty())
        val r = CompatibilityEngine.evaluate(haier(), emptyList(), families, universal)
        assertEquals(CompatibilityStatus.SAFE_GENERIC, r.status)
        assertNull(r.familyId)
    }

    @Test
    fun `без ассетов уровней движок ведёт себя как раньше`() {
        val r = CompatibilityEngine.evaluate(xiaomi(), emptyList())
        assertEquals(CompatibilityStatus.NO_EXACT_PROFILE, r.status)
        assertFalse(r.isSupported)
    }
}
