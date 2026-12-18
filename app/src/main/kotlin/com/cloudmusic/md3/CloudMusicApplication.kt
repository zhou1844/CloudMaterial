package com.cloudmusic.md3

import android.app.Application
import android.util.Log
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.logger.LogLevel
import com.cloudmusic.md3.core.logger.RollingFileLogSink
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@HiltAndroidApp
class CloudMusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initLogging()
        installCrashRecorder()
        CloudLogger.i("app", "CloudMusicMD3 started (v${BuildConfig.VERSION_NAME}, debug=${BuildConfig.DEBUG})")
    }

    private fun initLogging() {
        CloudLogger.globalMinLevel = if (BuildConfig.DEBUG) LogLevel.DEBUG else LogLevel.INFO
        CloudLogger.addSink(AndroidLogcatSink())
        val logDir = getExternalFilesDir("logs") ?: File(filesDir, "logs")
        CloudLogger.addSink(RollingFileLogSink(logDir, filePrefix = "cloudmusic", retainDays = 7))
    }

    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val report = "=== CRASH $ts (thread=${thread.name}) ===\n$sw\n"
                CloudLogger.e("app:crash", report)
                Log.e("CM3/CRASH", report)
                val logDir = getExternalFilesDir("logs") ?: filesDir
                File(logDir, "last_crash.log").writeText(report)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
