package ru.tvCleaner.style.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.model.TvProfile
import java.io.File

data class CleanupReport(
    val success: Boolean,
    val messageRu: String,
    val disabledNow: List<String>,
    val failed: List<String>,
    val restorePointId: String?,
    val launcherInstalled: Boolean,
    val homeSwitched: Boolean
)

/**
 * Безопасная очистка (TZ §7): точка восстановления -> установка лаунчера ->
 * отключение обычных пакетов по одному с проверкой -> переключение HOME ->
 * только потом отключение стокового лаунчера. При любой ошибке — откат.
 */
class CleanupEngine(
    private val context: Context,
    private val client: AdbTvClient,
    private val restoreManager: RestoreManager
) {
    companion object {
        const val LAUNCHER_PACKAGE = "com.gathin.tvhome"
        const val LAUNCHER_COMPONENT = "com.gathin.tvhome/.MainActivity"
        /** Пакеты, которые отключаем ТОЛЬКО после проверки нового HOME. */
        val GUARDED = setOf(
            "com.google.android.tvlauncher",
            "com.google.android.tungsten.setupwraith"
        )
        const val THEME_CONFIG_REMOTE = "/sdcard/Android/data/com.gathin.tvhome/files/config.json"
    }

    suspend fun execute(
        profile: TvProfile,
        selected: List<String>,
        fingerprintRaw: String,
        onProgress: (String) -> Unit
    ): CleanupReport = withContext(Dispatchers.IO) {
        val disabledNow = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var restoreId: String? = null
        var launcherInstalled = false
        var homeSwitched = false
        var originalHome: String? = null
        val changedFromEnabled = mutableListOf<String>()

        fun fail(reason: String): CleanupReport = CleanupReport(
            success = false,
            messageRu = reason,
            disabledNow = disabledNow.toList(),
            failed = failed.toList(),
            restorePointId = restoreId,
            launcherInstalled = launcherInstalled,
            homeSwitched = homeSwitched
        )

        try {
            if ((profile.compatibilityStatus != "FULL_SUPPORTED" &&
                    profile.compatibilityStatus != "DB_CONFIRMED") || profile.fingerprint == null) {
                return@withContext fail("Профиль не подтверждён базой CleanYourTV. Операция запрещена.")
            }
            val selectable = selected.filter { it !in profile.denylistHits }
            if (selectable.isEmpty()) {
                return@withContext fail("Не выбрано ни одного пакета для отключения.")
            }

            onProgress("Создаю точку восстановления…")
            val statesBefore = client.listPackageStates()
            originalHome = client.currentHomeComponent()
            val themePresent = client.remoteFileSize(THEME_CONFIG_REMOTE) > 0
            val point = restoreManager.create(
                profileId = profile.profileId,
                fingerprint = fingerprintRaw,
                homeComponent = originalHome,
                states = statesBefore,
                themeOverlayPresent = themePresent
            )
            restoreId = point.id
            onProgress("Точка восстановления создана: ${point.id}")

            val guardedSelected = selectable.filter { it in GUARDED }
            val regular = selectable.filter { it !in GUARDED }

            onProgress("Устанавливаю домашний экран CleanYourTV на ТВ…")
            val apkFile = copyAssetToCache("tv-launcher.apk")
            val installRes = client.installApk(apkFile)
            if (installRes.isFailure) {
                return@withContext fail("Не удалось установить домашний экран: ${installRes.exceptionOrNull()?.message}")
            }
            val path = client.packagePath(LAUNCHER_PACKAGE)
            if (path.isNullOrBlank()) {
                return@withContext fail("Домашний экран установился, но не находится в системе (pm path пуст).")
            }
            launcherInstalled = true
            onProgress("Домашний экран установлен и найден в системе.")

            val stateBeforeByName = statesBefore.associate { it.packageName to it.disabled }
            for (pkg in regular) {
                onProgress("Отключаю $pkg…")
                val wasDisabled = stateBeforeByName[pkg] == true
                val ok = client.disableUser(pkg)
                if (!ok) {
                    failed.add(pkg)
                    onProgress("Не удалось отключить $pkg, продолжаю с остальными.")
                    continue
                }
                if (!wasDisabled) changedFromEnabled.add(pkg)
                val nowDisabled = client.listPackageStates().any { it.packageName == pkg && it.disabled }
                if (nowDisabled) {
                    disabledNow.add(pkg)
                } else {
                    failed.add(pkg)
                    onProgress("Пакет $pkg не подтвердился как отключённый.")
                }
            }

            onProgress("Переключаю домашний экран на CleanYourTV…")
            val switched = client.setHomeActivity(LAUNCHER_COMPONENT)
            val homeNow = client.currentHomeComponent()
            if (!switched || homeNow == null || !homeNow.startsWith(LAUNCHER_PACKAGE)) {
                // Откат: включаем обратно то, что было включено, и возвращаем HOME.
                onProgress("HOME не переключился (вижу: ${homeNow ?: "неизвестно"}). Выполняю откат…")
                rollback(changedFromEnabled, originalHome)
                return@withContext fail("Не удалось сделать CleanYourTV домашним экраном. Изменения отменены откатом.")
            }
            homeSwitched = true
            onProgress("Домашний экран переключён. Теперь можно отключать стоковый лаунчер.")

            for (pkg in guardedSelected) {
                onProgress("Отключаю $pkg (после проверки HOME)…")
                val wasDisabled = stateBeforeByName[pkg] == true
                val ok = client.disableUser(pkg)
                if (ok) {
                    if (!wasDisabled) changedFromEnabled.add(pkg)
                    disabledNow.add(pkg)
                } else {
                    failed.add(pkg)
                    onProgress("Не удалось отключить $pkg.")
                }
            }

            CleanupReport(
                success = failed.isEmpty(),
                messageRu = if (failed.isEmpty())
                    "Готово. Отключено пакетов: ${disabledNow.size}. Точка восстановления: $restoreId."
                else "Завершено с ошибками. Отключено: ${disabledNow.size}; не удалось: ${failed.joinToString(", ")}. Точка восстановления: $restoreId.",
                disabledNow = disabledNow.toList(),
                failed = failed.toList(),
                restorePointId = restoreId,
                launcherInstalled = true,
                homeSwitched = true
            )
        } catch (e: Exception) {
            runCatching { rollback(changedFromEnabled, originalHome) }
            fail("Ошибка во время очистки: ${e.message}. Выполнен откат изменённого.")
        }
    }

    /** Включить обратно пакеты, которые мы отключили из включённого состояния, и вернуть HOME. */
    suspend fun rollback(changedFromEnabled: List<String>, originalHome: String?) {
        for (pkg in changedFromEnabled) {
            runCatching { client.enable(pkg) }
        }
        if (!originalHome.isNullOrBlank() && !originalHome.startsWith(LAUNCHER_PACKAGE)) {
            runCatching { client.setHomeActivity(originalHome) }
        }
    }

    private fun copyAssetToCache(assetName: String): File {
        val out = File(context.cacheDir, assetName)
        context.assets.open(assetName).use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        return out
    }

}
