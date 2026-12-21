package ru.tvCleaner.style

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.data.PackageRecord
import ru.tvCleaner.style.data.TvSnapshot
import ru.tvCleaner.style.data.TvVault
import ru.tvCleaner.style.model.TvIdentity

/**
 * Хранилище данных о ТВ: разбор дампа пакетов и отчёт `report.txt`, который человек читает,
 * а `tools/import_profiles.py` разбирает. Без Android-рантайма — как DeviceNamesTest.
 */
class TvVaultTest {

    // ---------------------------------------------------------------- данные

    private fun record(name: String, disabled: Boolean, system: Boolean?) =
        PackageRecord(name, disabled, system, "")

    private fun xiaomi(
        capturedAt: String = "2026-12-14T09:30:00Z",
        host: String = "192.168.31.42",
        port: Int = 5555
    ) = TvSnapshot(
        capturedAt = capturedAt,
        host = host,
        port = port,
        manufacturer = "Xiaomi",
        brand = "Xiaomi",
        model = "MiTV-MZTU1",
        device = "stepup",
        product = "stepup",
        hardware = "mt5896",
        fingerprint = "Xiaomi/stepup/stepup:14/UKN1.240806.017/V816.0.26.6.8.3.UZTMBTV:user/release-keys",
        displayId = "UKN1.240806.017.V816.0.26.6.8.3.UZTMBTV",
        release = "14",
        sdk = 34,
        incremental = "V816.0.26.6.8.3.UZTMBTV",
        packages = listOf(
            record("com.android.settings", false, true),
            record("com.android.printspooler", false, true),
            record("com.google.android.feedback", true, true),
            record("com.example.bloat", false, false)
        ),
        currentHome = "com.mitv.tvhome/com.mitv.tvhome.MitvHomeActivity",
        homeClaimants = listOf(
            "com.mitv.tvhome/com.mitv.tvhome.MitvHomeActivity",
            "com.google.android.tvlauncher/.MainActivity"
        ),
        launcherInstalled = true,
        launcherVersion = "3.7",
        defaultInputMethod = "com.google.android.inputmethod.latin/.LatinIME",
        tvProvisioningState = "0",
        userSetupComplete = "1",
        launcherConfigSize = 812,
        launcherConfigHead = "{\"tile_menu\":true}",
        ourDisabled = listOf("com.google.android.feedback")
    )

    private fun haier() = xiaomi(capturedAt = "2026-12-14T10:05:00Z", host = "192.168.31.7", port = 5555)
        .copy(
            manufacturer = "Haier",
            brand = "Haier",
            model = "HR9676EUR",
            device = "holargos",
            product = "HR9676EUR",
            fingerprint = "Haier/HR9676EUR/holargos:14/HR9676EURV1.0.0/1234567:user/release-keys",
            displayId = "HR9676EURV1.0.0",
            launcherInstalled = false,
            launcherVersion = "",
            launcherConfigSize = -1,
            launcherConfigHead = "",
            ourDisabled = emptyList()
        )

    private val identity = TvIdentity(
        manufacturer = "Xiaomi",
        brand = "Xiaomi",
        model = "MiTV-MZTU1",
        device = "stepup",
        product = "stepup",
        hardware = "mt5896",
        fingerprintRaw = "Xiaomi/stepup/stepup:14/UKN1.240806.017/V816.0.26.6.8.3.UZTMBTV:user/release-keys",
        displayId = "UKN1.240806.017.V816.0.26.6.8.3.UZTMBTV",
        release = "14",
        sdk = 34,
        incremental = "V816.0.26.6.8.3.UZTMBTV",
        characteristics = "tv",
        leanback = true
    )

    // ---------------------------------------------------------------- разбор дампа

    @Test
    fun `сводный дамп пакетов разбирается по разделам`() {
        val dump = """
            package:/data/app/com.example.bloat-1/base.apk=com.example.bloat
            package:/data/app/com.example.other-2/base.apk=com.example.other
            ==SYSTEM==
            package:/system/priv-app/Settings/Settings.apk=com.android.settings
            package:/system/priv-app/PrintSpooler/PrintSpooler.apk=com.android.printspooler
            ==DISABLED==
            package:com.google.android.feedback
        """.trimIndent()

        val records = TvVault.parsePackageRecords(dump)
        assertEquals(5, records.size)
        assertEquals(listOf("com.example.bloat", "com.example.other"),
            records.filter { it.system == false }.map { it.packageName })
        assertEquals(listOf("com.android.printspooler", "com.android.settings"),
            records.filter { it.system == true }.map { it.packageName })
        assertEquals(listOf("com.google.android.feedback"),
            records.filter { it.disabled }.map { it.packageName })
        assertEquals("/system/priv-app/Settings/Settings.apk",
            records.first { it.packageName == "com.android.settings" }.apkPath)

        // Состояния для отчёта совпадают с разбором: отключён ровно один.
        assertEquals(listOf("com.google.android.feedback"),
            TvVault.parsePackageStates(dump).filter { it.disabled }.map { it.packageName })
    }

    @Test
    fun `дамп без путей и маркеров считается включённым списком`() {
        val states = TvVault.parsePackageStates(
            "package:com.android.settings\npackage:com.example.app\n"
        )
        assertEquals(2, states.size)
        assertFalse(states.any { it.disabled })
    }

    @Test
    fun `битые строки дампа пропускаются`() {
        val states = TvVault.parsePackageStates(
            "package:\npackage:Not A Package\npackage:com.example.app\n\n"
        )
        assertEquals(listOf("com.example.app"), states.map { it.packageName })
    }

    // ---------------------------------------------------------------- отчёт

