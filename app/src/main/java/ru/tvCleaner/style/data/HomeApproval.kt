package ru.tvCleaner.style.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.model.TvIdentity
import java.security.MessageDigest

/** The authorization stays on this phone and applies to one device and one installed build. */
object HomeApproval {
    private const val PREFS = "tv_home_approval"
    private val serialFormat = Regex("[A-Za-z0-9._:-]{6,96}")
    private val placeholderSerials = setOf(
        "0000000000000000", "0123456789", "0123456789abcdef", "123456", "1234567", "12345678",
        "123456789", "1234567890", "1234567890123456", "abcdef", "abcdefg", "android",
        "default", "emulator", "generic", "none", "null", "serial", "unknown", "unspecified"
    )

    suspend fun isApproved(context: Context, client: AdbTvClient, identity: TvIdentity): Boolean =
        withContext(Dispatchers.IO) {
            val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (preferences.all.isEmpty()) return@withContext false
            val key = readKey(client, identity) ?: return@withContext false
            preferences.getBoolean(key, false)
        }

    suspend fun record(context: Context, client: AdbTvClient, identity: TvIdentity): Boolean =
        withContext(Dispatchers.IO) {
            val key = readKey(client, identity) ?: return@withContext false
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, true).commit()
        }

    suspend fun revoke(context: Context, client: AdbTvClient, identity: TvIdentity): Boolean =
        withContext(Dispatchers.IO) {
            val key = readKey(client, identity) ?: return@withContext false
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key).commit()
        }

    fun clear(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()

    internal suspend fun readKey(client: AdbTvClient, identity: TvIdentity): String? {
        val (output, code) = client.shell(
            "getprop ro.build.fingerprint; getprop ro.serialno; getprop ro.boot.serialno"
        )
        if (code != 0) return null
        val lines = output.lineSequence().map { it.trim() }.toList()
        val liveFingerprint = lines.firstOrNull()?.takeIf { it == identity.fingerprintRaw.trim() } ?: return null
        return keyFor(liveFingerprint, lines.getOrNull(1), lines.getOrNull(2))
    }

    internal fun keyFor(fingerprint: String, serial: String?, bootSerial: String?): String? {
        if (fingerprint.isBlank()) return null
        val stable = sequenceOf(bootSerial, serial).filterNotNull().map { it.trim() }.firstOrNull {
            serialFormat.matches(it) && it.lowercase() !in placeholderSerials &&
                it.lowercase().toSet().size > 1 && !it.startsWith("emulator-", ignoreCase = true)
        } ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest("$stable\n$fingerprint".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
