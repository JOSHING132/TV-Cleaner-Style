package ru.tvCleaner.style.adb.pairing

import android.net.ssl.SSLSockets
import android.os.Build
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket

/**
 * Беспроводное связывание Android 11+ (SPAKE2, modules/adb):
 * TCP -> TLS (наш сертификат из ADB-ключа) -> экспортёр ключа ->
 * SPAKE2 (роль Alice) -> обмен PeerInfo (мы шлём ADB RSA pubkey,
 * ТВ отвечает GUID устройства).
 */
object PairingClient {
    private const val TYPE_SPAKE2 = 0
    private const val TYPE_PEER_INFO = 1
    private const val PEER_INFO_SIZE = 8192
    private const val MAX_PAYLOAD = 16384
    private const val EXPORTED_SIZE = 64

    fun pair(host: String, port: Int, code: String, privFile: File, pubFile: File): String {
        require(code.length == 6 && code.all { it.isDigit() }) { "Код должен быть из 6 цифр" }
        val context = TlsCertFactory.sslContext(privFile)
        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(host, port), 15_000)
            socket.soTimeout = 20_000
            socket.tcpNoDelay = true
            val ssl = context.socketFactory.createSocket(socket, host, port, true) as SSLSocket
            TlsCertFactory.configureProtocols(ssl)
            ssl.soTimeout = 20_000
            ssl.startHandshake()

            val exported = exportKeyingMaterial(ssl)
            val password = code.toByteArray(Charsets.UTF_8) + exported
            val spake = Spake2(
                role = SpakeRole.ALICE,
                myName = "adb pair client\u0000".toByteArray(Charsets.UTF_8),
                theirName = "adb pair server\u0000".toByteArray(Charsets.UTF_8),
                password = password,
            )
            val out = ssl.outputStream
            val input = ssl.inputStream

            writePacket(out, TYPE_SPAKE2, spake.generateMsg())
            val (type1, msg1) = readPacket(input)
            if (type1 != TYPE_SPAKE2) {
                throw Spake2Exception("Неожиданный тип пакета от ТВ: $type1")
            }
            val keyMaterial = spake.processMsg(msg1)
            val aes = PairingAesGcm(keyMaterial)

            val peerInfo = ByteArray(PEER_INFO_SIZE)
            peerInfo[0] = 0 // ADB_RSA_PUB_KEY
            val pubBytes = pubFile.readText().trim().toByteArray(Charsets.UTF_8)
            require(pubBytes.size < PEER_INFO_SIZE - 1) { "Публичный ключ не влезает в пакет" }
            System.arraycopy(pubBytes, 0, peerInfo, 1, pubBytes.size)
            writePacket(out, TYPE_PEER_INFO, aes.encrypt(peerInfo))

            val (type2, encrypted2) = readPacket(input)
            if (type2 != TYPE_PEER_INFO) {
                throw Spake2Exception("Неожиданный тип пакета от ТВ: $type2")
            }
            val plain = aes.decrypt(encrypted2)
            if (plain.size != PEER_INFO_SIZE) {
                throw Spake2Exception("Ответ ТВ повреждён (размер ${plain.size})")
            }
            if (plain[0].toInt() != 1) {
                throw Spake2Exception("ТВ ответил вместо GUID типом ${plain[0]} — код неверен или ТВ отказало")
            }
            val guidBytes = plain.copyOfRange(1, plain.size)
            val nul = guidBytes.indexOf(0)
            val guid = String(guidBytes, 0, if (nul >= 0) nul else guidBytes.size, Charsets.UTF_8)
            if (guid.isBlank()) throw Spake2Exception("ТВ не вернуло GUID устройства")
            return guid
        } catch (e: Spake2Exception) {
            throw e
        } catch (e: Exception) {
            throw Spake2Exception("Связывание не удалось: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun exportKeyingMaterial(ssl: SSLSocket): ByteArray {
        val label = "adb-label\u0000"
        if (Build.VERSION.SDK_INT >= 29) {
            return SSLSockets.exportKeyingMaterial(ssl, label, null, EXPORTED_SIZE)
                ?: throw Spake2Exception("Android не вернул экспортированный ключ TLS")
        }
        try {
            val clazz = Class.forName("org.conscrypt.Conscrypt")
            val method = clazz.getMethod(
                "exportKeyingMaterial",
                SSLSocket::class.java, String::class.java, ByteArray::class.java,
                Int::class.javaPrimitiveType,
            )
            val result = method.invoke(null, ssl, label, null, EXPORTED_SIZE) as? ByteArray
                ?: throw Spake2Exception("Android не вернул экспортированный ключ TLS")
            return result
        } catch (e: Exception) {
            throw Spake2Exception(
                "Устройство Android 8 не даёт TLS-экспортёр — связывание по коду недоступно (нужен Android 9+)"
            )
        }
    }

    private fun writePacket(out: OutputStream, type: Int, payload: ByteArray) {
        val len = payload.size
        val header = byteArrayOf(
            1, type.toByte(),
            ((len shr 24) and 0xff).toByte(), ((len shr 16) and 0xff).toByte(),
            ((len shr 8) and 0xff).toByte(), (len and 0xff).toByte(),
        )
        out.write(header)
        out.write(payload)
        out.flush()
    }

    private fun readPacket(input: InputStream): Pair<Int, ByteArray> {
        val header = ByteArray(6)
        readExactly(input, header)
        val version = header[0].toInt()
        if (version != 1) throw Spake2Exception("Неподдерживаемая версия пакета связывания: $version")
        val type = header[1].toInt()
        val len = ((header[2].toInt() and 0xff) shl 24) or
            ((header[3].toInt() and 0xff) shl 16) or
            ((header[4].toInt() and 0xff) shl 8) or
            (header[5].toInt() and 0xff)
        if (len <= 0 || len > MAX_PAYLOAD) {
            throw Spake2Exception("Некорректный размер пакета связывания: $len")
        }
        val payload = ByteArray(len)
        readExactly(input, payload)
        return type to payload
    }

    private fun readExactly(input: InputStream, buf: ByteArray) {
        var pos = 0
        while (pos < buf.size) {
            val n = input.read(buf, pos, buf.size - pos)
            if (n < 0) throw Spake2Exception("Соединение с ТВ оборвалось во время связывания")
            pos += n
        }
    }
}