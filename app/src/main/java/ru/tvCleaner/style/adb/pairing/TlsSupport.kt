package ru.tvCleaner.style.adb.pairing

import java.io.File
import java.math.BigInteger
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateCrtKey
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

/**
 * Самоподписанный X.509 сертификат из существующей ADB RSA-пары ключей —
 * вручную собранный DER по образцу crypto/x509_generator.cpp AOSP:
 * subject=issuer (C=US, O=Android, CN=Adb), serial=1, срок 10 лет,
 * критичные basicConstraints=CA:TRUE и keyUsage, subjectKeyIdentifier,
 * подпись SHA256withRSA.
 */
object TlsCertFactory {

    fun loadPrivateKey(privFile: File): PrivateKey {
        val b64 = privFile.readText()
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("-----") }
            .joinToString("")
        val der = Base64.getMimeDecoder().decode(b64)
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(der))
    }

    fun loadCertAndKey(privFile: File): Pair<PrivateKey, X509Certificate> {
        val priv = loadPrivateKey(privFile)
        val certDer = generateCertificateDer(priv)
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(certDer.inputStream()) as X509Certificate
        return priv to cert
    }

    fun sslContext(privFile: File): SSLContext {
        val (priv, cert) = loadCertAndKey(privFile)
        val km = object : X509KeyManager {
            override fun getClientAliases(
                keyType: String?, issuers: Array<out java.security.Principal>?,
            ): Array<String> = arrayOf(ALIAS)
            override fun chooseClientAlias(
                keyType: Array<out String>?, issuers: Array<out java.security.Principal>?,
                socket: Socket?,
            ): String = ALIAS
            override fun getServerAliases(
                keyType: String?, issuers: Array<out java.security.Principal>?,
            ): Array<String> = arrayOf(ALIAS)
            override fun chooseServerAlias(
                keyType: String?, issuers: Array<out java.security.Principal>?,
                socket: Socket?,
            ): String = ALIAS
            override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
                if (alias == ALIAS) arrayOf(cert) else null
            override fun getPrivateKey(alias: String?): PrivateKey? =
                if (alias == ALIAS) priv else null
        }
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(arrayOf(km), arrayOf(tm), SecureRandom())
        }
    }

    fun configureProtocols(socket: SSLSocket) {
        val wanted = listOf("TLSv1.3", "TLSv1.2")
        val enabled = socket.enabledProtocols.toList()
        val filtered = wanted.filter { it in enabled }
        if (filtered.isNotEmpty()) socket.enabledProtocols = filtered.toTypedArray()
    }

    private const val ALIAS = "adb"

    // --- DER ---

    private fun tlv(tag: Int, content: ByteArray): ByteArray {
        val len = content.size
        val header: ByteArray = when {
            len < 128 -> byteArrayOf(tag.toByte(), len.toByte())
            len < 256 -> byteArrayOf(tag.toByte(), 0x81.toByte(), len.toByte())
            len < 65536 -> byteArrayOf(
                tag.toByte(), 0x82.toByte(),
                ((len shr 8) and 0xff).toByte(), (len and 0xff).toByte())
            else -> byteArrayOf(
                tag.toByte(), 0x83.toByte(),
                ((len shr 16) and 0xff).toByte(),
                ((len shr 8) and 0xff).toByte(), (len and 0xff).toByte())
        }
        return header + content
    }

    private fun concat(parts: List<ByteArray>): ByteArray {
        var total = 0
        for (part in parts) total += part.size
        val out = ByteArray(total)
        var pos = 0
        for (part in parts) {
            System.arraycopy(part, 0, out, pos, part.size)
            pos += part.size
        }
        return out
    }

    private fun seq(vararg parts: ByteArray) = tlv(0x30, concat(parts.toList()))
    private fun setOf(content: ByteArray) = tlv(0x31, content)
    private fun oid(content: ByteArray) = tlv(0x06, content)
    private fun integer(v: BigInteger) = tlv(0x02, v.toByteArray())
    private fun octetString(content: ByteArray) = tlv(0x04, content)
    private fun bitString(content: ByteArray) = tlv(0x03, byteArrayOf(0) + content)
    private fun printable(s: String) = tlv(0x13, s.toByteArray(Charsets.US_ASCII))
    private fun utcTime(d: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return tlv(0x17, fmt.format(d).toByteArray(Charsets.US_ASCII))
    }

    private val NULL = byteArrayOf(0x05, 0x00)
    private val OID_SHA256_RSA = byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(),
        0xf7.toByte(), 0x0d, 0x01, 0x01, 0x0b)
    private val OID_RSA = byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(),
        0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01)
    private val OID_BASIC_CONSTRAINTS = byteArrayOf(0x55, 0x1d, 0x13)
    private val OID_KEY_USAGE = byteArrayOf(0x55, 0x1d, 0x0f)
    private val OID_SUBJECT_KEY_ID = byteArrayOf(0x55, 0x1d, 0x0e)
    private val OID_CN = byteArrayOf(0x55, 0x04, 0x03)
    private val OID_C = byteArrayOf(0x55, 0x04, 0x06)
    private val OID_O = byteArrayOf(0x55, 0x04, 0x0a)

    fun generateCertificateDer(priv: PrivateKey): ByteArray {
        val crt = priv as? RSAPrivateCrtKey
            ?: throw Spake2Exception("ADB-ключ не является RSA CRT ключом")
        val rsaPubDer = seq(integer(crt.modulus), integer(crt.publicExponent))
        val spki = seq(
            seq(oid(OID_RSA), NULL),
            bitString(rsaPubDer),
        )
        val skidHash = MessageDigest.getInstance("SHA-1").digest(rsaPubDer)

        fun rdn(oidBytes: ByteArray, value: String) =
            setOf(seq(oid(oidBytes), printable(value)))
        val name = seq(
            rdn(OID_C, "US"),
            rdn(OID_O, "Android"),
            rdn(OID_CN, "Adb"),
        )

        fun extension(oidBytes: ByteArray, critical: Boolean, valueDer: ByteArray): ByteArray {
            val parts = mutableListOf(oid(oidBytes))
            if (critical) parts.add(tlv(0x01, byteArrayOf(0xff.toByte())))
            parts.add(octetString(valueDer))
            return seq(*parts.toTypedArray())
        }

        val extensions = tlv(0xa3, seq(
            extension(OID_BASIC_CONSTRAINTS, true,
                seq(tlv(0x01, byteArrayOf(0xff.toByte())))),
            extension(OID_KEY_USAGE, true,
                tlv(0x03, byteArrayOf(0x01, 0x86.toByte()))),
            extension(OID_SUBJECT_KEY_ID, false, octetString(skidHash)),
        ))

        val now = System.currentTimeMillis()
        val tenYearsMs = 10L * 365L * 24L * 3600L * 1000L
        val algId = seq(oid(OID_SHA256_RSA), NULL)
        val tbs = seq(
            tlv(0xa0, integer(BigInteger.TWO)),
            integer(BigInteger.ONE),
            algId,
            name,
            seq(utcTime(Date(now)), utcTime(Date(now + tenYearsMs))),
            name,
            spki,
            extensions,
        )
        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(priv)
            update(tbs)
        }.sign()
        return seq(tbs, algId, bitString(sig))
    }
}

