package com.cloudmusic.md3.feature.recommend

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.PlaylistDetail
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject

data class RecommendUiState(
    val isLoading: Boolean = true,
    val isLoggedIn: Boolean = false,
    val dailySongs: List<Track> = emptyList(),
    val newSongs: List<Track> = emptyList(),
    val recommendPlaylists: List<PlaylistSummary> = emptyList(),
    val personalizedPlaylists: List<PlaylistSummary> = emptyList(),
    val errorMessage: String? = null
)

@HiltViewModel
class RecommendViewModel @Inject constructor(
    private val ncmClient: NcmClient,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:recommend")
    private val _uiState = MutableStateFlow(RecommendUiState())
    val uiState: StateFlow<RecommendUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val loggedIn = ncmClient.isLoggedIn
            _uiState.update { it.copy(isLoading = true, isLoggedIn = loggedIn, errorMessage = null) }
            try {
                val dailyDeferred = async {
                    if (loggedIn) runCatching { ncmClient.recommend.fetchDailyRecommendSongs() }.getOrDefault(emptyList())
                    else emptyList()
                }
                val recPlDeferred = async {
                    if (loggedIn) runCatching { ncmClient.recommend.fetchRecommendPlaylists() }.getOrDefault(emptyList())
                    else emptyList()
                }
                val pubPlDeferred = async {
                    runCatching { ncmClient.recommend.fetchPersonalizedPlaylists(20) }.getOrDefault(emptyList())
                }
                val newSongsDeferred = async {
                    runCatching { ncmClient.recommend.fetchPersonalizedNewSongs(10) }.getOrDefault(emptyList())
                }

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        dailySongs = dailyDeferred.await(),
                        newSongs = newSongsDeferred.await(),
                        recommendPlaylists = recPlDeferred.await(),
                        personalizedPlaylists = pubPlDeferred.await()
                    )
                }
                log.i("Recommend refreshed: daily=${_uiState.value.dailySongs.size}, newSongs=${_uiState.value.newSongs.size}, pl=${_uiState.value.personalizedPlaylists.size}")
            } catch (t: Throwable) {
                log.e("Recommend refresh failed", t)
                _uiState.update { it.copy(isLoading = false, errorMessage = t.message) }
            }
        }
    }

    fun playDailySong(index: Int) {
        playerController.playTracks(_uiState.value.dailySongs, index)
    }

    fun playNewSong(index: Int) {
        playerController.playTracks(_uiState.value.newSongs, index)
    }
}

enum class PlaylistFilterMode(val label: String) {
    ALL("全部"),
    FREE_ONLY("免费可播"),
    VIP_ONLY("VIP 专属")
}

enum class PlaylistSortMode(val label: String) {
    DEFAULT("默认顺序"),
    BY_NAME("按歌名"),
    BY_ARTIST("按歌手")
}

data class CloudUploadDraft(
    val audioUri: Uri? = null,
    val stagedAudioPath: String? = null,
    val audioFileName: String = "",
    val audioSizeBytes: Long = 0L,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val bitrateKbps: Int = 320
)

