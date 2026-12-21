package ru.tvCleaner.style

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.model.TvStyle
import ru.tvCleaner.style.ui.HomeDraft

class HomeDraftTest {
    private val preset = TvStyle(
        id = "preset", title = "Preset", description = "",
        background = "#000000", tile = "#1D1D1D", accent = "#606060", dock = "#000000", text = "#FFFFFF",
        configJson = """{"dock_apps":["com.app.first"],"hidden_apps":["com.app.hidden"],"clock_format":"24","wallpaper_rotation_minutes":15}""",
        resetsToDefault = false, hasWallpaper = false, wallpaperAsset = ""
    )

    @Test
    fun exportsDockOrderAndHiddenAppsInTheLauncherOverlay() {
        val draft = HomeDraft.fromStyle(preset).copy(
            dock = listOf("com.app.second", "com.app.hidden", "com.app.first", "com.app.third"),
            columns = 2, rows = 1, wallpaper = true
        )
        val config = JSONObject(draft.config(preset, customWallpaper = true))
        assertEquals("""["com.app.second","com.app.first"]""", config.getJSONArray("dock_apps").toString())
        assertEquals("""["com.app.hidden"]""", config.getJSONArray("hidden_apps").toString())
        assertEquals(2, config.getInt("columns"))
        assertEquals(1, config.getInt("rows_below_dock"))
        assertEquals("24", config.getString("clock_format"))
        assertEquals(0, config.getInt("wallpaper_rotation_minutes"))
        assertTrue(config.getBoolean("wallpaper"))
        assertFalse(config.getBoolean("fill_dock"))
        assertEquals(draft, HomeDraft.decode(draft.encode()))
    }

    @Test
    fun wallpaperRequiresAnImageAndCanBeSwitchedOff() {
        val draft = HomeDraft.fromStyle(preset)
        assertFalse(JSONObject(draft.config(preset, customWallpaper = true)).getBoolean("wallpaper"))
        assertFalse(JSONObject(draft.copy(wallpaper = true).config(preset, customWallpaper = false))
            .getBoolean("wallpaper"))
    }

    @Test
    fun previewAndOverlayUseSameFullGridAndAppendNewApps() {
        val installed = listOf("com.app.first", "com.app.hidden", "com.app.second", "com.app.new")
        val draft = HomeDraft.fromStyle(preset).copy(
            rows = 0, grid = listOf("com.app.second", "com.app.gone", "com.app.first", "com.app.hidden")
        )
        val layout = draft.layout(installed)
        val config = JSONObject(draft.config(preset, customWallpaper = false, installed = installed))
        assertEquals(listOf("com.app.first"), layout.dock)
        assertEquals(listOf("com.app.second", "com.app.new"), layout.grid)
        assertEquals("""["com.app.second","com.app.new"]""", config.getJSONArray("grid_apps").toString())
    }

    @Test
    fun changingOrderLeavesHiddenReservationsAndSurvivesRoundTrip() {
        val installed = listOf("com.app.first", "com.app.second", "com.app.hidden", "com.app.third")
        val draft = HomeDraft.fromStyle(preset).copy(grid = installed)
        val moved = draft.moveGridTile("com.app.third", -1, installed)
        val expected = listOf("com.app.third", "com.app.hidden", "com.app.second")
        assertEquals(expected, moved.copy(hidden = emptyList()).layout(installed).grid)
        assertEquals(moved, HomeDraft.decode(moved.encode()))
        assertEquals(moved, moved.moveGridTile("com.app.third", -1, installed))
    }

    @Test
    fun oldDraftWithoutGridMigratesFromInstalledOrder() {
        val draft = HomeDraft.fromStyle(preset)
        val old = JSONObject(draft.encode()).apply { remove("grid_apps") }.toString()
        val installed = listOf("com.app.first", "com.app.second")
        assertEquals(listOf("com.app.second"), HomeDraft.decode(old).layout(installed).grid)
    }
}
