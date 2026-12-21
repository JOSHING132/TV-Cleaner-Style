package ru.tvCleaner.style

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.adb.PackageGuard
import ru.tvCleaner.style.adb.PackageGuard.Verdict
import ru.tvCleaner.style.engine.CleanupEngine
import java.io.File

/**
 * Защита пакетов: CORE_RE/CORE_OK обязаны дословно совпадать с `disable.sh` строки 108–109
 * и с `universal_safe.json`. Ассеты и скрипт читаются как текст, поэтому тест идёт без Android.
 */
class PackageGuardTest {

    private fun findFile(vararg candidates: String): File? =
        candidates.map(::File).firstOrNull { it.exists() }

    private fun assetText(name: String): String {
        val file = findFile("src/main/assets/$name", "app/src/main/assets/$name")
            ?: error("$name не найден, cwd=" + File(".").absolutePath)
        return file.readText(Charsets.UTF_8)
    }

    private val safeJson: JSONObject by lazy { JSONObject(assetText("universal_safe.json")) }

    /** Строка `CORE_RE='…'` / `CORE_OK='…'` из disable.sh без кавычек и префикса. */
    private fun upstreamRule(linePrefix: String): String? {
        val script = findFile(
            "../upstream/cleanyourtv/tools/disable.sh",
            "upstream/cleanyourtv/tools/disable.sh",
            "app/../upstream/cleanyourtv/tools/disable.sh"
        ) ?: return null
        val line = script.readLines(Charsets.UTF_8)
            .firstOrNull { it.startsWith("$linePrefix='") } ?: return null
        return line.removePrefix("$linePrefix='").removeSuffix("'")
    }

    private val protectedNames = listOf(
        "android",
        "android.ext.services",
        "android.ext.shared",
        "com.android.sdksandbox",
        "com.google.android.sdksandbox",
        "com.android.location.fused",
        "com.android.systemui",
        "com.android.shell",
        "com.android.phone",
        "com.android.settings",
        "com.android.tv.settings",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.ext.services",
        "com.google.android.ext.services",
        "com.android.ext.shared",
        "com.google.android.ext.shared",
        "com.android.modulemetadata",
        "com.google.android.modulemetadata",
        "com.google.android.overlay.modules.some.overlay",
        "com.android.providers.downloads",
        "com.android.providers.media",
        "com.cltv.mal",
        "com.mediatek.tis",
        "com.mediatek.tv.service",
        "com.mediatek.tv.agent"
    )

    // ---------------------------------------------------------------- байтовая идентичность

    @Test
    fun `CORE_RE дословно совпадает с universal_safe json`() {
        assertEquals(safeJson.getJSONArray("neverRegex").getString(0), PackageGuard.CORE_RE)
    }

    @Test
    fun `CORE_OK дословно совпадает с universal_safe json`() {
        assertEquals(safeJson.getString("coreOkRegex"), PackageGuard.CORE_OK)
    }

    @Test
    fun `CORE_RE и CORE_OK дословно совпадают с disable sh`() {
        val re = upstreamRule("CORE_RE")
        val ok = upstreamRule("CORE_OK")
        // Скрипт апстрима может отсутствовать в урезанной сборке — тогда проверять нечего.
        if (re != null) assertEquals("CORE_RE разошёлся с disable.sh", re, PackageGuard.CORE_RE)
        if (ok != null) assertEquals("CORE_OK разошёлся с disable.sh", ok, PackageGuard.CORE_OK)
    }

    @Test
    fun `якоря на месте - похожие имена не считаются ядром`() {
        assertFalse(PackageGuard.isCore("com.android.settings2"))
        assertFalse(PackageGuard.isCore("xcom.android.settings"))
        assertFalse(PackageGuard.isCore("com.android.settings.extra"))
        assertFalse(PackageGuard.isCore("android.ext.services.extra"))
        assertTrue(PackageGuard.isCore("com.android.settings"))
    }

    // ---------------------------------------------------------------- ядро

