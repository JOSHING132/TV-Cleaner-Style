package ru.tvCleaner.style.data

import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.model.DeviceClassifier
import ru.tvCleaner.style.model.OwnerProfile
import ru.tvCleaner.style.model.TvIdentity

/** Public evidence for the report UI. These records carry no permission to modify a TV. */
data class KnownTv(val name: String, val source: String, val adbGuide: String? = null)

object CatalogRecognition {
    private const val EXAMPLES = "https://github.com/Gathin23/cleanyourtv/tree/1c3254d68d3f0e530de8d31e0076d179cd578ab9/examples"
    private const val SBER_ADB = "https://developers.sber.ru/docs/ru/va/native/testing/adb"

    fun recognize(identity: TvIdentity, ownerProfiles: List<OwnerProfile>): KnownTv? {
        if (!DeviceClassifier.isTv(DeviceClassifier.classify(identity))) return null
        val fingerprint = CompatibilityEngine.parseFingerprint(identity.fingerprintRaw)
        val owner = fingerprint?.let { current ->
            ownerProfiles.singleOrNull {
                (it.sdk == null || it.sdk == identity.sdk) &&
                    CompatibilityEngine.fingerprintsMatch(it.fingerprint, current)
            }
        }
        if (owner != null) {
            return owner.sources.firstOrNull()?.let { KnownTv(owner.retailName.ifBlank { owner.model }, it) }
        }
        val buildId = fingerprint?.buildId
        return when {
            identity.sdk == 33 && identity.device.equals("at30a6", ignoreCase = true) &&
                (buildId == "TP1A.220905.004.A2" || identity.displayId == "TP1A.220905.004.A2") ->
                sber("Sber Salute TV 43″ (at30a6)", "at30a6")
            identity.sdk == 30 &&
                identity.model.equals("MD_CVTE_OVERSEA_MT9256_11_0_1GB_STARKOS", ignoreCase = true) &&
                (buildId == "RP1A.200720.011" || identity.displayId == "RP1A.200720.011") ->
                sber("Sber Salute TV 32″ (PB766)", "pb766")
            identity.sdk == 33 && identity.model.equals("SaluteTV", ignoreCase = true) &&
                (identity.hardware.equals("t5d", ignoreCase = true) || identity.device.equals("t5d", ignoreCase = true)) &&
                identity.displayId == "TP1A.220905.004.A2.eng.tuz_st.20260922.200035" ->
                sber("Sber Salute TV (Amlogic t5d)", "t5d")
            else -> null
        }
    }

    private fun sber(name: String, id: String) = KnownTv(name, "$EXAMPLES/sber-salute-tv-$id", SBER_ADB)
}
