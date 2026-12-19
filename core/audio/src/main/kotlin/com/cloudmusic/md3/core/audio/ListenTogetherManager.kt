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

    /** 房间被对方结束时的事件通知 */
    private val _roomClosedEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val roomClosedEvents: SharedFlow<String> = _roomClosedEvents.asSharedFlow()

    private var syncJob: Job? = null
    private var clientSeq: Long = 1L
    private var playlistVersion: Long = 1L
    private var lastLocalActionMs: Long = 0L
    private var lastLocalPlaylistEditMs: Long = 0L
    private var lastSyncedQueueIds: List<Long> = emptyList()
    private var lastAppliedRemoteSeq: Long = -1L

    init {
        if (ncmClient.isLoggedIn) {
            scope.launch(Dispatchers.IO) {
                when (val res = ncmClient.listenTogether.fetchStatusResult()) {
                    is TogetherStatusResult.InRoom -> {
                        _room.value = res.room
                        startSyncLoop(res.room.roomId)
                    }
                    else -> Unit
                }
            }
        }
    }

    /** 创建官方一起听房间（初始共同歌单仅放入当前播放歌曲，简洁清爽） */
    suspend fun createRoom(inviterId: Long): Result<ListenTogetherRoom> {
        val track = playerController.playerState.value.currentTrack
            ?: return Result.failure(IllegalStateException("请先播放一首歌曲再开启一起听"))
        _isBusy.value = true
        return runCatching {
            val created = ncmClient.listenTogether.createRoom(track.id, inviterId)
            playlistVersion = 1L
            clientSeq = 1L
            lastAppliedRemoteSeq = -1L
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

            // 正式调用 /api/listentogether/accept 加入房间
            ncmClient.listenTogether.acceptRoom(roomId, inviterId)
            lastAppliedRemoteSeq = -1L
            lastLocalActionMs = 0L
            lastLocalPlaylistEditMs = 0L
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

    /** 在一起听共同歌单内切换播放曲目并同步给对方 */
    fun playSharedTrack(track: Track) {
        val formerId = playerController.playerState.value.currentTrack?.id ?: track.id
        val queue = _sharedQueue.value.ifEmpty { listOf(track) }
        val idx = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        lastLocalActionMs = System.currentTimeMillis()
        playerController.playTracks(queue, idx)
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

    /** 上报本地播控操作（PLAY / PAUSE / SEEK / GOTO）给房间对方 */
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
        val fromId = formerSongId ?: st.currentTrack?.id ?: targetId
        val progressMs = overrideProgressMs ?: st.positionMs
        val isPlaying = overridePlaying ?: st.isPlaying
        lastLocalActionMs = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.listenTogether.reportPlayCommand(
                    roomId = active.roomId,
                    commandType = commandType,
                    formerSongId = fromId,
                    targetSongId = targetId,
                    progressMs = progressMs,
                    isPlaying = isPlaying,
                    clientSeq = ++clientSeq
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
        val sameSong = playInfo.songId <= 0L || playInfo.songId == currentState.currentTrack?.id

        if (playInfo.clientSeq > 0L && playInfo.clientSeq == lastAppliedRemoteSeq && sameSong) {
            if (playInfo.isPlaying != currentState.isPlaying) {
                scope.launch { playerController.setPlaying(playInfo.isPlaying) }
            }
            if (playInfo.progressMs > 0L && kotlin.math.abs(playInfo.progressMs - currentState.positionMs) > 4_000L) {
                scope.launch { playerController.seekTo(playInfo.progressMs) }
            }
            return
        }
        if (playInfo.clientSeq > 0L) {
            lastAppliedRemoteSeq = playInfo.clientSeq
        }

        if (!sameSong && playInfo.songId > 0L) {
            val queue = _sharedQueue.value
            val inQueueIdx = queue.indexOfFirst { it.id == playInfo.songId }
            val targetProgress = playInfo.progressMs
            val targetPlaying = playInfo.isPlaying
            if (inQueueIdx >= 0) {
                scope.launch {
                    playerController.playTracks(queue, inQueueIdx)
                    if (targetProgress > 2_000L) {
                        delay(450L)
                        playerController.seekTo(targetProgress)
                    }
                    if (!targetPlaying) {
                        delay(450L)
                        playerController.setPlaying(false)
                    }
                }
            } else {
                val fetched = runCatching {
                    ncmClient.song.fetchTrackDetailsBatched(listOf(playInfo.songId))
                }.getOrDefault(emptyList())
                fetched.firstOrNull()?.let { remoteTrack ->
                    scope.launch {
                        playerController.playTracks(listOf(remoteTrack), 0)
                        if (targetProgress > 2_000L) {
                            delay(450L)
                            playerController.seekTo(targetProgress)
                        }
                        if (!targetPlaying) {
                            delay(450L)
                            playerController.setPlaying(false)
                        }
                    }
                }
            }
        } else {
            if (playInfo.isPlaying != currentState.isPlaying) {
                scope.launch { playerController.setPlaying(playInfo.isPlaying) }
            }
            if (playInfo.progressMs > 0L && kotlin.math.abs(playInfo.progressMs - currentState.positionMs) > 3_500L) {
                scope.launch { playerController.seekTo(playInfo.progressMs) }
            }
        }
    }
}
