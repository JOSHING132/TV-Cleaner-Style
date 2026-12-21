package ru.tvCleaner.style.theme

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.engine.CleanupEngine
import ru.tvCleaner.style.model.TvTheme
import java.io.File
import java.util.UUID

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
        private const val MANAGED_VERSION = "3.7-tvcleaner-grid2"
        private const val MANAGED_VERSION_CODE = 18
        private const val APPLIED_MARKER = "$REMOTE_DIR/tv-cleaner-applied"
        private val operations = Mutex()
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
        customWallpaper: File? = null,
        onProgress: (String) -> Unit
    ): Result<String> =
        withContext(Dispatchers.IO) { operations.withLock {
            runCatching {
                val config = JSONObject(configJson)
                val managed = config.optJSONArray("grid_apps") != null
                val revision = if (managed) UUID.randomUUID().toString().replace("-", "") else null
                if (revision != null) config.put("tv_cleaner_revision", revision)
                val cfgBytes = config.toString().toByteArray(Charsets.UTF_8)
                require(cfgBytes.size < MAX_CONFIG_BYTES) {
                    "config.json темы слишком большой (${cfgBytes.size} байт, лимит 64 КБ)."
                }
                ensureLauncherInstalled(onProgress, managed).getOrThrow()

                val cfgFile = File(context.cacheDir, "theme-config.json").apply {
                    writeBytes(cfgBytes)
                }
                val wallpaper = customWallpaper ?: wallpaperAsset?.takeIf { it.isNotBlank() }?.let {
                    copyAsset(it, File(context.cacheDir, "theme-wallpaper.jpg"))
                        ?: error("Не удалось открыть обои выбранной темы.")
                }
                withOverlayRollback(onProgress) {
                    onProgress("Отправляю тему «$label» на ТВ…")
                    if (wallpaper != null) publishFile(wallpaper, REMOTE_WALLPAPER)
                    publishFile(cfgFile, REMOTE_CONFIG)

                    onProgress("Перезапускаю домашний экран на ТВ…")
                    restartLauncher()

                    check(client.remoteFileSize(REMOTE_CONFIG) == cfgBytes.size.toLong()) {
                        "Не удалось подтвердить полный файл настроек на ТВ."
                    }
                    val pid = client.shell("pidof $LAUNCHER_PACKAGE").first.trim()
                    check(pid.isNotBlank()) { "Лаунчер не запустился после применения темы." }
                    if (revision != null) requireAppliedRevision(revision)
                    "Тема «$label» применена."
                }
            }
        } }

    suspend fun apply(theme: TvTheme, onProgress: (String) -> Unit): Result<String> =
        applyConfig(
            label = theme.id,
            configJson = theme.configJson,
            wallpaperAsset = if (theme.hasWallpaper) "themes/${theme.id}/wallpaper.jpg" else null,
            onProgress = onProgress
        )

    /** true — установленная версия оставлена на месте. */
    private suspend fun ensureLauncherInstalled(onProgress: (String) -> Unit, managed: Boolean): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val installed = !client.packagePath(LAUNCHER_PACKAGE).isNullOrBlank()
                val version = if (installed && managed) launcherVersion() else null
                if (installed && (!managed || version == MANAGED_VERSION_CODE to MANAGED_VERSION)) {
                    return@runCatching true
                }
                if (installed) {
                    check(version != null && version.first < MANAGED_VERSION_CODE) {
                        "Установленная версия CleanYourTV не поддерживает конструктор и не может быть безопасно заменена."
                    }
                }
                onProgress(if (installed) "Обновляю CleanYourTV с сохранением его настроек…"
                    else "Устанавливаю домашний экран CleanYourTV…")
                val apk = copyAsset("tv-launcher.apk", File(context.cacheDir, "tv-launcher.apk"))
                    ?: error("В приложении не найден установочный файл tv-launcher.apk.")
                installLauncher(apk, replace = installed)
                if (client.packagePath(LAUNCHER_PACKAGE).isNullOrBlank()) {
                    error("Не удалось установить домашний экран CleanYourTV на ТВ.")
                }
                check(!managed || launcherVersion() == MANAGED_VERSION_CODE to MANAGED_VERSION) {
                    "Телевизор не подтвердил версию CleanYourTV с конструктором."
                }
                false
            }
        }

    suspend fun reset(onProgress: (String) -> Unit): Result<String> = withContext(Dispatchers.IO) { operations.withLock {
        runCatching {
            withOverlayRollback(onProgress) {
                onProgress("Возвращаю стандартное оформление ТВ…")
                val (_, code) = client.shell("rm -f $REMOTE_CONFIG $REMOTE_WALLPAPER")
                check(code == 0) { "Не удалось удалить настройки темы на ТВ." }
                restartLauncher()
                "Тема сброшена к заводской."
            }
        }
    } }

    suspend fun activateAsHome(
        savePreviousHome: suspend (String) -> Unit,
        onProgress: (String) -> Unit
    ): Result<String> =
        withContext(Dispatchers.IO) { operations.withLock {
            runCatching {
                ensureLauncherInstalled(onProgress, managed = true).getOrThrow()
                setPreferredHome(onProgress, savePreviousHome)
            }
        } }

    suspend fun restoreInstalledHome(onProgress: (String) -> Unit): Result<String> =
        withContext(Dispatchers.IO) { operations.withLock {
            runCatching {
                check(launcherVersion() == MANAGED_VERSION_CODE to MANAGED_VERSION) {
                    "На ТВ нет версии CleanYourTV с поддержкой сохранённого домашнего экрана."
                }
                setPreferredHome(onProgress)
            }
        } }

    suspend fun isLauncherHome(): Boolean =
        resolvedHome() == android.content.ComponentName.unflattenFromString(CleanupEngine.LAUNCHER_COMPONENT)

    private suspend fun resolvedHome(): android.content.ComponentName? =
        client.currentHomeComponent()?.let(android.content.ComponentName::unflattenFromString)

    private suspend fun setPreferredHome(
        onProgress: (String) -> Unit,
        savePreviousHome: suspend (String) -> Unit = {}
    ): String {
        val previous = resolvedHome()
            ?: error("ТВ не сообщил текущий домашний экран. Смена отменена.")
        if (previous == android.content.ComponentName.unflattenFromString(CleanupEngine.LAUNCHER_COMPONENT)) {
            return "CleanYourTV уже выбран домашним экраном."
        }
        check(previous.packageName != "android" && previous.className != "com.android.tv.settings.system.FallbackHome") {
            "Сначала выберите рабочий домашний экран в настройках телевизора."
        }
        savePreviousHome(previous.flattenToShortString())
        onProgress("Назначаю CleanYourTV домашним экраном…")
        try {
            check(client.setHomeActivity(CleanupEngine.LAUNCHER_COMPONENT) && isLauncherHome()) {
                "Телевизор не подтвердил смену домашнего экрана."
            }
        } catch (failure: Exception) {
            withContext(NonCancellable) {
                runCatching { client.setHomeActivity(previous.flattenToShortString()) }
            }
            throw failure
        }
        return "CleanYourTV выбран домашним экраном. Прошивка может изменить выбор после обновления."
    }

    private suspend fun launcherVersion(): Pair<Int, String>? {
        val (output, code) = client.shell("dumpsys package $LAUNCHER_PACKAGE")
        if (code != 0) return null
        val number = Regex("""(?m)^\s*versionCode=(\d+)\b""").find(output)?.groupValues?.get(1)?.toIntOrNull()
        val name = Regex("""(?m)^\s*versionName=([^\r\n]+)""").find(output)?.groupValues?.get(1)?.trim()
        return if (number == null || name.isNullOrBlank()) null else number to name
    }

    private suspend fun installLauncher(apk: File, replace: Boolean) {
        if (!replace) {
            client.installApk(apk).getOrThrow()
            return
        }
        val staged = "/data/local/tmp/tv-cleaner-${UUID.randomUUID()}.apk"
        try {
            client.pushFile(apk, staged).getOrThrow()
            val (output, code) = client.shell("pm install -r --user 0 $staged")
            check(code == 0 && output.lineSequence().any { it.trim() == "Success" }) {
                "Телевизор отклонил обновление CleanYourTV. Установленная версия сохранена. ${output.trim()}"
            }
        } finally {
            withContext(NonCancellable) { runCatching { client.shell("rm -f $staged") } }
        }
    }

    private suspend fun publishFile(local: File, remote: String) {
        val staged = "$remote.${UUID.randomUUID()}.new"
        try {
            client.pushFile(local, staged).getOrThrow()
            check(client.remoteFileSize(staged) == local.length()) { "Файл темы передан не полностью." }
            check(client.shell("mv -f $staged $remote").second == 0) {
                "Не удалось заменить файл темы на ТВ."
            }
        } finally {
            withContext(NonCancellable) { runCatching { client.shell("rm -f $staged") } }
        }
    }

    private suspend fun requireAppliedRevision(revision: String) {
        repeat(15) {
            val (marker, code) = client.shell("cat $APPLIED_MARKER")
            if (code == 0 && marker.trim() == revision) return
            delay(200)
        }
        error("CleanYourTV не подтвердил сохранение нового дизайна на ТВ.")
    }

    private suspend fun withOverlayRollback(
        onProgress: (String) -> Unit,
        apply: suspend () -> String
    ): String {
        onProgress("Сохраняю предыдущие настройки оформления…")
        val backupDir = File(context.filesDir, "theme-backups").apply { mkdirs() }
        val stamp = System.currentTimeMillis()
        val backups = listOf(
            REMOTE_WALLPAPER to File(backupDir, "wallpaper-$stamp.jpg"),
            REMOTE_CONFIG to File(backupDir, "config-$stamp.json")
        ).associate { (remote, local) ->
            val size = client.remoteFileSize(remote)
            if (size < 0) remote to null else {
                client.pullFile(local, remote).getOrThrow()
                check(local.length() == size) { "Резервная копия темы получена не полностью." }
                remote to local
            }
        }
        try {
            return apply()
        } catch (failure: Exception) {
            val restored = withContext(NonCancellable) {
                val filesRestored = backups.map { (remote, local) ->
                    runCatching {
                        if (local != null) publishFile(local, remote)
                        else check(client.shell("rm -f $remote").second == 0)
                    }.isSuccess
                }.all { it }
                val restarted = runCatching { restartLauncher() }.isSuccess
                filesRestored && restarted
            }
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            val status = if (restored) "Прежнее оформление восстановлено."
            else "Автоматический откат не завершился."
            error("${failure.message ?: "Операция не завершилась."} $status")
        }
    }

    private suspend fun restartLauncher() {
        client.shell("am force-stop $LAUNCHER_PACKAGE")
        val (output, code) = client.shell(
            "am start -a android.intent.action.MAIN -c android.intent.category.HOME " +
                "-n ${CleanupEngine.LAUNCHER_COMPONENT}"
        )
        check(code == 0 && !output.contains("Error:", ignoreCase = true)) {
            "Не удалось открыть CleanYourTV: ${output.trim()}"
        }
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
