package ru.tvCleaner.style.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.engine.CleanupEngine
import ru.tvCleaner.style.model.PackageState
import ru.tvCleaner.style.model.DeviceClassifier
import ru.tvCleaner.style.model.TvIdentity
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Пакет в снимке ТВ: имя, состояние, тип и путь APK. */
data class PackageRecord(
    val packageName: String,
    val disabled: Boolean,
    /** true — системный, false — сторонний, null — дамп не сказал (список отключённых). */
    val system: Boolean?,
    val apkPath: String
)

/** Полный снимок одного телевизора: идентичность, пакеты, HOME, настройки. */
data class TvSnapshot(
    val capturedAt: String,
    val host: String,
    val port: Int,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val hardware: String,
    val fingerprint: String,
    val displayId: String,
    val release: String,
    val sdk: Int?,
    val incremental: String,
    val packages: List<PackageRecord>,
    val currentHome: String,
    val homeClaimants: List<String>,
    val launcherInstalled: Boolean,
    val launcherVersion: String,
    val defaultInputMethod: String,
    val tvProvisioningState: String,
    val userSetupComplete: String,
    val launcherConfigSize: Long,
    val launcherConfigHead: String,
    val ourDisabled: List<String>,
    val errors: Map<String, String> = emptyMap()
) {
    val displayName: String get() = "$brand $model".trim()
}

/**
 * Хранилище данных о телевизорах: снимок снимается при каждом успешном подключении и
 * складывается в `Android/data/ru.tvCleaner.style/files/inventory/` — туда можно дотянуться
 * по ADB и файловым менеджером без root и разрешений. `report.txt` читает человек (и
 * `tools/import_profiles.py`), `inventory.json` — машина.
 *
 * Захват только читает ТВ: ни одной меняющей команды. Ошибка отдельного запроса
 * записывается в [TvSnapshot.errors] и не прерывает снимок. Чистые функции
 * ([parsePackageStates], [parsePackageRecords], [renderReport], [renderJson],
 * [safeFileName]) не трогают Android API и покрыты JVM-тестами.
 */
object TvVault {

    const val SCHEMA_VERSION = 1

    private const val DIR = "inventory"
    private const val SNAPSHOT_DIR = "snapshots"
    private const val REPORT_FILE = "report.txt"
    private const val INVENTORY_FILE = "inventory.json"
    private const val DOWNLOAD_NAME = "tv-cleaner-report.txt"
    private const val MAX_SNAPSHOTS = 20
    private const val CONFIG_HEAD_BYTES = 2048
    private const val LINE = "================================================================================"

    /** Маркеры разделов сводного дампа `pm list packages`. */
    private const val MARK_SYSTEM = "==SYSTEM=="
    private const val MARK_DISABLED = "==DISABLED=="

    private const val SECTION_THIRD = 0
    private const val SECTION_SYSTEM = 1
    private const val SECTION_DISABLED = 2

    private const val PACKAGES_CMD =
        "pm list packages -f -e -3; echo $MARK_SYSTEM; " +
            "pm list packages -f -e -s; echo $MARK_DISABLED; pm list packages -d"
    private const val CLAIM_CMD =
        "cmd package query-activities --brief -a android.intent.action.MAIN " +
            "-c android.intent.category.HOME"

    private val PKG_RE = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+$")
    private val SNAPSHOT_ORDER = compareBy<TvSnapshot>(
        { it.brand.lowercase(Locale.US) },
        { it.model.lowercase(Locale.US) },
        { it.fingerprint }
    )
    private const val HEX = "0123456789abcdef"

    // ---------------------------------------------------------------- снимок

