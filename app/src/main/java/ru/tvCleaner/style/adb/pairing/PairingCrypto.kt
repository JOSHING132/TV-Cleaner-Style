package ru.tvCleaner.style.adb.pairing

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** HKDF-SHA256 (RFC 5869) и AES-128-GCM как в pairing_auth AOSP. */
object HkdfSha256 {
    private const val HASH_LEN = 32

    fun derive(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val saltBytes = if (salt == null || salt.isEmpty()) ByteArray(HASH_LEN) else salt
        mac.init(SecretKeySpec(saltBytes, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        val out = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val n = minOf(t.size, length - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n
            counter++
        }
        return out
    }
}

/**
 * AES-128-GCM для PairingAuth: ключ = HKDF(key_material, info=
 * "adb pairing_auth aes-128-gcm key"), nonce = 12 байт, первые 8 —
 * little-endian счётчик сообщений (начинается с 0, растёт после каждого).
 */
class PairingAesGcm(keyMaterial: ByteArray) {
    private val key: ByteArray = HkdfSha256.derive(
        ikm = keyMaterial,
        salt = null,
        info = "adb pairing_auth aes-128-gcm key".toByteArray(Charsets.UTF_8),
        length = 16,
    )
    private var encSeq = 0L
    private var decSeq = 0L

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = cipher(Cipher.ENCRYPT_MODE, encSeq)
        val out = cipher.doFinal(plain)
        encSeq++
        return out
    }

    fun decrypt(ciphertext: ByteArray): ByteArray {
        val cipher = cipher(Cipher.DECRYPT_MODE, decSeq)
        try {
            val out = cipher.doFinal(ciphertext)
            decSeq++
            return out
        } catch (e: GeneralSecurityException) {
            throw Spake2Exception("Расшифровка данных связывания не удалась: ${e.message}")
        }
    }

    private fun cipher(mode: Int, seq: Long): Cipher {
        val nonce = ByteArray(12)
        for (i in 0 until 8) nonce[i] = ((seq ushr (8 * i)) and 0xff).toByte()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        return cipher
    }
}