package ru.tvCleaner.style.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.MessageDigest

/**
 * Обновление каталога моделей с GitHub без перевыпуска APK.
 *
 * Каталог собирается в CI и лежит в нашем репозитории: манифест — catalog/manifest.json,
 * сам каталог — app/src/main/assets/profiles.json. Скачанная копия живёт в
 * filesDir/catalog/profiles.json, встроенный asset остаётся офлайн-базой и никогда не меняется.
 *
 * Загрузка fail-closed: новый каталог принимается только если манифест разобран, размер,
 * SHA-256, число профилей и их структура совпали. Иначе старый каталог остаётся как есть.
 */
object CatalogUpdater {

    const val REPO_OWNER = "JOSHING132"
    const val REPO_NAME = "TV-Cleaner-Style"
    const val BRANCH = "main"

    const val MANIFEST_URL =
        "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/$BRANCH/catalog/manifest.json"
    const val PROFILES_URL =
        "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/$BRANCH/app/src/main/assets/profiles.json"

    private const val SCHEMA_VERSION = 1
    private const val MIN_PROFILES_BYTES = 100_000
    private const val MAX_PROFILES_BYTES = 20_000_000
    private const val MIN_PROFILES_COUNT = 100
    private const val MAX_PROFILES_COUNT = 5_000
    private const val TIMEOUT_MS = 15_000
    private const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val DB_CONFIRMED = "DB_CONFIRMED"

    private const val DIR = "catalog"
    private const val PROFILES_FILE = "profiles.json"
    private const val META_FILE = "meta.json"
    private val updateLock = Mutex()
    private const val PREFS = "catalog_update"
    private const val PREF_LAST_CHECK = "last_check"
    private const val NET_ERROR = "Нет связи с GitHub. Проверьте интернет."
    private const val HEX = "0123456789abcdef"

    private val SHA_REGEX = Regex("^[0-9a-f]{64}$")
    private val EMPTY_META = CatalogMeta("", "", 0, 0, 0L)

    /** Манифест каталога (catalog/manifest.json). */
    data class Manifest(
        val schemaVersion: Int,
        val catalogVersion: String,
        val sourceCommit: String,
        val profilesSha256: String,
        val profilesBytes: Int,
        val profilesCount: Int,
        val dbConfirmedCount: Int
    )

    /** Что сейчас лежит в приложении: скачанная база или встроенная. */
    data class CatalogMeta(
        val catalogVersion: String,
        val sourceCommit: String,
        val profilesCount: Int,
        val dbConfirmedCount: Int,
        val appliedAt: Long,
        val profilesSha256: String = ""
    )

    /** Результат проверки обновлений, готовый для показа в Compose. */
    sealed class UpdateResult {
        abstract val messageRu: String

        data object UP_TO_DATE : UpdateResult() {
            override val messageRu: String = "База моделей уже актуальна."
        }

        data class UPDATED(val meta: CatalogMeta) : UpdateResult() {
            override val messageRu: String =
                "База обновлена: ${meta.profilesCount} моделей, версия ${meta.catalogVersion}."
        }

        data class FAILED(val reason: String) : UpdateResult() {
            override val messageRu: String = reason
        }
    }

