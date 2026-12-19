package com.cloudmusic.md3.core.audio

import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.ListenTogetherRoom
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import com.cloudmusic.md3.core.ncm.api.TogetherStatusResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** 全局单例「一起听」双向同步管理器（跨播放页与歌单页共享房间与共同歌单） */
@Singleton
class ListenTogetherManager @Inject constructor(
    private val ncmClient: NcmClient,
    private val prefsRepo: UserPreferencesRepository,
    private val playerController: PlayerController
) {
    private val log = CloudLogger.tagged("core:audio:together")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _room = MutableStateFlow<ListenTogetherRoom?>(null)
    val room: StateFlow<ListenTogetherRoom?> = _room.asStateFlow()

    private val _sharedQueue = MutableStateFlow<List<Track>>(emptyList())
    val sharedQueue: StateFlow<List<Track>> = _sharedQueue.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isRecommending = MutableStateFlow(false)
    val isRecommending: StateFlow<Boolean> = _isRecommending.asStateFlow()

    /** 房间被对方结束时的事件通知 */
    private val _roomClosedEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val roomClosedEvents: SharedFlow<String> = _roomClosedEvents.asSharedFlow()

    /** 顶部灵动岛提示事件（title to subtitle） */
    private val _pillEvents = MutableSharedFlow<Pair<String, String?>>(extraBufferCapacity = 8)
    val pillEvents: SharedFlow<Pair<String, String?>> = _pillEvents.asSharedFlow()

    private var syncJob: Job? = null
    private var clientSeq: Long = 1L
    private var playlistVersion: Long = 1L
    private var lastLocalActionMs: Long = 0L
    private var lastLocalPlaylistEditMs: Long = 0L
    private var lastRemoteSyncMs: Long = 0L
    private var lastSyncedQueueIds: List<Long> = emptyList()
    private var lastAppliedRemoteSeq: Long = -1L
    private var lastRemotePlaying: Boolean? = null
    private var hasCompletedInitialSync: Boolean = false
    private var isRoomHost: Boolean = false
    private var lastCommandWasLocal: Boolean = false
    private var lastObservedRemoteSongId: Long = 0L
    private var lastObservedRemoteProgressMs: Long = -1L
    private var lastObservedRemoteAtMs: Long = 0L
    private var lastAppliedRemoteProgressMs: Long = -1L

    init {
        // 一起听进行中时，全局拦截外部歌单/搜索/推荐点击播放，直接改为加入一起听共同列表
        playerController.onExternalPlayIntercept = { tappedTrack ->
            if (_room.value != null) {
                val alreadyIn = _sharedQueue.value.any { it.id == tappedTrack.id }
                addTrackToSharedQueue(tappedTrack)
                _pillEvents.tryEmit(
                    (if (alreadyIn) "歌曲已在一起听列表中" else "已加入一起听列表") to tappedTrack.name
                )
                true
            } else {
                false
            }
        }

        if (ncmClient.isLoggedIn) {
            scope.launch(Dispatchers.IO) {
                when (val res = ncmClient.listenTogether.fetchStatusResult()) {
                    is TogetherStatusResult.InRoom -> {
                        _room.value = res.room
                        hasCompletedInitialSync = false
                        startSyncLoop(res.room.roomId)
                    }
                    else -> Unit
                }
            }
        }
    }

    /** 创建官方一起听房间（初始共同歌单仅放入当前播放歌曲，并立即同步当前播放进度） */
    suspend fun createRoom(inviterId: Long): Result<ListenTogetherRoom> {
        val state = playerController.playerState.value
        val track = state.currentTrack
            ?: return Result.failure(IllegalStateException("请先播放一首歌曲再开启一起听"))
        _isBusy.value = true
        return runCatching {
            val created = ncmClient.listenTogether.createRoom(track.id, inviterId)
            isRoomHost = true
            hasCompletedInitialSync = true
            playlistVersion = 1L
            clientSeq = 1L
            lastAppliedRemoteSeq = -1L
            lastRemotePlaying = state.isPlaying
            lastLocalActionMs = System.currentTimeMillis()
            val initialQueue = listOf(track)
            _sharedQueue.value = initialQueue
            lastSyncedQueueIds = listOf(track.id)

            runCatching {
                ncmClient.listenTogether.syncPlaylist(
                    roomId = created.roomId,
                    userId = inviterId,
                    trackIds = lastSyncedQueueIds,
                    currentTrackId = track.id,
                    version = playlistVersion++
                )
            }
            // 歌曲听到一半开一起听时，立刻向服务端上报当前精确进度与播放/暂停态，避免对方加入后进度冲突
            runCatching {
                ncmClient.listenTogether.reportPlayCommand(
                    roomId = created.roomId,
                    commandType = if (state.isPlaying) "PLAY" else "PAUSE",
                    formerSongId = track.id,
                    targetSongId = track.id,
                    progressMs = state.positionMs,
                    isPlaying = state.isPlaying,
                    clientSeq = ++clientSeq
                )
            }
            val hydrated = when (val st = ncmClient.listenTogether.fetchStatusResult()) {
                is TogetherStatusResult.InRoom -> st.room
                else -> created
            }
            _room.value = hydrated
            startSyncLoop(hydrated.roomId)
            hydrated
        }.also { _isBusy.value = false }
    }

    /** 解析含中文的分享文案/短链/房间号，并正式调用 accept 加入对方房间 */
    suspend fun joinRoomFromText(rawInput: String): Result<ListenTogetherRoom> {
        _isBusy.value = true
        return runCatching {
            val (roomId, inviterId) = ncmClient.listenTogether.resolveRoomFromShareText(rawInput)
                ?: error("未识别到有效的一起听链接或房间号")

            val joinable = ncmClient.listenTogether.checkRoom(roomId)
            if (!joinable) error("该房间已结束或不可加入")

            ncmClient.listenTogether.acceptRoom(roomId, inviterId)
            isRoomHost = false
            hasCompletedInitialSync = false
            lastAppliedRemoteSeq = -1L
            lastRemotePlaying = null
            lastLocalActionMs = 0L
            lastLocalPlaylistEditMs = 0L
            lastRemoteSyncMs = 0L
            lastSyncedQueueIds = emptyList()

            val joinedRoom = when (val st = ncmClient.listenTogether.fetchStatusResult()) {
                is TogetherStatusResult.InRoom -> st.room
                else -> ListenTogetherRoom(roomId = roomId, inviterId = inviterId, status = "CONNECTED")
            }
            _room.value = joinedRoom
            startSyncLoop(joinedRoom.roomId)
            // 立刻拉一次对方共同歌单与播放进度
            syncRemoteSnapshot(joinedRoom.roomId)
            joinedRoom
        }.also { _isBusy.value = false }
    }

    /** 主动结束/退出一起听房间 */
    fun endRoom() {
        val active = _room.value ?: return
        clearLocalRoomState()
        scope.launch(Dispatchers.IO) {
            runCatching { ncmClient.listenTogether.endRoom(active.roomId) }
        }
    }

    /** 从外部歌曲列表点歌加入一起听共同歌单（立即同步给对方） */
    fun addTrackToSharedQueue(track: Track): Boolean {
        val active = _room.value ?: return false
        val current = _sharedQueue.value
        val next = if (current.any { it.id == track.id }) current else current + track
        _sharedQueue.value = next
        val nextIds = next.map { it.id }
        lastSyncedQueueIds = nextIds
        lastLocalPlaylistEditMs = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            val uid = prefsRepo.preferences.first().lastLoggedInUserId ?: 0L
            val activeId = playerController.playerState.value.currentTrack?.id ?: track.id
            runCatching {
                ncmClient.listenTogether.syncPlaylist(
                    roomId = active.roomId,
                    userId = uid,
                    trackIds = nextIds,
                    currentTrackId = activeId,
                    version = ++playlistVersion
                )
            }
        }
        return true
    }

    /** 从一起听共同歌单移除一首歌（立即同步给对方） */
    fun removeTrackFromSharedQueue(trackId: Long) {
        val active = _room.value ?: return
        val next = _sharedQueue.value.filterNot { it.id == trackId }
        _sharedQueue.value = next
        val nextIds = next.map { it.id }
        lastSyncedQueueIds = nextIds
        lastLocalPlaylistEditMs = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            val uid = prefsRepo.preferences.first().lastLoggedInUserId ?: 0L
            val activeId = playerController.playerState.value.currentTrack?.id ?: next.firstOrNull()?.id ?: 0L
            runCatching {
                ncmClient.listenTogether.syncPlaylist(
                    roomId = active.roomId,
                    userId = uid,
                    trackIds = nextIds,
                    currentTrackId = activeId,
                    version = ++playlistVersion
                )
            }
        }
    }

    /** 根据共同喜好推荐 10 首风格相近的歌曲并直接加入一起听共同列表 */
    fun recommendSharedTracks(count: Int = 10) {
        val active = _room.value ?: return
        if (_isRecommending.value) return
        _isRecommending.value = true

        scope.launch(Dispatchers.IO) {
            try {
                val existingIds = _sharedQueue.value.map { it.id }.toMutableSet()
                val candidates = LinkedHashMap<Long, Track>()

                // 1. 以当前一起听歌单中的歌曲作为种子，拉取相似风格推荐
                val seeds = (_sharedQueue.value.takeLast(3).map { it.id } +
                    listOfNotNull(playerController.playerState.value.currentTrack?.id)).distinct().take(3)
                for (seedId in seeds) {
                    if (candidates.size >= count) break
                    val simi = runCatching { ncmClient.listenTogether.fetchSimiSongs(seedId) }.getOrDefault(emptyList())
                    for (t in simi) {
                        if (t.id !in existingIds && !candidates.containsKey(t.id)) {
                            candidates[t.id] = t
                            if (candidates.size >= count) break
                        }
                    }
                }

                // 2. 不足 10 首时从每日推荐补足
                if (candidates.size < count) {
                    val daily = runCatching { ncmClient.recommend.fetchDailyRecommendSongs() }.getOrDefault(emptyList())
                    for (t in daily.shuffled()) {
                        if (t.id !in existingIds && !candidates.containsKey(t.id)) {
                            candidates[t.id] = t
                            if (candidates.size >= count) break
                        }
                    }
                }

                // 3. 若仍不足则从私人 FM 补足
                var fmTries = 0
                while (candidates.size < count && fmTries < 3) {
                    fmTries++
                    val fm = runCatching { ncmClient.roam.fetchPersonalFm() }.getOrDefault(emptyList())
                    for (t in fm) {
                        if (t.id !in existingIds && !candidates.containsKey(t.id)) {
                            candidates[t.id] = t
                            if (candidates.size >= count) break
                        }
                    }
                }

                val picked = candidates.values.take(count)
                if (picked.isEmpty()) {
                    _pillEvents.tryEmit("暂未获取到推荐歌曲" to "请稍后再试")
                    return@launch
                }

                val next = _sharedQueue.value + picked
                _sharedQueue.value = next
                val nextIds = next.map { it.id }
                lastSyncedQueueIds = nextIds
                lastLocalPlaylistEditMs = System.currentTimeMillis()

                val uid = prefsRepo.preferences.first().lastLoggedInUserId ?: 0L
                val activeId = playerController.playerState.value.currentTrack?.id ?: next.first().id
                runCatching {
                    ncmClient.listenTogether.syncPlaylist(
                        roomId = active.roomId,
                        userId = uid,
                        trackIds = nextIds,
                        currentTrackId = activeId,
                        version = ++playlistVersion
                    )
                }
                _pillEvents.tryEmit("已加入 ${picked.size} 首共同喜好推荐" to "双方一起听列表已同步")
            } finally {
                _isRecommending.value = false
            }
        }
    }

    /** 在一起听共同歌单内切换播放曲目并同步给对方 */
    fun playSharedTrack(track: Track) {
        val formerId = playerController.playerState.value.currentTrack?.id ?: track.id
        val queue = _sharedQueue.value.ifEmpty { listOf(track) }
        val idx = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        lastLocalActionMs = System.currentTimeMillis()
        lastRemotePlaying = true
        playerController.playTracksDirect(queue, idx, startPositionMs = 0L, autoPlay = true)
        reportLocalCommand(
            commandType = "GOTO",
            formerSongId = formerId,
            overrideTrackId = track.id,
            overrideProgressMs = 0L,
            overridePlaying = true
        )
    }

    /** 一起听模式下严格在共同歌单内切下一首并同步给对方 */
    fun skipSharedNext() {
        val queue = _sharedQueue.value
        if (queue.isEmpty()) return
        val curId = playerController.playerState.value.currentTrack?.id
        val curIdx = queue.indexOfFirst { it.id == curId }
        val nextIdx = if (curIdx < 0) 0 else (curIdx + 1) % queue.size
        playSharedTrack(queue[nextIdx])
    }

    /** 一起听模式下严格在共同歌单内切上一首并同步给对方 */
    fun skipSharedPrevious() {
        val queue = _sharedQueue.value
        if (queue.isEmpty()) return
        val curId = playerController.playerState.value.currentTrack?.id
        val curIdx = queue.indexOfFirst { it.id == curId }
        val prevIdx = if (curIdx <= 0) queue.lastIndex else curIdx - 1
        playSharedTrack(queue[prevIdx])
    }

    /** 上报本地播控操作（PLAY / PAUSE / GOTO；拖动进度统一用当前 PLAY/PAUSE 态携带目标 progress 防止官方端误暂停） */
    fun reportLocalCommand(
        commandType: String,
        formerSongId: Long? = null,
        overrideTrackId: Long? = null,
        overrideProgressMs: Long? = null,
        overridePlaying: Boolean? = null
    ) {
        val active = _room.value ?: return
        val st = playerController.playerState.value
        val targetId = overrideTrackId ?: st.currentTrack?.id ?: return
        val isPlaying = overridePlaying ?: st.isPlaying
        val normalizedCmd = if (commandType.equals("SEEK", ignoreCase = true)) {
            if (isPlaying) "PLAY" else "PAUSE"
        } else {
            commandType
        }
        val fromId = formerSongId ?: st.currentTrack?.id ?: targetId
        val progressMs = (overrideProgressMs ?: st.positionMs).coerceAtLeast(0L)
        val nextSeq = ++clientSeq
        lastAppliedRemoteSeq = nextSeq
        lastRemotePlaying = isPlaying
        lastLocalActionMs = System.currentTimeMillis()
        lastCommandWasLocal = true

        scope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.listenTogether.reportPlayCommand(
                    roomId = active.roomId,
                    commandType = normalizedCmd,
                    formerSongId = fromId,
                    targetSongId = targetId,
                    progressMs = progressMs,
                    isPlaying = isPlaying,
                    clientSeq = nextSeq
                )
            }
        }
    }

    private fun clearLocalRoomState() {
        syncJob?.cancel()
        syncJob = null
        _room.value = null
        _sharedQueue.value = emptyList()
        lastSyncedQueueIds = emptyList()
        lastAppliedRemoteSeq = -1L
        lastRemotePlaying = null
        hasCompletedInitialSync = false
        isRoomHost = false
        lastCommandWasLocal = false
        lastObservedRemoteSongId = 0L
        lastObservedRemoteProgressMs = -1L
        lastObservedRemoteAtMs = 0L
        lastAppliedRemoteProgressMs = -1L
    }

    private fun startSyncLoop(roomId: String) {
        syncJob?.cancel()
        syncJob = scope.launch(Dispatchers.IO) {
            while (isActive && _room.value?.roomId == roomId) {
                runCatching { syncRemoteSnapshot(roomId) }
                delay(2_000L)
            }
        }
    }

    private suspend fun syncRemoteSnapshot(roomId: String) {
        val st = playerController.playerState.value
        val heartbeatPlayInfo = st.currentTrack?.let { activeTrack ->
            runCatching {
                ncmClient.listenTogether.sendHeartbeat(
                    roomId = roomId,
                    songId = activeTrack.id,
                    isPlaying = st.isPlaying,
                    progressMs = st.positionMs
                )
            }.getOrNull()
        }

        // 1. 实时校验房间状态：若对方已结束房间或退出，立刻同步更新或自动结束！
        var roomSongId = 0L
        when (val statusRes = ncmClient.listenTogether.fetchStatusResult()) {
            is TogetherStatusResult.ClosedOrLeft -> {
                log.i("ListenTogether room=$roomId closed or partner left")
                clearLocalRoomState()
                _roomClosedEvents.tryEmit("一起听已结束")
                return
            }
            is TogetherStatusResult.InRoom -> {
                val prevCount = _room.value?.members?.size ?: 0
                _room.value = statusRes.room
                roomSongId = statusRes.room.songId
                if (prevCount < 2 && statusRes.room.members.size >= 2 && isRoomHost) {
                    // 好友刚刚加入房主房间：立即 + 1.5 秒后两次广播房主当前精确进度，确保对方长连就绪后必同步，且房主 5 秒内不被对方初始进度拉偏
                    val broadcastHostProgress: suspend () -> Unit = {
                        val cur = playerController.playerState.value
                        cur.currentTrack?.let { activeTrack ->
                            val nextSeq = ++clientSeq
                            lastAppliedRemoteSeq = nextSeq
                            lastRemotePlaying = cur.isPlaying
                            lastLocalActionMs = System.currentTimeMillis()
                            lastCommandWasLocal = true
                            runCatching {
                                ncmClient.listenTogether.reportPlayCommand(
                                    roomId = roomId,
                                    commandType = if (cur.isPlaying) "PLAY" else "PAUSE",
                                    formerSongId = activeTrack.id,
                                    targetSongId = activeTrack.id,
                                    progressMs = cur.positionMs,
                                    isPlaying = cur.isPlaying,
                                    clientSeq = nextSeq
                                )
                            }
                        }
                    }
                    broadcastHostProgress()
                    scope.launch(Dispatchers.IO) {
                        delay(1_500L)
                        if (_room.value?.roomId == roomId) {
                            broadcastHostProgress()
                        }
                    }
                }
                if (prevCount >= 2 && statusRes.room.members.size < 2) {
                    _roomClosedEvents.tryEmit("对方已离开一起听房间")
                }
            }
            is TogetherStatusResult.NetworkError -> {
                // 短暂网络波动不误判退出，等待下次轮询
            }
        }

        // 2. 拉取房间专属共享歌单与对方实时播控状态
        val snapshot = runCatching { ncmClient.listenTogether.fetchSyncSnapshot(roomId) }.getOrNull()
        if (snapshot != null) {
            if (snapshot.playlistVersion > playlistVersion) {
                playlistVersion = snapshot.playlistVersion
            }
            if (snapshot.members.size > (_room.value?.members?.size ?: 0)) {
                _room.value = _room.value?.copy(members = snapshot.members)
            }

            // 同步专属共同歌单（避开刚做完本地增删的 3 秒窗口防止被旧列表覆盖）
            val now = System.currentTimeMillis()
            if (now - lastLocalPlaylistEditMs >= 3_000L &&
                snapshot.displayListIds.isNotEmpty() &&
                snapshot.displayListIds != lastSyncedQueueIds
            ) {
                val tracks = runCatching {
                    ncmClient.song.fetchTrackDetailsBatched(snapshot.displayListIds)
                }.getOrDefault(emptyList())
                if (tracks.isNotEmpty()) {
                    lastSyncedQueueIds = snapshot.displayListIds
                    _sharedQueue.value = tracks
                }
            }
        }

        // 3. 合并心跳与快照播控态，同步对方的切歌 / 暂停 / 播放 / 进度
        // 等待好友加入阶段（房间人数 < 2）绝不回滚本地进度，避免单人等待时被初始进度反复拉回
        val memberCount = _room.value?.members?.size ?: 0
        if (memberCount < 2) return

        val now = System.currentTimeMillis()
        if (now - lastLocalActionMs < 2_500L) return

        val snapPlay = snapshot?.playInfo
        val playInfo = when {
            snapPlay != null && heartbeatPlayInfo != null -> {
                if (heartbeatPlayInfo.clientSeq > snapPlay.clientSeq) heartbeatPlayInfo
                else if (snapPlay.songId > 0L) snapPlay
                else heartbeatPlayInfo
            }
            snapPlay != null -> snapPlay
            heartbeatPlayInfo != null -> heartbeatPlayInfo
            roomSongId > 0L && playerController.playerState.value.currentTrack?.id != roomSongId -> {
                com.cloudmusic.md3.core.model.ListenTogetherPlayInfo(
                    roomId = roomId,
                    songId = roomSongId,
                    isPlaying = true,
                    progressMs = 0L,
                    clientSeq = 0L
                )
            }
            else -> null
        } ?: return

        val currentState = playerController.playerState.value
        // 播放器正在缓冲中时不反复触发暂停/播放/拉进度，彻底杜绝无限循环
        if (currentState.isBuffering) return

        val sameSong = playInfo.songId <= 0L || playInfo.songId == currentState.currentTrack?.id
        val isNewSeq = playInfo.clientSeq > 0L && playInfo.clientSeq > lastAppliedRemoteSeq
        val isInitialSync = !hasCompletedInitialSync
        val remotePlayingChanged = lastRemotePlaying != null && playInfo.isPlaying != lastRemotePlaying

        // 检测对方是否主动拖动了进度条：
        // 必须满足「服务端返回的 progress 与上次观测值确实发生了变化 (>500ms) 且不等于已应用过的静态快照进度」，彻底防止服务端重复返回同一静态进度节点导致反复回溯！
        val remoteProgressChanged = lastObservedRemoteProgressMs >= 0L &&
            kotlin.math.abs(playInfo.progressMs - lastObservedRemoteProgressMs) > 500L
        val isFreshProgressTarget = playInfo.progressMs > 0L &&
            kotlin.math.abs(playInfo.progressMs - lastAppliedRemoteProgressMs) > 500L

        val remoteSeekDetected = if (
            sameSong &&
            remoteProgressChanged &&
            isFreshProgressTarget &&
            lastObservedRemoteSongId == (currentState.currentTrack?.id ?: 0L)
        ) {
            val elapsedMs = (now - lastObservedRemoteAtMs).coerceIn(0L, 15_000L)
            val expectedRemoteMs = if (lastRemotePlaying == false) {
                lastObservedRemoteProgressMs
            } else {
                lastObservedRemoteProgressMs + elapsedMs
            }
            kotlin.math.abs(playInfo.progressMs - expectedRemoteMs) > 4_000L &&
                kotlin.math.abs(playInfo.progressMs - currentState.positionMs) > 3_500L
        } else {
            false
        }

        if (playInfo.progressMs > 0L) {
            lastObservedRemoteSongId = if (playInfo.songId > 0L) playInfo.songId else (currentState.currentTrack?.id ?: 0L)
            lastObservedRemoteProgressMs = playInfo.progressMs
            lastObservedRemoteAtMs = now
        }

        // 始终同步推进本地 clientSeq，防止低于服务端序号导致拖动/播控被官方端忽略
        if (playInfo.clientSeq > clientSeq) {
            clientSeq = playInfo.clientSeq
        }
        if (isNewSeq) {
            lastAppliedRemoteSeq = playInfo.clientSeq
            lastCommandWasLocal = false
        }

        // 本地刚执行完拖动/暂停/切歌的 5.5 秒内，忽略对方尚未刷新完的旧心跳，只放行「换歌」或「严格更新的对方指令序号」
        if (now - lastLocalActionMs < 5_500L && sameSong && !isNewSeq) {
            return
        }

        if (!sameSong && playInfo.songId > 0L) {
            hasCompletedInitialSync = true
            lastRemoteSyncMs = now
            lastRemotePlaying = playInfo.isPlaying
            lastCommandWasLocal = false
            val queue = _sharedQueue.value
            val inQueueIdx = queue.indexOfFirst { it.id == playInfo.songId }
            val targetProgress = playInfo.progressMs.coerceAtLeast(0L)
            val targetPlaying = playInfo.isPlaying
            if (inQueueIdx >= 0) {
                scope.launch {
                    playerController.playTracksDirect(
                        tracks = queue,
                        startIndex = inQueueIdx,
                        startPositionMs = targetProgress,
                        autoPlay = targetPlaying
                    )
                }
            } else {
                val fetched = runCatching {
                    ncmClient.song.fetchTrackDetailsBatched(listOf(playInfo.songId))
                }.getOrDefault(emptyList())
                fetched.firstOrNull()?.let { remoteTrack ->
                    scope.launch {
                        playerController.playTracksDirect(
                            tracks = listOf(remoteTrack),
                            startIndex = 0,
                            startPositionMs = targetProgress,
                            autoPlay = targetPlaying
                        )
                    }
                }
            }
            return
        }

        // 同一首歌：在「首次对齐 / 收到新指令序号 / 远端播放态变化 / 检测到对方拖动进度」时立刻同步
        if (isInitialSync || isNewSeq || remotePlayingChanged || remoteSeekDetected) {
            hasCompletedInitialSync = true
            lastRemotePlaying = playInfo.isPlaying
            lastCommandWasLocal = false
            if (playInfo.isPlaying != currentState.isPlaying) {
                lastRemoteSyncMs = now
                scope.launch { playerController.setPlaying(playInfo.isPlaying) }
            }
            if (isFreshProgressTarget && kotlin.math.abs(playInfo.progressMs - currentState.positionMs) > 2_500L) {
                lastRemoteSyncMs = now
                lastAppliedRemoteProgressMs = playInfo.progressMs
                scope.launch { playerController.seekTo(playInfo.progressMs) }
            }
            return
        }

        // 被动漂移校准：仅在远端进度确实在推进（非静态快照）、非本地主动操作方且满足冷却与 8 秒偏差时轻校准
        if (!lastCommandWasLocal &&
            remoteProgressChanged &&
            isFreshProgressTarget &&
            now - lastRemoteSyncMs >= 10_000L &&
            now - lastLocalActionMs >= 8_000L &&
            kotlin.math.abs(playInfo.progressMs - currentState.positionMs) > 8_000L
        ) {
            lastRemoteSyncMs = now
            lastAppliedRemoteProgressMs = playInfo.progressMs
            scope.launch { playerController.seekTo(playInfo.progressMs) }
        }
    }
}
