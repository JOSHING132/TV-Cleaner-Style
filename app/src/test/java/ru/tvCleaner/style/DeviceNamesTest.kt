package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.adb.DeviceNames

class DeviceNamesTest {

    private val kind = "Сетевая отладка"
    private val host = "192.168.31.187"
    private val serial = "adb-6401510610009705"

    /** Собирает DNS-SD TXT-запись: блоки «длина + key=value». */
    private fun txt(vararg pairs: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for (p in pairs) {
            val bytes = p.toByteArray(Charsets.UTF_8)
            out.write(bytes.size)
            out.write(bytes)
        }
        return out.toByteArray()
    }

    @Test
    fun `adb service names are serial-like`() {
        assertTrue(DeviceNames.isSerialLike("adb-6401510610009705"))
        assertTrue(DeviceNames.isSerialLike("adb-6401510610009705-xY9z"))
    }

    @Test
    fun `bare serials are serial-like`() {
        assertTrue(DeviceNames.isSerialLike("6401510610009705"))
        assertTrue(DeviceNames.isSerialLike("0123456789ABCDEF"))
        assertTrue(DeviceNames.isSerialLike("R58M12ABCDE"))
    }

    @Test
    fun `human names are not serial-like`() {
        assertFalse(DeviceNames.isSerialLike("Xiaomi MiTV-MZTU1"))
        assertFalse(DeviceNames.isSerialLike("MiTV-MZTU1"))
        assertFalse(DeviceNames.isSerialLike("Гостиная"))
        assertFalse(DeviceNames.isSerialLike(""))
    }

    @Test
    fun `txt name wins over model`() {
        val label = DeviceNames.friendlyFromTxt(mapOf("name" to "Спальня", "model" to "MiTV-MZTU1"))
        assertEquals("Спальня", label)
    }

    @Test
    fun `model used when name is absent`() {
        val label = DeviceNames.friendlyFromTxt(mapOf("model" to "MiTV-MZTU1"))
        assertEquals("MiTV-MZTU1", label)
    }

    @Test
    fun `brand is combined with model`() {
        val label = DeviceNames.friendlyFromTxt(mapOf("brand" to "Xiaomi", "model" to "MiTV-MZTU1"))
        assertEquals("Xiaomi MiTV-MZTU1", label)
    }

    @Test
    fun `serial-like txt values are rejected`() {
        val label = DeviceNames.friendlyFromTxt(
            mapOf("name" to "adb-6401510610009705", "model" to "MiTV-MZTU1")
        )
        assertEquals("MiTV-MZTU1", label)
        assertNull(DeviceNames.friendlyFromTxt(mapOf("name" to "adb-6401510610009705")))
    }

    @Test
    fun `cached name used when txt is empty`() {
        val label = DeviceNames.pickLabel(
            txt = emptyMap(),
            serialName = serial,
            cached = "Xiaomi MiTV-MZTU1",
            kindLabel = kind,
            host = host
        )
        assertEquals("Xiaomi MiTV-MZTU1", label)
    }

    @Test
    fun `txt wins over cached name`() {
        val label = DeviceNames.pickLabel(
            txt = mapOf("model" to "MiTV-MZTU1"),
            serialName = serial,
            cached = "Старое имя",
            kindLabel = kind,
            host = host
        )
        assertEquals("MiTV-MZTU1", label)
    }

    @Test
    fun `fallback never returns a raw serial`() {
        val label = DeviceNames.pickLabel(
            txt = emptyMap(),
            serialName = serial,
            cached = null,
            kindLabel = kind,
            host = host
        )
        assertEquals("Сетевая отладка · 187", label)
        assertFalse(label.contains(serial))
    }

    @Test
    fun `serial-like cached value is ignored`() {
        val label = DeviceNames.pickLabel(
            txt = emptyMap(),
            serialName = serial,
            cached = "adb-9999999999999999",
            kindLabel = kind,
            host = host
        )
        assertEquals("Сетевая отладка · 187", label)
    }

    @Test
    fun `non-serial service name becomes the label`() {
        val label = DeviceNames.pickLabel(
            txt = emptyMap(),
            serialName = "MiTV-MZTU1",
            cached = null,
            kindLabel = kind,
            host = host
        )
        assertEquals("MiTV-MZTU1", label)
    }

    @Test
    fun `txt parser reads multiple pairs and empty values`() {
        val parsed = DeviceNames.parseTxt(txt("name=Гостиная", "model=", "flags=0x0"))
        assertEquals(mapOf("name" to "Гостиная", "model" to "", "flags" to "0x0"), parsed)
    }

    @Test
    fun `txt parser ignores trailing garbage`() {
        val broken = txt("model=MiTV-MZTU1") + byteArrayOf(20, 'x'.code.toByte())
        assertEquals(mapOf("model" to "MiTV-MZTU1"), DeviceNames.parseTxt(broken))
        assertTrue(DeviceNames.parseTxt(ByteArray(0)).isEmpty())
    }
}
