package com.cloudmusic.md3.core.logger

import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * Central structured logging hub. Supports multiple sinks, per-module log level overrides,
 * and automatic sensitive-data redaction.
 */
object CloudLogger {
    private val idCounter = AtomicLong(0L)
    private val sinks = CopyOnWriteArrayList<LogSink>()
    private val moduleLevels = ConcurrentHashMap<String, LogLevel>()

    @Volatile
    var globalMinLevel: LogLevel = LogLevel.DEBUG

    val memorySink: InMemoryRingBufferSink = InMemoryRingBufferSink(maxEntries = 1500)

    init {
        sinks.add(memorySink)
    }

    fun addSink(sink: LogSink) {
        if (!sinks.contains(sink)) {
            sinks.add(sink)
        }
    }

    fun removeSink(sink: LogSink) {
        sinks.remove(sink)
    }

    fun setModuleMinLevel(tagPrefix: String, level: LogLevel) {
        moduleLevels[tagPrefix] = level
    }

    fun clearModuleMinLevels() {
        moduleLevels.clear()
    }

    fun isEnabled(tag: String, level: LogLevel): Boolean {
        val override = moduleLevels.entries.firstOrNull { tag.startsWith(it.key) }?.value
        val threshold = override ?: globalMinLevel
        return level.priority >= threshold.priority
    }

    fun log(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        if (!isEnabled(tag, level)) return
        val sanitizedMessage = LogSanitizer.sanitize(message)
        val stack = throwable?.let { t ->
            val sw = StringWriter()
            t.printStackTrace(PrintWriter(sw))
            LogSanitizer.sanitize(sw.toString().trimEnd())
        }
        val entry = LogEntry(
            id = idCounter.incrementAndGet(),
            timestampMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            threadName = Thread.currentThread().name,
            message = sanitizedMessage,
            throwableStackTrace = stack
        )
        for (sink in sinks) {
            sink.write(entry)
        }
    }

    fun v(tag: String, message: String) = log(LogLevel.VERBOSE, tag, message)
    fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message)
    fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message)
    fun w(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.WARN, tag, message, throwable)
    fun e(tag: String, message: String, throwable: Throwable? = null) = log(LogLevel.ERROR, tag, message, throwable)

    fun tagged(tag: String): TaggedLogger = TaggedLogger(tag)
}

class TaggedLogger(private val tag: String) {
    fun v(message: String) = CloudLogger.v(tag, message)
    fun d(message: String) = CloudLogger.d(tag, message)
    fun i(message: String) = CloudLogger.i(tag, message)
    fun w(message: String, throwable: Throwable? = null) = CloudLogger.w(tag, message, throwable)
    fun e(message: String, throwable: Throwable? = null) = CloudLogger.e(tag, message, throwable)
}
