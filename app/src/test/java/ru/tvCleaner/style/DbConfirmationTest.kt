package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.FingerprintParts
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile
import java.io.File

/**
 * Подтверждение совместимости берётся из базы CleanYourTV: запись с точным fingerprint
 * и непустым списком пакетов даёт статус DB_CONFIRMED. Файл assets читается как текст,
 * поэтому тест работает без Android-рантайма.
 */
class DbConfirmationTest {

    private val profileIdRegex = Regex("\"profileId\"\\s*:\\s*\"")
    private val statusRegex = Regex("\"compatibilityStatus\"\\s*:\\s*\"([A-Z_]+)\"")
    private val rawRegex = Regex("\"raw\"\\s*:\\s*\"([^\"]+)\"")
    private val nonEmptyPackagesRegex = Regex("\"packages\"\\s*:\\s*\\[\\s*\"")
    private val nonEmptyReadmeRegex = Regex("\"readmeExcerpt\"\\s*:\\s*\"[^\"]")

    private val catalogText: String by lazy {
        val candidates = listOf(
            "src/main/assets/profiles.json",
            "app/src/main/assets/profiles.json"
        )
        val file = candidates.map(::File).firstOrNull { it.exists() }
            ?: error("profiles.json не найден, cwd=" + File(".").absolutePath)
        file.readText(Charsets.UTF_8)
    }

    /** Разбивает документ на куски по одному профилю (по ключу "profileId"). */
    private fun profileSegments(): List<String> {
        val starts = profileIdRegex.findAll(catalogText).map { it.range.first }.toList()
        return starts.mapIndexed { index, start ->
            val end = if (index + 1 < starts.size) starts[index + 1] else catalogText.length
            catalogText.substring(start, end)
        }
    }

    private fun status(segment: String): String =
        statusRegex.find(segment)?.groupValues?.get(1) ?: "?"

    @Test
    fun `подтверждённых базой профилей больше пятидесяти`() {
        val confirmed = profileSegments().count { status(it) == "DB_CONFIRMED" }
        assertTrue("DB_CONFIRMED профилей: $confirmed", confirmed > 50)
    }

    @Test
    fun `у каждого подтверждённого профиля есть fingerprint и пакеты`() {
        val confirmed = profileSegments().filter { status(it) == "DB_CONFIRMED" }
        assertTrue("нет ни одного DB_CONFIRMED профиля", confirmed.isNotEmpty())
        confirmed.forEach { segment ->
            val id = profileIdRegex.find(segment)?.let {
                segment.substring(it.range.last + 1).substringBefore('"')
            } ?: "?"
            assertTrue("$id: пустой fingerprint.raw", rawRegex.containsMatchIn(segment))
            assertTrue("$id: пустой список пакетов", nonEmptyPackagesRegex.containsMatchIn(segment))
        }
    }

    @Test
    fun `инструкция из базы заполнена минимум у пятидесяти профилей`() {
        val withReadme = profileSegments().count { nonEmptyReadmeRegex.containsMatchIn(it) }
        assertTrue("профилей с readmeExcerpt: $withReadme", withReadme >= 50)
    }

    @Test
    fun `нет подтверждённых профилей с пустым списком пакетов`() {
        val broken = profileSegments().filter {
            status(it) == "DB_CONFIRMED" && !nonEmptyPackagesRegex.containsMatchIn(it)
        }
        assertTrue("DB_CONFIRMED с пустыми пакетами: ${broken.size}", broken.isEmpty())
    }

    private val fp = FingerprintParts(
        brand = "ACER",
        product = "ACER",
        device = "R3",
        release = "14",
        buildId = "UKR1.251116",
        incremental = "1236",
        buildType = "user",
        tags = "release-keys.",
        raw = "ACER/ACER/R3:14/UKR1.251116/1236:user/release-keys."
    )

    private fun dbProfile() = TvProfile(
        profileId = "acer-ar3-r3",
        sourcePath = "examples/acer-ar3-r3/debloat.txt",
        tvText = "Acer AR3 R3",
        brandText = "ACER",
        osText = "Android 14",
        notes = "",
        fingerprint = fp,
        androidSdkMentioned = 34,
        packages = listOf("com.example.bloat"),
        denylistHits = emptySet(),
        compatibilityStatus = "DB_CONFIRMED",
        statusReason = "Модель и прошивка точно совпадают с записью в базе CleanYourTV.",
        readmeExcerpt = "Инструкция из базы CleanYourTV.",
        themeConfigJson = "{\"tile_menu\":true}"
    )

    private fun identity(raw: String = "ACER/ACER/R3:14/UKR1.251116/1236:user/release-keys") = TvIdentity(
        manufacturer = "acer",
        brand = "ACER",
        model = "AR3-R3",
        device = "R3",
        product = "ACER",
        hardware = "mt9653",
        fingerprintRaw = raw,
        displayId = "UKR1.251116",
        release = "14",
        sdk = 34,
        incremental = "1236",
        characteristics = "tv",
        leanback = true
    )

    @Test
    fun `точное совпадение с записью базы разрешает очистку`() {
        val r = CompatibilityEngine.evaluate(identity(), listOf(dbProfile()))
        assertEquals(CompatibilityStatus.DB_CONFIRMED, r.status)
        assertTrue(r.isSupported)
        assertEquals("acer-ar3-r3", r.profile?.profileId)
    }

    @Test
    fun `один символ в buildId блокирует очистку`() {
        val r = CompatibilityEngine.evaluate(
            identity(raw = "ACER/ACER/R3:14/UKR1.251117/1236:user/release-keys"),
            listOf(dbProfile())
        )
        assertEquals(CompatibilityStatus.FIRMWARE_MISMATCH, r.status)
        assertFalse(r.isSupported)
    }
}
