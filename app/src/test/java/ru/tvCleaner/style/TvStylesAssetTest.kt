package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Проверяет встроенный каталог стилей ТВ без Android-рантайма: файл читается как текст,
 * поэтому тест ловит случайное удаление пресета, пустое название и превышение лимита config.json.
 */
class TvStylesAssetTest {

    private fun assetText(): String {
        val candidates = listOf(
            "src/main/assets/tv_styles.json",
            "app/src/main/assets/tv_styles.json"
        )
        val file = candidates.map(::File).firstOrNull { it.exists() }
            ?: error("tv_styles.json не найден, cwd=" + File(".").absolutePath)
        return file.readText(Charsets.UTF_8)
    }

    private val BASE_KEYS = listOf(
    "dock_apps", "hidden_apps", "columns", "rows_below_dock",
    "reduced_motion", "background_color", "wallpaper"
)

private val idRegex = Regex("\"id\"\\s*:\\s*\"([a-z0-9-]+)\"")

    private fun ids(text: String): List<String> = idRegex.findAll(text).map { it.groupValues[1] }.toList()

    private fun segments(text: String): List<String> {
        val marks = idRegex.findAll(text).map { it.range.first }.toList()
        return marks.mapIndexed { index, start ->
            val end = if (index + 1 < marks.size) marks[index + 1] else text.length
            text.substring(start, end)
        }
    }

    @Test
    fun `каталог содержит шесть стилей с уникальными id`() {
        val found = ids(assetText())
        assertEquals(6, found.size)
        assertEquals(found.size, found.toSet().size)
        assertEquals(
            listOf(
                "cleanyourtv-standard", "apple-tv", "anime-neon", "aurora-space", "minimal", "cinema-night"
            ),
            found
        )
    }

    @Test
    fun `у каждого стиля есть название, описание и конфигурация`() {
        val text = assetText()
        segments(text).forEach { segment ->
            val id = idRegex.find(segment)?.groupValues?.get(1) ?: "?"
            assertTrue("$id: нет title", segment.contains("\"title\""))
            assertTrue("$id: нет description", segment.contains("\"description\""))
            assertTrue("$id: нет config", segment.contains("\"config\""))
            assertTrue("$id: нет background_color", segment.contains("\"background_color\""))
        }
    }

    @Test
    fun `конфигурация каждого стиля меньше лимита лаунчера 64 КБ`() {
        segments(assetText()).forEach { segment ->
            val id = idRegex.find(segment)?.groupValues?.get(1) ?: "?"
            val bytes = segment.toByteArray(Charsets.UTF_8).size
            assertTrue("$id: $bytes байт не влезает в 64 КБ", bytes < 64 * 1024)
        }
    }

    @Test
    fun `все цвета в формате RRGGBB`() {
        val text = assetText()
        val colors = Regex("\"#[0-9A-Fa-f]{6}\"").findAll(text).count()
        assertEquals(ids(text).size * 6, colors)
    }

    @Test
    fun `каждый стиль построен на стандартной базе CleanYourTV`() {
        val segs = segments(assetText())
        // Первый стиль — заводской: он и есть база, проверять нечего.
        segs.drop(1).forEach { seg ->
            BASE_KEYS.forEach { key ->
                assertTrue(
                    "в стиле нет ключа базы «$key»: ${seg.take(60)}",
                    Regex("\"" + key + "\"\\s*:").containsMatchIn(seg)
                )
            }
        }
    }

    @Test
    fun `у стилей с обоями файл обоев есть в assets`() {
        val text = assetText()
        val assetsDir = listOf(
            java.io.File("src/main/assets"),
            java.io.File("app/src/main/assets")
        ).firstOrNull { it.isDirectory } ?: error("assets не найден")
        Regex("\"wallpaperAsset\"\\s*:\\s*\"([^\"]+)\"").findAll(text).forEach { m ->
            val rel = m.groupValues[1]
            assertTrue("нет файла обоев: $rel", java.io.File(assetsDir, rel).isFile)
        }
    }

}
