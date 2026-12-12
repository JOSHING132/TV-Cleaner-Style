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

    suspend fun apply(theme: TvTheme, onProgress: (String) -> Unit): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cfgBytes = theme.configJson.toByteArray(Charsets.UTF_8)
                require(cfgBytes.size < MAX_CONFIG_BYTES) {
                    "config.json темы слишком большой (${cfgBytes.size} байт, лимит 64 КБ)."
                }
                // Должен быть JSON-объект.
                JSONObject(theme.configJson)

                if (client.packagePath(LAUNCHER_PACKAGE).isNullOrBlank()) {
                    error("Домашний экран CleanYourTV не установлен на ТВ. Сначала выполните очистку.")
                }

                onProgress("Сохраняю резервную копию текущей темы на телефоне…")
                backupCurrentOverlay()

                onProgress("Отправляю тему «${theme.id}» на ТВ…")
                val cfgFile = File(context.cacheDir, "theme-config.json").apply {
                    writeText(theme.configJson, Charsets.UTF_8)
                }
                val r1 = client.pushFile(cfgFile, REMOTE_CONFIG)
                if (r1.isFailure) error("Не удалось отправить config.json: ${r1.exceptionOrNull()?.message}")

                if (theme.hasWallpaper) {
                    val wpFile = copyAssetThemeFile(theme.id, "wallpaper.jpg")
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
                "Тема «${theme.id}» применена. Лаунчер работает (pid $pid), config.json на ТВ: $size байт."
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

    private fun copyAssetThemeFile(themeId: String, fileName: String): File? {
        val assetPath = "themes/$themeId/$fileName"
        return try {
            val out = File(context.cacheDir, "theme-$themeId-$fileName")
            context.assets.open(assetPath).use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }
            out
        } catch (e: Exception) {
            null
        }
    }
}
