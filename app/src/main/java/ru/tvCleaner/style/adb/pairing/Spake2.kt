package ru.tvCleaner.style.adb.pairing

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * SPAKE2 по спецификации BoringSSL (crypto/curve25519/spake25519.cc):
 * кривая Ed25519, сообщения 32 байта, ключ сессии - SHA-512 (64 байта)
 * от транскрипта с префиксами длины (8 байт, little-endian).
 */
internal object Ed25519 {
    val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    val L: BigInteger = BigInteger.ONE.shiftLeft(252)
        .add(BigInteger("27742317777372353535851937790883648493"))
    private val D: BigInteger = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P)
    private val I: BigInteger =
        BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)
    private val EXP: BigInteger = P.add(BigInteger.valueOf(3)).shiftRight(3)

    data class Pt(val x: BigInteger, val y: BigInteger)

    val IDENTITY = Pt(BigInteger.ZERO, BigInteger.ONE)

    val BASE: Pt by lazy {
        val enc = ByteArray(32) { 0x66 }
        enc[0] = 0x58
        decode(enc)!!
    }

    fun add(a: Pt, b: Pt): Pt {
        val x1x2 = a.x.multiply(b.x).mod(P)
        val y1y2 = a.y.multiply(b.y).mod(P)
        val t = D.multiply(x1x2).multiply(y1y2).mod(P)
        val invPlus = BigInteger.ONE.add(t).mod(P).modInverse(P)
        val invMinus = BigInteger.ONE.subtract(t).mod(P).modInverse(P)
        val x3 = a.x.multiply(b.y).add(b.x.multiply(a.y)).mod(P).multiply(invPlus).mod(P)
        val y3 = y1y2.add(x1x2).mod(P).multiply(invMinus).mod(P)
        return Pt(x3, y3)
    }

    fun sub(a: Pt, b: Pt): Pt = add(a, Pt(P.subtract(b.x).mod(P), b.y))

    fun scalarMult(pt: Pt, scalar: BigInteger): Pt {
        var result = IDENTITY
        var addend = pt
        var s = scalar
        while (s.signum() > 0) {
            if (s.testBit(0)) result = add(result, addend)
            addend = add(addend, addend)
            s = s.shiftRight(1)
        }
        return result
    }

    fun encode(pt: Pt): ByteArray {
        val out = bigToLe(pt.y, 32)
        if (pt.x.testBit(0)) out[31] = (out[31].toInt() or 0x80).toByte()
        return out
    }

    fun decode(enc: ByteArray): Pt? {
        if (enc.size != 32) return null
        val sign = enc[31].toInt() and 0x80 != 0
        val yBytes = enc.copyOf()
        yBytes[31] = (yBytes[31].toInt() and 0x7f).toByte()
        val y = leToBig(yBytes)
        if (y >= P) return null
        val y2 = y.multiply(y).mod(P)
        val xx = y2.subtract(BigInteger.ONE)
            .multiply(D.multiply(y2).add(BigInteger.ONE).mod(P).modInverse(P)).mod(P)
        var x = xx.modPow(EXP, P)
        if (x.multiply(x).mod(P) != xx) {
            x = x.multiply(I).mod(P)
            if (x.multiply(x).mod(P) != xx) return null
        }
        if (x.signum() == 0 && sign) return null
        if (x.testBit(0) != sign) x = P.subtract(x)
        return Pt(x, y)
    }

    fun leToBig(le: ByteArray): BigInteger {
        val be = ByteArray(le.size)
        for (i in le.indices) be[i] = le[le.size - 1 - i]
        return BigInteger(1, be)
    }

    fun bigToLe(v: BigInteger, len: Int): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(len)
        var src = be.size - 1
        var dst = 0
        while (src >= 0 && dst < len) {
            out[dst++] = be[src--]
        }
        return out
    }

    fun reduce64(input: ByteArray): BigInteger = leToBig(input).mod(L)
}

enum class SpakeRole { ALICE, BOB }

class Spake2Exception(message: String) : Exception(message)

class Spake2(
    private val role: SpakeRole,
    private val myName: ByteArray,
    private val theirName: ByteArray,
    password: ByteArray,
    random64: ByteArray? = null,
) {
    private val privateScalar: BigInteger
    private val passwordScalar: BigInteger
    private val passwordHash: ByteArray
    private var myMsg: ByteArray? = null

    init {
        val rnd = random64 ?: ByteArray(64).also { SecureRandom().nextBytes(it) }
        require(rnd.size == 64) { "random64 должен быть 64 байта" }
        privateScalar = Ed25519.reduce64(rnd).shiftLeft(3)

        passwordHash = MessageDigest.getInstance("SHA-512").digest(password)
        var pw = Ed25519.reduce64(passwordHash)
        if (pw.testBit(0)) pw = pw.add(Ed25519.L)
        if (pw.testBit(1)) pw = pw.add(Ed25519.L.shiftLeft(1))
        if (pw.testBit(2)) pw = pw.add(Ed25519.L.shiftLeft(2))
        passwordScalar = pw
    }

    fun generateMsg(): ByteArray {
        val p = Ed25519.scalarMult(Ed25519.BASE, privateScalar)
        val maskPoint = pointFor(myMaskEncoded())
        val mask = Ed25519.scalarMult(maskPoint, passwordScalar)
        val msg = Ed25519.encode(Ed25519.add(p, mask))
        myMsg = msg
        return msg
    }

    fun processMsg(theirMsg: ByteArray): ByteArray {
        val mine = myMsg ?: throw Spake2Exception("Сначала вызовите generateMsg()")
        if (theirMsg.size != 32) throw Spake2Exception("Сообщение партнёра не 32 байта")
        val qStar = Ed25519.decode(theirMsg)
            ?: throw Spake2Exception("Сообщение партнёра не является точкой кривой")
        val theirMask = Ed25519.scalarMult(pointFor(theirMaskEncoded()), passwordScalar)
        val q = Ed25519.sub(qStar, theirMask)
        val shared = Ed25519.scalarMult(q, privateScalar)
        val sharedEnc = Ed25519.encode(shared)

        val sha = MessageDigest.getInstance("SHA-512")
        fun upd(data: ByteArray) {
            val lenLe = ByteArray(8)
            var l = data.size.toLong()
            for (i in 0 until 8) {
                lenLe[i] = (l and 0xff).toByte()
                l = l ushr 8
            }
            sha.update(lenLe)
            sha.update(data)
        }
        if (role == SpakeRole.ALICE) {
            upd(myName); upd(theirName); upd(mine); upd(theirMsg)
        } else {
            upd(theirName); upd(myName); upd(theirMsg); upd(mine)
        }
        upd(sharedEnc)
        upd(passwordHash)
        return sha.digest()
    }

    private fun myMaskEncoded(): ByteArray =
        if (role == SpakeRole.ALICE) M_ENC else N_ENC

    private fun theirMaskEncoded(): ByteArray =
        if (role == SpakeRole.ALICE) N_ENC else M_ENC

    private fun pointFor(enc: ByteArray): Ed25519.Pt =
        Ed25519.decode(enc) ?: throw Spake2Exception("Внутренняя точка маски не декодируется")

    companion object {
        val M_ENC: ByteArray = hexToBytes(
            "5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e")
        val N_ENC: ByteArray = hexToBytes(
            "10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778")

        internal fun hexToBytes(hex: String): ByteArray {
            val out = ByteArray(hex.length / 2)
            for (i in out.indices) {
                out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }
    }
}