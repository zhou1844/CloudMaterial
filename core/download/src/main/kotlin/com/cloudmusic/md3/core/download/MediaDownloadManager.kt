package com.cloudmusic.md3.core.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.cloudmusic.md3.core.database.dao.DownloadDao
import com.cloudmusic.md3.core.database.entity.DownloadRecordEntity
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class DownloadStatus {
    DOWNLOADING,
    COMPLETED,
    FAILED
}

data class DownloadProgress(
    val trackId: Long,
    val progress: Float,
    val status: DownloadStatus,
    val message: String? = null
)

/** 分区存储下载管理器：处理音频、离线歌词与高清封面保存 */
@Singleton
class MediaDownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val ncmClient: NcmClient,
    private val downloadDao: DownloadDao
) {
    private val log = CloudLogger.tagged("core:download")
    private val json = Json { ignoreUnknownKeys = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _activeDownloads = MutableStateFlow<Map<Long, DownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<Long, DownloadProgress>> = _activeDownloads.asStateFlow()

    val downloadedRecords = downloadDao.observeDownloads()

    private val notificationManager: NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    init {
        ensureNotificationChannel()
    }

    private fun ensureNotificationChannel() {
        runCatching {
            val channel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                "歌曲与封面下载",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "显示歌曲与高清封面的下载进度与完成状态"
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun notifyDownload(
        notificationId: Int,
        title: String,
        content: String,
        ongoing: Boolean = false,
        progressPct: Int? = null
    ) {
        runCatching {
            val builder = Notification.Builder(context, CHANNEL_DOWNLOADS)
                .setSmallIcon(android.R.drawable.stat_sys_download_done.takeIf { !ongoing } ?: android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(content)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setOnlyAlertOnce(true)
            if (progressPct != null) {
                builder.setProgress(100, progressPct.coerceIn(0, 100), progressPct < 0)
            }
            notificationManager?.notify(notificationId, builder.build())
        }
    }

    suspend fun downloadTrack(
        track: Track,
        quality: AudioQuality,
        includeLyrics: Boolean = true,
        customTreeUri: String? = null
    ): Result<String> =
        withContext(Dispatchers.IO) {
            val notifId = (track.id.hashCode() and 0x7FFFFFFF) + 20_000
            runCatching {
                updateProgress(track.id, 0f, DownloadStatus.DOWNLOADING, "正在解析音源...")
                notifyDownload(
                    notificationId = notifId,
                    title = "正在下载《${track.name}》",
                    content = "音质：${quality.shortBadge} · 正在解析音源...",
                    ongoing = true,
                    progressPct = -1
                )
                val playbackUrl = ncmClient.song.fetchPlaybackUrl(track.id, quality)
                val ext = playbackUrl.format.ifBlank { "mp3" }.lowercase()
                val mime = when (ext) {
                    "flac" -> "audio/flac"
                    "m4a", "aac" -> "audio/mp4"
                    "wav" -> "audio/wav"
                    else -> "audio/mpeg"
                }
                val safeFileName = sanitizeFileName("${track.artistText} - ${track.name}") + ".$ext"

                val resolver = context.contentResolver
                val usingCustomTree = !customTreeUri.isNullOrBlank()
                val targetUri: Uri = if (usingCustomTree) {
                    val tree = Uri.parse(customTreeUri)
                    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(
                        tree,
                        DocumentsContract.getTreeDocumentId(tree)
                    )
                    DocumentsContract.createDocument(resolver, parentDocUri, mime, safeFileName)
                        ?: error("无法在自定义下载目录创建文件，请在设置中重新授权目录")
                } else {
                    val values = ContentValues().apply {
                        put(MediaStore.Audio.Media.DISPLAY_NAME, safeFileName)
                        put(MediaStore.Audio.Media.MIME_TYPE, mime)
                        put(MediaStore.Audio.Media.TITLE, track.name)
                        put(MediaStore.Audio.Media.ARTIST, track.artistText)
                        put(MediaStore.Audio.Media.ALBUM, track.album.name)
                        put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/CloudMusicMD3")
                        put(MediaStore.Audio.Media.IS_PENDING, 1)
                    }
                    resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("无法创建系统音乐目录文件")
                }

                val request = Request.Builder().url(playbackUrl.url).build()
                var totalWritten = 0L
                var lastNotifPct = -10
                var lastNotifTimeMs = 0L

                try {
                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) error("音频下载失败 (HTTP ${response.code})")
                        val body = response.body ?: error("音频响应体为空")
                        val contentLength = body.contentLength().takeIf { it > 0L } ?: playbackUrl.sizeBytes

                        resolver.openOutputStream(targetUri)?.use { out ->
                            body.byteStream().use { input ->
                                val buf = ByteArray(16 * 1024)
                                var read: Int
                                while (input.read(buf).also { read = it } != -1) {
                                    out.write(buf, 0, read)
                                    totalWritten += read
                                    if (contentLength > 0L) {
                                        val pct = (totalWritten.toFloat() / contentLength).coerceIn(0f, 0.99f)
                                        updateProgress(track.id, pct, DownloadStatus.DOWNLOADING)
                                        val intPct = (pct * 100).toInt()
                                        val now = System.currentTimeMillis()
                                        if (intPct - lastNotifPct >= 6 && now - lastNotifTimeMs >= 450L) {
                                            lastNotifPct = intPct
                                            lastNotifTimeMs = now
                                            notifyDownload(
                                                notificationId = notifId,
                                                title = "正在下载《${track.name}》",
                                                content = "已完成 $intPct% · ${playbackUrl.actualQuality.shortBadge}",
                                                ongoing = true,
                                                progressPct = intPct
                                            )
                                        }
                                    }
                                }
                            }
                        } ?: error("无法打开输出流")
                    }

                    if (!usingCustomTree) {
                        val finalizeValues = ContentValues().apply {
                            put(MediaStore.Audio.Media.IS_PENDING, 0)
                        }
                        resolver.update(targetUri, finalizeValues, null, null)
                    }
                } catch (t: Throwable) {
                    runCatching {
                        if (usingCustomTree) DocumentsContract.deleteDocument(resolver, targetUri)
                        else resolver.delete(targetUri, null, null)
                    }
                    throw t
                }

                val lyricsJson = if (includeLyrics) {
                    runCatching {
                        val doc = ncmClient.song.fetchLyrics(track.id)
                        json.encodeToString(doc)
                    }.getOrNull()
                } else null
                val artistsJson = runCatching { json.encodeToString(track.artists) }.getOrNull()

                downloadDao.upsert(
                    DownloadRecordEntity(
                        trackId = track.id,
                        title = track.name,
                        artistText = track.artistText,
                        albumName = track.album.name,
                        coverUrl = track.coverUrl,
                        qualityLevel = playbackUrl.actualQuality.apiLevel,
                        format = ext,
                        localUri = targetUri.toString(),
                        sizeBytes = totalWritten,
                        downloadedAtMs = System.currentTimeMillis(),
                        lyricsJson = lyricsJson,
                        artistsJson = artistsJson
                    )
                )

                updateProgress(track.id, 1f, DownloadStatus.COMPLETED, "已保存至 Music/CloudMusicMD3")
                val lyricTip = if (includeLyrics && !lyricsJson.isNullOrBlank()) "（含离线歌词）" else ""
                notifyDownload(
                    notificationId = notifId,
                    title = "下载完成$lyricTip",
                    content = safeFileName,
                    ongoing = false,
                    progressPct = null
                )
                log.i("Downloaded track=${track.id} ($safeFileName, ${totalWritten / 1024}KB)")
                safeFileName
            }.onFailure { err ->
                log.e("Track download failed track=${track.id}: ${err.message}", err)
                updateProgress(track.id, 0f, DownloadStatus.FAILED, err.message ?: "下载失败")
                notifyDownload(
                    notificationId = notifId,
                    title = "下载失败：《${track.name}》",
                    content = err.message ?: "网络或存储写入异常",
                    ongoing = false,
                    progressPct = null
                )
            }
        }

    /** 下载原图封面至系统相册 */
    suspend fun downloadCoverImage(track: Track): Result<String> {
        val coverUrl = track.coverUrl ?: return Result.failure(IllegalStateException("该歌曲没有可用的封面地址"))
        return downloadImageToGallery(
            imageUrl = coverUrl,
            fileNamePrefix = "${track.name}_${track.artistText}_cover",
            notifyTitle = "高清封面已保存至相册"
        )
    }

    /** 通用下载网络原图至系统相册 Pictures/CloudMaterial */
    suspend fun downloadImageToGallery(
        imageUrl: String,
        fileNamePrefix: String,
        notifyTitle: String = "图片已保存至相册"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = imageUrl.replaceFirst("http://", "https://").substringBefore('?')
            if (cleanUrl.isBlank()) error("图片地址为空")
            val fileName = sanitizeFileName(fileNamePrefix) + ".jpg"
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CloudMaterial")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("无法创建相册图片文件")

            try {
                val request = Request.Builder().url(cleanUrl).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("图片下载失败 (HTTP ${response.code})")
                    val body = response.body ?: error("图片内容为空")
                    resolver.openOutputStream(uri)?.use { out ->
                        body.byteStream().copyTo(out)
                    } ?: error("无法写入图片文件")
                }
                resolver.update(
                    uri,
                    ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                    null,
                    null
                )
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            log.i("Saved image to gallery: $fileName")
            notifyDownload(
                notificationId = (fileName.hashCode() and 0x7FFFFFFF) + 40_000,
                title = notifyTitle,
                content = fileName,
                ongoing = false
            )
            fileName
        }.onFailure { err ->
            log.e("Image download failed ($fileNamePrefix): ${err.message}", err)
        }
    }

    suspend fun deleteDownload(trackId: Long) = withContext(Dispatchers.IO) {
        val rec = downloadDao.getByTrackId(trackId)
        if (rec != null) {
            runCatching { context.contentResolver.delete(android.net.Uri.parse(rec.localUri), null, null) }
            downloadDao.delete(trackId)
            log.i("Deleted local download trackId=$trackId")
        }
    }

    private fun updateProgress(trackId: Long, progress: Float, status: DownloadStatus, message: String? = null) {
        _activeDownloads.update { current ->
            current + (trackId to DownloadProgress(trackId, progress, status, message))
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(80)

    companion object {
        private const val CHANNEL_DOWNLOADS = "cloudmusic_downloads"
    }
}
