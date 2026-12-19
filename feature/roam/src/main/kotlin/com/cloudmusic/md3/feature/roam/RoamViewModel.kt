package com.cloudmusic.md3.feature.roam

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RoamUiState(
    val isLoading: Boolean = false,
    val fmTracks: List<Track> = emptyList(),
    val currentFmIndex: Int = 0,
    val errorMessage: String? = null
) {
    val activeFmTrack: Track? get() = fmTracks.getOrNull(currentFmIndex)
    /** 漫游第一首歌不允许后退到不存在的上一首 */
    val canGoPrevious: Boolean get() = currentFmIndex > 0 && fmTracks.isNotEmpty()
}

@HiltViewModel
class RoamViewModel @Inject constructor(
    private val ncmClient: NcmClient,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:roam")
    private val _uiState = MutableStateFlow(RoamUiState())
    val uiState: StateFlow<RoamUiState> = _uiState.asStateFlow()

    @Volatile
    private var isFetchingBatch: Boolean = false

    init {
        loadNextBatch(autoPlay = false)
        // 监听播放器当前曲目变化（如自然播完或从队列面板切歌），保持漫游索引严格一致
        viewModelScope.launch {
            playerController.playerState
                .map { it.currentTrack?.id }
                .distinctUntilChanged()
                .collect { activeId ->
                    if (activeId == null) return@collect
                    val state = _uiState.value
                    val matchedIdx = state.fmTracks.indexOfFirst { it.id == activeId }
                    if (matchedIdx >= 0 && matchedIdx != state.currentFmIndex) {
                        _uiState.update { it.copy(currentFmIndex = matchedIdx) }
                        if (state.fmTracks.size - matchedIdx <= 2) {
                            loadNextBatch(autoPlay = false)
                        }
                    }
                }
        }
    }

    /** 首次进入漫游且无活跃播放时，自动从第 0 首起播 */
    fun ensureRoamStartedIfIdle() {
        val state = _uiState.value
        val playerState = playerController.playerState.value
        if (state.fmTracks.isEmpty()) return
        val currentId = playerState.currentTrack?.id
        if (currentId != null) {
            val idx = state.fmTracks.indexOfFirst { it.id == currentId }
            if (idx >= 0) {
                _uiState.update { it.copy(currentFmIndex = idx) }
                return
            }
        }
        if (!playerState.hasActiveTrack) {
            _uiState.update { it.copy(currentFmIndex = 0) }
            playerController.playTracks(state.fmTracks, 0)
        }
    }

    /** 拉取下一批私人漫游歌曲（带防重入锁与按 ID 去重） */
    fun loadNextBatch(autoPlay: Boolean = true, advanceToIndex: Int? = null) {
        if (isFetchingBatch) return
        isFetchingBatch = true
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { ncmClient.roam.fetchPersonalFm() }
                .onSuccess { batch ->
                    val prevTracks = _uiState.value.fmTracks
                    val existingIds = prevTracks.mapTo(HashSet(prevTracks.size)) { it.id }
                    val uniqueNew = batch.filter { it.id !in existingIds }
                    val merged = prevTracks + uniqueNew

                    if (merged.isNotEmpty()) {
                        val targetIdx = when {
                            advanceToIndex != null -> advanceToIndex.coerceIn(0, merged.lastIndex)
                            prevTracks.isEmpty() -> 0
                            else -> _uiState.value.currentFmIndex.coerceIn(0, merged.lastIndex)
                        }
                        _uiState.update {
                            it.copy(isLoading = false, fmTracks = merged, currentFmIndex = targetIdx)
                        }
                        if (autoPlay) {
                            playerController.playTracks(merged, targetIdx)
                        } else {
                            // 若当前正在播漫游列表，静默同步完整队列，不打断播放
                            val curId = playerController.playerState.value.currentTrack?.id
                            val curInMerged = curId?.let { id -> merged.indexOfFirst { it.id == id } } ?: -1
                            if (curInMerged >= 0) {
                                playerController.updateQueueSilently(merged, curInMerged)
                            }
                        }
                        log.i("Fetched ${uniqueNew.size} new Personal FM tracks (total=${merged.size})")
                    } else {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "暂无漫游歌曲，请确认已登录") }
                    }
                }
                .onFailure { err ->
                    log.e("Personal FM fetch failed", err)
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "私人漫游加载失败") }
                }
            isFetchingBatch = false
        }
    }

    /** 漫游上一首：第一首禁止后退，其余严格回到 currentFmIndex - 1 */
    fun previousFmTrack() {
        val state = _uiState.value
        if (state.fmTracks.isEmpty() || state.currentFmIndex <= 0) return
        val prevIdx = state.currentFmIndex - 1
        _uiState.update { it.copy(currentFmIndex = prevIdx) }
        playerController.playTracks(state.fmTracks, prevIdx)
    }

    /** 漫游下一首：严格递增至 currentFmIndex + 1，保证返回上一首后再点下一首仍是同一首 */
    fun nextFmTrack() {
        val state = _uiState.value
        if (state.fmTracks.isEmpty()) {
            loadNextBatch(autoPlay = true, advanceToIndex = 0)
            return
        }
        // 若当前播放器播放的还不是漫游列表中的歌（例如从普通歌单切过来），先从漫游第 0 首开始
        val activePlayerId = playerController.playerState.value.currentTrack?.id
        val inRoamIdx = activePlayerId?.let { id -> state.fmTracks.indexOfFirst { it.id == id } } ?: -1
        if (inRoamIdx < 0) {
            _uiState.update { it.copy(currentFmIndex = 0) }
            playerController.playTracks(state.fmTracks, 0)
            if (state.fmTracks.size <= 2) {
                loadNextBatch(autoPlay = false)
            }
            return
        }

        val nextIdx = inRoamIdx + 1
        if (nextIdx >= state.fmTracks.size) {
            loadNextBatch(autoPlay = true, advanceToIndex = nextIdx)
        } else {
            _uiState.update { it.copy(currentFmIndex = nextIdx) }
            playerController.playTracks(state.fmTracks, nextIdx)
            if (state.fmTracks.size - nextIdx <= 2) {
                loadNextBatch(autoPlay = false)
            }
        }
    }

    /** 不喜欢当前漫游歌曲：从漫游历史移出并切至下一首 */
    fun dislikeCurrentTrack() {
        val state = _uiState.value
        val track = state.activeFmTrack ?: return
        val curIdx = state.currentFmIndex
        val remaining = state.fmTracks.toMutableList().apply {
            if (curIdx in indices) removeAt(curIdx)
        }
        viewModelScope.launch {
            runCatching { ncmClient.roam.trashFmTrack(track.id) }
            log.i("Trashed FM track=${track.id}")
        }
        if (remaining.isEmpty()) {
            _uiState.update { it.copy(fmTracks = emptyList(), currentFmIndex = 0) }
            loadNextBatch(autoPlay = true, advanceToIndex = 0)
        } else {
            val nextIdx = curIdx.coerceIn(0, remaining.lastIndex)
            _uiState.update { it.copy(fmTracks = remaining, currentFmIndex = nextIdx) }
            playerController.playTracks(remaining, nextIdx)
            if (remaining.size - nextIdx <= 2) {
                loadNextBatch(autoPlay = false)
            }
        }
    }

    fun toggleLikeCurrentTrack() {
        val track = _uiState.value.activeFmTrack ?: return
        val newLike = !track.isLiked
        viewModelScope.launch {
            runCatching { ncmClient.account.setTrackLiked(track.id, newLike) }
                .onSuccess {
                    _uiState.update { s ->
                        s.copy(fmTracks = s.fmTracks.map { if (it.id == track.id) it.copy(isLiked = newLike) else it })
                    }
                    playerController.updateTrackLikedLocally(track.id, newLike)
                }
        }
    }
}
