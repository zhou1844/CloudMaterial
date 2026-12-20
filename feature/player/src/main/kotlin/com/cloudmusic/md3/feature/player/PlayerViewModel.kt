package com.cloudmusic.md3.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.ListenTogetherManager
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
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import javax.inject.Inject

/** 单条父评论的页内展开二级回复状态 */
data class InlineRepliesState(
    val isExpanded: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val nextTime: Long = -1L,
    val replies: List<CommentItem> = emptyList()
)

data class CommentSheetState(
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val sortType: CommentSortType = CommentSortType.HOT,
    val totalCount: Int = 0,
    val pageNo: Int = 1,
    val cursor: String? = null,
    val hasMore: Boolean = true,
    val comments: List<CommentItem> = emptyList(),
    val locatedParentCommentId: Long = 0L,
    val locatedTargetCommentId: Long = 0L,
    val inlineReplies: Map<Long, InlineRepliesState> = emptyMap(),
    val replyTarget: CommentItem? = null,
    val replyParentCommentId: Long? = null,
    val savedScrollIndex: Int = 0,
    val savedScrollOffset: Int = 0,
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
    val listenTogetherManager: ListenTogetherManager,
    private val ncmClient: NcmClient,
    private val accountDao: AccountDao,
    private val prefsRepo: UserPreferencesRepository,
    private val downloadManager: MediaDownloadManager
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:player")

    val playerState: StateFlow<PlayerState> = playerController.playerState
    val lyrics: StateFlow<LyricDocument?> = playerController.lyrics
    val audioEffectConfig: StateFlow<AudioEffectConfig> = playerController.audioEffectConfig
    val playbackSpeed: StateFlow<Float> = playerController.playbackSpeed
    val sleepTimerRemainingMs: StateFlow<Long?> = playerController.sleepTimerRemainingMs
    val sleepTimerStopAfterTrack: StateFlow<Boolean> = playerController.sleepTimerStopAfterTrack

    fun setPlaybackSpeed(speed: Float) {
        playerController.setPlaybackSpeed(speed)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        playerController.setSleepTimerMinutes(minutes)
        if (minutes > 0) {
            DynamicIslandNotifier.post("已开启定时关闭", "${minutes} 分钟后自动暂停", DynamicPillType.SUCCESS, durationMs = 2000L)
        } else {
            DynamicIslandNotifier.post("已关闭定时关闭", type = DynamicPillType.SUCCESS, durationMs = 1800L)
        }
    }

    fun setSleepTimerAfterCurrentTrack() {
        playerController.setSleepTimerAfterCurrentTrack()
        DynamicIslandNotifier.post("已开启定时关闭", "播完当前歌曲后自动暂停", DynamicPillType.SUCCESS, durationMs = 2000L)
    }

    fun cancelSleepTimer() {
        playerController.cancelSleepTimer()
        DynamicIslandNotifier.post("已关闭定时关闭", type = DynamicPillType.SUCCESS, durationMs = 1800L)
    }

    /** 开关或解锁悬浮窗桌面歌词 */
    fun toggleDesktopLyrics(canDrawOverlays: Boolean, onNeedOverlayPermission: () -> Unit) {
        val prefs = preferences.value
        if (prefs.desktopLyricsEnabled && prefs.desktopLyricsLocked) {
            viewModelScope.launch { prefsRepo.setDesktopLyricsLocked(false) }
            DynamicIslandNotifier.post("已解锁桌面歌词", "现在可自由拖动与操作", DynamicPillType.SUCCESS, durationMs = 2000L)
            return
        }
        val wantEnable = !prefs.desktopLyricsEnabled
        if (wantEnable && !canDrawOverlays) {
            DynamicIslandNotifier.post("请先授予悬浮窗权限", "授权后即可开启桌面歌词", DynamicPillType.ERROR, durationMs = 3000L)
            onNeedOverlayPermission()
            return
        }
        viewModelScope.launch {
            prefsRepo.setDesktopLyricsEnabled(wantEnable)
            if (!wantEnable) prefsRepo.setDesktopLyricsLocked(false)
        }
        DynamicIslandNotifier.post(
            title = if (wantEnable) "已开启桌面歌词" else "已关闭桌面歌词",
            subtitle = if (wantEnable) "可自由拖动，轻点歌词可展开控制条" else null,
            type = DynamicPillType.SUCCESS,
            durationMs = 2200L
        )
    }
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

    // 全局单例「一起听」房间与共同歌单状态
    val togetherRoom: StateFlow<ListenTogetherRoom?> = listenTogetherManager.room
    val togetherSharedQueue: StateFlow<List<Track>> = listenTogetherManager.sharedQueue
    val isTogetherBusy: StateFlow<Boolean> = listenTogetherManager.isBusy
    val isTogetherRecommending: StateFlow<Boolean> = listenTogetherManager.isRecommending

    init {
        viewModelScope.launch {
            listenTogetherManager.roomClosedEvents.collect { msg ->
                DynamicIslandNotifier.post(msg, type = DynamicPillType.SUCCESS, durationMs = 2600L)
            }
        }
        viewModelScope.launch {
            listenTogetherManager.pillEvents.collect { (title, subtitle) ->
                DynamicIslandNotifier.post(title, subtitle, DynamicPillType.SUCCESS, durationMs = 2200L)
            }
        }
    }

    /** 创建网易云官方一起听房间 */
    fun createListenTogetherRoom() {
        val user = currentProfile.value
        if (user == null || !ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可开启一起听", DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch {
            listenTogetherManager.createRoom(user.userId)
                .onSuccess {
                    DynamicIslandNotifier.post("已创建一起听房间", "分享链接给好友即可同听", DynamicPillType.SUCCESS)
                }
                .onFailure { err ->
                    DynamicIslandNotifier.post("创建一起听失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
                }
        }
    }

    /** 通过含中文分享文案/链接/房间号加入一起听房间 */
    fun joinListenTogetherRoom(rawInput: String) {
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可加入一起听", DynamicPillType.ERROR)
            return
        }
        viewModelScope.launch {
            listenTogetherManager.joinRoomFromText(rawInput)
                .onSuccess {
                    DynamicIslandNotifier.post("已加入一起听房间", "正在与对方同步歌单与进度", DynamicPillType.SUCCESS)
                }
                .onFailure { err ->
                    DynamicIslandNotifier.post("加入房间失败", err.message ?: "请检查链接是否有效", DynamicPillType.ERROR)
                }
        }
    }

    fun endListenTogetherRoom() {
        listenTogetherManager.endRoom()
        DynamicIslandNotifier.post("已结束一起听", type = DynamicPillType.SUCCESS, durationMs = 2000L)
    }

    fun reportTogetherCommand(
        commandType: String,
        overrideProgressMs: Long? = null,
        overridePlaying: Boolean? = null
    ) {
        listenTogetherManager.reportLocalCommand(
            commandType = commandType,
            overrideProgressMs = overrideProgressMs,
            overridePlaying = overridePlaying
        )
    }

    fun skipTogetherNext() {
        listenTogetherManager.skipSharedNext()
    }

    fun skipTogetherPrevious() {
        listenTogetherManager.skipSharedPrevious()
    }

    fun playTogetherSharedTrack(track: Track) {
        listenTogetherManager.playSharedTrack(track)
    }

    fun removeTogetherSharedTrack(trackId: Long) {
        listenTogetherManager.removeTrackFromSharedQueue(trackId)
    }

    fun recommendTogetherSharedTracks() {
        listenTogetherManager.recommendSharedTracks(10)
    }

    /** 对任意指定曲目执行账户级喜欢/取消喜欢（一起听共同歌单使用） */
    fun toggleLikeForTrack(track: Track) {
        val user = currentProfile.value
        if (user == null || !ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可喜欢歌曲", DynamicPillType.ERROR)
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
            }
        }
    }

    /** 将任意指定曲目收藏到指定自建歌单（若为我喜欢的音乐，同步点亮播放页红心） */
    fun addTrackToPlaylist(playlist: PlaylistSummary, track: Track) {
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后可收藏歌曲到歌单", DynamicPillType.ERROR)
            return
        }
        val isLikedPl = playlist.isLikedPlaylist || playlist.name.endsWith("喜欢的音乐")
        val user = currentProfile.value
        if (isLikedPl) {
            playerController.updateTrackLikedLocally(track.id, true)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.account.addTrackToPlaylist(playlist.id, track.id)
                if (isLikedPl && user != null) {
                    accountDao.insertLikedTrackIds(listOf(LikedTrackIdEntity(user.userId, track.id)))
                }
            }.onSuccess {
                DynamicIslandNotifier.post(
                    title = if (isLikedPl) "已添加到我喜欢的音乐" else "已添加到歌单",
                    subtitle = "${playlist.name} · ${track.name}",
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2400L
                )
            }.onFailure { err ->
                DynamicIslandNotifier.post("添加到歌单失败", err.message ?: "请重试", DynamicPillType.ERROR)
            }
        }
    }

    /** 新建歌单（支持公开/隐私与可选自定义封面）并自动将指定歌曲收藏进去 */
    fun createPlaylistAndAddTrack(name: String, isPrivate: Boolean, coverJpegBytes: ByteArray?, track: Track?) {
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后可创建歌单", DynamicPillType.ERROR)
            return
        }
        val user = currentProfile.value
        viewModelScope.launch(Dispatchers.IO) {
            DynamicIslandNotifier.post(
                title = if (isPrivate) "正在创建隐私歌单" else "正在创建公开歌单",
                subtitle = name,
                type = DynamicPillType.UPLOAD_START,
                durationMs = 2400L
            )
            runCatching {
                val created = ncmClient.account.createPlaylist(name, isPrivate, coverJpegBytes)
                if (track != null) {
                    ncmClient.account.addTrackToPlaylist(created.id, track.id)
                }
                if (user != null) {
                    accountDao.insertPlaylists(
                        listOf(
                            com.cloudmusic.md3.core.database.entity.UserPlaylistEntity.fromDomain(
                                ownerUid = user.userId,
                                summary = created.copy(
                                    creatorId = user.userId,
                                    creatorName = user.nickname,
                                    trackCount = if (track != null) 1 else 0
                                ),
                                order = 1
                            )
                        )
                    )
                }
                created
            }.onSuccess { created ->
                DynamicIslandNotifier.post(
                    title = if (track != null) "已创建歌单并收藏" else "歌单创建成功",
                    subtitle = if (track != null) "${created.name} · ${track.name}" else created.name,
                    type = DynamicPillType.SUCCESS,
                    durationMs = 2400L
                )
            }.onFailure { err ->
                log.e("Create playlist and add track failed", err)
                DynamicIslandNotifier.post("创建歌单失败", err.message ?: "请稍后重试", DynamicPillType.ERROR)
            }
        }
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

    /** 将当前播放歌曲添加到指定自建歌单（若为我喜欢的音乐，同步点亮播放页红心） */
    fun addCurrentTrackToPlaylist(playlist: PlaylistSummary) {
        val track = playerState.value.currentTrack ?: return
        addTrackToPlaylist(playlist, track)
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

    private var overrideCommentTrackId: Long? = null

    private fun activeCommentTrackId(): Long? = overrideCommentTrackId ?: playerState.value.currentTrack?.id

    fun clearCommentTrackOverride() {
        overrideCommentTrackId = null
    }

    /** 加载指定歌曲评论区并精准定位到目标评论（若是回复则自动定位到上一级并展开子评论），不切歌 */
    fun loadCommentsForTrack(
        trackId: Long,
        targetCommentId: Long = 0L,
        parentCommentId: Long = 0L,
        sortType: CommentSortType = CommentSortType.HOT
    ) {
        if (trackId <= 0L) return
        overrideCommentTrackId = trackId
        val anchorParentId = if (parentCommentId > 0L) parentCommentId else targetCommentId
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
                    locatedParentCommentId = anchorParentId,
                    locatedTargetCommentId = targetCommentId,
                    inlineReplies = emptyMap(),
                    replyTarget = null,
                    replyParentCommentId = null,
                    savedScrollIndex = 0,
                    savedScrollOffset = 0,
                    errorMessage = null
                )
            }

            var locatedOwner: CommentItem? = null
            var locatedInline: InlineRepliesState? = null
            if (anchorParentId > 0L) {
                val floorPage = runCatching {
                    ncmClient.comment.fetchCommentFloor(trackId, anchorParentId, time = -1L, limit = 30)
                }.getOrNull()
                val owner = floorPage?.ownerComment
                if (owner != null) {
                    var mergedReplies = floorPage.replies
                    var nextTime = floorPage.nextTime
                    var hasMoreReplies = floorPage.hasMore
                    if (targetCommentId > 0L &&
                        targetCommentId != owner.commentId &&
                        mergedReplies.none { it.commentId == targetCommentId } &&
                        hasMoreReplies &&
                        nextTime > 0L
                    ) {
                        val page2 = runCatching {
                            ncmClient.comment.fetchCommentFloor(trackId, anchorParentId, time = nextTime, limit = 30)
                        }.getOrNull()
                        if (page2 != null && page2.replies.isNotEmpty()) {
                            val seen = mergedReplies.map { it.commentId }.toHashSet()
                            mergedReplies = mergedReplies + page2.replies.filter { seen.add(it.commentId) }
                            nextTime = page2.nextTime
                            hasMoreReplies = page2.hasMore
                        }
                    }
                    val totalReplies = maxOf(owner.replyCount, floorPage.totalCount, mergedReplies.size)
                    locatedOwner = owner.copy(replyCount = totalReplies)
                    if (mergedReplies.isNotEmpty()) {
                        locatedInline = InlineRepliesState(
                            isExpanded = true,
                            isLoading = false,
                            hasMore = hasMoreReplies && mergedReplies.isNotEmpty(),
                            nextTime = nextTime,
                            replies = mergedReplies
                        )
                    }
                } else if (targetCommentId > 0L && targetCommentId != anchorParentId) {
                    val fbPage = runCatching {
                        ncmClient.comment.fetchCommentFloor(trackId, targetCommentId, time = -1L, limit = 20)
                    }.getOrNull()
                    val fbOwner = fbPage?.ownerComment
                    if (fbOwner != null) {
                        val totalReplies = maxOf(fbOwner.replyCount, fbPage.totalCount, fbPage.replies.size)
                        locatedOwner = fbOwner.copy(replyCount = totalReplies)
                        if (fbPage.replies.isNotEmpty()) {
                            locatedInline = InlineRepliesState(
                                isExpanded = true,
                                isLoading = false,
                                hasMore = fbPage.hasMore && fbPage.replies.isNotEmpty(),
                                nextTime = fbPage.nextTime,
                                replies = fbPage.replies
                            )
                        }
                    }
                }
            }

            runCatching {
                ncmClient.comment.fetchSongComments(trackId, sortType = sortType, pageNo = 1, pageSize = 25)
            }.onSuccess { page ->
                _commentState.update { state ->
                    val mergedList = if (locatedOwner != null) {
                        listOf(locatedOwner) + page.comments.filterNot { it.commentId == locatedOwner.commentId }
                    } else {
                        page.comments
                    }
                    val nextInline = if (locatedOwner != null && locatedInline != null) {
                        mapOf(locatedOwner.commentId to locatedInline)
                    } else {
                        emptyMap()
                    }
                    state.copy(
                        isLoading = false,
                        totalCount = page.totalCount.coerceAtLeast(mergedList.size),
                        pageNo = 1,
                        cursor = page.cursor,
                        hasMore = page.hasMore && page.comments.isNotEmpty(),
                        comments = mergedList,
                        locatedParentCommentId = locatedOwner?.commentId ?: state.locatedParentCommentId,
                        inlineReplies = nextInline
                    )
                }
            }.onFailure { err ->
                log.e("Load comments for track=$trackId failed", err)
                _commentState.update { it.copy(isLoading = false, errorMessage = err.message ?: "评论加载失败") }
            }
        }
    }

    fun loadComments(sortType: CommentSortType = _commentState.value.sortType) {
        val trackId = activeCommentTrackId() ?: return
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
                    locatedParentCommentId = 0L,
                    locatedTargetCommentId = 0L,
                    inlineReplies = emptyMap(),
                    savedScrollIndex = 0,
                    savedScrollOffset = 0,
                    errorMessage = null
                )
            }
            runCatching {
                ncmClient.comment.fetchSongComments(trackId, sortType = sortType, pageNo = 1, pageSize = 25)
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
        val trackId = activeCommentTrackId() ?: return
        val cur = _commentState.value
        if (cur.isLoading || cur.isLoadingMore || !cur.hasMore) return

        val nextPage = cur.pageNo + 1
        viewModelScope.launch {
            _commentState.update { it.copy(isLoadingMore = true) }
            runCatching {
                ncmClient.comment.fetchSongComments(
                    trackId = trackId,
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
        val trackId = activeCommentTrackId() ?: return
        _floorState.value = FloorRepliesState(parentComment = parent, isLoading = true, totalCount = parent.replyCount)
        viewModelScope.launch {
            runCatching {
                ncmClient.comment.fetchCommentFloor(trackId, parent.commentId, time = -1L, limit = 25)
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
        val trackId = activeCommentTrackId() ?: return
        val targetLike = !item.liked
        viewModelScope.launch {
            runCatching { ncmClient.comment.setCommentLiked(trackId, item.commentId, targetLike) }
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

    /** 记录评论区当前滚动位置（跳转他人主页返回后原位还原） */
    fun saveCommentsScrollPosition(index: Int, offset: Int) {
        _commentState.update { it.copy(savedScrollIndex = index, savedScrollOffset = offset) }
    }

    /** 在当前评论页直接展开 / 收起二级回复 */
    fun toggleInlineReplies(parent: CommentItem) {
        val trackId = activeCommentTrackId() ?: return
        val existing = _commentState.value.inlineReplies[parent.commentId]
        if (existing != null && existing.isExpanded) {
            _commentState.update { state ->
                state.copy(inlineReplies = state.inlineReplies + (parent.commentId to existing.copy(isExpanded = false)))
            }
            return
        }
        if (existing != null && existing.replies.isNotEmpty()) {
            _commentState.update { state ->
                state.copy(inlineReplies = state.inlineReplies + (parent.commentId to existing.copy(isExpanded = true)))
            }
            return
        }

        _commentState.update { state ->
            state.copy(
                inlineReplies = state.inlineReplies + (
                    parent.commentId to InlineRepliesState(isExpanded = true, isLoading = true)
                )
            )
        }
        viewModelScope.launch {
            runCatching {
                ncmClient.comment.fetchCommentFloor(trackId, parent.commentId, time = -1L, limit = 20)
            }.onSuccess { page ->
                _commentState.update { state ->
                    val prev = state.inlineReplies[parent.commentId]?.replies.orEmpty()
                    val existingIds = page.replies.map { it.commentId }.toHashSet()
                    val merged = page.replies + prev.filterNot { it.commentId in existingIds }
                    state.copy(
                        inlineReplies = state.inlineReplies + (
                            parent.commentId to InlineRepliesState(
                                isExpanded = true,
                                isLoading = false,
                                hasMore = page.hasMore && page.replies.isNotEmpty(),
                                nextTime = page.nextTime,
                                replies = merged
                            )
                        )
                    )
                }
            }.onFailure { err ->
                log.w("Inline replies failed: ${err.message}")
                _commentState.update { state ->
                    state.copy(
                        inlineReplies = state.inlineReplies + (
                            parent.commentId to InlineRepliesState(isExpanded = false, isLoading = false)
                        )
                    )
                }
                DynamicIslandNotifier.post("加载回复失败", err.message, DynamicPillType.ERROR)
            }
        }
    }

    /** 加载更多页内二级回复 */
    fun loadMoreInlineReplies(parentCommentId: Long) {
        val trackId = activeCommentTrackId() ?: return
        val cur = _commentState.value.inlineReplies[parentCommentId] ?: return
        if (cur.isLoading || cur.isLoadingMore || !cur.hasMore) return

        _commentState.update { state ->
            state.copy(inlineReplies = state.inlineReplies + (parentCommentId to cur.copy(isLoadingMore = true)))
        }
        viewModelScope.launch {
            runCatching {
                ncmClient.comment.fetchCommentFloor(trackId, parentCommentId, time = cur.nextTime, limit = 20)
            }.onSuccess { page ->
                _commentState.update { state ->
                    val prev = state.inlineReplies[parentCommentId] ?: return@update state
                    val existingIds = prev.replies.map { it.commentId }.toHashSet()
                    val fresh = page.replies.filterNot { it.commentId in existingIds }
                    state.copy(
                        inlineReplies = state.inlineReplies + (
                            parentCommentId to prev.copy(
                                isLoadingMore = false,
                                hasMore = page.hasMore && fresh.isNotEmpty(),
                                nextTime = page.nextTime,
                                replies = prev.replies + fresh
                            )
                        )
                    )
                }
            }.onFailure {
                _commentState.update { state ->
                    val prev = state.inlineReplies[parentCommentId] ?: return@update state
                    state.copy(inlineReplies = state.inlineReplies + (parentCommentId to prev.copy(isLoadingMore = false)))
                }
            }
        }
    }

    /** 点赞页内展开的二级回复 */
    fun toggleInlineReplyLike(parentCommentId: Long, item: CommentItem) {
        val trackId = activeCommentTrackId() ?: return
        val targetLike = !item.liked
        viewModelScope.launch {
            runCatching { ncmClient.comment.setCommentLiked(trackId, item.commentId, targetLike) }
                .onSuccess {
                    _commentState.update { state ->
                        val prev = state.inlineReplies[parentCommentId] ?: return@update state
                        val updated = prev.replies.map { r ->
                            if (r.commentId == item.commentId) {
                                r.copy(
                                    liked = targetLike,
                                    likedCount = (r.likedCount + if (targetLike) 1 else -1).coerceAtLeast(0)
                                )
                            } else r
                        }
                        state.copy(inlineReplies = state.inlineReplies + (parentCommentId to prev.copy(replies = updated)))
                    }
                }
        }
    }

    fun setReplyTarget(comment: CommentItem?, parentCommentId: Long? = comment?.commentId) {
        _commentState.update { it.copy(replyTarget = comment, replyParentCommentId = parentCommentId) }
    }

    fun submitComment(text: String) {
        val trackId = activeCommentTrackId() ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (!ncmClient.isLoggedIn) {
            DynamicIslandNotifier.post("请先登录账号", "登录后即可发表评论", DynamicPillType.ERROR)
            return
        }
        val replyTarget = _commentState.value.replyTarget
        val parentId = _commentState.value.replyParentCommentId ?: replyTarget?.commentId
        viewModelScope.launch {
            _commentState.update { it.copy(isPosting = true) }
            runCatching {
                if (replyTarget != null) {
                    ncmClient.comment.replySongComment(trackId, replyTarget.commentId, trimmed)
                } else {
                    ncmClient.comment.postSongComment(trackId, trimmed)
                }
            }.onSuccess { posted ->
                _commentState.update { state ->
                    if (replyTarget != null && parentId != null) {
                        // 回复他人直接归入对应父评论的二级回复列表并自动展开；若回复的是二级评论则补全被回复人信息
                        val enrichedPosted = posted?.let { p ->
                            if (p.repliedTo == null && replyTarget.commentId != parentId) {
                                p.copy(
                                    repliedTo = replyTarget.author,
                                    repliedContent = replyTarget.content,
                                    repliedCommentId = replyTarget.commentId
                                )
                            } else p
                        }
                        val prevInline = state.inlineReplies[parentId] ?: InlineRepliesState()
                        val newReplyList = if (enrichedPosted != null) listOf(enrichedPosted) + prevInline.replies else prevInline.replies
                        val updatedComments = state.comments.map { c ->
                            if (c.commentId == parentId) c.copy(replyCount = c.replyCount + 1) else c
                        }
                        state.copy(
                            isPosting = false,
                            replyTarget = null,
                            replyParentCommentId = null,
                            totalCount = state.totalCount + 1,
                            comments = updatedComments,
                            inlineReplies = state.inlineReplies + (
                                parentId to prevInline.copy(isExpanded = true, replies = newReplyList)
                            )
                        )
                    } else {
                        val updatedList = if (posted != null) listOf(posted) + state.comments else state.comments
                        state.copy(
                            isPosting = false,
                            replyTarget = null,
                            replyParentCommentId = null,
                            totalCount = state.totalCount + 1,
                            comments = updatedList
                        )
                    }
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
        val trackId = activeCommentTrackId() ?: return
        val targetLike = !item.liked
        viewModelScope.launch {
            runCatching { ncmClient.comment.setCommentLiked(trackId, item.commentId, targetLike) }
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
