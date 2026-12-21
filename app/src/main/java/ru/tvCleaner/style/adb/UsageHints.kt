package ru.tvCleaner.style.adb

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private val userHeader = Regex("""user=(\d+)""")
private val usageRecord = Regex(
    """package=(\S+)\s+totalTimeUsed="(\d{2}:\d{2}(?::\d{2})?)"\s+lastTime(?:Used)?="([^"]+)"(?:\s.*)?"""
)
private val timestampFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
    .withResolverStyle(ResolverStyle.STRICT)

internal data class UsageHint(val lastSeen: LocalDateTime, val secondsInDailyStats: Long) {
    fun summary(): String {
        val whenSeen = lastSeen.format(timestampFormat)
        return if (secondsInDailyStats < 60) "В дневной статистике меньше минуты · $whenSeen"
        else "Последнее использование по дневной статистике · $whenSeen"
    }
}

/** Optional evidence from the user 0 daily aggregate in the AOSP dump. */
internal fun parseUsageHints(output: String, candidates: Set<String>): Map<String, UsageHint> {
    var user: Int? = null
    var daily = false
    val hints = mutableMapOf<String, UsageHint>()
    for (line in output.lineSequence()) {
        val trimmed = line.trim()
        val header = userHeader.matchEntire(trimmed)
        if (header != null) {
            user = header.groupValues[1].toIntOrNull()
            daily = false
        } else if (trimmed.startsWith("In-memory ")) {
            daily = trimmed == "In-memory daily stats"
        }
        if (user != 0 || !daily) continue
        val record = usageRecord.matchEntire(trimmed) ?: continue
        val (pkg, duration, date) = record.destructured
        if (pkg !in candidates) continue
        val lastSeen = runCatching { LocalDateTime.parse(date, timestampFormat) }.getOrNull() ?: continue
        if (lastSeen.year < 2000) continue
        val timeParts = duration.split(':').map(String::toLong)
        if (timeParts.takeLast(2).any { it >= 60 }) continue
        val seconds = timeParts.fold(0L) { total, part -> total * 60 + part }
        if (hints[pkg]?.lastSeen?.let { it >= lastSeen } != true) {
            hints[pkg] = UsageHint(lastSeen, seconds)
        }
    }
    return hints
}
