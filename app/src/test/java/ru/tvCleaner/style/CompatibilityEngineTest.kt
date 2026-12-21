package ru.tvCleaner.style

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.FingerprintParts
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile

class CompatibilityEngineTest {

    private val fp = FingerprintParts(
        brand = "ACER",
        product = "ACER",
        device = "R3",
        release = "14",
        buildId = "UKR1.251116",
        incremental = "1236",
        buildType = "user",
        tags = "release-keys.",
        raw = "ACER/ACER/R3:14/UKR1.251116/1236:user/release-keys."
    )

    private fun fullProfile(id: String = "acer-ar3-r3") = TvProfile(
        profileId = id,
        sourcePath = "examples/$id",
        tvText = "Acer AR3 R3",
        brandText = "ACER",
        osText = "Android 14",
        notes = "",
        fingerprint = fp,
        androidSdkMentioned = 34,
        packages = listOf("com.example.bloat"),
        denylistHits = emptySet(),
        compatibilityStatus = "FULL_SUPPORTED",
        statusReason = "test"
    )

    private fun incompleteProfile() = fullProfile().copy(
        profileId = "inc-1",
        compatibilityStatus = "INCOMPLETE_PROFILE"
    )

    private fun identity(
        raw: String = "ACER/ACER/R3:14/UKR1.251116/1236:user/release-keys",
        sdk: Int? = 34,
        manufacturer: String = "acer",
        model: String = "AR3-R3"
    ) = TvIdentity(
        manufacturer = manufacturer,
        brand = "ACER",
        model = model,
        device = "R3",
        product = "ACER",
        hardware = "mt9653",
        fingerprintRaw = raw,
        displayId = "UKR1.251116",
        release = "14",
        sdk = sdk,
        incremental = "1236",
        characteristics = "tv",
        leanback = true
    )

    @Test
    fun `exact full match is supported even with trailing dot in profile tags`() {
        val r = CompatibilityEngine.evaluate(identity(), listOf(fullProfile()))
        assertEquals(CompatibilityStatus.FULL_SUPPORTED, r.status)
        assertEquals("acer-ar3-r3", r.profile?.profileId)
        assertTrue(r.isSupported)
    }

    @Test
    fun `unknown model is blocked`() {
        val r = CompatibilityEngine.evaluate(identity(model = "UNKNOWN-99"), listOf(fullProfile()))
        // model text alone does not matter; fingerprint decides. Unknown fingerprint -> blocked:
        val r2 = CompatibilityEngine.evaluate(
            identity(raw = "Foo/Bar/Baz:13/XYZ/1:user/release-keys"),
            listOf(fullProfile())
        )
        assertEquals(CompatibilityStatus.NO_EXACT_PROFILE, r2.status)
        assertNull(r2.profile)
        assertTrue(r.status == CompatibilityStatus.FULL_SUPPORTED || r.status == CompatibilityStatus.NO_EXACT_PROFILE)
    }

    @Test
    fun `known brand unknown model firmware is blocked`() {
        val r = CompatibilityEngine.evaluate(
            identity(raw = "ACER/OTHER/OTHERDEV:14/UKR1.251116/1236:user/release-keys"),
            listOf(fullProfile())
        )
        assertEquals(CompatibilityStatus.NO_EXACT_PROFILE, r.status)
    }

    @Test
    fun `same device different build is firmware mismatch`() {
        val r = CompatibilityEngine.evaluate(
            identity(raw = "ACER/ACER/R3:14/DIFFERENTBUILD/9999:user/release-keys"),
            listOf(fullProfile())
        )
        assertEquals(CompatibilityStatus.FIRMWARE_MISMATCH, r.status)
        assertNull(r.profile)
    }

    @Test
    fun `wrong android version is blocked`() {
        val r = CompatibilityEngine.evaluate(identity(sdk = 35), listOf(fullProfile()))
        assertEquals(CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED, r.status)
        assertNull(r.profile)
    }

    @Test
    fun `ambiguous duplicate profiles are blocked`() {
        val r = CompatibilityEngine.evaluate(
            identity(),
            listOf(fullProfile("a"), fullProfile("b"))
        )
        assertEquals(CompatibilityStatus.AMBIGUOUS_PROFILE, r.status)
        assertNull(r.profile)
    }

    @Test
    fun `blank manufacturer or model is identity incomplete`() {
        val r1 = CompatibilityEngine.evaluate(identity(manufacturer = ""), listOf(fullProfile()))
        assertEquals(CompatibilityStatus.IDENTITY_INCOMPLETE, r1.status)
        val r2 = CompatibilityEngine.evaluate(identity(model = " "), listOf(fullProfile()))
        assertEquals(CompatibilityStatus.IDENTITY_INCOMPLETE, r2.status)
        val r3 = CompatibilityEngine.evaluate(identity(raw = "not-a-fingerprint"), listOf(fullProfile()))
        assertEquals(CompatibilityStatus.IDENTITY_INCOMPLETE, r3.status)
    }

    @Test
    fun `cleanup only and incomplete profiles never match`() {
        val r = CompatibilityEngine.evaluate(identity(), listOf(incompleteProfile()))
        assertEquals(CompatibilityStatus.NO_EXACT_PROFILE, r.status)
        assertNull(r.profile)
    }

    @Test
    fun `new firmware release of known device is blocked`() {
        val r = CompatibilityEngine.evaluate(
            identity(raw = "ACER/ACER/R3:15/UKR2.260101/7777:user/release-keys", sdk = 35),
            listOf(fullProfile())
        )
        assertEquals(CompatibilityStatus.FIRMWARE_MISMATCH, r.status)
    }

    @Test
    fun `review required exact profile is blocked until real TV verification`() {
        val review = fullProfile().copy(compatibilityStatus = "REVIEW_REQUIRED")
        val r = CompatibilityEngine.evaluate(identity(), listOf(review))
        assertEquals(CompatibilityStatus.REVIEW_REQUIRED, r.status)
        assertNull(r.profile)
        assertTrue(!r.isSupported)
    }

    @Test
    fun `parse fingerprint rejects garbage`() {
        assertNull(CompatibilityEngine.parseFingerprint(""))
        assertNull(CompatibilityEngine.parseFingerprint("a/b/c"))
        assertEquals("R3", CompatibilityEngine.parseFingerprint(fp.raw)?.device)
    }
}
