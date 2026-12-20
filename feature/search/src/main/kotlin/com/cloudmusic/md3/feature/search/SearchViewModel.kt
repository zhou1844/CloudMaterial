package com.cloudmusic.md3.feature.search

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.dao.SearchHistoryDao
import com.cloudmusic.md3.core.database.entity.SearchHistoryEntity
import com.cloudmusic.md3.core.designsystem.components.DynamicIslandNotifier
import com.cloudmusic.md3.core.designsystem.components.DynamicPillType
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.HotSearchItem
import com.cloudmusic.md3.core.model.SearchResult
import com.cloudmusic.md3.core.model.SearchType
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import com.cloudmusic.md3.core.ncm.api.NcmAudioFingerprinter
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class RecognizePhase {
    IDLE,
    RECORDING,
    DECODING_VIDEO,
    MATCHING,
    DONE,
    ERROR
}

data class AudioRecognizeUiState(
    val phase: RecognizePhase = RecognizePhase.IDLE,
    val statusText: String = "点击下方麦克风开始听歌识曲，或导入视频提取音轨识曲",
    val level: Float = 0f,
    val elapsedSec: Int = 0,
    val results: List<Track> = emptyList(),
    val errorMessage: String? = null
)

data class SearchUiState(
    val query: String = "",
    val defaultKeyword: String = "搜索歌曲、歌单、歌手或专辑",
    val activeType: SearchType = SearchType.SONGS,
    val isSearching: Boolean = false,
    val hasSubmitted: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val hotSearches: List<HotSearchItem> = emptyList(),
    val result: SearchResult = SearchResult(),
    val errorMessage: String? = null
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val ncmClient: NcmClient,
    private val searchHistoryDao: SearchHistoryDao,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:search")
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _recognizeState = MutableStateFlow(AudioRecognizeUiState())
    val recognizeState: StateFlow<AudioRecognizeUiState> = _recognizeState.asStateFlow()

    val recentHistory: StateFlow<List<String>> = searchHistoryDao.observeRecent()
        .map { list -> list.map { it.keyword } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var suggestJob: Job? = null
    private var recognizeJob: Job? = null

    init {
        loadHotSearches()
    }

    private fun loadHotSearches() {
        viewModelScope.launch {
            runCatching { ncmClient.search.fetchDefaultKeyword() }
                .onSuccess { kw ->
                    if (!kw.isNullOrBlank()) _uiState.update { it.copy(defaultKeyword = kw) }
                }
            runCatching { ncmClient.search.fetchHotSearches() }
                .onSuccess { list ->
                    log.i("Loaded ${list.size} hot searches")
                    _uiState.update { it.copy(hotSearches = list) }
                }
                .onFailure { log.w("Hot searches unavailable: ${it.message}") }
        }
    }

    fun onQueryChange(newQuery: String) {
        _uiState.update {
            it.copy(
                query = newQuery,
                hasSubmitted = if (newQuery.isBlank()) false else it.hasSubmitted
            )
        }
        suggestJob?.cancel()
        if (newQuery.isBlank()) {
            _uiState.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestJob = viewModelScope.launch {
            delay(250L)
            runCatching { ncmClient.search.fetchSuggestions(newQuery.trim()) }
                .onSuccess { list -> _uiState.update { it.copy(suggestions = list) } }
        }
    }

    fun submitSearch(keyword: String = _uiState.value.query, type: SearchType = _uiState.value.activeType) {
        val raw = keyword.trim()
        val fallbackDefault = _uiState.value.defaultKeyword.trim()
        val trimmed = when {
            raw.isNotEmpty() -> raw
            fallbackDefault.isNotEmpty() && fallbackDefault != "搜索歌曲、歌单、歌手或专辑" -> fallbackDefault
            else -> return
        }
        suggestJob?.cancel()
        _uiState.update {
            it.copy(
                query = trimmed,
                activeType = type,
                isSearching = true,
                hasSubmitted = true,
                suggestions = emptyList(),
                errorMessage = null
            )
        }
        viewModelScope.launch {
            searchHistoryDao.upsert(SearchHistoryEntity(trimmed, System.currentTimeMillis()))
            runCatching {
                ncmClient.search.search(keywords = trimmed, type = type, limit = 30)
            }.onSuccess { res ->
                _uiState.update { it.copy(isSearching = false, result = res) }
                log.i("Search '$trimmed' (${type.label}) returned total=${res.totalCount}")
            }.onFailure { err ->
                log.e("Search failed", err)
                _uiState.update { it.copy(isSearching = false, errorMessage = err.message ?: "搜索失败") }
            }
        }
    }

    fun selectType(type: SearchType) {
        if (type == _uiState.value.activeType) return
        _uiState.update { it.copy(activeType = type) }
        if (_uiState.value.hasSubmitted) {
            submitSearch(_uiState.value.query, type)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { searchHistoryDao.clearAll() }
    }

    /** 开始麦克风实时听歌识曲（网易云官方 shazam_v2 协议，采集 6 秒） */
    fun startMicRecognize() {
        recognizeJob?.cancel()
        // 识曲时自动暂停当前音乐播放避免干扰麦克风收音
        if (playerController.playerState.value.isPlaying) {
            playerController.setPlaying(false)
        }
        _recognizeState.value = AudioRecognizeUiState(
            phase = RecognizePhase.RECORDING,
            statusText = "正在聆听周围音乐 (0/6s)...",
            level = 0f,
            elapsedSec = 0
        )
        recognizeJob = viewModelScope.launch {
            runCatching {
                val audio = AudioRecognizeHelper.recordMicMono8k(
                    durationSec = 6,
                    onLevel = { lv -> _recognizeState.update { it.copy(level = lv) } },
                    onProgressSec = { sec ->
                        _recognizeState.update {
                            it.copy(elapsedSec = sec, statusText = "正在聆听周围音乐 (${sec}/6s)...")
                        }
                    }
                )
                _recognizeState.update {
                    it.copy(phase = RecognizePhase.MATCHING, level = 0f, statusText = "正在生成指纹并匹配网易云曲库...")
                }
                val fp = withContext(Dispatchers.Default) {
                    NcmAudioFingerprinter.generateFingerprint(audio.monoPcm, audio.sampleRate)
                }
                log.i("Mic fingerprint generated: peaks=${fp.peakCount}, dur=${fp.formDurationSec}s")
                ncmClient.search.recognizeAudio(fp.rawdata, fp.formDurationSec)
            }.onSuccess { tracks ->
                if (tracks.isNotEmpty()) {
                    _recognizeState.value = AudioRecognizeUiState(
                        phase = RecognizePhase.DONE,
                        statusText = "识别成功，为你找到 ${tracks.size} 首匹配歌曲",
                        results = tracks
                    )
                    DynamicIslandNotifier.post("听歌识曲成功", tracks.first().name, DynamicPillType.SUCCESS, durationMs = 2400L)
                } else {
                    _recognizeState.value = AudioRecognizeUiState(
                        phase = RecognizePhase.ERROR,
                        statusText = "未能识别出歌曲，请靠近音源或重试",
                        errorMessage = "未匹配到网易云曲库中的歌曲"
                    )
                }
            }.onFailure { err ->
                log.e("Mic recognize failed", err)
                _recognizeState.value = AudioRecognizeUiState(
                    phase = RecognizePhase.ERROR,
                    statusText = err.message ?: "听歌识曲失败",
                    errorMessage = err.message ?: "听歌识曲失败"
                )
            }
        }
    }

    /** 导入视频/音频文件提取音轨并识曲 */
    fun recognizeFromVideoUri(uri: Uri) {
        recognizeJob?.cancel()
        _recognizeState.value = AudioRecognizeUiState(
            phase = RecognizePhase.DECODING_VIDEO,
            statusText = "正在提取视频音轨...",
            level = 0f
        )
        recognizeJob = viewModelScope.launch {
            runCatching {
                val audio = AudioRecognizeHelper.extractMonoPcmFromMediaUri(appContext, uri, maxCaptureSec = 9)
                _recognizeState.update {
                    it.copy(phase = RecognizePhase.MATCHING, statusText = "正在生成视频音频指纹并匹配网易云曲库...")
                }
                val fp = withContext(Dispatchers.Default) {
                    NcmAudioFingerprinter.generateFingerprint(audio.monoPcm, audio.sampleRate)
                }
                log.i("Video fingerprint generated: peaks=${fp.peakCount}, dur=${fp.formDurationSec}s")
                ncmClient.search.recognizeAudio(fp.rawdata, fp.formDurationSec)
            }.onSuccess { tracks ->
                if (tracks.isNotEmpty()) {
                    _recognizeState.value = AudioRecognizeUiState(
                        phase = RecognizePhase.DONE,
                        statusText = "视频识曲成功，找到 ${tracks.size} 首匹配歌曲",
                        results = tracks
                    )
                    DynamicIslandNotifier.post("视频识曲成功", tracks.first().name, DynamicPillType.SUCCESS, durationMs = 2400L)
                } else {
                    _recognizeState.value = AudioRecognizeUiState(
                        phase = RecognizePhase.ERROR,
                        statusText = "未能在视频中识别出曲库歌曲，可换一段含清晰人声/旋律的视频重试",
                        errorMessage = "未匹配到网易云曲库中的歌曲"
                    )
                }
            }.onFailure { err ->
                log.e("Video recognize failed", err)
                _recognizeState.value = AudioRecognizeUiState(
                    phase = RecognizePhase.ERROR,
                    statusText = err.message ?: "视频识曲失败",
                    errorMessage = err.message ?: "视频识曲失败"
                )
            }
        }
    }

    fun stopRecognize() {
        recognizeJob?.cancel()
        recognizeJob = null
        _recognizeState.value = AudioRecognizeUiState()
    }

    fun playTrack(track: Track) {
        val list = _uiState.value.result.tracks
        val idx = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        if (list.isNotEmpty()) playerController.playTracks(list, idx) else playerController.playTrack(track)
    }
}
