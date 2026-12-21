package ru.tvCleaner.style.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

internal data class SamsungGuide(val title: String, val warning: String, val steps: List<String>)

internal class SamsungMaintenanceCatalog private constructor(
    val revision: Int,
    private val series: Map<String, List<SamsungGuide>>
) {
    fun recognize(input: String): SamsungModel? {
        val code = input.trim().uppercase(Locale.ROOT)
        val match = MODEL.matchEntire(code) ?: return null
        val family = match.groupValues[1]
        return SamsungModel(code, family, series[family].orEmpty())
    }

    companion object {
        private const val FILE = "samsung-maintenance.json"
        private const val MAX_BYTES = 64 * 1024
        private const val CATALOG_URL =
            "https://raw.githubusercontent.com/${CatalogUpdater.REPO_OWNER}/${CatalogUpdater.REPO_NAME}/${CatalogUpdater.BRANCH}/app/src/main/assets/$FILE"
        private val MODEL = Regex("(?:UE|UN|UA)[0-9]{2}(HU?[0-9]{4})(?:[A-Z][A-Z0-9]{0,9})?")
        private val SERIES = Regex("HU?[0-9]{4}")
        private val updateLock = Mutex()

        fun parse(json: String): SamsungMaintenanceCatalog {
            val root = JSONObject(json)
            require(root.getInt("schemaVersion") == 1)
            val revision = root.getInt("revision")
            require(revision > 0)
            val guides = root.getJSONObject("guides")
            val series = root.getJSONObject("series")
            require(series.length() in 1..128)
            return SamsungMaintenanceCatalog(revision, series.keys().asSequence().associateWith { family ->
                require(SERIES.matches(family))
                val ids = series.getJSONArray(family)
                require(ids.length() in 1..8)
                List(ids.length()) { index ->
                    val guide = guides.getJSONObject(ids.getString(index))
                    val steps = guide.getJSONArray("steps")
                    require(steps.length() in 1..12)
                    SamsungGuide(
                        guide.getString("title").validatedText(120),
                        guide.getString("warning").validatedText(600),
                        List(steps.length()) { steps.getString(it).validatedText(600) }
                    )
                }
            })
        }

        suspend fun load(context: Context): SamsungMaintenanceCatalog = withContext(Dispatchers.IO) {
            val bundled = context.assets.open(FILE).use { parse(readCatalog(it)) }
            val cached = runCatching { cache(context).openRead().use { parse(readCatalog(it)) } }.getOrNull()
            cached?.takeIf { it.revision > bundled.revision } ?: bundled
        }

        suspend fun update(context: Context): SamsungMaintenanceCatalog = withContext(Dispatchers.IO) {
            updateLock.withLock {
                val current = load(context)
                val connection = URL(CATALOG_URL).openConnection() as HttpURLConnection
                val json = try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 10_000
                    connection.readTimeout = 10_000
                    check(connection.responseCode == HttpURLConnection.HTTP_OK)
                    connection.inputStream.use { readCatalog(it) }
                } finally {
                    connection.disconnect()
                }
                val candidate = parse(json)
                if (candidate.revision <= current.revision) return@withLock current
                val file = cache(context)
                val output = file.startWrite()
                try {
                    output.write(json.toByteArray(Charsets.UTF_8))
                    file.finishWrite(output)
                } catch (failure: Exception) {
                    file.failWrite(output)
                    throw failure
                }
                candidate
            }
        }

        private fun cache(context: Context) = AtomicFile(File(context.filesDir, FILE))

        private fun readCatalog(input: InputStream): String {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                require(output.size() + count <= MAX_BYTES)
                output.write(buffer, 0, count)
            }
            return output.toString(Charsets.UTF_8.name())
        }

        private fun String.validatedText(maxLength: Int): String {
            require(isNotBlank() && length <= maxLength)
            return this
        }
    }
}

internal data class SamsungModel(val code: String, val series: String, val guides: List<SamsungGuide>)