/**
 * Локальный TCP-прокси: dadb умеет только plain TCP, а беспроводная
 * отладка Android — TLS поверх ADB. Прокси слушает 127.0.0.1 и форвардит
 * байты в TLS-соединение с телевизором (сертификат — из нашей ADB-пары).
 */
class TlsProxy(
    private val host: String,
    private val port: Int,
    private val context: SSLContext,
) : AutoCloseable {
    private val server: ServerSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    @Volatile private var closed = false

    val localPort: Int get() = server.localPort

    init {
        Thread({
            while (!closed) {
                try {
                    val client = server.accept()
                    Thread({ handle(client) }, "tls-proxy-conn").apply { isDaemon = true }.start()
                } catch (e: Exception) {
                    if (closed) break
                }
            }
        }, "tls-proxy-accept").apply { isDaemon = true }.start()
    }

    private fun handle(client: Socket) {
        var upstream: SSLSocket? = null
        try {
            client.tcpNoDelay = true
            val up = context.socketFactory.createSocket() as SSLSocket
            upstream = up
            up.connect(InetSocketAddress(host, port), 15_000)
            up.soTimeout = 0
            TlsCertFactory.configureProtocols(up)
            up.startHandshake()
            up.tcpNoDelay = true
            val t1 = Thread({ pump(client, up) }, "tls-proxy-up").apply { isDaemon = true }
            val t2 = Thread({ pump(up, client) }, "tls-proxy-down").apply { isDaemon = true }
            t1.start(); t2.start()
            t1.join(); t2.join()
        } catch (e: Exception) {
            // соединение оборвалось — закрываем обе стороны ниже
        } finally {
            try { upstream?.close() } catch (_: Exception) {}
            try { client.close() } catch (_: Exception) {}
        }
    }

    private fun pump(from: Socket, to: Socket) {
        try {
            val input = from.getInputStream()
            val output = to.getOutputStream()
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: Exception) {
        } finally {
            try { from.close() } catch (_: Exception) {}
            try { to.close() } catch (_: Exception) {}
        }
    }

    override fun close() {
        closed = true
        try { server.close() } catch (_: Exception) {}
    }
}