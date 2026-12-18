package com.cloudmusic.md3.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.dao.AccountDao
import com.cloudmusic.md3.core.database.entity.LikedTrackIdEntity
import com.cloudmusic.md3.core.datastore.UserPreferences
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.download.DownloadProgress
import com.cloudmusic.md3.core.download.MediaDownloadManager
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.AudioEffectConfig
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.CommentItem
import com.cloudmusic.md3.core.model.CommentSortType
import com.cloudmusic.md3.core.model.EqPreset
import com.cloudmusic.md3.core.model.ListenTogetherRoom
import com.cloudmusic.md3.core.model.LyricDocument
import com.cloudmusic.md3.core.model.PlayerState
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CommentSheetState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val sortType: CommentSortType = CommentSortType.HOT,
    val totalCount: Int = 0,
    val pageNo: Int = 1,
    val cursor: String? = null,
    val hasMore: Boolean = true,
    val comments: List<CommentItem> = emptyList(),
    val replyTarget: CommentItem? = null,
    val isPosting: Boolean = false,
    val errorMessage: String? = null
)

data class FloorRepliesState(
    val parentComment: CommentItem? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val totalCount: Int = 0,
    val hasMore: Boolean = false,
    val nextTime: Long = -1L,
    val replies: List<CommentItem> = emptyList()
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    val playerController: PlayerController,
    private val ncmClient: NcmClient,
    private val accountDao: AccountDao,
    private val prefsRepo: UserPreferencesRepository,
    private val downloadManager: MediaDownloadManager
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:player")

    val playerState: StateFlow<PlayerState> = playerController.playerState
    val lyrics: StateFlow<LyricDocument?> = playerController.lyrics
    val audioEffectConfig: StateFlow<AudioEffectConfig> = playerController.audioEffectConfig
    val activeDownloads: StateFlow<Map<Long, DownloadProgress>> = downloadManager.activeDownloads

    val customEqPresets: StateFlow<List<EqPreset>> = playerController.customEqPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    fun toggleRomanizedLyrics() {
        val next = !preferences.value.showRomanizedLyrics
        viewModelScope.launch { prefsRepo.setShowRomanizedLyrics(next) }
    }

    fun toggleTranslatedLyrics() {
        val next = !preferences.value.showTranslatedLyrics
        viewModelScope.launch { prefsRepo.setShowTranslatedLyrics(next) }
    }

    private val currentProfile = accountDao.observeLatestProfile()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val likedTrackIds: StateFlow<Set<Long>> = currentProfile.flatMapLatest { user ->
        if (user == null) flowOf(emptySet())
        else accountDao.observeLikedTrackIds(user.userId).map { it.toSet() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** 用户自建歌单列表（长按红心收藏至歌单使用） */
    @OptIn(ExperimentalCoroutinesApi::class)
    val userCreatedPlaylists: StateFlow<List<PlaylistSummary>> = currentProfile.flatMapLatest { user ->
        if (user == null) flowOf(emptyList())
        else accountDao.observePlaylists(user.userId).map { entities ->
            entities.map { it.toDomain() }.filter { !it.isSubscribed }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _commentState = MutableStateFlow(CommentSheetState())
    val commentState: StateFlow<CommentSheetState> = _commentState.asStateFlow()

    private val _floorState = MutableStateFlow(FloorRepliesState())
    val floorState: StateFlow<FloorRepliesState> = _floorState.asStateFlow()

    private val _artistAvatars = MutableStateFlow<Map<Long, String>>(emptyMap())
    val artistAvatars: StateFlow<Map<Long, String>> = _artistAvatars.asStateFlow()

    // 网易云官方「一起听」房间状态与同步协程
    private val _togetherRoom = MutableStateFlow<ListenTogetherRoom?>(null)
    val togetherRoom: StateFlow<ListenTogetherRoom?> = _togetherRoom.asStateFlow()

    private val _isTogetherBusy = MutableStateFlow(false)
    val isTogetherBusy: StateFlow<Boolean> = _isTogetherBusy.asStateFlow()

    private var togetherSyncJob: Job? = null
    private var togetherClientSeq: Long = 1L

    init {
        // 启动时检测账号是否已处于官方一起听房间
        if (ncmClient.isLoggedIn) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { ncmClient.listenTogether.fetchStatus() }
                    .getOrNull()
                    ?.let { existing ->
                        _togetherRoom.value = existing
                        startTogetherSyncLoop(existing.roomId)
                    }
            }
        }
    }

    /** 创建网易云官方一起听房间 */
    fun createListenTogetherRoom() {
        val track = playerState.value.currentTrack ?: return
        val user = currentProfile.value
        if (user == null || !ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可开启一起听", DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch {
            _isTogetherBusy.value = true
            runCatching {
                val room = ncmClient.listenTogether.createRoom(track.id, user.userId)
                val queueIds = playerState.value.queue.map { it.id }.ifEmpty { listOf(track.id) }
                runCatching {
                    ncmClient.listenTogether.syncPlaylist(room.roomId, queueIds, track.id, togetherClientSeq++)
                }
                room
            }.onSuccess { room ->
                _togetherRoom.value = room
                _isTogetherBusy.value = false
                startTogetherSyncLoop(room.roomId)
                DynamicIslandNotifier.post("已创建一起听房间", "分享链接给好友即可同听", DynamicPillType.SUCCESS)
            }.onFailure { err ->
                _isTogetherBusy.value = false
                log.e("Create ListenTogether room failed", err)
                DynamicIslandNotifier.post("创建一起听失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 通过房间号或网易云官方邀请链接加入一起听房间 */
    fun joinListenTogetherRoom(rawInput: String) {
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可加入一起听", DynamicPillType.ERROR)
            return
        }
        val trimmed = rawInput.trim()
        val extractedRoomId = Regex("""roomId=([A-Za-z0-9_-]+)""").find(trimmed)?.groupValues?.get(1)
            ?: trimmed.takeIf { it.matches(Regex("""[A-Za-z0-9_-]{6,64}""")) }
        if (extractedRoomId.isNullOrBlank()) {
            DynamicIslandNotifier.post("房间号格式无效", "请粘贴网易云一起听链接或房间号", DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch {
            _isTogetherBusy.value = true
            runCatching {
                val joinable = ncmClient.listenTogether.checkRoom(extractedRoomId)
                if (!joinable) error("该房间已关闭或不可加入")
                val statusRoom = ncmClient.listenTogether.fetchStatus()
                    ?: ListenTogetherRoom(
                        roomId = extractedRoomId,
                        songId = playerState.value.currentTrack?.id ?: 0L,
                        status = "CONNECTED"
                    )
                statusRoom
            }.onSuccess { room ->
                _togetherRoom.value = room
                _isTogetherBusy.value = false
                startTogetherSyncLoop(room.roomId)
                DynamicIslandNotifier.post("已加入一起听房间", "正在与对方同步播放进度", DynamicPillType.SUCCESS)
            }.onFailure { err ->
                _isTogetherBusy.value = false
                DynamicIslandNotifier.post("加入房间失败", err.message ?: "请检查链接是否有效", DynamicPillType.ERROR)
            }
        }
    }

    /** 结束/退出一起听房间 */
    fun endListenTogetherRoom() {
        val room = _togetherRoom.value ?: return
        togetherSyncJob?.cancel()
        togetherSyncJob = null
        _togetherRoom.value = null
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { ncmClient.listenTogether.endRoom(room.roomId) }
        }
        DynamicIslandNotifier.post("已结束一起听", type = DynamicPillType.SUCCESS, durationMs = 2000L)
    }

    /** 本地播控变化时上报给一起听房间 */
    fun reportTogetherCommand(commandType: String) {
        val room = _togetherRoom.value ?: return
        val st = playerState.value
        val track = st.currentTrack ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.listenTogether.reportPlayCommand(
                    roomId = room.roomId,
                    commandType = commandType,
                    trackId = track.id,
                    progressMs = st.positionMs,
                    isPlaying = st.isPlaying,
                    clientSeq = togetherClientSeq++
                )
            }
        }
    }

    private fun startTogetherSyncLoop(roomId: String) {
        togetherSyncJob?.cancel()
        togetherSyncJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive && _togetherRoom.value?.roomId == roomId) {
                runCatching {
                    val st = playerState.value
                    val activeTrack = st.currentTrack
                    if (activeTrack != null) {
                        ncmClient.listenTogether.sendHeartbeat(
                            roomId = roomId,
                            songId = activeTrack.id,
                            isPlaying = st.isPlaying,
                            progressMs = st.positionMs
                        )
                    }
                    // 刷新双人成员状态
                    val latestRoom = ncmClient.listenTogether.fetchStatus()
                    if (latestRoom != null && latestRoom.roomId == roomId) {
                        _togetherRoom.value = latestRoom
                    }
                    // 拉取并同步对方播放状态与进度
                    val playInfo = ncmClient.listenTogether.fetchPlayInfo(roomId)
                    if (playInfo != null && playInfo.songId > 0L) {
                        if (playInfo.songId != st.currentTrack?.id) {
                            val tracks = ncmClient.song.fetchTrackDetailsBatched(listOf(playInfo.songId))
                            tracks.firstOrNull()?.let { remoteTrack ->
                                playerController.playTrack(remoteTrack)
                            }
                        } else {
                            if (playInfo.isPlaying != st.isPlaying) {
                                playerController.togglePlayPause()
                            }
                            if (kotlin.math.abs(playInfo.progressMs - st.positionMs) > 3500L) {
                                playerController.seekTo(playInfo.progressMs)
                            }
                        }
                    }
                }
                delay(3_000L)
            }
        }
    }

    override fun onCleared() {
        togetherSyncJob?.cancel()
        super.onCleared()
    }

    fun resolveArtistAvatars(artists: List<com.cloudmusic.md3.core.model.ArtistRef>) {
        val missing = artists.filter {
            it.id > 0L && it.avatarUrl.isNullOrBlank() && !_artistAvatars.value.containsKey(it.id)
        }
        if (missing.isEmpty()) return
        missing.forEach { artist ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { ncmClient.account.fetchArtistDetail(artist.id) }
                    .onSuccess { detail ->
                        if (detail.avatarUrl.isNotBlank()) {
                            _artistAvatars.update { it + (artist.id to detail.avatarUrl) }
                        }
                    }
            }
        }
    }

    fun toggleAccountLike() {
        val track = playerState.value.currentTrack ?: return
        val user = currentProfile.value
        if (user == null || !ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可同步喜欢的音乐", DynamicPillType.ERROR)
            return
        }
        val currentlyLiked = likedTrackIds.value.contains(track.id) || track.isLiked
        val targetLike = !currentlyLiked
        playerController.updateTrackLikedLocally(track.id, targetLike)

        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.account.setTrackLiked(track.id, targetLike)
                if (targetLike) {
                    accountDao.insertLikedTrackIds(listOf(LikedTrackIdEntity(user.userId, track.id)))
                } else {
                    accountDao.removeLikedTrackId(user.userId, track.id)
                }
            }.onSuccess {
                DynamicIslandNotifier.post(
                    title = if (targetLike) "已添加到我喜欢的音乐" else "已取消喜欢",
                    subtitle = track.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2000L
                )
            }.onFailure { err ->
                playerController.updateTrackLikedLocally(track.id, currentlyLiked)
                DynamicIslandNotifier.post("同步喜欢失败", err.message, DynamicPillType.ERROR)
                log.e("Account like failed", err)
            }
        }
    }

    /** 将当前播放歌曲添加到指定自建歌单 */
    fun addCurrentTrackToPlaylist(playlist: PlaylistSummary) {
        val track = playerState.value.currentTrack ?: return
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后可收藏歌曲到歌单", DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.account.addTrackToPlaylist(playlist.id, track.id)
            }.onSuccess {
                DynamicIslandNotifier.post(
                    title = "已添加到歌单",
                    subtitle = "${playlist.name} · ${track.name}",
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2400L
                )
            }.onFailure { err ->
                log.e("Add track to playlist failed", err)
                DynamicIslandNotifier.post("添加到歌单失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    fun selectQuality(quality: AudioQuality) {
        playerController.setPreferredQuality(quality)
        DynamicIslandNotifier.post("切换音质", quality.label, DynamicPillType.SUCCESS, durationMs = 1800L)
    }

    fun downloadCurrentTrack(overrideQuality: AudioQuality? = null) {
        val track = playerState.value.currentTrack ?: return
        viewModelScope.launch {
            val prefs = prefsRepo.preferences.first()
            val quality = overrideQuality ?: prefs.downloadQuality
            DynamicIslandNotifier.post(
                title = "开始下载 (${quality.shortBadge})",
                subtitle = track.name,
                type = DynamicPillType.DOWNLOAD_START,
                durationMs = 2200L
            )
            downloadManager.downloadTrack(
                track = track,
                quality = quality,
                includeLyrics = prefs.autoDownloadLyrics,
                customTreeUri = prefs.downloadTreeUri
            ).onSuccess {
                val lyricTip = if (prefs.autoDownloadLyrics) " · 含离线歌词" else ""
                DynamicIslandNotifier.post(
                    title = "下载完成$lyricTip",
                    subtitle = track.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2800L
                )
            }.onFailure { err ->
                DynamicIslandNotifier.post(
                    title = "下载失败",
                    subtitle = err.message ?: "请检查网络或存储权限",
                    type = DynamicPillType.ERROR,
                    durationMs = 3200L
                )
            }
        }
    }

    fun downloadCurrentCover() {
        val track = playerState.value.currentTrack ?: return
        viewModelScope.launch {
            DynamicIslandNotifier.post(
                title = "正在保存高清封面",
                subtitle = track.name,
                type = DynamicPillType.DOWNLOAD_START,
                durationMs = 1800L
            )
            downloadManager.downloadCoverImage(track)
                .onSuccess {
                    DynamicIslandNotifier.post(
                        title = "高清封面已保存至相册",
                        subtitle = track.name,
                        type = DynamicPillType.SUCCESS
                    )
                }
                .onFailure { err ->
                    DynamicIslandNotifier.post(
                        title = "封面保存失败",
                        subtitle = err.message ?: "请重试",
                        type = DynamicPillType.ERROR
                    )
                }
        }
    }

    fun loadComments(sortType: CommentSortType = _commentState.value.sortType) {
        val track = playerState.value.currentTrack ?: return
        viewModelScope.launch {
            _commentState.update {
                it.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    sortType = sortType,
                    pageNo = 1,
                    cursor = null,
                    hasMore = true,
                    comments = emptyList(),
                    errorMessage = null
                )
            }
            runCatching {
                ncmClient.comment.fetchSongComments(track.id, sortType = sortType, pageNo = 1, pageSize = 25)
            }.onSuccess { page ->
                _commentState.update {
                    it.copy(
                        isLoading = false,
                        totalCount = page.totalCount,
                        pageNo = 1,
                        cursor = page.cursor,
                        hasMore = page.hasMore && page.comments.isNotEmpty(),
                        comments = page.comments
                    )
                }
            }.onFailure { err ->
                log.e("Load comments failed", err)
                _commentState.update { it.copy(isLoading = false, errorMessage = err.message ?: "评论加载失败") }
            }
        }
    }

    /** 评论触底游标分页加载 */
    fun loadMoreComments() {
        val track = playerState.value.currentTrack ?: return
        val cur = _commentState.value
        if (cur.isLoading || cur.isLoadingMore || !cur.hasMore) return

        val nextPage = cur.pageNo + 1
        viewModelScope.launch {
            _commentState.update { it.copy(isLoadingMore = true) }
            runCatching {
                ncmClient.comment.fetchSongComments(
                    trackId = track.id,
                    sortType = cur.sortType,
                    pageNo = nextPage,
                    pageSize = 25,
                    cursor = cur.cursor
                )
            }.onSuccess { page ->
                _commentState.update { state ->
                    val existingIds = state.comments.map { it.commentId }.toHashSet()
                    val fresh = page.comments.filterNot { it.commentId in existingIds }
                    state.copy(
                        isLoadingMore = false,
                        pageNo = nextPage,
                        cursor = page.cursor ?: state.cursor,
                        hasMore = page.hasMore && fresh.isNotEmpty(),
                        comments = state.comments + fresh
                    )
                }
            }.onFailure { err ->
                log.w("Load more comments failed: ${err.message}")
                _commentState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    fun openFloorReplies(parent: CommentItem) {
        val track = playerState.value.currentTrack ?: return
        _floorState.value = FloorRepliesState(parentComment = parent, isLoading = true, totalCount = parent.replyCount)
        viewModelScope.launch {
            runCatching {
                ncmClient.comment.fetchCommentFloor(track.id, parent.commentId, time = -1L, limit = 25)
            }.onSuccess { page ->
                _floorState.update {
                    it.copy(
                        isLoading = false,
                        totalCount = page.totalCount,
                        hasMore = page.hasMore && page.replies.isNotEmpty(),
                        nextTime = page.nextTime,
                        replies = page.replies
                    )
                }
            }.onFailure { err ->
                log.w("Floor replies failed: ${err.message}")
                _floorState.update { it.copy(isLoading = false) }
                DynamicIslandNotifier.post("加载回复失败", err.message, DynamicPillType.ERROR)
            }
        }
    }

    fun loadMoreFloorReplies() {
        val track = playerState.value.currentTrack ?: return
        val cur = _floorState.value
        val parent = cur.parentComment ?: return
        if (cur.isLoading || cur.isLoadingMore || !cur.hasMore) return

        viewModelScope.launch {
            _floorState.update { it.copy(isLoadingMore = true) }
            runCatching {
                ncmClient.comment.fetchCommentFloor(track.id, parent.commentId, time = cur.nextTime, limit = 25)
            }.onSuccess { page ->
                _floorState.update { state ->
                    val existing = state.replies.map { it.commentId }.toHashSet()
                    val fresh = page.replies.filterNot { it.commentId in existing }
                    state.copy(
                        isLoadingMore = false,
                        hasMore = page.hasMore && fresh.isNotEmpty(),
                        nextTime = page.nextTime,
                        replies = state.replies + fresh
                    )
                }
            }.onFailure {
                _floorState.update { it.copy(isLoadingMore = false) }
            }
        }
    }

    fun toggleFloorReplyLike(item: CommentItem) {
        val track = playerState.value.currentTrack ?: return
        val targetLike = !item.liked
        viewModelScope.launch {
            runCatching { ncmClient.comment.setCommentLiked(track.id, item.commentId, targetLike) }
                .onSuccess {
                    _floorState.update { state ->
                        state.copy(
                            replies = state.replies.map { r ->
                                if (r.commentId == item.commentId) {
                                    r.copy(
                                        liked = targetLike,
                                        likedCount = (r.likedCount + if (targetLike) 1 else -1).coerceAtLeast(0)
                                    )
                                } else r
                            }
                        )
                    }
                }
        }
    }

    fun closeFloorReplies() {
        _floorState.value = FloorRepliesState()
    }

    fun setReplyTarget(comment: CommentItem?) {
        _commentState.update { it.copy(replyTarget = comment) }
    }

    fun submitComment(text: String) {
        val track = playerState.value.currentTrack ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可发表评论", DynamicPillType.ERROR)
            return
        }
        val replyTarget = _commentState.value.replyTarget
        viewModelScope.launch {
            _commentState.update { it.copy(isPosting = true) }
            runCatching {
                if (replyTarget != null) {
                    ncmClient.comment.replySongComment(track.id, replyTarget.commentId, trimmed)
                } else {
                    ncmClient.comment.postSongComment(track.id, trimmed)
                }
            }.onSuccess { posted ->
                _commentState.update { state ->
                    val updatedList = if (posted != null) listOf(posted) + state.comments else state.comments
                    state.copy(
                        isPosting = false,
                        replyTarget = null,
                        totalCount = state.totalCount + 1,
                        comments = updatedList
                    )
                }
                DynamicIslandNotifier.post(
                    title = if (replyTarget != null) "回复已发表" else "评论发表成功",
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2000L
                )
            }.onFailure { err ->
                _commentState.update { it.copy(isPosting = false) }
                DynamicIslandNotifier.post("发表评论失败", err.message, DynamicPillType.ERROR)
                log.e("Post comment failed", err)
            }
        }
    }

    fun toggleCommentLike(item: CommentItem) {
        val track = playerState.value.currentTrack ?: return
        val targetLike = !item.liked
        viewModelScope.launch {
            runCatching { ncmClient.comment.setCommentLiked(track.id, item.commentId, targetLike) }
                .onSuccess {
                    _commentState.update { state ->
                        state.copy(
                            comments = state.comments.map { c ->
                                if (c.commentId == item.commentId) {
                                    c.copy(
                                        liked = targetLike,
                                        likedCount = (c.likedCount + if (targetLike) 1 else -1).coerceAtLeast(0)
                                    )
                                } else c
                            }
                        )
                    }
                }
        }
    }
}
