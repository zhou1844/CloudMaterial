package com.cloudmusic.md3.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.audio.PlayerController
import com.cloudmusic.md3.core.database.dao.SearchHistoryDao
import com.cloudmusic.md3.core.database.entity.SearchHistoryEntity
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.HotSearchItem
import com.cloudmusic.md3.core.model.SearchResult
import com.cloudmusic.md3.core.model.SearchType
import com.cloudmusic.md3.core.model.Track
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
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
import javax.inject.Inject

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
    private val ncmClient: NcmClient,
    private val searchHistoryDao: SearchHistoryDao,
    val playerController: PlayerController
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:search")
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val recentHistory: StateFlow<List<String>> = searchHistoryDao.observeRecent()
        .map { list -> list.map { it.keyword } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var suggestJob: Job? = null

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

    fun playTrack(track: Track) {
        val list = _uiState.value.result.tracks
        val idx = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        if (list.isNotEmpty()) playerController.playTracks(list, idx) else playerController.playTrack(track)
    }
}
