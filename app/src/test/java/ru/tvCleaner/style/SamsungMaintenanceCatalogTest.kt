package ru.tvCleaner.style

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.data.SamsungMaintenanceCatalog
import java.io.File

class SamsungMaintenanceCatalogTest {
    private val asset = sequenceOf("src/main/assets", "app/src/main/assets")
        .map { File(it, "samsung-maintenance.json") }
        .first { it.isFile }.readText()

    @Test
    fun recognizesRegionalCodesAndMatchesGuidesBySeries() {
        val catalog = SamsungMaintenanceCatalog.parse(asset)
        val h = requireNotNull(catalog.recognize(" ue40h6400akxxu "))
        assertEquals("UE40H6400AKXXU", h.code)
        assertEquals("H6400", h.series)
        assertEquals(2, h.guides.size)
        assertTrue(h.guides.all { it.warning.isNotBlank() && it.steps.isNotEmpty() })
        assertEquals(1, catalog.recognize("UN55HU8550FXZA")?.guides?.size)
    }

    @Test
    fun doesNotOfferGuidesOnUnknownOrMalformedCodes() {
        val catalog = SamsungMaintenanceCatalog.parse(asset)
        assertTrue(requireNotNull(catalog.recognize("UE40H1234XXU")).guides.isEmpty())
        assertNull(catalog.recognize("Samsung TV"))
        assertNull(catalog.recognize("UE40J6400AKXXU"))
        assertNull(catalog.recognize("UE40H64000"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedSchema() {
        SamsungMaintenanceCatalog.parse(JSONObject(asset).put("schemaVersion", 2).toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyInstructions() {
        val root = JSONObject(asset)
        root.getJSONObject("guides").getJSONObject("reset").put("steps", org.json.JSONArray())
        SamsungMaintenanceCatalog.parse(root.toString())
    }
}
