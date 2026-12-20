package com.cloudmusic.md3

import android.app.Application
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.cloudmusic.md3.core.audio.DesktopLyricsOverlayManager
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.logger.LogLevel
import com.cloudmusic.md3.core.logger.RollingFileLogSink
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@HiltAndroidApp
class CloudMusicApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var desktopLyricsOverlayManager: DesktopLyricsOverlayManager

    override fun onCreate() {
        super.onCreate()
        initLogging()
        installCrashRecorder()
        desktopLyricsOverlayManager.startObserving()
        CloudLogger.i("app", "CloudMaterial started (v${BuildConfig.VERSION_NAME}, debug=${BuildConfig.DEBUG})")
    }

    /** 全局高并发多线程图片加载器：突破单域名 5 并发限制，独立 IO 拉取 + 多核并发解码 + 256MB 磁盘缓存 */
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val imageDispatcher = Dispatcher().apply {
            maxRequests = 128
            maxRequestsPerHost = 24
        }
        val imageOkHttp = OkHttpClient.Builder()
            .dispatcher(imageDispatcher)
            .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { imageOkHttp }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "cover_disk_cache").toOkioPath())
                    .maxSizeBytes(256L * 1024L * 1024L)
                    .build()
            }
            .fetcherCoroutineContext(Dispatchers.IO)
            .decoderCoroutineContext(Dispatchers.Default)
            .crossfade(false)
            .build()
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
