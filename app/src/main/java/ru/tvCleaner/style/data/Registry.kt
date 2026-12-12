package ru.tvCleaner.style.data

import android.content.Context
import org.json.JSONObject
import ru.tvCleaner.style.model.FingerprintParts
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.TvStyle
import ru.tvCleaner.style.model.TvTheme
import java.io.File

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

    private fun parseProfiles(text: String): List<TvProfile> {
        val root = JSONObject(text)
        val arr = root.getJSONArray("profiles")
        val out = ArrayList<TvProfile>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val fpObj = o.optJSONObject("fingerprint")
            val fp = if (fpObj == null) null else FingerprintParts(
                brand = fpObj.optString("brand"),
                product = fpObj.optString("product"),
                device = fpObj.optString("device"),
                release = fpObj.optString("release"),
                buildId = fpObj.optString("buildId"),
                incremental = fpObj.optString("incremental"),
                buildType = fpObj.optString("buildType"),
                tags = fpObj.optString("tags"),
                raw = fpObj.optString("raw")
            )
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
            out.add(
                TvTheme(
                    id = o.optString("id"),
                    configJson = cfgText,
                    hasWallpaper = o.optBoolean("hasWallpaper"),
                    hasScreenshot = o.optBoolean("hasScreenshot")
                )
            )
        }
        return out.sortedBy { it.id }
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
}
