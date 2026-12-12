package ru.tvCleaner.style.theme

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.engine.CleanupEngine
import ru.tvCleaner.style.model.TvTheme
import java.io.File

/**
 * Применение тем CleanYourTV (TZ §10): валидация config.json (< 64 КБ, объект),
 * резервная копия текущего оверлея pull-ом на телефон, push config+wallpaper,
 * перезапуск лаунчера и проверка pid. Сброс = удаление оверлея.
 */
class ThemeApplier(
    private val context: Context,
    private val client: AdbTvClient
) {
    companion object {
        const val REMOTE_DIR = "/sdcard/Android/data/com.gathin.tvhome/files"
        const val REMOTE_CONFIG = "$REMOTE_DIR/config.json"
        const val REMOTE_WALLPAPER = "$REMOTE_DIR/wallpaper.jpg"
        const val MAX_CONFIG_BYTES = 64 * 1024
        const val LAUNCHER_PACKAGE = CleanupEngine.LAUNCHER_PACKAGE
    }

    /**
     * Применение произвольного конфига лаунчера (стили домашнего экрана): валидация config.json
     * (< 64 КБ, объект), резервная копия, push config+wallpaper, перезапуск лаунчера и проверка pid.
     * [wallpaperAsset] — путь внутри assets; null или пусто — обои не отправляются.
     */
    suspend fun applyConfig(
        label: String,
        configJson: String,
        wallpaperAsset: String?,
        onProgress: (String) -> Unit
    ): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfgBytes = configJson.toByteArray(Charsets.UTF_8)
                require(cfgBytes.size < MAX_CONFIG_BYTES) {
                    "config.json темы слишком большой (${cfgBytes.size} байт, лимит 64 КБ)."
                }
                // Должен быть JSON-объект.
                JSONObject(configJson)

                // Пользователь не должен ставить лаунчер вручную: ставим сами, если его нет.
                ensureLauncherInstalled(onProgress).getOrThrow()

                onProgress("Сохраняю резервную копию текущей темы на телефоне…")
                backupCurrentOverlay()

                onProgress("Отправляю тему «$label» на ТВ…")
                val cfgFile = File(context.cacheDir, "theme-config.json").apply {
                    writeText(configJson, Charsets.UTF_8)
                }
                val r1 = client.pushFile(cfgFile, REMOTE_CONFIG)
                if (r1.isFailure) error("Не удалось отправить config.json: ${r1.exceptionOrNull()?.message}")

                if (!wallpaperAsset.isNullOrBlank()) {
                    val wpFile = copyAsset(wallpaperAsset, File(context.cacheDir, "theme-wallpaper.jpg"))
                    if (wpFile != null) {
                        val r2 = client.pushFile(wpFile, REMOTE_WALLPAPER)
                        if (r2.isFailure) error("Не удалось отправить wallpaper.jpg: ${r2.exceptionOrNull()?.message}")
                    }
                }

                onProgress("Перезапускаю домашний экран на ТВ…")
                restartLauncher()

                val size = client.remoteFileSize(REMOTE_CONFIG)
                if (size <= 0L) error("config.json не найден на ТВ после отправки.")
                val pid = client.shell("pidof $LAUNCHER_PACKAGE").first.trim()
                if (pid.isBlank()) error("Лаунчер не запустился после применения темы (pid пуст).")
                "Тема «$label» применена. Лаунчер работает (pid $pid), config.json на ТВ: $size байт."
            }
        }

    suspend fun apply(theme: TvTheme, onProgress: (String) -> Unit): Result<String> =
        applyConfig(
            label = theme.id,
            configJson = theme.configJson,
            wallpaperAsset = if (theme.hasWallpaper) "themes/${theme.id}/wallpaper.jpg" else null,
            onProgress = onProgress
        )

    /** true — лаунчер уже был установлен; false — установили сейчас. */
    suspend fun ensureLauncherInstalled(onProgress: (String) -> Unit): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!client.packagePath(LAUNCHER_PACKAGE).isNullOrBlank()) return@runCatching true
                onProgress("Домашний экран CleanYourTV не установлен — устанавливаю…")
                val apk = copyAsset("tv-launcher.apk", File(context.cacheDir, "tv-launcher.apk"))
                    ?: error("В приложении не найден установочный файл tv-launcher.apk.")
                client.installApk(apk).getOrThrow()
                if (client.packagePath(LAUNCHER_PACKAGE).isNullOrBlank()) {
                    error("Не удалось установить домашний экран CleanYourTV на ТВ.")
                }
                false
            }
        }

    suspend fun reset(onProgress: (String) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress("Удаляю оверлей темы с ТВ…")
            client.shell("rm -f $REMOTE_CONFIG $REMOTE_WALLPAPER")
            restartLauncher()
            val size = client.remoteFileSize(REMOTE_CONFIG)
            if (size > 0L) error("config.json всё ещё есть на ТВ после сброса ($size байт).")
            "Тема сброшена к заводской."
        }
    }

    private suspend fun backupCurrentOverlay() {
        val backupDir = File(context.filesDir, "theme-backups").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val localCfg = File(backupDir, "config-$stamp.json")
        runCatching { client.pullFile(localCfg, REMOTE_CONFIG) }
        if (localCfg.exists() && localCfg.length() > 0) {
            val localWp = File(backupDir, "wallpaper-$stamp.jpg")
            runCatching { client.pullFile(localWp, REMOTE_WALLPAPER) }
        }
    }

    private suspend fun restartLauncher() {
        client.shell("am force-stop $LAUNCHER_PACKAGE")
        client.shell(
            "am start -a android.intent.action.MAIN -c android.intent.category.HOME " +
                "-n ${CleanupEngine.LAUNCHER_COMPONENT}"
        )
    }

    /** Копирует файл из assets во временный файл; null — если ассета нет. */
    private fun copyAsset(assetPath: String, outFile: File): File? =
        try {
            context.assets.open(assetPath).use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            outFile
        } catch (e: Exception) {
            null
        }
}
