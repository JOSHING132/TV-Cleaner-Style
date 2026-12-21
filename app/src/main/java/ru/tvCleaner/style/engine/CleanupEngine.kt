package ru.tvCleaner.style.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.adb.PackageGuard
import ru.tvCleaner.style.data.HomeApproval
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.data.Registry
import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus

data class BlockedPackage(
    val packageName: String,
    val verdict: PackageGuard.Verdict,
    val reason: String
)

data class CleanupReport(
    val success: Boolean,
    val messageRu: String,
    val disabledNow: List<String> = emptyList(),
    val failed: List<String> = emptyList(),
    val restorePointId: String? = null,
    val blockedPackages: List<BlockedPackage> = emptyList()
)

class CleanupEngine(
    private val context: Context,
    private val client: AdbTvClient,
    private val restoreManager: RestoreManager
) {
    companion object {
        const val LAUNCHER_PACKAGE = PackageGuard.OUR_LAUNCHER
        const val LAUNCHER_COMPONENT = "com.gathin.tvhome/.MainActivity"
        const val THEME_CONFIG_REMOTE = "/sdcard/Android/data/com.gathin.tvhome/files/config.json"

        private val executionLock = Mutex()
        private const val HOME_QUERY =
            "cmd package query-activities --brief --user 0 -a android.intent.action.MAIN " +
                "-c android.intent.category.HOME"
        private const val SETTINGS_QUERY =
            "cmd package query-activities --brief --user 0 -a android.settings.SETTINGS"
        private const val INPUT_QUERY =
            "cmd package query-activities --brief --user 0 -a android.intent.action.VIEW " +
                "-t vnd.android.cursor.item/channel"

        fun allowedScope(result: CompatibilityResult): Set<String> = when (result.status) {
            CompatibilityStatus.FULL_SUPPORTED,
            CompatibilityStatus.DB_CONFIRMED -> result.profile?.packages.orEmpty().toSet()
            else -> emptySet()
        }

        fun guardBlockers(selected: List<String>, neverList: List<String>): List<BlockedPackage> {
            val report = PackageGuard.audit(selected, neverList)
            return (report.blocked + report.invalid.map { it to PackageGuard.Verdict.UNKNOWN })
                .map { (pkg, verdict) -> BlockedPackage(pkg, verdict, PackageGuard.reason(verdict)) }
        }

        internal fun selectionBlockers(
            result: CompatibilityResult,
            selected: Set<String>,
            neverList: List<String>
        ): List<BlockedPackage> {
            val scope = allowedScope(result)
            val outside = selected - scope
            return outside.map {
                BlockedPackage(it, PackageGuard.Verdict.UNKNOWN, "Пакет вне разрешённого списка для этой прошивки.")
            } + guardBlockers(
                (selected - outside).toList(),
                neverList + result.guardedPackages + result.profile?.denylistHits.orEmpty()
            )
        }

        internal fun sameFirmware(expected: String, live: String): Boolean =
            expected == live && CompatibilityEngine.parseFingerprint(expected) != null
    }

    /** Read the TV roles independently of the catalog. Used by the preview and before every write batch. */
    suspend fun protectedRoles(candidates: Set<String>): Map<String, String> = withContext(Dispatchers.IO) {
        val (user, userCode) = client.shell("am get-current-user")
        check(userCode == 0 && user.trim() == "0") {
            "Очистка доступна для основного пользователя телевизора."
        }
        val home = rolePackages(HOME_QUERY, allowEmpty = false)
        val settings = rolePackages(SETTINGS_QUERY, allowEmpty = false)
        val inputs = rolePackages(INPUT_QUERY, allowEmpty = true)
        val (imeOutput, imeCode) = client.shell("ime list -s")
        val ime = componentPackages(imeOutput)
        check(imeCode == 0 && ime.isNotEmpty()) { "Не удалось проверить методы ввода ТВ." }
        val currentHome = client.currentHomeComponent()?.takeIf(PackageGuard::isValidComponent)
        check(currentHome != null) { "Не удалось проверить текущий домашний экран." }

        buildMap {
            settings.forEach { put(it, "Открывает настройки телевизора.") }
            inputs.forEach { put(it, "Открывает телевизионные входы.") }
            ime.forEach { put(it, "Метод ввода телевизора.") }
            (home + currentHome.substringBefore('/')).forEach { put(it, "Обработчик домашнего экрана.") }
            val remaining = candidates.filter { it !in this && PackageGuard.isValidPackage(it) }
            for (chunk in remaining.chunked(30)) {
                val packages = chunk.joinToString(" ")
                val (out, code) = client.shell(
                    "for p in $packages; do d=\$(dumpsys package \$p 2>/dev/null) || d=''; " +
                        "case \"\$d\" in *'Package ['*) " +
                        "case \"\$d\" in *TV_INPUT_HARDWARE*|*BIND_TV_INPUT*|*HDMI_CEC*|*MANAGE_USB*|" +
                        "*DEVICE_POWER*|*MEDIA_CONTENT_CONTROL*|*MOUNT_UNMOUNT_FILESYSTEMS*|*NETWORK_STACK*|" +
                        "*' PERSISTENT '*|*' PERSISTENT]'*) echo \"protected \$p\";; " +
                        "*) echo \"optional \$p\";; esac;; *) echo \"unknown \$p\";; esac; done"
                )
                val checked = if (code == 0) out.lineSequence().map { it.trim() }.toSet() else emptySet()
                for (pkg in chunk) {
                    when {
                        "protected $pkg" in checked ->
                            put(pkg, "Объявляет системную роль в управлении устройством или воспроизведением.")
                        "optional $pkg" !in checked -> put(pkg, "Не удалось проверить назначение пакета.")
                    }
                }
            }
        }
    }

    private suspend fun rolePackages(command: String, allowEmpty: Boolean): Set<String> {
        val (out, code) = client.shell(command)
        val parsed = componentPackages(out)
        check(code == 0 && (parsed.isNotEmpty() || (allowEmpty &&
            out.lineSequence().any { it.trim() == "No activities found" || it.trim() == "0 activities found:" }))) {
            "Не удалось проверить обработчики домашнего экрана, настроек и входов ТВ."
        }
        return parsed
    }

    private fun componentPackages(output: String): Set<String> = output.lineSequence()
        .map { it.trim() }
        .filter(PackageGuard::isValidComponent)
        .map { it.substringBefore('/') }
        .toSet()

    suspend fun execute(
        selected: Set<String>,
        fingerprintRaw: String,
        onProgress: (String) -> Unit
    ): CleanupReport = withContext(Dispatchers.IO) {
        executionLock.withLock { executeConfirmed(selected.toSet(), fingerprintRaw, onProgress) }
    }

    private suspend fun executeConfirmed(
        selected: Set<String>,
        fingerprintRaw: String,
        onProgress: (String) -> Unit
    ): CleanupReport {
        if (selected.isEmpty()) return CleanupReport(false, "Выберите приложения для отключения.")
        val attempted = mutableListOf<String>()
        var restoreId: String? = null
        var deviceKey: String? = null
        try {
            val live = client.readIdentity()
            if (!sameFirmware(fingerprintRaw, live.fingerprintRaw)) {
                return CleanupReport(false, "Прошивка изменилась. Переподключитесь и заново проверьте список.")
            }
            val universal = Registry.loadUniversalSafe(context)
            val result = CompatibilityEngine.evaluate(
                live, Registry.loadProfiles(context), Registry.loadFamilies(context), universal
            )
            val blockers = selectionBlockers(result, selected, universal.neverList)
            if (blockers.isNotEmpty()) {
                return CleanupReport(false, "Выбранный набор содержит защищённые или неподтверждённые пакеты.",
                    blockedPackages = blockers)
            }

            onProgress("Проверяю состояние приложений и системные функции…")
            val states = client.listPackageStates().filter { it.packageName in selected && !it.disabled }
            val enabled = states.map { it.packageName }.toSet()
            if (enabled != selected) {
                return CleanupReport(false, "Список включённых приложений изменился. Обновите план очистки.")
            }
            val liveProtected = protectedRoles(enabled)
            if (liveProtected.isNotEmpty()) {
                return CleanupReport(false, "В выбранном наборе найдены защищённые пакеты.",
                    blockedPackages = liveProtected.map { (pkg, reason) ->
                        BlockedPackage(pkg, PackageGuard.Verdict.PROTECTED, reason)
                    })
            }

            deviceKey = HomeApproval.readKey(client, live)
                ?: return CleanupReport(false, "Не удалось надёжно опознать ТВ для восстановления.")
            restoreId = restoreManager.create(
                profileId = result.profile?.profileId ?: result.status.name,
                fingerprint = fingerprintRaw,
                homeComponent = null,
                states = states,
                themeOverlayPresent = false,
                deviceKey = deviceKey
            ).id

            for (pkg in selected) {
                onProgress("Отключаю $pkg…")
                attempted.add(pkg)
                check(client.disableUser(pkg)) { "Не удалось отключить $pkg." }
            }
            val after = client.listPackageStates().filter { it.disabled }.map { it.packageName }.toSet()
            check(after.containsAll(selected)) { "Телевизор не подтвердил отключение всех приложений." }
            return CleanupReport(true, "Отключено приложений: ${selected.size}.", selected.toList(),
                restorePointId = restoreId)
        } catch (e: Exception) {
            val unrecovered = withContext(NonCancellable) { rollback(attempted, fingerprintRaw, deviceKey) }
            if (e is CancellationException) throw e
            val recovery = when {
                unrecovered.isNotEmpty() -> "Проверьте точку восстановления: ${unrecovered.joinToString()}."
                attempted.isNotEmpty() -> "Исходное состояние приложений восстановлено."
                else -> "Очистка прервана до отключения приложений."
            }
            return CleanupReport(false, "${e.message ?: "Ошибка очистки"} $recovery",
                failed = unrecovered, restorePointId = restoreId)
        }
    }

    private suspend fun rollback(attempted: List<String>, fingerprintRaw: String, deviceKey: String?): List<String> {
        if (attempted.isEmpty()) return emptyList()
        return runCatching {
            val live = client.readIdentity()
            if (!sameFirmware(fingerprintRaw, live.fingerprintRaw) ||
                deviceKey == null || HomeApproval.readKey(client, live) != deviceKey
            ) return attempted
            val disabled = client.listPackageStates().filter { it.disabled }.map { it.packageName }.toSet()
            attempted.filter { it in disabled }.forEach { runCatching { client.enable(it) } }
            val after = client.listPackageStates().associate { it.packageName to it.disabled }
            attempted.filter { after[it] != false }
        }.getOrDefault(attempted)
    }
}
