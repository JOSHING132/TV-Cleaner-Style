package ru.tvCleaner.style.backup

import android.content.Context
import org.json.JSONObject
import ru.tvCleaner.style.model.PackageState
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Точка восстановления: снимок состояний пакетов + HOME до любых изменений. */
data class RestorePoint(
    val id: String,
    val createdAt: String,
    val profileId: String,
    val fingerprint: String,
    val homeComponent: String?,
    val states: Map<String, Boolean>, // package -> disabled
    val themeOverlayPresent: Boolean,
    val deviceKey: String?
)

/**
 * Хранит точки восстановления в filesDir/restores (json-файлы).
 * Никаких секретов и ключей в точках восстановления нет (только имена пакетов и состояния).
 */
class RestoreManager(private val context: Context) {

    private val dir: File = File(context.filesDir, "restores").apply { mkdirs() }

    fun create(
        profileId: String,
        fingerprint: String,
        homeComponent: String?,
        states: List<PackageState>,
        themeOverlayPresent: Boolean,
        deviceKey: String
    ): RestorePoint {
        val now = Date()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now)
        val id = "restore-$stamp-${UUID.randomUUID()}"
        val point = RestorePoint(
            id = id,
            createdAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(now),
            profileId = profileId,
            fingerprint = fingerprint,
            homeComponent = homeComponent,
            states = states.associate { it.packageName to it.disabled },
            themeOverlayPresent = themeOverlayPresent,
            deviceKey = deviceKey
        )
        val payload = toJson(point)
        val checksum = sha256(payload)
        val stored = JSONObject(payload).put("sha256", checksum).toString(2)
        val temp = File(dir, "$id.tmp")
        try {
            temp.writeText(stored, Charsets.UTF_8)
            check(temp.renameTo(File(dir, "$id.json"))) { "Не удалось сохранить точку восстановления." }
        } finally {
            temp.delete()
        }
        return point
    }

    fun list(): List<RestorePoint> =
        (dir.listFiles { f -> f.extension == "json" } ?: emptyArray())
            .sortedBy { it.name }
            .mapNotNull { f -> runCatching { fromJson(JSONObject(f.readText(Charsets.UTF_8))) }.getOrNull() }

    fun load(id: String): RestorePoint? {
        val f = File(dir, "$id.json")
        if (!f.exists()) return null
        return runCatching { fromJson(JSONObject(f.readText(Charsets.UTF_8))) }.getOrNull()
    }

    private fun toJson(p: RestorePoint): String {
        val statesObj = JSONObject()
        p.states.forEach { (k, v) -> statesObj.put(k, v) }
        return JSONObject()
            .put("id", p.id)
            .put("createdAt", p.createdAt)
            .put("profileId", p.profileId)
            .put("fingerprint", p.fingerprint)
            .put("homeComponent", p.homeComponent ?: JSONObject.NULL)
            .put("states", statesObj)
            .put("themeOverlayPresent", p.themeOverlayPresent)
            .put("deviceKey", p.deviceKey ?: JSONObject.NULL)
            .toString(2)
    }

    private fun fromJson(o: JSONObject): RestorePoint {
        val so = o.getJSONObject("states")
        val states = HashMap<String, Boolean>()
        so.keys().forEach { states[it] = so.optBoolean(it) }
        return RestorePoint(
            id = o.getString("id"),
            createdAt = o.optString("createdAt"),
            profileId = o.optString("profileId"),
            fingerprint = o.optString("fingerprint"),
            homeComponent = if (o.isNull("homeComponent")) null else o.optString("homeComponent").ifBlank { null },
            states = states,
            themeOverlayPresent = o.optBoolean("themeOverlayPresent"),
            deviceKey = o.optString("deviceKey").takeIf { it.matches(Regex("[0-9a-f]{64}")) }
        )
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
