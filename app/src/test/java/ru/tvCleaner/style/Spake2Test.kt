package ru.tvCleaner.style

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ru.tvCleaner.style.adb.pairing.Ed25519
import ru.tvCleaner.style.adb.pairing.HkdfSha256
import ru.tvCleaner.style.adb.pairing.PairingAesGcm
import ru.tvCleaner.style.adb.pairing.Spake2
import ru.tvCleaner.style.adb.pairing.SpakeRole
import java.math.BigInteger

class Spake2Test {

    private val aliceName = "adb pair client\u0000".toByteArray(Charsets.UTF_8)
    private val bobName = "adb pair server\u0000".toByteArray(Charsets.UTF_8)
    private val exported = ByteArray(64) { 7 }
    private val password = "481516".toByteArray(Charsets.UTF_8) + exported
    private val rndA = ByteArray(64) { (it + 1).toByte() }
    private val rndB = ByteArray(64) { (it + 101).toByte() }

    @Test
    fun aliceAndBobDeriveSameKey() {
        val alice = Spake2(SpakeRole.ALICE, aliceName, bobName, password, rndA)
        val bob = Spake2(SpakeRole.BOB, bobName, aliceName, password, rndB)
        val aMsg = alice.generateMsg()
        val bMsg = bob.generateMsg()
        assertEquals(32, aMsg.size)
        assertEquals(32, bMsg.size)
        val aKey = alice.processMsg(bMsg)
        val bKey = bob.processMsg(aMsg)
        assertEquals(64, aKey.size)
        assertArrayEquals(aKey, bKey)
    }

    @Test
    fun wrongPasswordGivesDifferentKey() {
        val alice = Spake2(SpakeRole.ALICE, aliceName, bobName, password, rndA)
        val wrong = "000000".toByteArray(Charsets.UTF_8) + exported
        val bob = Spake2(SpakeRole.BOB, bobName, aliceName, wrong, rndB)
        val aMsg = alice.generateMsg()
        val bMsg = bob.generateMsg()
        assertFalse(alice.processMsg(bMsg).contentEquals(bob.processMsg(aMsg)))
    }

    @Test
    fun maskPointsMatchBoringsslCoordinates() {
        val m = Ed25519.decode(Spake2.M_ENC)
        val n = Ed25519.decode(Spake2.N_ENC)
        assertNotNull(m); assertNotNull(n)
        assertEquals(
            BigInteger("31406539342727633121250288103050113562375374900226415211311216773867585644232"),
            m!!.x)
        assertEquals(
            BigInteger("21177308356423958466833845032658859666296341766942662650232962324899758529114"),
            m.y)
        assertEquals(
            BigInteger("49918732221787544735331783592030787422991506689877079631459872391322455579424"),
            n!!.x)
        assertEquals(
            BigInteger("54629554431565467720832445949441049581317094546788069926228343916274969994000"),
            n.y)
        assertArrayEquals(Spake2.M_ENC, Ed25519.encode(m))
        assertArrayEquals(Spake2.N_ENC, Ed25519.encode(n))
    }

    @Test
    fun basePointTimesGroupOrderIsIdentity() {
        val enc = Ed25519.encode(Ed25519.BASE)
        assertEquals(0x58.toByte(), enc[0])
        assertTrue(enc.drop(1).all { it == 0x66.toByte() })
        val identity = Ed25519.scalarMult(Ed25519.BASE, Ed25519.L)
        assertEquals(Ed25519.IDENTITY, identity)
        val doubled = Ed25519.scalarMult(Ed25519.BASE, BigInteger.TWO)
        assertEquals(Ed25519.add(Ed25519.BASE, Ed25519.BASE), doubled)
    }

    @Test
    fun hkdfDeterministicAndInfoSensitive() {
        val ikm = ByteArray(32) { it.toByte() }
        val info = "adb pairing_auth aes-128-gcm key".toByteArray(Charsets.UTF_8)
        val a = HkdfSha256.derive(ikm, null, info, 16)
        val b = HkdfSha256.derive(ikm, null, info, 16)
        val c = HkdfSha256.derive(ikm, null, "другая строка".toByteArray(Charsets.UTF_8), 16)
        assertArrayEquals(a, b)
        assertFalse(a.contentEquals(c))
        assertEquals(16, a.size)
        // null-соль эквивалентна 32 нулевым байтам
        val d = HkdfSha256.derive(ikm, ByteArray(32), info, 16)
        assertArrayEquals(a, d)
    }

    @Test
    fun aesGcmRoundTripWithSequence() {
        val keyMaterial = ByteArray(64) { (255 - it).toByte() }
        val enc = PairingAesGcm(keyMaterial)
        val dec = PairingAesGcm(keyMaterial)
        val m1 = "первое сообщение".toByteArray(Charsets.UTF_8)
        val m2 = "второе".toByteArray(Charsets.UTF_8)
        val c1 = enc.encrypt(m1)
        val c2 = enc.encrypt(m2)
        assertFalse(c1.contentEquals(c2))
        assertArrayEquals(m1, dec.decrypt(c1))
        assertArrayEquals(m2, dec.decrypt(c2))
        // подмена байта должна падать на теге
        val tampered = c1.copyOf()
        tampered[0] = (tampered[0].toInt() xor 1).toByte()
        val dec2 = PairingAesGcm(keyMaterial)
        try {
            dec2.decrypt(tampered)
            fail("ожидалось исключение на битом теге")
        } catch (expected: Exception) {
        }
    }
}