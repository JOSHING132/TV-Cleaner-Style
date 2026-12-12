package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tvCleaner.style.data.CatalogUpdater

/**
 * Проверки обновления каталога без Android и без сети: SHA-256, разбор манифеста
 * и fail-closed валидация скачанного каталога.
 */
class CatalogUpdateTest {

    @Test
    fun `sha256Hex совпадает с эталоном`() {
        assertEquals(
            "aff7f972f0905294123c1da468f2d2fbb322e0473d789c4992ae01c39d4f24e2",
            CatalogUpdater.sha256Hex("TV-Cleaner-Style catalog".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun `parseManifest возвращает null для битого JSON`() {
        assertNull(CatalogUpdater.parseManifest("{это не json"))
    }

    @Test
    fun `parseManifest возвращает null при schemaVersion не 1`() {
        assertNull(CatalogUpdater.parseManifest(manifestJson(schemaVersion = 2)))
    }

    @Test
    fun `validateCatalog отвергает каталог с другой контрольной суммой`() {
        val bytes = catalogJson(listOf(profileJson("p1", "REVIEW_REQUIRED")))
        val manifest = manifestFor(bytes, count = 1, dbCount = 0)
            .copy(profilesSha256 = "b".repeat(64))
        assertNotNull(CatalogUpdater.validateCatalog(bytes, manifest))
    }

    @Test
    fun `validateCatalog отвергает DB_CONFIRMED без packages`() {
        val bytes = catalogJson(listOf(profileJson("db-1", "DB_CONFIRMED", withPackages = false)))
        val manifest = manifestFor(bytes, count = 1, dbCount = 1)
        assertNotNull(CatalogUpdater.validateCatalog(bytes, manifest))
    }

    @Test
    fun `validateCatalog отвергает каталог с другим числом профилей`() {
        val bytes = catalogJson(listOf(profileJson("p1", "REVIEW_REQUIRED")))
        val manifest = manifestFor(bytes, count = 2, dbCount = 0)
        assertNotNull(CatalogUpdater.validateCatalog(bytes, manifest))
    }

    @Test
    fun `validateCatalog принимает корректный каталог`() {
        val profiles = (1..3).map { profileJson("p$it", "REVIEW_REQUIRED") } +
            profileJson("db-1", "DB_CONFIRMED")
        val bytes = catalogJson(profiles)
        val manifest = manifestFor(bytes, count = 4, dbCount = 1)
        assertNull(CatalogUpdater.validateCatalog(bytes, manifest))
    }

    private fun manifestJson(
        schemaVersion: Int = 1,
        sha256: String = "0".repeat(64),
        bytes: Int = 1_000_000,
        count: Int = 150,
        dbCount: Int = 1
    ): String = """
        {
          "schemaVersion": $schemaVersion,
          "catalogVersion": "2026-12-12",
          "sourceCommit": "${"a".repeat(40)}",
          "sourceRepo": "https://github.com/Gathin23/cleanyourtv",
          "profilesSha256": "$sha256",
          "profilesBytes": $bytes,
          "profilesCount": $count,
          "dbConfirmedCount": $dbCount,
          "generatedAt": "2026-12-12T07:00:00Z"
        }
    """.trimIndent()

    private fun manifestFor(bytes: ByteArray, count: Int, dbCount: Int): CatalogUpdater.Manifest =
        CatalogUpdater.Manifest(
            schemaVersion = 1,
            catalogVersion = "2026-12-12",
            sourceCommit = "a".repeat(40),
            profilesSha256 = CatalogUpdater.sha256Hex(bytes),
            profilesBytes = bytes.size,
            profilesCount = count,
            dbConfirmedCount = dbCount
        )

    private fun profileJson(id: String, status: String, withPackages: Boolean = true): String {
        val fingerprint = if (status == "DB_CONFIRMED") {
            "\"fingerprint\": {\"raw\": \"Brand/Model:14/BUILD/1:user/test-keys\"},"
        } else {
            ""
        }
        val packages = if (withPackages) "\"packages\": [\"com.example.tv\"]" else "\"packages\": []"
        return """{"profileId": "$id", "compatibilityStatus": "$status", $fingerprint $packages}"""
    }

    private fun catalogJson(profiles: List<String>): ByteArray =
        ("{\"profiles\": [" + profiles.joinToString(", ") + "]}").toByteArray(Charsets.UTF_8)
}
