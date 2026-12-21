package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.data.CatalogRecognition
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.TvIdentity

class CatalogRecognitionTest {
    private val tv = TvIdentity(
        manufacturer = "Sber", brand = "Sber", model = "SaluteTV", device = "at30a6",
        product = "at30a6", hardware = "t5w", fingerprintRaw = "Sber/at30a6/at30a6:13/TP1A.220905.004.A2/1:user/release-keys",
        displayId = "TP1A.220905.004.A2", release = "13", sdk = 33, incremental = "1", leanback = true
    )

    @Test
    fun recognizesReportedSberBuildWithoutAuthorizingChanges() {
        assertEquals("Sber Salute TV 43″ (at30a6)", CatalogRecognition.recognize(tv, emptyList())?.name)
        assertEquals(CompatibilityStatus.NO_EXACT_PROFILE, CompatibilityEngine.evaluate(tv, emptyList()).status)
        assertNull(CatalogRecognition.recognize(tv.copy(sdk = 34), emptyList()))
        assertNull(CatalogRecognition.recognize(tv.copy(leanback = false), emptyList()))
    }
}
