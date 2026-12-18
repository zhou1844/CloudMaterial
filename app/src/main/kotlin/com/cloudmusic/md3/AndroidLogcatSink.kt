package com.cloudmusic.md3

import android.util.Log
import com.cloudmusic.md3.core.logger.LogEntry
import com.cloudmusic.md3.core.logger.LogLevel
import com.cloudmusic.md3.core.logger.LogSink

class AndroidLogcatSink : LogSink {
    override fun write(entry: LogEntry) {
        val tag = "CM3/${entry.tag}"
        val body = if (entry.throwableStackTrace.isNullOrBlank()) {
            entry.message
        } else {
            "${entry.message}\n${entry.throwableStackTrace}"
        }
        when (entry.level) {
            LogLevel.VERBOSE -> Log.v(tag, body)
            LogLevel.DEBUG -> Log.d(tag, body)
            LogLevel.INFO -> Log.i(tag, body)
            LogLevel.WARN -> Log.w(tag, body)
            LogLevel.ERROR -> Log.e(tag, body)
        }
    }
}
