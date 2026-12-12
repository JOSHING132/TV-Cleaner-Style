package ru.tvCleaner.style.adb

import android.content.Context
import dadb.AdbKeyPair
import dadb.Dadb
import dadb.InstallResult
import dadb.SyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.model.PackageState
import ru.tvCleaner.style.adb.pairing.PairingClient
import ru.tvCleaner.style.adb.pairing.TlsCertFactory
import ru.tvCleaner.style.adb.pairing.TlsProxy
import ru.tvCleaner.style.model.TvIdentity
import java.io.File

/**
 * Тонкая обёртка над dadb (dev.mobile:dadb 2.0.0): одно соединение с ТВ,
 * все операции — через shell. Ключи ADB хранятся только на телефоне
 * (filesDir) и никогда не покидают устройство.
 */
class AdbTvClient(val context: Context) : AutoCloseable {

    private var dadb: Dadb? = null
    private var proxy: TlsProxy? = null

    val isConnected: Boolean get() = dadb != null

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

    private fun keyFiles(): Pair<File, File> {
        val dir = File(context.filesDir, "adbkey").apply { mkdirs() }
        return File(dir, "adbkey") to File(dir, "adbkey.pub")
    }

    /**
     * Связывание по 6-значному коду (SPAKE2): возвращает GUID устройства,
     * который ТВ выдаёт после успешного связывания.
     */
    suspend fun pair(host: String, port: Int, code: String): String = withContext(Dispatchers.IO) {
        keyPair() // создаёт пару ключей, если её ещё нет
        val (priv, pub) = keyFiles()
        PairingClient.pair(host.trim(), port, code, priv, pub)
    }

    /**
     * Подключение к порту беспроводной отладки (_adb-tls-connect) через
     * локальный TLS-прокси: dadb ходит plain TCP на 127.0.0.1, прокси несёт
     * трафик внутри TLS до ТВ с нашим клиентским сертификатом.
     */
    suspend fun connectTls(host: String, port: Int): Unit = withContext(Dispatchers.IO) {
        closeQuietly()
        keyPair()
        val (priv, _) = keyFiles()
        val ctx = TlsCertFactory.sslContext(priv)
        val p = TlsProxy(host.trim(), port, ctx)
        proxy = p
        try {
            dadb = Dadb.create("127.0.0.1", p.localPort, keyPair())
            val r = dadb!!.shell("getprop ro.build.fingerprint")
            if (r.exitCode != 0 && r.output.isBlank()) {
                throw IllegalStateException(
                    "ТВ не ответило по беспроводному ADB. Свяжите телефон с ТВ по коду " +
                        "и проверьте, что беспроводная отладка на ТВ включена."
                )
            }
        } catch (e: Exception) {
            closeQuietly()
            throw e
        }
    }

    suspend fun shell(command: String): Pair<String, Int> = withContext(Dispatchers.IO) {
        val d = dadb ?: throw IllegalStateException("Соединение с ТВ не открыто.")
        val r = d.shell(command)
        (r.allOutput.ifBlank { r.output }) to r.exitCode
    }

    private suspend fun getprop(name: String): String =
        shell("getprop $name").first.trim()

    suspend fun readIdentity(): TvIdentity = withContext(Dispatchers.IO) {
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
            incremental = getprop("ro.build.version.incremental")
        )
    }

    /** Все пакеты и какие из них отключены (pm list packages / -d). */
    suspend fun listPackageStates(): List<PackageState> = withContext(Dispatchers.IO) {
        val all = shell("pm list packages").first.lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotBlank() }.toSet()
        val disabled = shell("pm list packages -d").first.lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotBlank() }.toSet()
        all.sorted().map { PackageState(it, it in disabled) }
    }

    suspend fun packagePath(pkg: String): String? = withContext(Dispatchers.IO) {
        val out = shell("pm path $pkg").first.trim()
        if (out.startsWith("package:")) out.removePrefix("package:") else null
    }

    /** Отключение для user 0 (ОБРАТИМО; систему не удаляем). */
    suspend fun disableUser(pkg: String): Boolean = withContext(Dispatchers.IO) {
        val (out, code) = shell("pm disable-user --user 0 $pkg")
        code == 0 && out.contains("disabled")
    }

    suspend fun enable(pkg: String): Boolean = withContext(Dispatchers.IO) {
        val (out, code) = shell("pm enable $pkg")
        code == 0 && !out.contains("Failed", ignoreCase = true)
    }

    /** Текущий компонент HOME (resolve-activity, краткий формат). */
    suspend fun currentHomeComponent(): String? = withContext(Dispatchers.IO) {
        val out = shell(
            "cmd package resolve-activity --brief " +
                "-a android.intent.action.MAIN -c android.intent.category.HOME"
        ).first
        out.lines().map { it.trim() }
            .firstOrNull { it.contains('/') && !it.startsWith("priority=") && !it.startsWith("preferredOrder=") }
    }

    suspend fun setHomeActivity(component: String): Boolean = withContext(Dispatchers.IO) {
        val (out, code) = shell("cmd package set-home-activity $component")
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
        try { proxy?.close() } catch (_: Exception) {}
        proxy = null
    }

    override fun close() = closeQuietly()
}
