package com.cloudmusic.md3.core.audio

import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.ListenTogetherRoom
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** 全局单例「一起听」同步管理器（跨播放页与歌单页共享房间状态与共同歌单） */
@Singleton
class ListenTogetherManager @Inject constructor(
    private val ncmClient: NcmClient,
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

    private var syncJob: Job? = null
    private var clientSeq: Long = 1L
    private var lastLocalActionMs: Long = 0L
    private var lastSyncedQueueIds: List<Long> = emptyList()

    init {
        if (ncmClient.isLoggedIn) {
            scope.launch(Dispatchers.IO) {
                runCatching { ncmClient.listenTogether.fetchStatus() }
                    .getOrNull()
                    ?.let { existing ->
                        _room.value = existing
                        startSyncLoop(existing.roomId)
                    }
            }
        }
    }

    /** 创建官方一起听房间 */
    suspend fun createRoom(inviterId: Long): Result<ListenTogetherRoom> {
        val track = playerController.playerState.value.currentTrack
            ?: return Result.failure(IllegalStateException("请先播放一首歌曲再开启一起听"))
        _isBusy.value = true
        return runCatching {
            val created = ncmClient.listenTogether.createRoom(track.id, inviterId)
            val initialQueue = playerController.playerState.value.queue.ifEmpty { listOf(track) }
            _sharedQueue.value = initialQueue
            lastSyncedQueueIds = initialQueue.map { it.id }
            runCatching {
                ncmClient.listenTogether.syncPlaylist(created.roomId, lastSyncedQueueIds, track.id, clientSeq++)
            }
            val hydrated = runCatching { ncmClient.listenTogether.fetchStatus() }.getOrNull()
                ?: runCatching { ncmClient.listenTogether.fetchRoomInfo(created.roomId) }.getOrNull()
                ?: created
            _room.value = hydrated
            startSyncLoop(hydrated.roomId)
            hydrated
        }.also { _isBusy.value = false }
    }

    /** 解析带中文的邀请链接/短链/房间号，并正式接受加入房间 */
    suspend fun joinRoomFromText(rawInput: String): Result<ListenTogetherRoom> {
        _isBusy.value = true
        return runCatching {
            val (roomId, inviterId) = ncmClient.listenTogether.resolveRoomFromShareText(rawInput)
                ?: error("未识别到有效的一起听链接或房间号")
            val joinable = ncmClient.listenTogether.checkRoom(roomId)
            if (!joinable) error("该房间已结束或不可加入")

            // 关键：必须调用 accept 正式加入房间，服务端才会将双方绑定到同一房间
            ncmClient.listenTogether.acceptRoom(roomId, inviterId)

            val joined = runCatching { ncmClient.listenTogether.fetchStatus() }.getOrNull()
                ?.takeIf { it.members.isNotEmpty() }
                ?: runCatching { ncmClient.listenTogether.fetchRoomInfo(roomId) }.getOrNull()
                ?: ListenTogetherRoom(roomId = roomId, inviterId = inviterId, status = "CONNECTED")

            _room.value = joined
            startSyncLoop(roomId)
            // 立刻拉一次房间共享歌单和播放进度
            syncRemoteSnapshot(roomId)
            joined
        }.also { _isBusy.value = false }
    }

    /** 结束/退出一起听房间 */
    fun endRoom() {
        val active = _room.value ?: return
        syncJob?.cancel()
        syncJob = null
        _room.value = null
        _sharedQueue.value = emptyList()
        lastSyncedQueueIds = emptyList()
        scope.launch(Dispatchers.IO) {
            runCatching { ncmClient.listenTogether.endRoom(active.roomId) }
        }
    }

    /** 从外部歌曲列表添加一首歌到一起听共同歌单 */
    fun addTrackToSharedQueue(track: Track): Boolean {
        val active = _room.value ?: return false
        val current = _sharedQueue.value
        val next = if (current.any { it.id == track.id }) current else current + track
        _sharedQueue.value = next
        lastSyncedQueueIds = next.map { it.id }
        lastLocalActionMs = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            val activeId = playerController.playerState.value.currentTrack?.id ?: track.id
            runCatching {
                ncmClient.listenTogether.syncPlaylist(active.roomId, lastSyncedQueueIds, activeId, clientSeq++)
            }
        }
        return true
    }

    /** 从一起听共同歌单移除一首歌 */
    fun removeTrackFromSharedQueue(trackId: Long) {
        val active = _room.value ?: return
        val next = _sharedQueue.value.filterNot { it.id == trackId }
        _sharedQueue.value = next
        lastSyncedQueueIds = next.map { it.id }
        lastLocalActionMs = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            val activeId = playerController.playerState.value.currentTrack?.id ?: next.firstOrNull()?.id ?: 0L
            runCatching {
                ncmClient.listenTogether.syncPlaylist(active.roomId, lastSyncedQueueIds, activeId, clientSeq++)
            }
        }
    }

    /** 在一起听共同歌单内切换播放曲目并同步给对方 */
    fun playSharedTrack(track: Track) {
        val queue = _sharedQueue.value.ifEmpty { listOf(track) }
        val idx = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        lastLocalActionMs = System.currentTimeMillis()
        playerController.playTracks(queue, idx)
        reportLocalCommand("GOTO", overrideTrackId = track.id, overrideProgressMs = 0L, overridePlaying = true)
    }

    /** 上报本地播控操作（PLAY / PAUSE / SEEK / GOTO）给房间对方 */
    fun reportLocalCommand(
        commandType: String,
        overrideTrackId: Long? = null,
        overrideProgressMs: Long? = null,
        overridePlaying: Boolean? = null
    ) {
        val active = _room.value ?: return
        val st = playerController.playerState.value
        val trackId = overrideTrackId ?: st.currentTrack?.id ?: return
        val progressMs = overrideProgressMs ?: st.positionMs
        val isPlaying = overridePlaying ?: st.isPlaying
        lastLocalActionMs = System.currentTimeMillis()

        scope.launch(Dispatchers.IO) {
            runCatching {
                ncmClient.listenTogether.reportPlayCommand(
                    roomId = active.roomId,
                    commandType = commandType,
                    trackId = trackId,
                    progressMs = progressMs,
                    isPlaying = isPlaying,
                    clientSeq = clientSeq++
                )
            }
        }
    }

    private fun startSyncLoop(roomId: String) {
        syncJob?.cancel()
        syncJob = scope.launch(Dispatchers.IO) {
            while (isActive && _room.value?.roomId == roomId) {
                runCatching { syncRemoteSnapshot(roomId) }
                delay(2_500L)
            }
        }
    }

    private suspend fun syncRemoteSnapshot(roomId: String) {
        val st = playerController.playerState.value
        st.currentTrack?.let { activeTrack ->
            runCatching {
                ncmClient.listenTogether.sendHeartbeat(
                    roomId = roomId,
                    songId = activeTrack.id,
                    isPlaying = st.isPlaying,
                    progressMs = st.positionMs
                )
            }
        }

        // 1. 同步房间成员（优先 status/get，成员不足 2 人时用 room/info/get 补全）
        val statusRoom = runCatching { ncmClient.listenTogether.fetchStatus() }.getOrNull()
        val infoRoom = if (statusRoom == null || statusRoom.members.size < 2) {
            runCatching { ncmClient.listenTogether.fetchRoomInfo(roomId) }.getOrNull()
        } else null
        val bestRoom = when {
            statusRoom != null && statusRoom.members.size >= (infoRoom?.members?.size ?: 0) -> statusRoom
            infoRoom != null -> infoRoom
            else -> _room.value
        }
        if (bestRoom != null && bestRoom.roomId == roomId) {
            _room.value = bestRoom
        }

        // 2. 同步双方共同歌单
        val remoteIds = runCatching { ncmClient.listenTogether.fetchSyncPlaylistIds(roomId) }.getOrDefault(emptyList())
        if (remoteIds.isNotEmpty() && remoteIds != lastSyncedQueueIds) {
            val tracks = runCatching { ncmClient.song.fetchTrackDetailsBatched(remoteIds) }.getOrDefault(emptyList())
            if (tracks.isNotEmpty()) {
                lastSyncedQueueIds = remoteIds
                _sharedQueue.value = tracks
            }
        }

        // 3. 若距离上次本地操作超过 2.8 秒，则将对方播控状态同步到本地
        if (System.currentTimeMillis() - lastLocalActionMs < 2_800L) return
        val playInfo = runCatching { ncmClient.listenTogether.fetchPlayInfo(roomId) }.getOrNull() ?: return
        if (playInfo.songId <= 0L) return

        val currentState = playerController.playerState.value
        if (playInfo.songId != currentState.currentTrack?.id) {
            val queue = _sharedQueue.value
            val inQueueIdx = queue.indexOfFirst { it.id == playInfo.songId }
            if (inQueueIdx >= 0) {
                scope.launch { playerController.playTracks(queue, inQueueIdx) }
            } else {
                val fetched = runCatching {
                    ncmClient.song.fetchTrackDetailsBatched(listOf(playInfo.songId))
                }.getOrDefault(emptyList())
                fetched.firstOrNull()?.let { remoteTrack ->
                    scope.launch { playerController.playTrack(remoteTrack) }
                }
            }
        } else {
            if (playInfo.isPlaying != currentState.isPlaying) {
                scope.launch { playerController.togglePlayPause() }
            }
            if (kotlin.math.abs(playInfo.progressMs - currentState.positionMs) > 3_500L) {
                scope.launch { playerController.seekTo(playInfo.progressMs) }
            }
        }
    }
}