    @Test
    fun `отчёт содержит fingerprint и пакеты реального Xiaomi`() {
        val report = TvVault.renderReport(listOf(xiaomi()))
        assertTrue(report, report.contains(
            "Fingerprint: Xiaomi/stepup/stepup:14/UKN1.240806.017/V816.0.26.6.8.3.UZTMBTV:user/release-keys"
        ))
        assertTrue(report, report.contains("Xiaomi MiTV-MZTU1  (device=stepup, product=stepup, hardware=mt5896)"))
        assertTrue(report, report.contains("  com.android.printspooler"))
        assertTrue(report, report.contains("  com.example.bloat"))
        assertTrue(report, report.contains("ОТКЛЮЧЁННЫЕ ПАКЕТЫ (1):"))
        assertTrue(report, report.contains("ОТКЛЮЧЕНЫ НАШЕЙ ПРОГРАММОЙ (1):"))
        assertTrue(report, report.contains("Лаунчер CleanYourTV установлен: да 3.7"))
        assertTrue(report, report.contains("Android:     14 (SDK 34)"))
        assertTrue(report, report.contains("Конфиг лаунчера на ТВ: 812 байт"))
    }

    @Test
    fun `отчёт детерминирован`() {
        val first = TvVault.renderReport(listOf(xiaomi()))
        val second = TvVault.renderReport(listOf(xiaomi()))
        assertEquals(first, second)
    }

    @Test
    fun `отчёт по двум ТВ сортирует блоки и считает сводку`() {
        val report = TvVault.renderReport(listOf(xiaomi(), haier()))
        val haierAt = report.indexOf("Haier HR9676EUR")
        val xiaomiAt = report.indexOf("Xiaomi MiTV-MZTU1")
        assertTrue("Haier должен идти раньше Xiaomi", haierAt in 1 until xiaomiAt)
        assertTrue(report.contains("СВОДКА: 2 телевизоров"))
        assertTrue(report.contains(
            "Xiaomi MiTV-MZTU1 — Xiaomi/stepup/stepup:14/UKN1.240806.017/V816.0.26.6.8.3.UZTMBTV:" +
                "user/release-keys — пакетов 4 (сторонних 1, отключено 1)"
        ))
        assertTrue(report.contains("Лаунчер CleanYourTV установлен: нет"))
    }

    @Test
    fun `пустой список не ломает отчёт`() {
        val report = TvVault.renderReport(emptyList())
        assertTrue(report.contains("СВОДКА: 0 телевизоров"))
        assertFalse(report.contains("Fingerprint:"))
    }

    @Test
    fun `непрочитанные поля попадают в отчёт, а не теряются`() {
        val snapshot = xiaomi().copy(
            currentHome = "",
            homeClaimants = emptyList(),
            launcherConfigSize = -1,
            errors = mapOf("home" to "ТВ не ответил")
        )
        val report = TvVault.renderReport(listOf(snapshot))
        assertTrue(report.contains("Домашний экран по умолчанию: неизвестно"))
        assertTrue(report.contains("Претенденты на HOME: (не удалось прочитать)"))
        assertTrue(report.contains("Конфиг лаунчера на ТВ: не прочитан"))
        assertTrue(report.contains("НЕ ПРОЧИТАНО (1):"))
        assertTrue(report.contains("  home: ТВ не ответил"))
    }

    // ---------------------------------------------------------------- имена файлов

    @Test
    fun `имя файла только ASCII без разделителей пути`() {
        val name = TvVault.safeFileName(identity)
        assertEquals("Xiaomi-MiTV-MZTU1", name.substringBeforeLast('-'))
        assertEquals(8, name.substringAfterLast('-').length)
        assertTrue(name.all { it.code < 128 })
        assertFalse(name.contains('/'))
        assertFalse(name.contains(' '))
    }

    @Test
    fun `не-ASCII и пробелы вычищаются`() {
        val name = TvVault.safeFileName(
            identity.copy(brand = "Хайер", model = "HR 9676/EUR")
        )
        assertTrue(name, name.none { it.code > 127 })
        assertFalse(name, name.contains('/'))
        assertFalse(name, name.contains(' '))
        assertTrue(name, name.contains("HR-9676-EUR"))
    }

    @Test
    fun `разные прошивки дают разные имена`() {
        val one = TvVault.safeFileName(identity)
        val two = TvVault.safeFileName(
            identity.copy(fingerprintRaw = "Xiaomi/stepup/stepup:14/OTHERBUILD/1:user/release-keys")
        )
        assertNotEquals(one, two)
    }

    // ---------------------------------------------------------------- json

    @Test
    fun `json хранит пакеты и читается обратно`() {
        val json = TvVault.renderJson(listOf(xiaomi(), haier()))
        val root = JSONObject(json)
        val snapshots = root.getJSONArray("snapshots")
        assertEquals(2, snapshots.length())
        // Сортировка та же, что в отчёте: Haier первый.
        assertEquals("Haier", snapshots.getJSONObject(0).getString("brand"))
        val packages = snapshots.getJSONObject(1).getJSONArray("packages")
        assertEquals(4, packages.length())
        assertEquals("com.android.settings", packages.getJSONObject(0).getString("packageName"))
        assertEquals(34, snapshots.getJSONObject(1).getInt("sdk"))
        assertEquals(
            "Xiaomi/stepup/stepup:14/UKN1.240806.017/V816.0.26.6.8.3.UZTMBTV:user/release-keys",
            snapshots.getJSONObject(1).getString("fingerprint")
        )
    }

    @Test
    fun `json без снимков остаётся корректным документом`() {
        val root = JSONObject(TvVault.renderJson(emptyList()))
        assertEquals(0, root.getJSONArray("snapshots").length())
        assertEquals(TvVault.SCHEMA_VERSION, root.getInt("schemaVersion"))
    }
}
