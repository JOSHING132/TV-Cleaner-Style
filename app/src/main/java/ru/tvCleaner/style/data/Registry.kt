package ru.tvCleaner.style.data

import android.content.Context
import org.json.JSONObject
import ru.tvCleaner.style.model.FingerprintParts
import ru.tvCleaner.style.model.HomeClaimant
import ru.tvCleaner.style.model.OwnerProfile
import ru.tvCleaner.style.model.ProfileWarning
import ru.tvCleaner.style.model.TvFamily
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.TvStyle
import ru.tvCleaner.style.model.TvTheme
import ru.tvCleaner.style.model.UniversalSafe
import java.io.File
import java.util.Locale

/** Загрузка каталога: скачанная копия, иначе встроенный asset (офлайн-база). */
object Registry {

    fun loadProfiles(context: Context): List<TvProfile> {
        val downloaded = readFileOrNull(File(context.filesDir, "catalog/profiles.json"))
        if (downloaded != null) {
            val parsed = try {
                parseProfiles(downloaded)
            } catch (e: Exception) {
                null
            }
            if (parsed != null && parsed.isNotEmpty()) return parsed
        }
        return parseProfiles(readAsset(context, "profiles.json"))
    }

    /** «скачанная» или «встроенная» — для карточки базы моделей в настройках. */
    fun catalogSource(context: Context): String =
        if (File(context.filesDir, "catalog/profiles.json").isFile) "скачанная" else "встроенная"

    private fun readFileOrNull(file: File): String? = try {
        if (file.isFile) file.readText(Charsets.UTF_8) else null
    } catch (e: Exception) {
        null
    }