    /** SHA-256 в нижнем hex. Чистая функция — без Android. */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt()
            sb.append(HEX[(v shr 4) and 0x0F]).append(HEX[v and 0x0F])
        }
        return sb.toString()
    }

    /** Разбирает и проверяет манифест по схеме. null — манифест непригоден. */
    fun parseManifest(json: String): Manifest? = try {
        val o = JSONObject(json)
        val schema = o.optInt("schemaVersion", -1)
        val sha = o.optString("profilesSha256").lowercase()
        val bytes = o.optInt("profilesBytes", -1)
        val count = o.optInt("profilesCount", -1)
        val dbCount = o.optInt("dbConfirmedCount", -1)
        val version = o.optString("catalogVersion")
        val commit = o.optString("sourceCommit")
        val ok = schema == SCHEMA_VERSION &&
            SHA_REGEX.matches(sha) &&
            bytes in MIN_PROFILES_BYTES..MAX_PROFILES_BYTES &&
            count in MIN_PROFILES_COUNT..MAX_PROFILES_COUNT &&
            dbCount in 0..count &&
            version.isNotBlank() &&
            commit.isNotBlank()
        if (!ok) null else Manifest(schema, version, commit, sha, bytes, count, dbCount)
    } catch (e: Exception) {
        null
    }

    /**
     * Проверяет скачанный каталог против манифеста.
     * null — каталог валиден, иначе короткая причина на русском.
     */
    fun validateCatalog(bytes: ByteArray, manifest: Manifest): String? {
        if (bytes.size != manifest.profilesBytes) {
            return "Размер каталога не совпадает с манифестом (${bytes.size} вместо ${manifest.profilesBytes})."
        }
        if (sha256Hex(bytes) != manifest.profilesSha256.lowercase()) {
            return "Контрольная сумма каталога не совпадает с манифестом."
        }
        val root = try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            return "Каталог не является корректным JSON."
        }
        val arr = root.optJSONArray("profiles") ?: return "В каталоге нет списка profiles."
        if (arr.length() != manifest.profilesCount) {
            return "Число профилей не совпадает с манифестом (${arr.length()} вместо ${manifest.profilesCount})."
        }
        var dbConfirmed = 0
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: return "Профиль #${i + 1} повреждён."
            val id = p.optString("profileId")
            if (id.isBlank()) return "У профиля #${i + 1} нет profileId."
            val status = p.optString("compatibilityStatus")
            if (status.isBlank()) return "У профиля $id нет compatibilityStatus."
            if (status == DB_CONFIRMED) {
                dbConfirmed++
                val fp = p.optJSONObject("fingerprint")
                if (fp == null || fp.optString("raw").isBlank()) {
                    return "У профиля $id нет fingerprint.raw."
                }
                val pkgs = p.optJSONArray("packages")
                if (pkgs == null || pkgs.length() == 0) {
                    return "У профиля $id пустой список packages."
                }
            }
        }
        if (dbConfirmed != manifest.dbConfirmedCount) {
            return "Число подтверждённых профилей не совпадает с манифестом " +
                "($dbConfirmed вместо ${manifest.dbConfirmedCount})."
        }
        return null
    }

    /** Мета встроенной базы: коммит и счётчики берём из asset, чтобы показать «встроенная». */
    fun bundledMeta(context: Context): CatalogMeta {
        val text = try {
            Registry.readAsset(context, PROFILES_FILE)
        } catch (e: Exception) {
            return EMPTY_META
        }
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return EMPTY_META
        }
        val arr = root.optJSONArray("profiles") ?: return EMPTY_META
        var dbConfirmed = 0
        for (i in 0 until arr.length()) {
            if (arr.optJSONObject(i)?.optString("compatibilityStatus") == DB_CONFIRMED) dbConfirmed++
        }
        val commit = root.optString("sourceCommit")
        return CatalogMeta(commit.take(8), commit, arr.length(), dbConfirmed, 0L)
    }

    /** Мета активной базы: скачанная, если она есть, иначе встроенная. */
    fun currentMeta(context: Context): CatalogMeta = readMeta(context) ?: bundledMeta(context)

    /**
     * Проверяет обновления. Без [force] и при недавней успешной проверке (< 24 ч)
     * сеть не трогается. Сетевые ошибки не бросаются — возвращается FAILED.
     */
    suspend fun checkForUpdates(context: Context, force: Boolean): UpdateResult =
        updateLock.withLock { withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastCheck = prefs.getLong(PREF_LAST_CHECK, 0L)
            if (!force && now - lastCheck < CHECK_INTERVAL_MS) {
                return@withContext UpdateResult.UP_TO_DATE
            }
            try {
                val manifest = parseManifest(String(download(MANIFEST_URL), Charsets.UTF_8))
                    ?: return@withContext UpdateResult.FAILED(
                        "Манифест каталога на GitHub повреждён — обновление отменено."
                    )
                val installed = readMeta(context)
                if (installed?.profilesSha256 == manifest.profilesSha256 && File(context.filesDir, "$DIR/$PROFILES_FILE").isFile) {
                    prefs.edit().putLong(PREF_LAST_CHECK, now).apply()
                    return@withContext UpdateResult.UP_TO_DATE
                }
                val bytes = download(PROFILES_URL)
                val problem = validateCatalog(bytes, manifest)
                if (problem != null) return@withContext UpdateResult.FAILED(problem)

                val meta = CatalogMeta(
                    catalogVersion = manifest.catalogVersion,
                    sourceCommit = manifest.sourceCommit,
                    profilesCount = manifest.profilesCount,
                    dbConfirmedCount = manifest.dbConfirmedCount,
                    appliedAt = now,
                    profilesSha256 = manifest.profilesSha256
                )
                writeCatalog(context, bytes, meta)
                prefs.edit().putLong(PREF_LAST_CHECK, now).apply()
                UpdateResult.UPDATED(meta)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SocketTimeoutException) {
                UpdateResult.FAILED(NET_ERROR)
            } catch (e: IOException) {
                UpdateResult.FAILED(NET_ERROR)
            } catch (e: Exception) {
                UpdateResult.FAILED("Не удалось обновить базу: ${e.message ?: e.javaClass.simpleName}.")
            }
        } }

    /** Запись каталога: сначала во временный файл, потом подмена рабочего. */
    private fun writeCatalog(context: Context, bytes: ByteArray, meta: CatalogMeta) {
        val dir = File(context.filesDir, DIR)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("каталог недоступен")
        writeAtomic(File(dir, PROFILES_FILE), bytes)
        writeAtomic(File(dir, META_FILE), meta.toJson().toString().toByteArray(Charsets.UTF_8))
    }

    private fun writeAtomic(file: File, bytes: ByteArray) {
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }

    private fun readMeta(context: Context): CatalogMeta? {
        val file = File(File(context.filesDir, DIR), META_FILE)
        if (!file.isFile) return null
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            return null
        }
        return metaFromJson(text)
    }

    private fun download(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "TvCleanerStyle/1.0")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            val limit = if (url == MANIFEST_URL) 64 * 1024 else MAX_PROFILES_BYTES
            return conn.inputStream.use { input ->
                val bytes = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (bytes.size() + count > limit) throw IOException("Ответ превышает допустимый размер.")
                    bytes.write(buffer, 0, count)
                }
                bytes.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun CatalogMeta.toJson(): JSONObject = JSONObject()
        .put("catalogVersion", catalogVersion)
        .put("sourceCommit", sourceCommit)
        .put("profilesCount", profilesCount)
        .put("dbConfirmedCount", dbConfirmedCount)
        .put("appliedAt", appliedAt)
        .put("profilesSha256", profilesSha256)

    private fun metaFromJson(text: String): CatalogMeta? = try {
        val o = JSONObject(text)
        val commit = o.optString("sourceCommit")
        if (commit.isBlank()) {
            null
        } else {
            CatalogMeta(
                catalogVersion = o.optString("catalogVersion"),
                sourceCommit = commit,
                profilesCount = o.optInt("profilesCount"),
                dbConfirmedCount = o.optInt("dbConfirmedCount"),
                appliedAt = o.optLong("appliedAt"),
                profilesSha256 = o.optString("profilesSha256")
            )
        }
    } catch (e: Exception) {
        null
    }
}