    /** Снимает ТВ и сохраняет снимок. Ошибки не бросаются — возвращается [Result]. */
    suspend fun capture(
        context: Context,
        client: AdbTvClient,
        identity: TvIdentity,
        host: String,
        port: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            check(DeviceClassifier.isTv(DeviceClassifier.classify(identity)) && client.readIdentity() == identity) {
                "Снимок можно сохранить только для подключённого телевизора."
            }
            val snapshot = collect(context, client, identity, host, port)
            check(client.readIdentity() == identity) { "Телевизор изменился во время сбора данных." }
            saveSnapshot(context, snapshot)
            regenerate(context)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun collect(
        context: Context,
        client: AdbTvClient,
        identity: TvIdentity,
        host: String,
        port: Int
    ): TvSnapshot {
        val errors = LinkedHashMap<String, String>()
        val packages = readPackages(client, errors)
        val home = try {
            client.currentHomeComponent() ?: ""
        } catch (e: Exception) {
            errors["home"] = reason(e)
            ""
        }
        val claimants = parseHomeClaims(read(client, errors, "homeClaims", CLAIM_CMD))
        val launcherPath = try {
            client.packagePath(CleanupEngine.LAUNCHER_PACKAGE)
        } catch (e: Exception) {
            errors["launcher"] = reason(e)
            null
        }
        val launcherVersion = read(
            client, errors, "launcherVersion",
            "dumpsys package ${CleanupEngine.LAUNCHER_PACKAGE} | grep -m1 versionName"
        ).substringAfter('=', "").trim()
        val configSize = try {
            client.remoteFileSize(CleanupEngine.THEME_CONFIG_REMOTE)
        } catch (e: Exception) {
            errors["launcherConfig"] = reason(e)
            -1L
        }
        val configHead = if (configSize > 0) pullConfigHead(context, client, errors) else ""
        val ime = read(client, errors, "ime", "settings get secure default_input_method").trim()
        val provisioning =
            read(client, errors, "provisioning", "settings get global tv_provisioning_state").trim()
        val setup = read(client, errors, "setup", "settings get secure user_setup_complete").trim()

        return TvSnapshot(
            capturedAt = nowIso(),
            host = host.trim(),
            port = port,
            manufacturer = identity.manufacturer,
            brand = identity.brand,
            model = identity.model,
            device = identity.device,
            product = identity.product,
            hardware = identity.hardware,
            fingerprint = identity.fingerprintRaw,
            displayId = identity.displayId,
            release = identity.release,
            sdk = identity.sdk,
            incremental = identity.incremental,
            packages = packages,
            currentHome = home,
            homeClaimants = claimants,
            launcherInstalled = !launcherPath.isNullOrBlank() ||
                packages.any { it.packageName == CleanupEngine.LAUNCHER_PACKAGE },
            launcherVersion = launcherVersion,
            defaultInputMethod = ime,
            tvProvisioningState = provisioning,
            userSetupComplete = setup,
            launcherConfigSize = configSize,
            launcherConfigHead = configHead,
            ourDisabled = ourDisabled(context, packages),
            errors = errors
        )
    }

    private suspend fun read(
        client: AdbTvClient,
        errors: MutableMap<String, String>,
        key: String,
        command: String
    ): String = try {
        client.shell(command).first
    } catch (e: Exception) {
        errors[key] = reason(e)
        ""
    }

    private suspend fun readPackages(
        client: AdbTvClient,
        errors: MutableMap<String, String>
    ): List<PackageRecord> {
        val parsed = parsePackageRecords(read(client, errors, "packages", PACKAGES_CMD))
        if (parsed.isNotEmpty()) return parsed
        return try {
            client.listPackageStates().map { PackageRecord(it.packageName, it.disabled, null, "") }
        } catch (e: Exception) {
            errors["packages"] = reason(e)
            emptyList()
        }
    }

    /** Первые 2 КБ config.json лаунчера: вытаскиваем во временный файл и читаем начало. */
    private suspend fun pullConfigHead(
        context: Context,
        client: AdbTvClient,
        errors: MutableMap<String, String>
    ): String {
        val tmp = File(context.cacheDir, "vault-config.json")
        return try {
            if (client.pullFile(tmp, CleanupEngine.THEME_CONFIG_REMOTE).isFailure) return ""
            val bytes = tmp.readBytes()
            val size = minOf(bytes.size, CONFIG_HEAD_BYTES)
            String(bytes, 0, size, Charsets.UTF_8)
        } catch (e: Exception) {
            errors["launcherConfigHead"] = reason(e)
            ""
        } finally {
            tmp.delete()
        }
    }

    /**
     * Пакеты, отключённые нашей программой: те, что в точке восстановления были включены,
     * а сейчас отключены. Точнее по имеющимся данным не определить, поэтому это догадка,
     * а не факт — в отчёте она так и названа.
     */
    private fun ourDisabled(context: Context, packages: List<PackageRecord>): List<String> {
        val disabledNow = packages.filter { it.disabled }.map { it.packageName }.toSet()
        if (disabledNow.isEmpty()) return emptyList()
        val wasEnabled = HashSet<String>()
        runCatching { RestoreManager(context).list() }.getOrDefault(emptyList()).forEach { point ->
            point.states.forEach { (pkg, disabled) -> if (!disabled) wasEnabled.add(pkg) }
        }
        return disabledNow.filter { it in wasEnabled }.sorted()
    }

    // ---------------------------------------------------------------- чтение

    /** Все сохранённые снимки, отсортированные по бренду и модели. */
    fun snapshots(context: Context): List<TvSnapshot> {
        val dir = File(inventoryDir(context), SNAPSHOT_DIR)
        if (!dir.isDirectory) return emptyList()
        return (dir.listFiles { f -> f.isFile && f.extension == "json" } ?: emptyArray())
            .mapNotNull { f ->
                runCatching { fromJson(JSONObject(f.readText(Charsets.UTF_8))) }.getOrNull()
            }
            .sortedWith(SNAPSHOT_ORDER)
    }

    /** Путь к человекочитаемому отчёту (он же — то, что показываем в настройках). */
    fun reportPath(context: Context): String = File(inventoryDir(context), REPORT_FILE).absolutePath

    // ---------------------------------------------------------------- запись

    /**
     * Пересобирает `report.txt` и `inventory.json` из сохранённых снимков и best-effort
     * копирует отчёт в общую папку Downloads. Возвращает (report.txt, inventory.json).
     */
    fun exportAll(context: Context): Pair<File, File> {
        val files = regenerate(context)
        copyToDownloads(context, files.first)
        return files
    }

    private fun regenerate(context: Context): Pair<File, File> {
        val list = snapshots(context)
        val dir = inventoryDir(context)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("каталог inventory недоступен")
        val report = File(dir, REPORT_FILE)
        val inventory = File(dir, INVENTORY_FILE)
        writeAtomic(report, renderReport(list))
        writeAtomic(inventory, renderJson(list))
        return report to inventory
    }

    private fun saveSnapshot(context: Context, snapshot: TvSnapshot) {
        val dir = File(inventoryDir(context), SNAPSHOT_DIR)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("каталог snapshots недоступен")
        val file = File(
            dir,
            fileNameFor(snapshot.brand, snapshot.model, snapshot.fingerprint) + ".json"
        )
        writeAtomic(file, snapshot.toJson().toString(2))
        val existing = dir.listFiles { f -> f.isFile && f.extension == "json" } ?: emptyArray()
        existing.sortedByDescending { it.lastModified() }.drop(MAX_SNAPSHOTS).forEach { it.delete() }
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            // На части ФС renameTo не перезаписывает существующий файл.
            target.delete()
            if (!tmp.renameTo(target)) throw IOException("не удалось записать ${target.name}")
        }
    }

