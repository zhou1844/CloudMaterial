package com.cloudmusic.md3.core.logger

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

interface LogSink {
    fun write(entry: LogEntry)
}

/**
 * Thread-safe bounded ring buffer exposed as a StateFlow for the in-app DevTools drawer.
 */
class InMemoryRingBufferSink(
    private val maxEntries: Int = 1000
) : LogSink {
    private val lock = ReentrantLock()
    private val buffer = ArrayDeque<LogEntry>(maxEntries)
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    override fun write(entry: LogEntry) {
        lock.withLock {
            if (buffer.size >= maxEntries) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            _entries.value = buffer.toList()
        }
    }

    fun clear() {
        lock.withLock {
            buffer.clear()
            _entries.value = emptyList()
        }
    }

    fun exportAsText(
        minLevel: LogLevel = LogLevel.VERBOSE,
        tagFilter: String? = null
    ): String {
        val snapshot = _entries.value
        return snapshot
            .asSequence()
            .filter { it.level.priority >= minLevel.priority }
            .filter { tagFilter.isNullOrBlank() || it.tag.contains(tagFilter, ignoreCase = true) }
            .joinToString("\n") { it.formatLine() }
    }
}

/**
 * Daily rolling log file sink with automatic retention cleanup.
 */
class RollingFileLogSink(
    private val logDirectory: File,
    private val filePrefix: String = "cloudmusic",
    private val retainDays: Int = 7
) : LogSink {
    private val lock = ReentrantLock()
    private val dateFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private var lastPrunedDay: String? = null

    init {
        if (!logDirectory.exists()) {
            logDirectory.mkdirs()
        }
    }

    override fun write(entry: LogEntry) {
        lock.withLock {
            try {
                val today = dateFormatter.format(Date(entry.timestampMs))
                if (today != lastPrunedDay) {
                    pruneOldLogs(entry.timestampMs)
                    lastPrunedDay = today
                }
                val file = File(logDirectory, "${filePrefix}-$today.log")
                FileWriter(file, true).use { writer ->
                    writer.appendLine(entry.formatLine())
                }
            } catch (_: Throwable) {
                // Never crash the app due to file I/O logging errors.
            }
        }
    }

    private fun pruneOldLogs(nowMs: Long) {
        val cutoffMs = nowMs - retainDays * 24L * 60L * 60L * 1000L
        logDirectory.listFiles { f -> f.isFile && f.name.startsWith(filePrefix) && f.name.endsWith(".log") }
            ?.forEach { file ->
                if (file.lastModified() < cutoffMs) {
                    file.delete()
                }
            }
    }
}
