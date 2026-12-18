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
}

@HiltViewModel
class RoamViewModel @Inject constructor(
    private val ncmClient: NcmClient,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:roam")
    private val _uiState = MutableStateFlow(RoamUiState())
    val uiState: StateFlow<RoamUiState> = _uiState.asStateFlow()

    init {
        loadNextBatch(autoPlay = false)
    }

    fun loadNextBatch(autoPlay: Boolean = true) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { ncmClient.roam.fetchPersonalFm() }
                .onSuccess { batch ->
                    if (batch.isNotEmpty()) {
                        val merged = _uiState.value.fmTracks + batch
                        val startIdx = if (_uiState.value.fmTracks.isEmpty()) 0 else _uiState.value.currentFmIndex
                        _uiState.update {
                            it.copy(isLoading = false, fmTracks = merged, currentFmIndex = startIdx)
                        }
                        if (autoPlay) {
                            playerController.playTracks(merged, startIdx)
                        }
                        log.i("Fetched ${batch.size} Personal FM tracks")
                    } else {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "暂无漫游歌曲，请确认已登录") }
                    }
                }
                .onFailure { err ->
                    log.e("Personal FM fetch failed", err)
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "私人漫游加载失败") }
                }
        }
    }

    fun playOrToggleCurrent() {
        val state = _uiState.value
        val active = state.activeFmTrack ?: run {
            loadNextBatch(autoPlay = true)
            return
        }
        if (playerController.playerState.value.currentTrack?.id == active.id) {
            playerController.togglePlayPause()
        } else {
            playerController.playTracks(state.fmTracks, state.currentFmIndex)
        }
    }

    fun nextFmTrack() {
        val state = _uiState.value
        val nextIdx = state.currentFmIndex + 1
        if (nextIdx >= state.fmTracks.size) {
            loadNextBatch(autoPlay = true)
        } else {
            _uiState.update { it.copy(currentFmIndex = nextIdx) }
            playerController.playTracks(state.fmTracks, nextIdx)
            if (state.fmTracks.size - nextIdx <= 2) {
                loadNextBatch(autoPlay = false)
            }
        }
    }

    fun dislikeCurrentTrack() {
        val track = _uiState.value.activeFmTrack ?: return
        viewModelScope.launch {
            runCatching { ncmClient.roam.trashFmTrack(track.id) }
            log.i("Trashed FM track=${track.id}")
            nextFmTrack()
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
