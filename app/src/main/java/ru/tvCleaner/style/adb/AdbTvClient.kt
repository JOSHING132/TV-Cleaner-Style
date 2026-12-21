package ru.tvCleaner.style.adb

import android.content.Context
import dadb.AdbKeyPair
import dadb.Dadb
import dadb.InstallResult
import dadb.SyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.model.PackageState
import ru.tvCleaner.style.model.DeviceClassifier
import ru.tvCleaner.style.model.TvIdentity
import java.io.File

/**
 * Тонкая обёртка над dadb (dev.mobile:dadb 2.0.0): одно соединение с ТВ,
 * все операции — через shell. Ключи ADB хранятся только на телефоне
 * (filesDir) и никогда не покидают устройство.
 */
class AdbTvClient(val context: Context) : AutoCloseable {

    companion object {
        /** Единственная проверка имени пакета и компонента — в [PackageGuard]. */
        private const val MAX_NAME_LENGTH = 255
    }

    private var dadb: Dadb? = null

    val isConnected: Boolean get() = dadb != null

    /**
     * Проверка имени пакета на границе клиента: каталог профилей скачивается с GitHub и
     * не подписан, поэтому битая или подделанная запись не должна дойти до shell.
     */
    private fun requirePackage(pkg: String): String {
        require(pkg.length <= MAX_NAME_LENGTH && PackageGuard.isValidPackage(pkg)) {
            "Недопустимое имя пакета: «$pkg»"
        }
        return pkg
    }

    /** Проверка компонента (`pkg/.Activity`) перед подстановкой в `set-home-activity`. */
    private fun requireComponent(component: String): String {
        require(component.length <= MAX_NAME_LENGTH && PackageGuard.isValidComponent(component)) {
            "Недопустимый компонент: «$component»"
        }
        return component
    }

    private fun keyPair(): AdbKeyPair {
        val dir = File(context.filesDir, "adbkey").apply { mkdirs() }
        val priv = File(dir, "adbkey")
        val pub = File(dir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) {
            AdbKeyPair.generate(priv, pub)
        }
        return AdbKeyPair.read(priv, pub)
    }

    suspend fun connect(host: String, port: Int, timeoutMs: Int = 8000): Unit = withContext(Dispatchers.IO) {
        closeQuietly()
        dadb = Dadb.create(host.trim(), port, keyPair(), timeoutMs, 15000)
        // Проверка соединения: getprop должен ответить.
        val r = dadb!!.shell("getprop ro.build.fingerprint")
        if (r.exitCode != 0 && r.output.isBlank()) {
            closeQuietly()
            throw IllegalStateException("ТВ не ответил по ADB (код ${r.exitCode}).")
        }
    }

    suspend fun shell(command: String): Pair<String, Int> = withContext(Dispatchers.IO) {
        val d = dadb ?: throw IllegalStateException("Соединение с ТВ не открыто.")
        val r = d.shell(command)
        (r.allOutput.ifBlank { r.output }) to r.exitCode
    }

