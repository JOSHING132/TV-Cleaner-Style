package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tvCleaner.style.data.HomeApproval

class HomeApprovalTest {
    @Test
    fun requiresNonPlaceholderSerialAndNonEmptyBuild() {
        assertNull(HomeApproval.keyFor("fingerprint", "0123456789abcdef", "UNKNOWN"))
        assertNull(HomeApproval.keyFor("fingerprint", "emulator-5554", "000000"))
        assertNull(HomeApproval.keyFor("", "ABC123DEF456", null))
    }

    @Test
    fun bindsToSerialAndBuildWithoutRecordingTheRawSerial() {
        val key = HomeApproval.keyFor("fingerprint", "ABC123DEF456", "XIAOMIABC123")
        assertEquals(64, key?.length)
        assertEquals(key, HomeApproval.keyFor("fingerprint", null, "XIAOMIABC123"))
        assertNotEquals(key, HomeApproval.keyFor("different-build", null, "XIAOMIABC123"))
        assertNotEquals(key, HomeApproval.keyFor("fingerprint", null, "OTHER123SERIAL"))
    }
}