    /** Разбор каталога из текста. Отдельно от [loadProfiles], чтобы тесты шли без Android. */
    fun parseProfiles(text: String): List<TvProfile> {
        val root = JSONObject(text)
        val arr = root.getJSONArray("profiles")
        val out = ArrayList<TvProfile>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val fp = fingerprintOf(o.optJSONObject("fingerprint"))
            val pkgs = ArrayList<String>()
            val pa = o.optJSONArray("packages")
            if (pa != null) for (j in 0 until pa.length()) pkgs.add(pa.getString(j))
            val deny = HashSet<String>()
            val da = o.optJSONArray("denylistHits")
            if (da != null) for (j in 0 until da.length()) deny.add(da.getString(j))
            val themeConfig = o.opt("themeConfig")
            out.add(
                TvProfile(
                    profileId = o.optString("profileId"),
                    sourcePath = o.optString("sourcePath"),
                    tvText = o.optString("tvText"),
                    brandText = o.optString("brandText"),
                    osText = o.optString("osText"),
                    notes = o.optString("notes"),
                    fingerprint = fp,
                    androidSdkMentioned = if (o.isNull("androidSdkMentioned")) null else o.optInt("androidSdkMentioned"),
                    packages = pkgs,
                    denylistHits = deny,
                    compatibilityStatus = o.optString("compatibilityStatus"),
                    statusReason = o.optString("statusReason"),
                    readmeExcerpt = o.optString("readmeExcerpt"),
                    themeConfigJson = if (themeConfig is JSONObject) themeConfig.toString() else ""
                )
            )
        }
        return out
    }

    fun loadThemes(context: Context): List<TvTheme> {
        val root = JSONObject(readAsset(context, "themes.json"))
        val arr = root.getJSONArray("themes")
        val out = ArrayList<TvTheme>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val cfg = o.opt("config")
            val cfgText = when (cfg) {
                is JSONObject -> cfg.toString()
                is String -> cfg
                else -> "{}"
            }
            val id = o.optString("id")
            out.add(
                TvTheme(
                    id = id,
                    configJson = cfgText,
                    hasWallpaper = o.optBoolean("hasWallpaper"),
                    hasScreenshot = o.optBoolean("hasScreenshot"),
                    titleRu = themeTitle(id, o.optString("titleRu"))
                )
            )
        }
        return out.sortedBy { it.id }
    }

    /** Название темы: метка из ассета, иначе читаемый вариант из id. Пустым не бывает. */
    fun themeTitle(id: String, label: String): String {
        val trimmed = label.trim()
        return if (trimmed.isNotEmpty()) trimmed else themeTitleFromId(id)
    }

    /** «ambient-glass» → «Ambient glass»: лучше, чем сырой id, и не пусто. */
    fun themeTitleFromId(id: String): String {
        val base = id.replace('-', ' ').replace('_', ' ')
            .trim().replace(Regex("\\s+"), " ")
        if (base.isEmpty()) return "Тема"
        return base.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    fun loadTvStyles(context: Context): List<TvStyle> {
        val root = JSONObject(readAsset(context, "tv_styles.json"))
        val arr = root.getJSONArray("styles")
        val out = ArrayList<TvStyle>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val prev = o.optJSONObject("preview") ?: JSONObject()
            val cfg = o.opt("config")
            val cfgText = when (cfg) {
                is JSONObject -> cfg.toString()
                is String -> cfg
                else -> "{}"
            }
            out.add(
                TvStyle(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    description = o.optString("description"),
                    background = prev.optString("background", "#000000"),
                    tile = prev.optString("tile", "#1E1E1E"),
                    accent = prev.optString("accent", "#4F8CFF"),
                    dock = prev.optString("dock", "#111111"),
                    text = prev.optString("text", "#FFFFFF"),
                    configJson = cfgText,
                    resetsToDefault = o.optBoolean("reset"),
                    hasWallpaper = o.optBoolean("hasWallpaper"),
                    wallpaperAsset = o.optString("wallpaperAsset")
                )
            )
        }
        return out
    }

    fun readAsset(context: Context, name: String): String =
        context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun sourceCommit(context: Context): String = try {
        JSONObject(readAsset(context, "profiles.json")).optString("sourceCommit")
    } catch (e: Exception) {
        "неизвестно"
    }

    // ------------------------------------------------------------------ уровни доверия

    /** Имя пакета в данных уровня: строчные буквы, цифры, подчёркивания, хотя бы одна точка. */
    private val PACKAGE_RE = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+$")

    /**
     * Семьи прошивок из `families.json`. Битый ассет отклоняется целиком: подстановка
     * пакета с `*` или `?` в shell — это инъекция, а не опечатка.
     */
    fun loadFamilies(context: Context): List<TvFamily> =
        parseFamilies(readAsset(context, "families.json"))

    /** Разбор `families.json` из текста — для тестов без Android-рантайма. */
    fun parseFamilies(text: String): List<TvFamily> {
        val root = JSONObject(text)
        val arr = root.getJSONArray("families")
        val out = ArrayList<TvFamily>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optString("familyId").trim()
            requireEntry(id.isNotBlank(), "families.json: у семьи #${i + 1} нет familyId")
            val match = o.optJSONObject("match")
                ?: throw IllegalStateException("families.json: у семьи $id нет match")
            val releases = HashSet<Int>()
            val ra = match.optJSONArray("releases")
            if (ra != null) for (j in 0 until ra.length()) {
                val v = ra.optInt(j, -1)
                requireEntry(v in 1..99, "families.json: у семьи $id некорректная версия Android в releases")
                releases.add(v)
            }
            out.add(
                TvFamily(
                    familyId = id,
                    brand = o.optString("brand").trim(),
                    brandExact = strings(match, "brandExact"),
                    productExact = strings(match, "productExact"),
                    deviceExact = strings(match, "deviceExact"),
                    releases = releases,
                    evidenceLevel = o.optString("evidenceLevel").trim(),
                    autoSafe = packages(o, "autoSafe", id),
                    askFirst = packages(o, "askFirst", id),
                    guarded = packages(o, "guarded", id),
                    notes = o.optString("notes")
                )
            )
        }
        requireEntry(out.isNotEmpty(), "families.json: нет ни одной семьи")
        return out
    }

    /**
     * Универсальный allowlist из `universal_safe.json`. Битый ассет отклоняется целиком:
     * на этом списке держится единственный уровень, где профиля ТВ нет вовсе.
     */
    fun loadUniversalSafe(context: Context): UniversalSafe =
        parseUniversalSafe(readAsset(context, "universal_safe.json"))

    /** Разбор `universal_safe.json` из текста — для тестов без Android-рантайма. */
    fun parseUniversalSafe(text: String): UniversalSafe {
        val o = JSONObject(text)
        val safe = UniversalSafe(
            autoSafe = packages(o, "autoSafe", "universal_safe"),
            askFirst = packages(o, "askFirst", "universal_safe"),
            knownLaunchers = packages(o, "knownLaunchers", "universal_safe"),
            neverList = packages(o, "neverList", "universal_safe"),
            neverRegex = o.optString("neverRegex"),
            coreOkRegex = o.optString("coreOkRegex")
        )
        requireEntry(safe.autoSafe.isNotEmpty(), "universal_safe.json: пустой autoSafe")
        return safe
    }

    // ------------------------------------------------------------------ владелецские профили

    /**
     * Владелецские профили из `owner_profiles.json`. Отсутствие или порча ассета — пустой
     * список, а не падение: это ДОПОЛНИТЕЛЬНЫЙ уровень доверия, и без него приложение
     * просто ведёт себя как раньше (семья / универсальный allowlist / отказ).
     */
    fun loadOwnerProfiles(context: Context): List<OwnerProfile> = try {
        parseOwnerProfiles(readAsset(context, "owner_profiles.json"))
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Разбор `owner_profiles.json` из текста — для тестов без Android-рантайма.
     *
     * Битая запись без fingerprint пропускается (сопоставлять её не с чем), но битое имя
     * пакета в любом списке отклоняет весь файл: подстановка `*` в shell — это инъекция.
     */
    fun parseOwnerProfiles(text: String): List<OwnerProfile> {
        val root = JSONObject(text)
        val arr = root.optJSONArray("profiles") ?: return emptyList()
        val out = ArrayList<OwnerProfile>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val fp = fingerprintOf(o.optJSONObject("fingerprint")) ?: continue
            val claimants = ArrayList<HomeClaimant>()
            val ca = o.optJSONArray("homeClaimants")
            if (ca != null) for (j in 0 until ca.length()) {
                val c = ca.optJSONObject(j) ?: continue
                val pkg = c.optString("packageName").trim()
                requireEntry(pkg.isEmpty() || PACKAGE_RE.matches(pkg), "owner_profiles.json: битое имя претендента HOME «$pkg»")
                if (pkg.isEmpty()) continue
                claimants.add(
                    HomeClaimant(
                        packageName = pkg,
                        component = c.optString("component").trim(),
                        priority = c.optInt("priority", 0),
                        hasDefault = c.optBoolean("hasDefault")
                    )
                )
            }
            val warnings = ArrayList<ProfileWarning>()
            val wa = o.optJSONArray("warnings")
            if (wa != null) for (j in 0 until wa.length()) {
                val w = wa.optJSONObject(j) ?: continue
                warnings.add(
                    ProfileWarning(
                        id = w.optString("id").trim(),
                        messageRu = w.optString("messageRu").trim(),
                        source = w.optString("source").trim()
                    )
                )
            }
            val owner = "owner-${fp.device}-${fp.buildId}"
            out.add(
                OwnerProfile(
                    fingerprint = fp,
                    brand = o.optString("brand").trim().ifBlank { fp.brand },
                    model = o.optString("model").trim().ifBlank { fp.device },
                    retailName = o.optString("retailName").trim(),
                    release = o.optString("release").trim().ifBlank { fp.release },
                    sdk = if (o.isNull("sdk")) null else o.optInt("sdk"),
                    homeComponent = o.optString("homeComponent").trim().ifBlank { null },
                    homeClaimants = claimants,
                    safe = packages(o, "safe", owner),
                    askFirst = packages(o, "askFirst", owner),
                    never = packages(o, "never", owner),
                    candidatesUnverified = packages(o, "candidatesUnverified", owner),
                    sources = strings(o, "sources"),
                    verifiedOnHardware = o.optBoolean("verifiedOnHardware"),
                    warnings = warnings,
                    notes = o.optString("notes")
                )
            )
        }
        return out
    }

    /** Fingerprint из объекта; null, если объекта нет или в нём пустой raw. */
    private fun fingerprintOf(o: JSONObject?): FingerprintParts? {
        if (o == null) return null
        val raw = o.optString("raw").trim()
        if (raw.isEmpty()) return null
        return FingerprintParts(
            brand = o.optString("brand"),
            product = o.optString("product"),
            device = o.optString("device"),
            release = o.optString("release"),
            buildId = o.optString("buildId"),
            incremental = o.optString("incremental"),
            buildType = o.optString("buildType"),
            tags = o.optString("tags"),
            raw = raw
        )
    }

    private fun strings(o: JSONObject, field: String): List<String> {
        val arr = o.optJSONArray(field) ?: return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optString(i).trim()
            if (v.isNotEmpty()) out.add(v)
        }
        return out
    }

    /** Массив имён пакетов с проверкой формата; любая битая запись отклоняет весь ассет. */
    private fun packages(o: JSONObject, field: String, owner: String): List<String> {
        val list = strings(o, field)
        list.forEach { pkg ->
            requireEntry(
                PACKAGE_RE.matches(pkg),
                "битое имя пакета «$pkg» в $owner.$field: допустимы только a-z, 0-9, _ и точки"
            )
        }
        return list
    }

    private fun requireEntry(condition: Boolean, message: String) {
        if (!condition) throw IllegalStateException(message)
    }
}
