package ru.tvCleaner.style.adb

import android.content.Context

/**
 * Кэш «человеческих» имён телевизоров: host → название модели (например «Xiaomi MiTV-MZTU1»).
 *
 * ADB-сервисы в mDNS часто не содержат TXT-полей с моделью, поэтому имя запоминается после
 * успешного подключения (см. [remember]) и подставляется в список автопоиска при следующем
 * обнаружении. Чистые функции ([isSerialLike], [friendlyFromTxt], [parseTxt], [pickLabel])
 * не трогают Android API и покрыты JVM-тестами.
 */
object DeviceNames {

    private const val PREFS = "tv_cleaner"
    private const val KEY_PREFIX = "dev_name_"

    /** `adb-<serial>` и `adb-<serial>-<суффикс>` — служебные имена ADB-сервисов. */
    private val ADB_TOKEN = Regex("^adb-[0-9A-Za-z]+(-[0-9A-Za-z]{2,8})?$")

    /** Заводские серийники из цифр. */
    private val DIGITS = Regex("^[0-9]{4,}$")

    /** Шестнадцатеричные серийники. */
    private val HEX_SERIAL = Regex("^[0-9A-Fa-f]{6,}$")

    /** Смешанные буквенно-цифровые идентификаторы без пробелов и разделителей. */
    private val ALNUM_SERIAL = Regex("^[0-9A-Za-z]{10,}$")

    /** Похоже ли значение на машинный серийник, а не на имя устройства. */
    fun isSerialLike(s: String): Boolean {
        val v = s.trim()
        if (v.isEmpty()) return false
        if (ADB_TOKEN.matches(v)) return true
        if (DIGITS.matches(v)) return true
        if (HEX_SERIAL.matches(v)) return true
        return ALNUM_SERIAL.matches(v) && v.any { it.isDigit() } && v.any { !it.isDigit() }
    }

    /** Короткая подпись для случая, когда человеческого имени нет: «Сетевая отладка · 187». */
    fun fallbackLabel(kindLabel: String, host: String): String {
        val octet = host.trim().substringAfterLast('.').ifBlank { host.trim() }
        return "$kindLabel · $octet"
    }

    /**
     * Лучшее человеческое имя из mDNS TXT-полей: `name`, затем `model`, затем `product`, затем
     * `device`. Пустые и серийникоподобные значения игнорируются; бренд добавляется к модели.
     */
    fun friendlyFromTxt(attrs: Map<String, String>): String? {
        clean(attrs["name"] ?: "")?.let { return it }
        val brand = clean(attrs["brand"] ?: "")
        val base = listOf("model", "product", "device")
            .firstNotNullOfOrNull { clean(attrs[it] ?: "") } ?: return null
        if (brand != null && !base.startsWith(brand, ignoreCase = true)) return "$brand $base"
        return base
    }

    /**
     * Подпись для строки списка. Приоритет: TXT из mDNS → сохранённое имя → непустое
     * не-серийное имя сервиса → короткий фолбэк. Серийник никогда не становится подписью.
     */
    fun pickLabel(
        txt: Map<String, String>,
        serialName: String,
        cached: String?,
        kindLabel: String,
        host: String
    ): String {
        friendlyFromTxt(txt)?.let { return it }
        clean(cached ?: "")?.let { return it }
        val raw = serialName.trim()
        if (raw.isNotEmpty() && !isSerialLike(raw)) return raw
        return fallbackLabel(kindLabel, host)
    }

    /** Разбор DNS-SD TXT-записи: последовательность блоков «длина + key=value» в UTF-8. */
    fun parseTxt(bytes: ByteArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < bytes.size) {
            val len = bytes[i].toInt() and 0xFF
            i++
            if (len == 0) break
            if (i + len > bytes.size) break
            val entry = String(bytes, i, len, Charsets.UTF_8)
            i += len
            val eq = entry.indexOf('=')
            val key = if (eq < 0) entry.trim() else entry.substring(0, eq).trim()
            if (key.isEmpty()) continue
            out[key] = if (eq < 0) "" else entry.substring(eq + 1).trim()
        }
        return out
    }

    /** Запоминает имя ТВ для адреса; серийникоподобные значения и сам host не сохраняются. */
    fun remember(context: Context, host: String, name: String) {
        val h = host.trim()
        if (h.isEmpty()) return
        val n = clean(name) ?: return
        if (n.equals(h, ignoreCase = true)) return
        prefs(context).edit().putString(KEY_PREFIX + h, n).apply()
    }

    /** Сохранённое имя для адреса, если оно есть и выглядит человеческим. */
    fun lookup(context: Context, host: String): String? =
        clean(prefs(context).getString(KEY_PREFIX + host.trim(), null) ?: "")

    /** Все сохранённые пары host → имя. */
    fun all(context: Context): Map<String, String> =
        prefs(context).all.entries
            .mapNotNull { e ->
                val value = e.value as? String ?: return@mapNotNull null
                if (!e.key.startsWith(KEY_PREFIX)) return@mapNotNull null
                e.key.removePrefix(KEY_PREFIX) to value
            }
            .toMap()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun clean(raw: String): String? {
        val v = raw.trim()
        if (v.isEmpty()) return null
        if (isSerialLike(v)) return null
        return v
    }
}
