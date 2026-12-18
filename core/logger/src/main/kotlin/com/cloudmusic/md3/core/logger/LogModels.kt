package com.cloudmusic.md3.core.logger

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(val shortTag: String, val priority: Int) {
    VERBOSE("V", 2),
    DEBUG("D", 3),
    INFO("I", 4),
    WARN("W", 5),
    ERROR("E", 6)
}

data class LogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val threadName: String,
    val message: String,
    val throwableStackTrace: String? = null
) {
    fun formatLine(): String {
        val time = formatTimestamp(timestampMs)
        val base = "$time [${level.shortTag}] [$tag] [$threadName] $message"
        return if (throwableStackTrace.isNullOrBlank()) base else "$base\n$throwableStackTrace"
    }

    companion object {
        private val formatter = ThreadLocal.withInitial {
            SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        }

        fun formatTimestamp(ms: Long): String = formatter.get()!!.format(Date(ms))
    }
}

/**
 * Redacts sensitive tokens, cookies, phone numbers and verification codes before logs leave memory.
 */
object LogSanitizer {
    private val patterns: List<Pair<Regex, String>> = listOf(
        Regex("""(MUSIC_U=)([^;\s"&]+)""", RegexOption.IGNORE_CASE) to "$1***REDACTED***",
        Regex("""(__csrf=)([^;\s"&]+)""", RegexOption.IGNORE_CASE) to "$1***REDACTED***",
        Regex("""("phone"\s*:\s*")(\d{3})\d{4}(\d{4})(")""") to "$1$2****$3$4",
        Regex("""("captcha"\s*:\s*")(\d+)(")""") to "$1****$3",
        Regex("""("password"\s*:\s*")([^"]+)(")""") to "$1***REDACTED***$3"
    )

    fun sanitize(raw: String): String {
        var result = raw
        for ((regex, replacement) in patterns) {
            result = regex.replace(result, replacement)
        }
        return result
    }
}