    @Test
    fun `все защищённые имена из CORE_RE получают PROTECTED`() {
        protectedNames.forEach { pkg ->
            assertEquals("не защищён: $pkg", Verdict.PROTECTED, PackageGuard.classify(pkg))
        }
        assertTrue("список должен покрывать не меньше 20 имён", protectedNames.size >= 20)
    }

    @Test
    fun `ключевые имена ядра проверены поимённо`() {
        listOf(
            "com.android.settings", "com.android.tv.settings", "com.android.shell",
            "com.android.phone", "com.android.systemui", "com.cltv.mal",
            "com.mediatek.tis", "com.mediatek.tv.service", "com.mediatek.tv.agent"
        ).forEach { assertEquals(it, Verdict.PROTECTED, PackageGuard.classify(it)) }
    }

    @Test
    fun `провайдеры из CORE_OK разрешены, остальные провайдеры нет`() {
        listOf(
            "com.android.providers.calendar",
            "com.android.providers.contacts",
            "com.android.providers.userdictionary",
            "com.android.providers.blockednumber"
        ).forEach { assertEquals("должен быть разрешён: $it", Verdict.SAFE, PackageGuard.classify(it)) }

        assertEquals(Verdict.PROTECTED, PackageGuard.classify("com.android.providers.settings"))
        assertEquals(Verdict.PROTECTED, PackageGuard.classify("com.android.providers.downloads"))
    }

    // ---------------------------------------------------------------- лаунчеры и заводские

    @Test
    fun `пять известных лаунчеров классифицируются как лаунчеры`() {
        val fromAsset = safeJson.getJSONArray("knownLaunchers").let { arr ->
            (0 until arr.length()).map { arr.getString(it) }
        }
        assertEquals(fromAsset.toSet(), PackageGuard.KNOWN_LAUNCHERS)
        fromAsset.forEach { assertEquals(it, Verdict.LAUNCHER, PackageGuard.classify(it)) }
        assertEquals(Verdict.SAFE, PackageGuard.classify("com.example.app"))
    }

    @Test
    fun `лаунчер CVTE защищён независимо от списка известных`() {
        assertEquals(Verdict.LAUNCHER, PackageGuard.classify("com.cvte.tv.launcher"))
        assertEquals(Verdict.LAUNCHER, PackageGuard.classify("com.cvte.tv.launcher.partner"))
    }

    @Test
    fun `заводские и тестовые приложения получают FACTORY`() {
        listOf(
            "com.duokan.factorytest",
            "com.vendor.factory_test",
            "com.vendor.factorymode",
            "mediatek.factorymenu.ui",
            "com.cvte.tv.hkcfac"
        ).forEach { assertEquals(it, Verdict.FACTORY, PackageGuard.classify(it)) }
        assertEquals(Verdict.SAFE, PackageGuard.classify("com.android.printspooler"))
    }

    @Test
    fun `setupwraith отдельный вердикт`() {
        assertEquals(Verdict.SETUP_WRAITH, PackageGuard.classify("com.google.android.tungsten.setupwraith"))
    }

    // ---------------------------------------------------------------- инъекция

    @Test
    fun `символы оболочки в имени пакета отклоняются целиком`() {
        val attacks = listOf(
            "com.example;reboot",
            "com.example'",
            "com.example\"",
            "com.example`id`",
            "com.example\$(id)",
            "com.example|rm",
            "com.example&whoami",
            "com.example>out",
            "com.example\\n",
            "android.autoinstalls.config.xiaomi*",
            "com.example.app?"
        )
        attacks.forEach { bad ->
            assertFalse("должно быть отклонено: $bad", PackageGuard.isValidPackage(bad))
            assertEquals("должно быть UNKNOWN: $bad", Verdict.UNKNOWN, PackageGuard.classify(bad))
        }
        val report = PackageGuard.audit(listOf("com.example;reboot", "com.android.printspooler"))
        assertEquals(listOf("com.example;reboot"), report.invalid)
        assertEquals(listOf("com.android.printspooler"), report.allowed)
        assertTrue(report.hasHardBlock)
    }

