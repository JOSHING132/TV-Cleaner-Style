package ru.tvCleaner.style.data

import java.net.Inet4Address
import java.net.NetworkInterface

/** Сравнение адресов телефона и кандидата на подключение по подсети. */
enum class SubnetMatch {
    /** Хотя бы один адрес телефона в той же подсети — mDNS-обнаружение в принципе может дойти. */
    SAME,

    /** Все адреса телефона в других подсетях — ТВ физически не виден по обнаружению. */
    DIFFERENT,

    /** Адрес не разобрать или своих адресов нет — не угадываем. */
    UNKNOWN
}

/**
 * Проверка «телефон и ТВ в одной сети?».
 *
 * Зачем: mDNS-обнаружение не проходит между подсетями, поэтому телефон в `192.168.1.x`
 * не увидит телевизор в `192.168.31.x` никогда — и раньше приложение показывало в этом
 * случае пустой список без объяснения. Здесь только арифметика, без Android и без сети:
 * UI сам решит, что сказать человеку.
 *
 * Маска — /24: это то, что реально стоит на домашних роутерах, и единственное, что можно
 * предположить, не зная маску кандидата. Для /16 результат будет «другая подсеть», поэтому
 * [UNKNOWN] честнее ошибки в другую сторону: он не запрещает попытку.
 */
object SubnetCheck {

    /** Текст для UI: телефон и ТВ в разных сетях. */
    const val RU_DIFFERENT_SUBNET =
        "Телефон и телевизор в разных сетях: по этой сети телевизор не обнаруживается. " +
            "Подключите телефон к тому же Wi-Fi, что и телевизор, и попробуйте снова."

    private const val MASK_24 = 0xFFFFFF00L

    /**
     * [localIps] — IPv4-адреса телефона, [candidateIp] — адрес кандидата на подключение.
     * Пустой/битый список или битый кандидат → [SubnetMatch.UNKNOWN].
     */
    fun sameSubnet(localIps: List<String>, candidateIp: String): SubnetMatch {
        val candidate = ipv4ToLong(candidateIp) ?: return SubnetMatch.UNKNOWN
        val locals = localIps.mapNotNull { ipv4ToLong(it) }
        if (locals.isEmpty()) return SubnetMatch.UNKNOWN
        return if (locals.any { (it and MASK_24) == (candidate and MASK_24) }) {
            SubnetMatch.SAME
        } else {
            SubnetMatch.DIFFERENT
        }
    }

    /**
     * IPv4-адреса этого устройства, кроме loopback.
     * Вызывается с Android-стороны; в JVM-тестах не нужен.
     */
    fun localIpv4Addresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
            .flatMap { it.inetAddresses.asSequence() }
            .filterIsInstance<Inet4Address>()
            .filterNot { it.isLoopbackAddress }
            .map { it.hostAddress ?: "" }
            .filter { it.isNotEmpty() }
            .toList()
    } catch (e: Exception) {
        emptyList()
    }

    /** «192.168.31.42» → 3232242474; null для всего, что не четыре октета 0..255. */
    private fun ipv4ToLong(raw: String): Long? {
        val parts = raw.trim().split('.')
        if (parts.size != 4) return null
        var value = 0L
        for (part in parts) {
            val octet = part.toIntOrNull() ?: return null
            if (octet < 0 || octet > 255) return null
            value = (value shl 8) or octet.toLong()
        }
        return value
    }
}