    suspend fun readIdentity(): TvIdentity = withContext(Dispatchers.IO) {
        val (properties, exitCode) = shell("getprop")
        check(exitCode == 0) { "Не удалось прочитать свойства Android TV." }
        val propertyLine = Regex("""^\[([^\]]+)]\s*:\s*\[(.*)]$""")
        val values = properties.lineSequence().mapNotNull { line ->
            propertyLine.matchEntire(line.trim())?.let { it.groupValues[1] to it.groupValues[2] }
        }.toMap()
        fun getprop(name: String): String = values[name].orEmpty()

        // Признаки класса устройства читаются здесь же: экран подключения решает «это ТВ?»
        // до любого изменения, и решать это должен один источник, а не UI по кусочкам.
        val leanback = try {
            val (out, _) = shell("pm has-feature ${DeviceClassifier.leanbackFeature()}")
            when (out.trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            }
        } catch (e: Exception) {
            null
        }
        val installed = try {
            shell("pm list packages").first.lines()
                .map { it.removePrefix("package:").trim() }
                .filter { it.isNotBlank() }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
        TvIdentity(
            manufacturer = getprop("ro.product.manufacturer"),
            brand = getprop("ro.product.brand"),
            model = getprop("ro.product.model"),
            device = getprop("ro.product.device"),
            product = getprop("ro.product.name"),
            hardware = getprop("ro.hardware"),
            fingerprintRaw = getprop("ro.build.fingerprint"),
            displayId = getprop("ro.build.display.id"),
            release = getprop("ro.build.version.release"),
            sdk = getprop("ro.build.version.sdk").toIntOrNull(),
            incremental = getprop("ro.build.version.incremental"),
            characteristics = getprop("ro.build.characteristics"),
            leanback = leanback,
            leanbackLauncher = installed.any {
                it == "com.google.android.tvlauncher" ||
                    it == "com.google.android.leanbacklauncher" ||
                    it == "com.google.android.apps.tv.launcherx"
            },
            tvInputService = installed.any { DeviceClassifier.isTvPackage(it) }
        )
    }

    /** Все пакеты и какие из них отключены (pm list packages / -d). */
    suspend fun listPackageStates(): List<PackageState> = withContext(Dispatchers.IO) {
        suspend fun readPackages(filter: String): Set<String> {
            val (output, code) = shell("pm list packages --user 0 $filter")
            val lines = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            check(code == 0 && lines.all { it.startsWith("package:") }) {
                "Не удалось прочитать состояние установленных приложений."
            }
            return lines.map { it.removePrefix("package:") }.toSet()
        }

        val enabled = readPackages("-e")
        val disabled = readPackages("-d")
        check(enabled.isNotEmpty() && enabled.intersect(disabled).isEmpty()) {
            "Телевизор вернул неполное или противоречивое состояние приложений."
        }
        (enabled + disabled).sorted().map { PackageState(it, it in disabled) }
    }


    /** Пакеты с доступными плитками, как в каталоге приложений Android TV. */
    suspend fun listLauncherPackages(): List<String> = withContext(Dispatchers.IO) {
        val component = Regex("""^\s*([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)/[A-Za-z0-9_.$]+\s*$""")
        val responses = listOf("LEANBACK_LAUNCHER", "LAUNCHER").map { category ->
            shell(
                "cmd package query-activities --brief --user 0 " +
                    "-a android.intent.action.MAIN -c android.intent.category.$category"
            )
        }
        check(responses.any { (_, code) -> code == 0 }) { "Телевизор не вернул список приложений." }
        responses.asSequence()
            .filter { (_, code) -> code == 0 }
            .flatMap { (output, _) -> output.lineSequence() }
            .mapNotNull { component.matchEntire(it)?.groupValues?.get(1) }
            .filter { it != "com.gathin.tvhome" }
            .distinct()
            .sorted()
            .toList()
    }

    suspend fun packagePath(pkg: String): String? = withContext(Dispatchers.IO) {
        val out = shell("pm path ${requirePackage(pkg)}").first.trim()
        if (out.startsWith("package:")) out.removePrefix("package:") else null
    }

    /** Отключение для user 0 (ОБРАТИМО; систему не удаляем). */
    suspend fun disableUser(pkg: String): Boolean = withContext(Dispatchers.IO) {
        val (out, code) = shell("pm disable-user --user 0 ${requirePackage(pkg)}")
        code == 0 && out.contains("disabled")
    }

    suspend fun enable(pkg: String): Boolean = withContext(Dispatchers.IO) {
        val (out, code) = shell("pm enable --user 0 ${requirePackage(pkg)}")
        code == 0 && !out.contains("Failed", ignoreCase = true)
    }

    /** Текущий компонент HOME системного пользователя (user 0). */
    suspend fun currentHomeComponent(): String? = withContext(Dispatchers.IO) {
        val (out, code) = shell(
            "cmd package resolve-activity --brief --user 0 " +
                "-a android.intent.action.MAIN -c android.intent.category.HOME"
        )
        if (code != 0) return@withContext null
        out.lines().map { it.trim() }
            .lastOrNull(PackageGuard::isValidComponent)
    }

    suspend fun setHomeActivity(component: String): Boolean = withContext(Dispatchers.IO) {
        val (out, code) = shell("cmd package set-home-activity --user 0 ${requireComponent(component)}")
        code == 0 && !out.contains("Failed", ignoreCase = true) && !out.contains("IllegalArgument", ignoreCase = true)
    }

    suspend fun installApk(localFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        val d = dadb ?: return@withContext Result.failure(IllegalStateException("Нет соединения с ТВ."))
        try {
            when (val r = d.install(localFile)) {
                is InstallResult.Success -> Result.success(Unit)
                is InstallResult.Failure -> Result.failure(IllegalStateException("Установка APK отклонена ТВ: ${r.reason}"))
                else -> Result.failure(IllegalStateException("Неизвестный результат установки."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pushFile(localFile: File, remotePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val d = dadb ?: return@withContext Result.failure(IllegalStateException("Нет соединения с ТВ."))
        try {
            when (val r = d.push(localFile, remotePath)) {
                is SyncResult.Success -> Result.success(Unit)
                is SyncResult.Failure -> Result.failure(IllegalStateException("Копирование на ТВ не удалось: ${r.reason}"))
                else -> Result.failure(IllegalStateException("Неизвестный результат копирования."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pullFile(localFile: File, remotePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val d = dadb ?: return@withContext Result.failure(IllegalStateException("Нет соединения с ТВ."))
        try {
            when (val r = d.pull(localFile, remotePath)) {
                is SyncResult.Success -> Result.success(Unit)
                is SyncResult.Failure -> Result.failure(IllegalStateException("Чтение с ТВ не удалось: ${r.reason}"))
                else -> Result.failure(IllegalStateException("Неизвестный результат чтения."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun remoteFileSize(remotePath: String): Long = withContext(Dispatchers.IO) {
        shell("stat -c %s $remotePath 2>/dev/null || wc -c < $remotePath").first
            .trim().toLongOrNull() ?: -1L
    }

    fun deleteKeys() {
        File(context.filesDir, "adbkey").deleteRecursively()
    }

    private fun closeQuietly() {
        try { dadb?.close() } catch (_: Exception) {}
        dadb = null
    }

    override fun close() = closeQuietly()
}