data class PlaylistDetailUiState(
    val isLoading: Boolean = true,
    val detail: PlaylistDetail? = null,
    val isCloudDisk: Boolean = false,
    val isOwnerPlaylist: Boolean = false,
    val isUpdatingCover: Boolean = false,
    val cloudUsedBytes: Long = 0L,
    val cloudMaxBytes: Long = 0L,
    val isUploadingCloud: Boolean = false,
    val uploadDraft: CloudUploadDraft = CloudUploadDraft(),
    val searchQuery: String = "",
    val filterMode: PlaylistFilterMode = PlaylistFilterMode.ALL,
    val sortMode: PlaylistSortMode = PlaylistSortMode.DEFAULT,
    val errorMessage: String? = null
) {
    val filteredTracks: List<Track>
        get() {
            var list = detail?.tracks.orEmpty()
            list = when (filterMode) {
                PlaylistFilterMode.ALL -> list
                PlaylistFilterMode.FREE_ONLY -> list.filter { !it.isVipOnly }
                PlaylistFilterMode.VIP_ONLY -> list.filter { it.isVipOnly }
            }
            val q = searchQuery.trim()
            if (q.isNotEmpty()) {
                list = list.filter { track ->
                    track.name.contains(q, ignoreCase = true) ||
                        track.artistText.contains(q, ignoreCase = true) ||
                        track.album.name.contains(q, ignoreCase = true)
                }
            }
            return when (sortMode) {
                PlaylistSortMode.DEFAULT -> list
                PlaylistSortMode.BY_NAME -> list.sortedBy { it.name.lowercase() }
                PlaylistSortMode.BY_ARTIST -> list.sortedBy { it.artistText.lowercase() }
            }
        }
}

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val ncmClient: NcmClient,
    private val prefsRepo: UserPreferencesRepository,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:playlist-detail")
    private val _uiState = MutableStateFlow(PlaylistDetailUiState())
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    fun loadPlaylist(playlistId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isCloudDisk = false, errorMessage = null, searchQuery = "") }
            runCatching {
                val uid = prefsRepo.preferences.first().lastLoggedInUserId
                val detail = ncmClient.song.fetchPlaylistDetail(playlistId)
                detail to (uid != null && detail.summary.creatorId == uid)
            }.onSuccess { (detail, isOwner) ->
                _uiState.update { it.copy(isLoading = false, detail = detail, isOwnerPlaylist = isOwner) }
                log.i("Loaded playlist id=$playlistId tracks=${detail.tracks.size} isOwner=$isOwner")
            }.onFailure { err ->
                log.e("Failed loading playlist id=$playlistId", err)
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "歌单加载失败") }
            }
        }
    }

    /** 更换自建歌单封面（账户级同步） */
    fun updatePlaylistCover(playlistId: Long, imageUri: Uri) {
        if (_uiState.value.isUpdatingCover || playlistId <= 0L) return
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingCover = true) }
            DynamicIslandNotifier.post("正在更换歌单封面", type = DynamicPillType.UPLOAD_START, durationMs = 2800L)
            runCatching {
                val jpegBytes = withContext(Dispatchers.IO) {
                    val rawBmp = appContext.contentResolver.openInputStream(imageUri)?.use {
                        BitmapFactory.decodeStream(it)
                    } ?: throw IllegalStateException("无法读取所选图片")
                    // 居中裁剪为正方形并限制边长不超过 1080px
                    val side = minOf(rawBmp.width, rawBmp.height)
                    val x = (rawBmp.width - side) / 2
                    val y = (rawBmp.height - side) / 2
                    val square = Bitmap.createBitmap(rawBmp, x, y, side, side)
                    val scaled = if (side > 1080) {
                        Bitmap.createScaledBitmap(square, 1080, 1080, true)
                    } else square
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                    if (scaled !== square) scaled.recycle()
                    if (square !== rawBmp) square.recycle()
                    rawBmp.recycle()
                    baos.toByteArray()
                }
                ncmClient.account.updatePlaylistCover(playlistId, jpegBytes)
            }.onSuccess { newUrl ->
                _uiState.update { state ->
                    val updatedDetail = state.detail?.let { d ->
                        if (newUrl.isNotBlank()) d.copy(summary = d.summary.copy(coverUrl = newUrl)) else d
                    }
                    state.copy(isUpdatingCover = false, detail = updatedDetail)
                }
                DynamicIslandNotifier.post("歌单封面已更新", type = DynamicPillType.SUCCESS)
                loadPlaylist(playlistId)
            }.onFailure { err ->
                log.e("Update playlist cover failed", err)
                _uiState.update { it.copy(isUpdatingCover = false) }
                DynamicIslandNotifier.post("更换封面失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 将歌曲移出自建歌单 */
    fun removeTrackFromPlaylist(playlistId: Long, track: Track) {
        if (playlistId <= 0L) return
        viewModelScope.launch {
            runCatching {
                ncmClient.account.removeTrackFromPlaylist(playlistId, track.id)
            }.onSuccess {
                _uiState.update { state ->
                    val updatedDetail = state.detail?.let { d ->
                        val nextTracks = d.tracks.filterNot { it.id == track.id }
                        d.copy(
                            summary = d.summary.copy(trackCount = nextTracks.size),
                            tracks = nextTracks
                        )
                    }
                    state.copy(detail = updatedDetail)
                }
                DynamicIslandNotifier.post("已移出歌单", track.name, DynamicPillType.SUCCESS, durationMs = 2000L)
            }.onFailure { err ->
                log.e("Remove track from playlist failed", err)
                DynamicIslandNotifier.post("移出歌单失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 从音乐网盘删除歌曲 */
    fun deleteCloudTrack(track: Track) {
        viewModelScope.launch {
            runCatching {
                ncmClient.account.deleteCloudTrack(track.id)
            }.onSuccess {
                _uiState.update { state ->
                    val updatedDetail = state.detail?.let { d ->
                        val nextTracks = d.tracks.filterNot { it.id == track.id }
                        d.copy(
                            summary = d.summary.copy(trackCount = nextTracks.size),
                            tracks = nextTracks
                        )
                    }
                    state.copy(detail = updatedDetail)
                }
                DynamicIslandNotifier.post("已从网盘删除", track.name, DynamicPillType.SUCCESS, durationMs = 2200L)
                loadCloudDiskAsPlaylist()
            }.onFailure { err ->
                log.e("Delete cloud track failed", err)
                DynamicIslandNotifier.post("删除网盘歌曲失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    fun loadDailyRecommendAsPlaylist() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, searchQuery = "") }
            runCatching {
                val tracks = ncmClient.recommend.fetchDailyRecommendSongs()
                PlaylistDetail(
                    summary = PlaylistSummary(
                        id = -1L,
                        name = "每日歌曲推荐",
                        coverUrl = tracks.firstOrNull()?.coverUrl.orEmpty(),
                        trackCount = tracks.size,
                        description = "根据你的音乐口味每日生成"
                    ),
                    tracks = tracks
                )
            }.onSuccess { detail ->
                _uiState.update { it.copy(isLoading = false, detail = detail) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "请先登录查看每日推荐") }
            }
        }
    }

    fun loadCloudDiskAsPlaylist() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isCloudDisk = true, errorMessage = null, searchQuery = "") }
            runCatching {
                ncmClient.account.fetchCloudDisk(limit = 500)
            }.onSuccess { cloud ->
                val detail = PlaylistDetail(
                    summary = PlaylistSummary(
                        id = -2L,
                        name = "我的音乐网盘",
                        coverUrl = cloud.tracks.firstOrNull()?.coverUrl.orEmpty(),
                        trackCount = cloud.totalCount,
                        description = "云盘共 ${cloud.totalCount} 首歌曲"
                    ),
                    tracks = cloud.tracks
                )
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isCloudDisk = true,
                        cloudUsedBytes = cloud.usedBytes,
                        cloudMaxBytes = cloud.maxBytes,
                        detail = detail
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "请先登录查看音乐网盘") }
            }
        }
    }

    fun selectUploadAudio(uri: Uri) {
        viewModelScope.launch {
            val draft = withContext(Dispatchers.IO) {
                var displayName = "music.mp3"
                var fileSize = 0L
                appContext.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        fileSize = c.getLong(1).coerceAtLeast(0L)
                    }
                }
                // 立即暂存音频到缓存目录，防止后续切出选择歌词时临时 URI 权限失效
                val ext = displayName.substringAfterLast('.', "mp3").lowercase().ifBlank { "mp3" }
                val stagedFile = File(appContext.cacheDir, "cloud_upload_staging.$ext")
                val stagedOk = runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        stagedFile.outputStream().use { out -> input.copyTo(out) }
                    }
                    stagedFile.exists() && stagedFile.length() > 0L
                }.getOrDefault(false)
                if (stagedOk && fileSize <= 0L) fileSize = stagedFile.length()

                var title = displayName.substringBeforeLast('.')
                var artist = ""
                var album = ""
                var bitrateKbps = 320
                runCatching {
                    val mmr = MediaMetadataRetriever()
                    if (stagedOk) mmr.setDataSource(stagedFile.absolutePath) else mmr.setDataSource(appContext, uri)
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                        ?.takeIf { it.isNotBlank() }?.let { title = it }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        ?.takeIf { it.isNotBlank() }?.let { artist = it }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        ?.takeIf { it.isNotBlank() }?.let { album = it }
                    mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                        ?.toIntOrNull()?.let { br -> if (br > 0) bitrateKbps = (br / 1000).coerceIn(64, 1411) }
                    mmr.release()
                }
                _uiState.value.uploadDraft.copy(
                    audioUri = uri,
                    stagedAudioPath = if (stagedOk) stagedFile.absolutePath else null,
                    audioFileName = displayName,
                    audioSizeBytes = fileSize,
                    title = title,
                    artist = artist,
                    album = album,
                    bitrateKbps = bitrateKbps
                )
            }
            _uiState.update { it.copy(uploadDraft = draft) }
        }
    }

    fun updateUploadDraftMeta(title: String, artist: String, album: String) {
        _uiState.update {
            it.copy(uploadDraft = it.uploadDraft.copy(title = title, artist = artist, album = album))
        }
    }

    fun submitSingleCloudUpload() {
        val draft = _uiState.value.uploadDraft
        val uri = draft.audioUri ?: return
        if (_uiState.value.isUploadingCloud) return

        val songTitle = draft.title.trim().ifBlank { draft.audioFileName.substringBeforeLast('.') }
        viewModelScope.launch {
            _uiState.update { it.copy(isUploadingCloud = true) }
            DynamicIslandNotifier.post(
                title = "开始上传至音乐网盘",
                subtitle = songTitle,
                type = DynamicPillType.UPLOAD_START,
                durationMs = 3000L
            )
            runCatching {
                val stagedFile = draft.stagedAudioPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                val bytes = withContext(Dispatchers.IO) {
                    if (stagedFile != null) {
                        stagedFile.readBytes()
                    } else {
                        appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("无法读取所选音频文件，请重新选择")
                    }
                }
                val result = ncmClient.account.uploadSingleCloudTrack(
                    fileBytes = bytes,
                    fileName = draft.audioFileName,
                    songTitle = songTitle,
                    artist = draft.artist.trim().ifBlank { "未知歌手" },
                    album = draft.album.trim().ifBlank { "未知专辑" },
                    bitrateKbps = draft.bitrateKbps
                )
                runCatching { stagedFile?.delete() }
                result
            }.onSuccess { result ->
                _uiState.update { it.copy(isUploadingCloud = false, uploadDraft = CloudUploadDraft()) }
                val suffix = if (result.fastPassed) " · 极速秒传" else ""
                DynamicIslandNotifier.post(
                    title = "云盘上传成功$suffix",
                    subtitle = songTitle,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 3000L
                )
                loadCloudDiskAsPlaylist()
            }.onFailure { err ->
                log.e("Cloud single upload failed", err)
                _uiState.update { it.copy(isUploadingCloud = false) }
                DynamicIslandNotifier.post(
                    title = "云盘上传失败",
                    subtitle = err.message ?: "请检查网络或音频格式",
                    type = DynamicPillType.ERROR,
                    durationMs = 3600L
                )
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setFilterMode(mode: PlaylistFilterMode) {
        _uiState.update { it.copy(filterMode = mode) }
    }

    fun setSortMode(mode: PlaylistSortMode) {
        _uiState.update { it.copy(sortMode = mode) }
    }

    fun playFilteredTrack(track: Track) {
        val fullList = _uiState.value.detail?.tracks.orEmpty()
        val idx = fullList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playerController.playTracks(fullList, idx)
    }

    fun playAll() {
        val fullList = _uiState.value.detail?.tracks.orEmpty()
        if (fullList.isNotEmpty()) playerController.playTracks(fullList, 0)
    }
}