    @Test
    fun `компонент с инъекцией отклоняется`() {
        assertTrue(PackageGuard.isValidComponent("com.gathin.tvhome/.MainActivity"))
        assertFalse(PackageGuard.isValidComponent("com.gathin.tvhome/.MainActivity;reboot"))
        assertFalse(PackageGuard.isValidComponent("com.gathin.tvhome/.MainActivity'"))
        assertFalse(PackageGuard.isValidComponent("com.gathin.tvhome"))
    }

    // ---------------------------------------------------------------- отказ до команд

    @Test
    fun `список с ядром даёт ноль разрешённых и оба блокера`() {
        // Так выглядел бы испорченный профиль DB_CONFIRMED: ядро в списке пакетов.
        val selected = listOf("com.android.settings", "com.cltv.mal", "com.android.printspooler")
        val report = PackageGuard.audit(selected, emptyList())
        assertEquals(listOf("com.android.printspooler"), report.allowed)
        assertEquals(
            listOf("com.android.settings", "com.cltv.mal"),
            report.hardBlocked.map { it.first }
        )
        assertTrue(report.hardBlocked.all { it.second == Verdict.PROTECTED })

        // Движок отменяет запуск: та же проверка вызывается до первой pm-команды.
        val blockers = CleanupEngine.guardBlockers(selected, emptyList())
        assertEquals(listOf("com.android.settings", "com.cltv.mal"), blockers.map { it.packageName })
        assertTrue(blockers.all { it.reason.isNotBlank() })
    }

    @Test
    fun `чистый список не даёт блокеров`() {
        assertTrue(CleanupEngine.guardBlockers(listOf("com.android.printspooler"), emptyList()).isEmpty())
    }

    @Test
    fun `движок блокирует лаунчеры и setupwraith`() {
        val selected = listOf(
            "com.google.android.tvlauncher",
            "com.google.android.tungsten.setupwraith",
            "com.android.printspooler"
        )
        val blockers = CleanupEngine.guardBlockers(selected, emptyList())
        assertEquals(
            listOf("com.google.android.tvlauncher", "com.google.android.tungsten.setupwraith"),
            blockers.map { it.packageName }
        )
        assertEquals(
            listOf(Verdict.LAUNCHER, Verdict.SETUP_WRAITH),
            blockers.map { it.verdict }
        )
        assertTrue(blockers.all { it.reason.isNotBlank() })
        // Обычный пакет не блокируется.
        assertTrue(blockers.none { it.packageName == "com.android.printspooler" })
    }

    // ---------------------------------------------------------------- never-список

    @Test
    fun `never-список делает запись PROTECTED`() {
        val never = listOf("com.google.android.tvlauncher")
        val report = PackageGuard.audit(listOf("com.google.android.tvlauncher"), never)
        // Лаунчер остаётся лаунчером: вердикт по имени важнее списка.
        assertEquals(Verdict.LAUNCHER, report.blocked.single().second)

        val other = PackageGuard.audit(listOf("com.haier.bt_pair_tips"), listOf("com.haier.bt_pair_tips"))
        assertEquals(Verdict.PROTECTED, other.blocked.single().second)
    }

    @Test
    fun `audit сохраняет порядок и не теряет записи`() {
        val requested = listOf(
            "com.android.printspooler",
            "com.android.settings",
            "com.google.android.tvlauncher",
            "com.google.android.tungsten.setupwraith",
            "com.duokan.factorytest",
            "com.android.providers.calendar",
            "com.android.printspooler"
        )
        val report = PackageGuard.audit(requested)
        assertEquals(listOf("com.android.printspooler", "com.android.providers.calendar"), report.allowed)
        val total = report.allowed.size + report.blocked.size + report.invalid.size
        assertEquals(requested.toSet().size, total)
    }
}