    /** Копия отчёта в Downloads через MediaStore: без разрешений, best-effort. */
    private fun copyToDownloads(context: Context, report: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, DOWNLOAD_NAME)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { out ->
                report.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            // Копия в Downloads — удобство, а не источник истины: путь на экране важнее.
        }
    }

    // ---------------------------------------------------------------- чистые функции

    /**
     * Разбирает вывод `pm list packages` (в том числе с `-f`, `-3`, `-s`, `-d`).
     * Сводный дамп трёх вызовов разделяется маркерами [MARK_SYSTEM] и [MARK_DISABLED];
     * без маркеров все строки считаются включёнными пакетами.
     */
    fun parsePackageStates(raw: String): List<PackageState> =
        parsePackageRecords(raw).map { PackageState(it.packageName, it.disabled) }

    /** То же, что [parsePackageStates], но с типом пакета и путём APK. */
    fun parsePackageRecords(raw: String): List<PackageRecord> {
        val out = LinkedHashMap<String, PackageRecord>()
        var section = SECTION_THIRD
        for (line in raw.lineSequence()) {
            val text = line.trim()
            if (text == MARK_SYSTEM) { section = SECTION_SYSTEM; continue }
            if (text == MARK_DISABLED) { section = SECTION_DISABLED; continue }
            if (!text.startsWith("package:")) continue
            val body = text.removePrefix("package:").trim()
            if (body.isEmpty()) continue
            val eq = body.lastIndexOf('=')
            val path = if (eq > 0) body.substring(0, eq).trim() else ""
            val name = if (eq > 0) body.substring(eq + 1).trim() else body
            if (!PKG_RE.matches(name)) continue
            val record = when (section) {
                SECTION_DISABLED -> PackageRecord(name, disabled = true, system = null, apkPath = path)
                SECTION_SYSTEM -> PackageRecord(name, disabled = false, system = true, apkPath = path)
                else -> PackageRecord(name, disabled = false, system = false, apkPath = path)
            }
            val previous = out[name]
            // Отключённая запись важнее включённой: она и есть состояние на ТВ.
            out[name] = if (previous == null || record.disabled) record else previous
        }
        return out.values.sortedBy { it.packageName }
    }

    /** Имя файла снимка: brand-model-hash8, только ASCII, без разделителей пути. */
    fun safeFileName(identity: TvIdentity): String =
        fileNameFor(identity.brand, identity.model, identity.fingerprintRaw)

    private fun fileNameFor(brand: String, model: String, fingerprint: String): String {
        val source = if (fingerprint.isBlank()) "$brand|$model" else fingerprint
        val hash = sha256(source).take(8)
        val head = "${slug(brand)}-${slug(model)}".trim('-')
        return if (head.isEmpty()) hash else "$head-$hash"
    }

    private fun slug(raw: String): String {
        val sb = StringBuilder()
        for (ch in raw) {
            when {
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' -> sb.append(ch)
                ch == '.' || ch == '_' || ch == '-' -> sb.append(ch)
                sb.isNotEmpty() && sb.last() != '-' -> sb.append('-')
            }
        }
        return sb.toString().trim('-', '.').ifEmpty { "" }
    }

    /** Человекочитаемый отчёт по всем снимкам. Детерминирован: тот же вход — тот же текст. */
    fun renderReport(snapshots: List<TvSnapshot>): String {
        val sorted = snapshots.sortedWith(SNAPSHOT_ORDER)
        val sb = StringBuilder()
        for (snapshot in sorted) {
            sb.append(renderBlock(snapshot))
            sb.append('\n')
        }
        sb.append(LINE).append('\n')
        sb.append("СВОДКА: ${sorted.size} телевизоров\n")
        sb.append(LINE).append('\n')
        for (snapshot in sorted) {
            val third = snapshot.packages.count { !it.disabled && it.system == false }
            val disabled = snapshot.packages.count { it.disabled }
            sb.append(
                "${snapshot.displayName} — ${snapshot.fingerprint} — пакетов ${snapshot.packages.size} " +
                    "(сторонних $third, отключено $disabled)\n"
            )
        }
        return sb.toString()
    }

    private fun renderBlock(s: TvSnapshot): String {
        val sb = StringBuilder()
        sb.append(LINE).append('\n')
        sb.append("${s.displayName}  (device=${s.device}, product=${s.product}, hardware=${s.hardware})\n")
        sb.append(LINE).append('\n')
        sb.append("Fingerprint: ${s.fingerprint}\n")
        sb.append("Android:     ${s.release} (SDK ${s.sdk ?: "?"})\n")
        sb.append("Сборка:      ${s.displayId}\n")
        sb.append("Incremental: ${s.incremental}\n")
        sb.append("Подключался: ${s.capturedAt}  ${s.host}:${s.port}\n")
        sb.append("Домашний экран по умолчанию: ${s.currentHome.ifBlank { "неизвестно" }}\n")
        sb.append("Претенденты на HOME:")
        if (s.homeClaimants.isEmpty()) {
            sb.append(" (не удалось прочитать)\n")
        } else {
            sb.append('\n')
            s.homeClaimants.forEach { sb.append("  ").append(it).append('\n') }
        }
        val version = s.launcherVersion.ifBlank { "версия неизвестна" }
        sb.append("Лаунчер CleanYourTV установлен: ")
        sb.append(if (s.launcherInstalled) "да $version" else "нет")
        sb.append("\n\n")
        appendPackages(sb, "ВКЛЮЧЁННЫЕ СТОРОННИЕ ПАКЕТЫ", s.packages.filter { !it.disabled && it.system == false })
        appendPackages(sb, "ВКЛЮЧЁННЫЕ СИСТЕМНЫЕ ПАКЕТЫ", s.packages.filter { !it.disabled && it.system == true })
        appendPackages(sb, "ОТКЛЮЧЁННЫЕ ПАКЕТЫ", s.packages.filter { it.disabled })
        sb.append("ОТКЛЮЧЕНЫ НАШЕЙ ПРОГРАММОЙ (${s.ourDisabled.size}):\n")
        s.ourDisabled.forEach { sb.append("  ").append(it).append('\n') }
        sb.append('\n')
        sb.append("СЕРВИСЫ ВВОДА: ${s.defaultInputMethod.ifBlank { "неизвестно" }}\n")
        sb.append("tv_provisioning_state: ${s.tvProvisioningState.ifBlank { "неизвестно" }}   ")
        sb.append("user_setup_complete: ${s.userSetupComplete.ifBlank { "неизвестно" }}\n")
        val sizeText = if (s.launcherConfigSize >= 0) "${s.launcherConfigSize} байт" else "не прочитан"
        sb.append("Конфиг лаунчера на ТВ: $sizeText\n")
        if (s.launcherConfigHead.isBlank()) {
            sb.append("  нет\n")
        } else {
            s.launcherConfigHead.trimEnd().split('\n').forEach { sb.append("  ").append(it).append('\n') }
        }
        if (s.errors.isNotEmpty()) {
            sb.append("\nНЕ ПРОЧИТАНО (${s.errors.size}):\n")
            s.errors.forEach { (key, value) -> sb.append("  $key: $value\n") }
        }
        return sb.toString()
    }

    private fun appendPackages(sb: StringBuilder, title: String, packages: List<PackageRecord>) {
        sb.append("$title (${packages.size}):\n")
        packages.forEach { sb.append("  ").append(it.packageName).append('\n') }
    }

    /** Машиночитаемый свод всех снимков. */
    fun renderJson(snapshots: List<TvSnapshot>): String {
        val array = JSONArray()
        snapshots.sortedWith(SNAPSHOT_ORDER).forEach { array.put(it.toJson()) }
        return JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("snapshots", array)
            .toString(2)
    }

    // ---------------------------------------------------------------- json

    private fun TvSnapshot.toJson(): JSONObject {
        val packagesJson = JSONArray()
        packages.forEach { p ->
            packagesJson.put(
                JSONObject()
                    .put("packageName", p.packageName)
                    .put("disabled", p.disabled)
                    .put("system", p.system ?: JSONObject.NULL)
                    .put("apkPath", p.apkPath)
            )
        }
        val errorsJson = JSONObject()
        errors.forEach { (key, value) -> errorsJson.put(key, value) }
        return JSONObject()
            .put("capturedAt", capturedAt)
            .put("host", host)
            .put("port", port)
            .put("manufacturer", manufacturer)
            .put("brand", brand)
            .put("model", model)
            .put("device", device)
            .put("product", product)
            .put("hardware", hardware)
            .put("fingerprint", fingerprint)
            .put("displayId", displayId)
            .put("release", release)
            .put("sdk", sdk ?: JSONObject.NULL)
            .put("incremental", incremental)
            .put("packages", packagesJson)
            .put("currentHome", currentHome)
            .put("homeClaimants", JSONArray(homeClaimants))
            .put("launcherInstalled", launcherInstalled)
            .put("launcherVersion", launcherVersion)
            .put("defaultInputMethod", defaultInputMethod)
            .put("tvProvisioningState", tvProvisioningState)
            .put("userSetupComplete", userSetupComplete)
            .put("launcherConfigSize", launcherConfigSize)
            .put("launcherConfigHead", launcherConfigHead)
            .put("ourDisabled", JSONArray(ourDisabled))
            .put("errors", errorsJson)
    }

    private fun fromJson(o: JSONObject): TvSnapshot {
        val packagesJson = o.optJSONArray("packages") ?: JSONArray()
        val packages = ArrayList<PackageRecord>(packagesJson.length())
        for (i in 0 until packagesJson.length()) {
            val p = packagesJson.optJSONObject(i) ?: continue
            packages.add(
                PackageRecord(
                    packageName = p.optString("packageName"),
                    disabled = p.optBoolean("disabled"),
                    system = if (p.isNull("system")) null else p.optBoolean("system"),
                    apkPath = p.optString("apkPath")
                )
            )
        }
        val errorsJson = o.optJSONObject("errors")
        val errors = LinkedHashMap<String, String>()
        errorsJson?.keys()?.forEach { key -> errors[key] = errorsJson.optString(key) }
        return TvSnapshot(
            capturedAt = o.optString("capturedAt"),
            host = o.optString("host"),
            port = o.optInt("port"),
            manufacturer = o.optString("manufacturer"),
            brand = o.optString("brand"),
            model = o.optString("model"),
            device = o.optString("device"),
            product = o.optString("product"),
            hardware = o.optString("hardware"),
            fingerprint = o.optString("fingerprint"),
            displayId = o.optString("displayId"),
            release = o.optString("release"),
            sdk = if (o.isNull("sdk")) null else o.optInt("sdk"),
            incremental = o.optString("incremental"),
            packages = packages,
            currentHome = o.optString("currentHome"),
            homeClaimants = strings(o.optJSONArray("homeClaimants")),
            launcherInstalled = o.optBoolean("launcherInstalled"),
            launcherVersion = o.optString("launcherVersion"),
            defaultInputMethod = o.optString("defaultInputMethod"),
            tvProvisioningState = o.optString("tvProvisioningState"),
            userSetupComplete = o.optString("userSetupComplete"),
            launcherConfigSize = o.optLong("launcherConfigSize", -1L),
            launcherConfigHead = o.optString("launcherConfigHead"),
            ourDisabled = strings(o.optJSONArray("ourDisabled")),
            errors = errors
        )
    }

    // ---------------------------------------------------------------- мелочи

    private fun strings(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = ArrayList<String>(array.length())
        for (i in 0 until array.length()) out.add(array.optString(i))
        return out.filter { it.isNotBlank() }
    }

    /** Компоненты, отвечающие на HOME: только строки вида `пакет/активити`. */
    private fun parseHomeClaims(raw: String): List<String> =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.contains('/') && !it.startsWith("priority=") && !it.startsWith("preferredOrder=") }
            .distinct()
            .sorted()
            .toList()

    private fun inventoryDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, DIR)
    }

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun reason(e: Exception): String = e.message ?: e.javaClass.simpleName

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt()
            sb.append(HEX[(v shr 4) and 0x0F]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }
}
