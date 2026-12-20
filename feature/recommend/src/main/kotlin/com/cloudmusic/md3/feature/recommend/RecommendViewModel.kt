package com.cloudmusic.md3.feature.recommend

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.ListenTogetherManager
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.dao.AccountDao
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.download.MediaDownloadManager
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.PlaylistDetail
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val isSubscribing: Boolean = false,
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
    private val accountDao: AccountDao,
    private val prefsRepo: UserPreferencesRepository,
    private val downloadManager: MediaDownloadManager,
    private val listenTogetherManager: ListenTogetherManager,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:playlist-detail")
    private val _uiState = MutableStateFlow(PlaylistDetailUiState())
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    val isInTogetherRoom: StateFlow<Boolean> = listenTogetherManager.room
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** 将歌曲点歌加入当前「一起听」共同歌单 */
    fun addTrackToListenTogether(track: Track) {
        if (listenTogetherManager.addTrackToSharedQueue(track)) {
            DynamicIslandNotifier.post("已添加到一起听歌单", track.name, DynamicPillType.SUCCESS, durationMs = 2200L)
        } else {
            DynamicIslandNotifier.post("当前未开启一起听", type = DynamicPillType.ERROR)
        }
    }

    /** 当前用户自建歌单列表（供复制/移动到歌单使用） */
    @OptIn(ExperimentalCoroutinesApi::class)
    val userCreatedPlaylists: StateFlow<List<PlaylistSummary>> = accountDao.observeLatestProfile()
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList())
            else accountDao.observePlaylists(user.userId).map { list ->
                list.map { it.toDomain() }.filter { !it.isSubscribed }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun loadPlaylist(playlistId: Long) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, isCloudDisk = false, errorMessage = null, searchQuery = "") }
            runCatching {
                val uid = prefsRepo.preferences.first().lastLoggedInUserId
                val detail = ncmClient.song.fetchPlaylistDetail(playlistId)
                val isOwner = uid != null && detail.summary.creatorId == uid
                val localSubscribed = if (uid != null && !isOwner) {
                    accountDao.observePlaylists(uid).first().any { it.playlistId == playlistId }
                } else false
                val mergedDetail = if (localSubscribed && !detail.summary.isSubscribed) {
                    detail.copy(summary = detail.summary.copy(isSubscribed = true))
                } else detail
                mergedDetail to isOwner
            }.onSuccess { (detail, isOwner) ->
                _uiState.update { it.copy(isLoading = false, detail = detail, isOwnerPlaylist = isOwner) }
                log.i("Loaded playlist id=$playlistId tracks=${detail.tracks.size} isOwner=$isOwner")
            }.onFailure { err ->
                log.e("Failed loading playlist id=$playlistId", err)
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "歌单加载失败") }
            }
        }
    }

    /** 收藏或取消收藏他人歌单，并同步更新本地账户歌单列表 */
    fun toggleSubscribePlaylist() {
        val state = _uiState.value
        val detail = state.detail ?: return
        val pid = detail.summary.id
        if (pid <= 0L || state.isOwnerPlaylist || state.isCloudDisk || state.isSubscribing) return
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后可收藏歌单", DynamicPillType.ERROR)
            return
        }
        val targetSubscribe = !detail.summary.isSubscribed
        viewModelScope.launch {
            _uiState.update { it.copy(isSubscribing = true) }
            runCatching {
                ncmClient.account.subscribePlaylist(pid, targetSubscribe)
                val uid = prefsRepo.preferences.first().lastLoggedInUserId
                if (uid != null) {
                    if (!targetSubscribe) {
                        accountDao.deletePlaylistById(pid)
                    } else {
                        val pls = runCatching { ncmClient.account.fetchUserPlaylists(uid) }.getOrNull()
                        if (pls != null) {
                            accountDao.replacePlaylists(
                                uid,
                                pls.mapIndexed { idx, summary ->
                                    com.cloudmusic.md3.core.database.entity.UserPlaylistEntity.fromDomain(uid, summary, idx)
                                }
                            )
                        }
                    }
                }
            }.onSuccess {
                _uiState.update { cur ->
                    cur.copy(
                        isSubscribing = false,
                        detail = cur.detail?.let { d ->
                            d.copy(summary = d.summary.copy(isSubscribed = targetSubscribe))
                        }
                    )
                }
                DynamicIslandNotifier.post(
                    title = if (targetSubscribe) "已收藏歌单" else "已取消收藏",
                    subtitle = detail.summary.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2000L
                )
            }.onFailure { err ->
                log.e("Toggle subscribe playlist failed", err)
                _uiState.update { it.copy(isSubscribing = false) }
                DynamicIslandNotifier.post(
                    title = if (targetSubscribe) "收藏歌单失败" else "取消收藏失败",
                    subtitle = err.message ?: "请稍后重试",
                    type = DynamicPillType.ERROR
                )
            }
        }
    }

    /** 保存当前歌单高清封面至系统相册 */
    fun savePlaylistCover() {
        val summary = _uiState.value.detail?.summary ?: return
        val url = summary.coverUrl.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            DynamicIslandNotifier.post("开始保存歌单封面", summary.name, DynamicPillType.DOWNLOAD_START, durationMs = 1800L)
            downloadManager.downloadImageToGallery(
                imageUrl = url,
                fileNamePrefix = "${summary.name}_playlist_cover",
                notifyTitle = "歌单封面已保存至相册"
            ).onSuccess {
                DynamicIslandNotifier.post("歌单封面已保存至相册", summary.name, DynamicPillType.SUCCESS)
            }.onFailure { err ->
                DynamicIslandNotifier.post("保存歌单封面失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 更换自建歌单封面（接收裁剪后的正方形 JPEG，账户级同步） */
    fun updatePlaylistCoverBytes(playlistId: Long, jpegBytes: ByteArray) {
        if (_uiState.value.isUpdatingCover || playlistId <= 0L) return
        viewModelScope.launch {
            _uiState.update { it.copy(isUpdatingCover = true) }
            DynamicIslandNotifier.post("正在上传歌单封面", type = DynamicPillType.UPLOAD_START, durationMs = 2800L)
            runCatching {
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
        batchDeleteCloudTracks(setOf(track.id), singleName = track.name)
    }

    /** 批量从音乐网盘删除歌曲 */
    fun batchDeleteCloudTracks(trackIds: Set<Long>, singleName: String? = null) {
        if (trackIds.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                ncmClient.account.deleteCloudTracks(trackIds.toList())
            }.onSuccess {
                _uiState.update { state ->
                    val updatedDetail = state.detail?.let { d ->
                        val nextTracks = d.tracks.filterNot { it.id in trackIds }
                        d.copy(
                            summary = d.summary.copy(trackCount = nextTracks.size),
                            tracks = nextTracks
                        )
                    }
                    state.copy(detail = updatedDetail)
                }
                val title = if (singleName != null) "已从网盘删除" else "已从网盘删除 ${trackIds.size} 首歌曲"
                DynamicIslandNotifier.post(title, singleName, DynamicPillType.SUCCESS, durationMs = 2200L)
                loadCloudDiskAsPlaylist()
            }.onFailure { err ->
                log.e("Delete cloud tracks failed", err)
                DynamicIslandNotifier.post("删除网盘歌曲失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 批量移出自建歌单 */
    fun batchRemoveTracksFromPlaylist(playlistId: Long, trackIds: Set<Long>) {
        if (playlistId <= 0L || trackIds.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                ncmClient.account.removeTracksFromPlaylist(playlistId, trackIds.toList())
            }.onSuccess {
                _uiState.update { state ->
                    val updatedDetail = state.detail?.let { d ->
                        val nextTracks = d.tracks.filterNot { it.id in trackIds }
                        d.copy(
                            summary = d.summary.copy(trackCount = nextTracks.size),
                            tracks = nextTracks
                        )
                    }
                    state.copy(detail = updatedDetail)
                }
                DynamicIslandNotifier.post("已移出 ${trackIds.size} 首歌曲", type = DynamicPillType.SUCCESS, durationMs = 2200L)
            }.onFailure { err ->
                log.e("Batch remove tracks failed", err)
                DynamicIslandNotifier.post("批量移出失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 批量复制歌曲到指定歌单 */
    fun batchCopyTracksToPlaylist(targetPlaylist: PlaylistSummary, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", type = DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch {
            runCatching {
                ncmClient.account.addTracksToPlaylist(targetPlaylist.id, tracks.map { it.id })
            }.onSuccess {
                val msg = if (tracks.size == 1) tracks.first().name else "共 ${tracks.size} 首歌曲"
                DynamicIslandNotifier.post("已添加到《${targetPlaylist.name}》", msg, DynamicPillType.SUCCESS, durationMs = 2400L)
            }.onFailure { err ->
                log.e("Copy tracks to playlist failed", err)
                DynamicIslandNotifier.post("添加到歌单失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 批量移动歌曲到目标歌单（添加到目标 + 从当前自建歌单移除） */
    fun batchMoveTracksToPlaylist(sourcePlaylistId: Long, targetPlaylist: PlaylistSummary, tracks: List<Track>) {
        if (sourcePlaylistId <= 0L || tracks.isEmpty() || sourcePlaylistId == targetPlaylist.id) return
        viewModelScope.launch {
            runCatching {
                val ids = tracks.map { it.id }
                ncmClient.account.addTracksToPlaylist(targetPlaylist.id, ids)
                ncmClient.account.removeTracksFromPlaylist(sourcePlaylistId, ids)
                ids.toSet()
            }.onSuccess { movedIds ->
                _uiState.update { state ->
                    val updatedDetail = state.detail?.let { d ->
                        val nextTracks = d.tracks.filterNot { it.id in movedIds }
                        d.copy(
                            summary = d.summary.copy(trackCount = nextTracks.size),
                            tracks = nextTracks
                        )
                    }
                    state.copy(detail = updatedDetail)
                }
                DynamicIslandNotifier.post(
                    "已移动 ${movedIds.size} 首至《${targetPlaylist.name}》",
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2400L
                )
            }.onFailure { err ->
                log.e("Move tracks failed", err)
                DynamicIslandNotifier.post("移动歌曲失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 单首下载歌曲（含离线歌词） */
    fun downloadSingleTrack(track: Track) {
        viewModelScope.launch {
            val prefs = prefsRepo.preferences.first()
            val quality = prefs.downloadQuality
            DynamicIslandNotifier.post("开始下载 (${quality.shortBadge})", track.name, DynamicPillType.DOWNLOAD_START, durationMs = 2000L)
            downloadManager.downloadTrack(
                track = track,
                quality = quality,
                includeLyrics = prefs.autoDownloadLyrics,
                customTreeUri = prefs.downloadTreeUri
            ).onSuccess {
                val lyricTip = if (prefs.autoDownloadLyrics) " · 含离线歌词" else ""
                DynamicIslandNotifier.post("下载完成$lyricTip", track.name, DynamicPillType.SUCCESS)
            }.onFailure { err ->
                DynamicIslandNotifier.post("下载失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 保存单首歌曲高清封面至相册 */
    fun downloadTrackCover(track: Track) {
        viewModelScope.launch {
            DynamicIslandNotifier.post("正在保存高清封面", track.name, DynamicPillType.DOWNLOAD_START, durationMs = 1800L)
            downloadManager.downloadCoverImage(track)
                .onSuccess { DynamicIslandNotifier.post("高清封面已保存至相册", track.name, DynamicPillType.SUCCESS) }
                .onFailure { err -> DynamicIslandNotifier.post("封面保存失败", err.message ?: "请重试", DynamicPillType.ERROR) }
        }
    }

    /** 顺序批量下载选中歌曲 */
    fun batchDownloadTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val prefs = prefsRepo.preferences.first()
            val quality = prefs.downloadQuality
            DynamicIslandNotifier.post(
                "开始批量下载 ${tracks.size} 首 (${quality.shortBadge})",
                tracks.first().name,
                DynamicPillType.DOWNLOAD_START,
                durationMs = 2400L
            )
            var okCount = 0
            for (track in tracks) {
                val res = downloadManager.downloadTrack(
                    track = track,
                    quality = quality,
                    includeLyrics = prefs.autoDownloadLyrics,
                    customTreeUri = prefs.downloadTreeUri
                )
                if (res.isSuccess) okCount++
            }
            DynamicIslandNotifier.post(
                "批量下载完成",
                "成功 $okCount / ${tracks.size} 首",
                if (okCount > 0) DynamicPillType.SUCCESS else DynamicPillType.ERROR,
                durationMs = 2800L
            )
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

    /** 设置当前自建歌单为公开或隐私歌单 */
    fun updatePlaylistPrivacy(isPrivate: Boolean) {
        val pid = _uiState.value.detail?.summary?.id ?: 0L
        if (pid <= 0L || !_uiState.value.isOwnerPlaylist) return
        val privacyCode = if (isPrivate) 10 else 0
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.account.updatePlaylistPrivacy(pid, isPrivate)
                accountDao.updatePlaylistPrivacy(pid, privacyCode)
            }.onSuccess {
                _uiState.update { state ->
                    val updated = state.detail?.let { d ->
                        d.copy(summary = d.summary.copy(privacy = privacyCode))
                    }
                    state.copy(detail = updated)
                }
                DynamicIslandNotifier.post(
                    title = if (isPrivate) "已设为私密歌单" else "已设为公开歌单",
                    subtitle = _uiState.value.detail?.summary?.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2400L
                )
            }.onFailure { err ->
                log.w("Update playlist privacy failed: ${err.message}")
                DynamicIslandNotifier.post(
                    title = "设置歌单权限失败",
                    subtitle = err.message ?: "网易云可能限制该歌单更改权限",
                    type = DynamicPillType.ERROR,
                    durationMs = 3000L
                )
            }
        }
    }

    /** 删除自建歌单或取消收藏他人歌单 */
    fun deleteCurrentPlaylist(onDeleted: () -> Unit) {
        val summary = _uiState.value.detail?.summary ?: return
        if (summary.id <= 0L || summary.isLikedPlaylist) return
        val isOwner = _uiState.value.isOwnerPlaylist
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    if (isOwner) {
                        ncmClient.account.deletePlaylist(summary.id)
                    } else {
                        ncmClient.account.unsubscribePlaylist(summary.id)
                    }
                    accountDao.deletePlaylistById(summary.id)
                }
            }.onSuccess {
                DynamicIslandNotifier.post(
                    title = if (isOwner) "已删除歌单" else "已取消收藏歌单",
                    subtitle = summary.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2200L
                )
                onDeleted()
            }.onFailure { err ->
                log.e("Delete playlist failed", err)
                DynamicIslandNotifier.post(
                    title = if (isOwner) "删除歌单失败" else "取消收藏失败",
                    subtitle = err.message ?: "请稍后重试",
                    type = DynamicPillType.ERROR,
                    durationMs = 2800L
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
        val playable = _uiState.value.detail?.tracks.orEmpty().filter { it.isAvailable }
        if (playable.isNotEmpty()) {
            playerController.playTracks(playable, 0)
        } else {
            DynamicIslandNotifier.post("当前歌单暂无可播放曲目", type = DynamicPillType.ERROR, durationMs = 2000L)
        }
    }
}
