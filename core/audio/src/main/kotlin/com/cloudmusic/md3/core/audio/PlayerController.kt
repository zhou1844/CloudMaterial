package com.cloudmusic.md3.core.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.cloudmusic.md3.core.audio.fx.AudioEffectsController
import com.cloudmusic.md3.core.audio.service.CloudMusicPlaybackService
import com.cloudmusic.md3.core.database.dao.DownloadDao
import com.cloudmusic.md3.core.database.dao.EqPresetDao
import com.cloudmusic.md3.core.database.entity.CustomEqPresetEntity
import com.cloudmusic.md3.core.datastore.UserPreferencesRepository
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.AudioEffectConfig
import com.cloudmusic.md3.core.model.AudioQuality
import com.cloudmusic.md3.core.model.EqPreset
import com.cloudmusic.md3.core.model.LyricDocument
import com.cloudmusic.md3.core.model.PlayMode
import com.cloudmusic.md3.core.model.PlaybackSource
import com.cloudmusic.md3.core.model.PlaybackUrl
import com.cloudmusic.md3.core.model.PlayerState
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/** 全局单例播放控制器：管理音源解析、进度、歌词、高潮与音效 */
@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exoPlayer: ExoPlayer,
    private val ncmClient: NcmClient,
    private val prefsRepo: UserPreferencesRepository,
    private val downloadDao: DownloadDao,
    private val eqPresetDao: EqPresetDao,
    private val effectsController: AudioEffectsController
) {
    private val log = CloudLogger.tagged("core:audio:controller")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playerState = MutableStateFlow(PlayerState())
    val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    private val _lyrics = MutableStateFlow<LyricDocument?>(null)
    val lyrics: StateFlow<LyricDocument?> = _lyrics.asStateFlow()

    private val _audioEffectConfig = MutableStateFlow(AudioEffectConfig())
    val audioEffectConfig: StateFlow<AudioEffectConfig> = _audioEffectConfig.asStateFlow()

    val customEqPresets: Flow<List<EqPreset>> = eqPresetDao.observeCustomPresets()
        .map { list -> list.map { it.toDomain() } }

    /** 本机离线听歌历史记录（播一首记一首，纯本地 JSON 持久化，不联网） */
    private val historyJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
    private val historyFile: java.io.File get() = java.io.File(context.filesDir, "local_play_history.json")
    private val lastPlaybackFile: java.io.File get() = java.io.File(context.filesDir, "last_playback_state.json")
    @Volatile
    private var lastPlaybackSavedAtMs: Long = 0L
    private val _playHistory = MutableStateFlow<List<Track>>(emptyList())
    val playHistory: StateFlow<List<Track>> = _playHistory.asStateFlow()

    /** 播放倍速（0.5x ~ 2.0x，默认 1.0x） */
    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    /** 定时关闭剩余毫秒数（null 表示未开启倒计时） */
    private val _sleepTimerRemainingMs = MutableStateFlow<Long?>(null)
    val sleepTimerRemainingMs: StateFlow<Long?> = _sleepTimerRemainingMs.asStateFlow()

    /** 是否播完当前歌曲后自动暂停 */
    private val _sleepTimerStopAfterTrack = MutableStateFlow(false)
    val sleepTimerStopAfterTrack: StateFlow<Boolean> = _sleepTimerStopAfterTrack.asStateFlow()

    private var loadTrackJob: Job? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var mediaControllerBound: Boolean = false

    init {
        loadLocalPlayHistory()
        restoreLastPlaybackState()
        observePreferences()
        attachExoPlayerListener()
    }

    /** 启动时恢复上次退出前的播放曲目、队列与进度（保持暂停态，绝不自动播放） */
    private fun restoreLastPlaybackState() {
        scope.launch(Dispatchers.IO) {
            val savedObj = runCatching {
                if (!lastPlaybackFile.exists()) return@runCatching null
                org.json.JSONObject(lastPlaybackFile.readText())
            }.getOrNull() ?: return@launch

            val queue = runCatching {
                val rawQueue = savedObj.optString("queueJson")
                if (rawQueue.isBlank()) emptyList()
                else historyJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Track.serializer()), rawQueue)
            }.getOrDefault(emptyList())
            if (queue.isEmpty()) return@launch

            val safeIdx = savedObj.optInt("currentIndex", 0).coerceIn(0, queue.lastIndex)
            val restoredTrack = queue[safeIdx]
            val restoredDuration = savedObj.optLong("durationMs", 0L).takeIf { it > 0L } ?: restoredTrack.durationMs
            val restoredPos = savedObj.optLong("positionMs", 0L).coerceIn(0L, restoredDuration.coerceAtLeast(0L))

            var applied = false
            _playerState.update { cur ->
                if (cur.currentTrack != null) cur
                else {
                    applied = true
                    cur.copy(
                        queue = queue,
                        currentIndex = safeIdx,
                        currentTrack = restoredTrack,
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = restoredPos,
                        durationMs = restoredDuration
                    )
                }
            }
            if (applied) {
                log.i("Restored last playback state: track=${restoredTrack.name}, pos=${restoredPos}ms (paused)")
                // 静默预载歌词与高潮点（不触发播放）
                val localRecord = runCatching { downloadDao.getByTrackId(restoredTrack.id) }.getOrNull()
                val offlineLyrics = localRecord?.lyricsJson?.let { raw ->
                    runCatching { historyJson.decodeFromString<LyricDocument>(raw) }.getOrNull()
                }
                val lyricsDoc = offlineLyrics ?: runCatching { ncmClient.song.fetchLyrics(restoredTrack.id) }.getOrNull()
                if (_playerState.value.currentTrack?.id == restoredTrack.id && lyricsDoc != null) {
                    _lyrics.value = lyricsDoc
                }
                val chorus = runCatching { ncmClient.song.fetchChorusSegments(restoredTrack.id) }.getOrDefault(emptyList())
                if (_playerState.value.currentTrack?.id == restoredTrack.id && chorus.isNotEmpty()) {
                    _playerState.update { it.copy(chorusSegments = chorus) }
                }
            }
        }
    }

    /** 持久化当前播放曲目、队列与进度到本地 */
    private fun saveLastPlaybackState(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPlaybackSavedAtMs < 3_500L) return
        val state = _playerState.value
        val activeTrack = state.currentTrack ?: return
        lastPlaybackSavedAtMs = now
        val rawQueue = state.queue.ifEmpty { listOf(activeTrack) }
        val safeIdx = state.currentIndex.coerceIn(0, rawQueue.lastIndex)
        // 控制持久化队列长度在 200 首以内并确保当前曲目在窗口内
        val (trimmedQueue, trimmedIdx) = if (rawQueue.size <= 200) {
            rawQueue to safeIdx
        } else {
            val start = (safeIdx - 50).coerceAtLeast(0).coerceAtMost(rawQueue.size - 200)
            rawQueue.subList(start, start + 200) to (safeIdx - start)
        }
        val posMs = state.positionMs.coerceAtLeast(0L)
        val durMs = state.durationMs.coerceAtLeast(activeTrack.durationMs)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val queueJson = historyJson.encodeToString(
                    kotlinx.serialization.builtins.ListSerializer(Track.serializer()),
                    trimmedQueue
                )
                val obj = org.json.JSONObject()
                    .put("currentIndex", trimmedIdx)
                    .put("positionMs", posMs)
                    .put("durationMs", durMs)
                    .put("queueJson", queueJson)
                lastPlaybackFile.writeText(obj.toString())
            }
        }
    }

    private fun loadLocalPlayHistory() {
        scope.launch(Dispatchers.IO) {
            val loaded = runCatching {
                if (historyFile.exists()) {
                    historyJson.decodeFromString<List<Track>>(historyFile.readText())
                } else emptyList()
            }.getOrDefault(emptyList())
            _playHistory.value = loaded
        }
    }

    private fun recordLocalPlayHistory(track: Track) {
        val next = (listOf(track) + _playHistory.value.filterNot { it.id == track.id }).take(200)
        _playHistory.value = next
        scope.launch(Dispatchers.IO) {
            runCatching {
                historyFile.writeText(historyJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(Track.serializer()), next))
            }
        }
    }

    fun clearPlayHistory() {
        _playHistory.value = emptyList()
        scope.launch(Dispatchers.IO) {
            runCatching { if (historyFile.exists()) historyFile.delete() }
        }
    }

    private fun observePreferences() {
        scope.launch {
            val initial = prefsRepo.preferences.first()
            _playerState.update {
                it.copy(
                    preferredQuality = initial.preferredQuality,
                    playMode = initial.playMode
                )
            }
            _audioEffectConfig.value = initial.audioEffectConfig
            effectsController.applyConfig(initial.audioEffectConfig)
        }
        // 实时监听「允许与其他应用同时播放」开关，热更新 ExoPlayer 音频焦点策略
        scope.launch {
            prefsRepo.preferences
                .map { it.allowMixWithOtherApps }
                .distinctUntilChanged()
                .collect { allowMix ->
                    val attrs = AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build()
                    exoPlayer.setAudioAttributes(attrs, !allowMix)
                    log.i("Audio focus policy updated: allowMixWithOtherApps=$allowMix")
                }
        }
    }

    @OptIn(UnstableApi::class)
    private fun attachExoPlayerListener() {
        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                effectsController.attachToSession(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playerState.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    startProgressPolling()
                } else {
                    stopProgressPolling()
                    saveLastPlaybackState(force = true)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val duration = exoPlayer.duration.takeIf { it > 0L }
                    ?: _playerState.value.currentTrack?.durationMs
                    ?: 0L
                _playerState.update {
                    it.copy(isBuffering = buffering, durationMs = duration)
                }
                if (playbackState == Player.STATE_ENDED) {
                    onTrackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                log.e("ExoPlayer playback error: ${error.errorCodeName}", error)
                _playerState.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "播放出错：${error.localizedMessage ?: error.errorCodeName}"
                    )
                }
            }
        })
    }

    /** 外部点击播放拦截器（一起听进行中时，外部点歌改为加入一起听共同列表而非打断当前播放） */
    var onExternalPlayIntercept: ((Track) -> Boolean)? = null

    /** 非一起听状态下，外部点击歌曲开始播放后回调（用于按设置自动平滑展开全屏播放页） */
    var onExternalPlayStarted: (() -> Unit)? = null

    fun playTracks(
        tracks: List<Track>,
        startIndex: Int = 0,
        source: PlaybackSource = PlaybackSource.ONLINE
    ) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val target = tracks[safeIndex]
        if (onExternalPlayIntercept?.invoke(target) == true) return
        playTracksDirect(tracks, safeIndex, startPositionMs = 0L, autoPlay = true, source = source)
        onExternalPlayStarted?.invoke()
    }

    /** 绕过外部拦截直接播放（供一起听内部切歌与远端同步使用，支持精确起播位置与自动播放控制） */
    fun playTracksDirect(
        tracks: List<Track>,
        startIndex: Int = 0,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true,
        source: PlaybackSource = PlaybackSource.ONLINE
    ) {
        if (tracks.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val target = tracks[safeIndex]
        val existing = _playerState.value

        // 再次点击当前曲目不从头重播
        if (existing.currentTrack?.id == target.id && startPositionMs == 0L && autoPlay) {
            _playerState.update { it.copy(queue = tracks, currentIndex = safeIndex, playbackSource = source) }
            if (!exoPlayer.isPlaying) {
                if (exoPlayer.playbackState == Player.STATE_IDLE) {
                    loadAndPlay(target, startPositionMs = existing.positionMs, autoPlay = true)
                } else {
                    exoPlayer.play()
                }
            }
            return
        }

        _playerState.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIndex,
                currentTrack = target,
                positionMs = startPositionMs,
                durationMs = target.durationMs,
                chorusSegments = emptyList(),
                playbackSource = source,
                errorMessage = null
            )
        }
        loadAndPlay(target, startPositionMs = startPositionMs, autoPlay = autoPlay)
        saveLastPlaybackState(force = true)
    }

    /** 静默更新播放队列与当前索引（不打断当前播放，供漫游后台预加载使用） */
    fun updateQueueSilently(tracks: List<Track>, currentIndex: Int) {
        if (tracks.isEmpty()) return
        val safeIdx = currentIndex.coerceIn(0, tracks.lastIndex)
        _playerState.update { it.copy(queue = tracks, currentIndex = safeIdx) }
    }

    fun playTrack(track: Track) {
        if (onExternalPlayIntercept?.invoke(track) == true) return
        val currentQueue = _playerState.value.queue
        val existingIdx = currentQueue.indexOfFirst { it.id == track.id }
        if (existingIdx >= 0) {
            playTracksDirect(currentQueue, existingIdx)
        } else {
            val newQueue = listOf(track) + currentQueue
            playTracksDirect(newQueue, 0)
        }
        onExternalPlayStarted?.invoke()
    }

    fun togglePlayPause() {
        val state = _playerState.value
        if (!state.hasActiveTrack) return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            val activeTrack = state.currentTrack
            if (exoPlayer.playbackState == Player.STATE_IDLE && activeTrack != null) {
                loadAndPlay(activeTrack, startPositionMs = state.positionMs)
            } else {
                exoPlayer.play()
            }
        }
    }

    /** 显式设置播放或暂停态（供一起听双向同步使用，避免 toggle 竞态反转） */
    fun setPlaying(playing: Boolean) {
        val state = _playerState.value
        if (!state.hasActiveTrack) return
        if (playing) {
            if (!exoPlayer.isPlaying) {
                val activeTrack = state.currentTrack
                if (exoPlayer.playbackState == Player.STATE_IDLE && activeTrack != null) {
                    loadAndPlay(activeTrack, startPositionMs = state.positionMs)
                } else {
                    exoPlayer.play()
                }
            }
        } else {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        if (exoPlayer.playbackState != Player.STATE_IDLE) {
            exoPlayer.seekTo(clamped)
        }
        _playerState.update { it.copy(positionMs = clamped) }
        saveLastPlaybackState(force = true)
    }

    fun skipNext() {
        val state = _playerState.value
        if (state.queue.isEmpty()) return
        val nextIndex = when (state.playMode) {
            PlayMode.SHUFFLE -> {
                if (state.queue.size == 1) 0
                else {
                    var candidate = Random.nextInt(state.queue.size)
                    if (candidate == state.currentIndex) candidate = (candidate + 1) % state.queue.size
                    candidate
                }
            }
            PlayMode.SEQUENCE, PlayMode.SINGLE -> (state.currentIndex + 1) % state.queue.size
        }
        playTracks(state.queue, nextIndex)
    }

    fun skipPrevious() {
        val state = _playerState.value
        if (state.queue.isEmpty()) return
        if (state.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        val prevIndex = if (state.currentIndex <= 0) state.queue.lastIndex else state.currentIndex - 1
        playTracks(state.queue, prevIndex)
    }

    fun cyclePlayMode() {
        val nextMode = _playerState.value.playMode.next()
        _playerState.update { it.copy(playMode = nextMode) }
        scope.launch { prefsRepo.setPlayMode(nextMode) }
        log.i("PlayMode switched to ${nextMode.label}")
    }

    /** 切换音质并在当前进度热切音源 */
    fun setPreferredQuality(quality: AudioQuality) {
        val current = _playerState.value
        if (current.preferredQuality == quality) return
        _playerState.update { it.copy(preferredQuality = quality) }
        scope.launch { prefsRepo.setPreferredQuality(quality) }
        log.i("Preferred quality changed to ${quality.label}")

        current.currentTrack?.let { activeTrack ->
            val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
            loadAndPlay(activeTrack, startPositionMs = resumePos, forceNetwork = true)
        }
    }

    /** 乐观更新当前曲目与队列的喜欢状态 */
    fun updateTrackLikedLocally(trackId: Long, liked: Boolean) {
        _playerState.update { state ->
            state.copy(
                currentTrack = state.currentTrack?.let {
                    if (it.id == trackId) it.copy(isLiked = liked) else it
                },
                queue = state.queue.map {
                    if (it.id == trackId) it.copy(isLiked = liked) else it
                }
            )
        }
    }

    fun updateAudioEffect(config: AudioEffectConfig) {
        _audioEffectConfig.value = config
        effectsController.applyConfig(config)
        scope.launch { prefsRepo.setAudioEffectConfig(config) }
    }

    fun applyEqPreset(preset: EqPreset) {
        val enabled = preset.id != "flat" ||
            preset.bandGainsDb.any { it != 0f } ||
            preset.bassBoostLevel > 0f ||
            preset.virtualizerLevel > 0f
        updateAudioEffect(
            AudioEffectConfig(
                enabled = enabled,
                activePresetId = preset.id,
                bandGainsDb = preset.bandGainsDb,
                bassBoostLevel = preset.bassBoostLevel,
                virtualizerLevel = preset.virtualizerLevel
            )
        )
    }

    fun saveCustomEqPreset(name: String) {
        val cfg = _audioEffectConfig.value
        val preset = EqPreset(
            id = "custom_${System.currentTimeMillis()}",
            name = name.trim().ifEmpty { "自定义音效" },
            bandGainsDb = cfg.bandGainsDb,
            bassBoostLevel = cfg.bassBoostLevel,
            virtualizerLevel = cfg.virtualizerLevel,
            isBuiltIn = false
        )
        scope.launch(Dispatchers.IO) {
            eqPresetDao.upsert(CustomEqPresetEntity.fromDomain(preset))
        }
        updateAudioEffect(cfg.copy(activePresetId = preset.id))
    }

    /** 设置播放倍速（0.5x ~ 2.0x） */
    fun setPlaybackSpeed(speed: Float) {
        val clamped = (Math.round(speed.coerceIn(0.5f, 2.0f) * 20f) / 20f)
        _playbackSpeed.value = clamped
        exoPlayer.setPlaybackSpeed(clamped)
        log.i("Playback speed set to ${clamped}x")
    }

    /** 设置定时关闭（按分钟倒计时，到期自动暂停播放） */
    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        _sleepTimerStopAfterTrack.value = false
        if (minutes <= 0) {
            _sleepTimerRemainingMs.value = null
            return
        }
        val endAtMs = System.currentTimeMillis() + minutes * 60_000L
        _sleepTimerRemainingMs.value = minutes * 60_000L
        sleepTimerJob = scope.launch {
            while (true) {
                val left = endAtMs - System.currentTimeMillis()
                if (left <= 0L) {
                    _sleepTimerRemainingMs.value = null
                    exoPlayer.pause()
                    log.i("Sleep timer expired, playback paused")
                    break
                }
                _sleepTimerRemainingMs.value = left
                delay(1_000L)
            }
        }
    }

    /** 设置播完当前歌曲后自动暂停 */
    fun setSleepTimerAfterCurrentTrack() {
        sleepTimerJob?.cancel()
        _sleepTimerRemainingMs.value = null
        _sleepTimerStopAfterTrack.value = true
        log.i("Sleep timer set to stop after current track")
    }

    /** 取消定时关闭 */
    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _sleepTimerRemainingMs.value = null
        _sleepTimerStopAfterTrack.value = false
    }

    private fun onTrackEnded() {
        if (_sleepTimerStopAfterTrack.value) {
            _sleepTimerStopAfterTrack.value = false
            exoPlayer.pause()
            exoPlayer.seekTo(0L)
            log.i("Stopped playback after current track (sleep timer)")
            return
        }
        val state = _playerState.value
        if (state.playMode == PlayMode.SINGLE) {
            exoPlayer.seekTo(0L)
            exoPlayer.play()
        } else {
            skipNext()
        }
    }

    @OptIn(UnstableApi::class)
    private fun loadAndPlay(
        track: Track,
        startPositionMs: Long,
        forceNetwork: Boolean = false,
        autoPlay: Boolean = true
    ) {
        loadTrackJob?.cancel()
        _lyrics.value = null
        _playerState.update { it.copy(isBuffering = true, errorMessage = null) }
        recordLocalPlayHistory(track)

        loadTrackJob = scope.launch {
            val loadStartMs = System.currentTimeMillis()
            try {
                val localRecord = withContext(Dispatchers.IO) { downloadDao.getByTrackId(track.id) }
                val offlineLyrics = localRecord?.lyricsJson?.let { raw ->
                    runCatching { kotlinx.serialization.json.Json.decodeFromString<LyricDocument>(raw) }.getOrNull()
                }
                if (offlineLyrics != null) {
                    _lyrics.value = offlineLyrics
                }

                // 并行拉取高潮点与歌词
                val chorusDeferred = async(Dispatchers.IO) {
                    ncmClient.song.fetchChorusSegments(track.id)
                }
                val lyricDeferred = async(Dispatchers.IO) {
                    if (offlineLyrics != null) offlineLyrics
                    else runCatching { ncmClient.song.fetchLyrics(track.id) }.getOrNull()
                }

                val quality = _playerState.value.preferredQuality
                val resolvedUrl: PlaybackUrl = withContext(Dispatchers.IO) {
                    if (!forceNetwork && localRecord != null) {
                        return@withContext PlaybackUrl(
                            trackId = track.id,
                            url = localRecord.localUri,
                            bitrate = 0,
                            sizeBytes = localRecord.sizeBytes,
                            format = localRecord.format,
                            actualQuality = localRecord.quality,
                            isTrial = false
                        )
                    }
                    ncmClient.song.fetchPlaybackUrl(track.id, quality)
                }

                val mediaMetadata = MediaMetadata.Builder()
                    .setTitle(track.name)
                    .setArtist(track.artistText)
                    .setAlbumTitle(track.album.name)
                    .apply {
                        track.coverUrl?.let { setArtworkUri(Uri.parse(it)) }
                    }
                    .build()

                val mediaItem = MediaItem.Builder()
                    .setMediaId(track.id.toString())
                    .setUri(resolvedUrl.url)
                    .setMediaMetadata(mediaMetadata)
                    .build()

                // 避开点击歌曲展开播放页的前 260ms 主线程动画关键帧，防止 ExoPlayer/MediaCodec 初始化阻塞掉帧
                val elapsedMs = System.currentTimeMillis() - loadStartMs
                if (elapsedMs < 260L) {
                    delay(260L - elapsedMs)
                }

                ensureServiceStarted()
                exoPlayer.setMediaItem(mediaItem, startPositionMs)
                exoPlayer.prepare()
                if (autoPlay) {
                    exoPlayer.play()
                } else {
                    exoPlayer.pause()
                }
                effectsController.attachToSession(exoPlayer.audioSessionId)

                _playerState.update {
                    it.copy(
                        activePlaybackUrl = resolvedUrl,
                        isBuffering = false
                    )
                }
                log.i("Playing track=${track.id} (${track.name}) quality=${resolvedUrl.actualQuality.shortBadge} format=${resolvedUrl.format}")

                val chorus = chorusDeferred.await()
                _playerState.update { it.copy(chorusSegments = chorus) }
                _lyrics.value = lyricDeferred.await()
            } catch (t: Throwable) {
                log.e("Failed loading track=${track.id}: ${t.message}", t)
                _playerState.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = t.message ?: "无法加载歌曲音源"
                    )
                }
            }
        }
    }

    private fun ensureServiceStarted() {
        if (mediaControllerBound) return
        mediaControllerBound = true
        // 通过 MediaController 绑定播放服务以展示系统媒体通知卡片
        // 避免后台启动前台服务异常
        runCatching {
            val token = SessionToken(context, ComponentName(context, CloudMusicPlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener(
                {
                    runCatching { future.get() }
                        .onSuccess { log.i("MediaController bound to CloudMusicPlaybackService (notification card active)") }
                        .onFailure {
                            mediaControllerBound = false
                            log.w("MediaController bind failed: ${it.message}")
                        }
                },
                ContextCompat.getMainExecutor(context)
            )
        }.onFailure {
            mediaControllerBound = false
            log.w("MediaController init failed: ${it.message}")
        }
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                _playerState.update {
                    it.copy(
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.takeIf { d -> d > 0L } ?: it.durationMs
                    )
                }
                saveLastPlaybackState(force = false)
                delay(60L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }
}
