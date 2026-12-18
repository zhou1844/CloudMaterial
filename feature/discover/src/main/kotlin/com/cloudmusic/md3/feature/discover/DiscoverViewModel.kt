package com.cloudmusic.md3.feature.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudmusic.md3.core.logger.CloudLogger
import com.cloudmusic.md3.core.model.PlaylistSummary
import com.cloudmusic.md3.core.ncm.NcmClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DiscoverUiState(
    val isLoading: Boolean = true,
    val selectedCategory: String = "全部",
    val categories: List<String> = listOf("全部", "华语", "欧美", "日语", "轻音乐", "电子", "说唱", "民谣", "摇滚", "流行"),
    val topLists: List<PlaylistSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val errorMessage: String? = null
)

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val ncmClient: NcmClient
) : ViewModel() {
    private val log = CloudLogger.tagged("feature:discover")
    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    init {
        loadInitial()
    }

    private fun loadInitial() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val topDeferred = async { runCatching { ncmClient.recommend.fetchTopLists() }.getOrDefault(emptyList()) }
                val plDeferred = async {
                    ncmClient.recommend.fetchCategoryPlaylists(category = _uiState.value.selectedCategory, limit = 30)
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        topLists = topDeferred.await().take(12),
                        playlists = plDeferred.await()
                    )
                }
                log.i("Discover loaded: toplists=${_uiState.value.topLists.size}, playlists=${_uiState.value.playlists.size}")
            } catch (t: Throwable) {
                log.e("Discover load failed", t)
                _uiState.update { it.copy(isLoading = false, errorMessage = t.message) }
            }
        }
    }

    fun selectCategory(category: String) {
        if (category == _uiState.value.selectedCategory) return
        _uiState.update { it.copy(selectedCategory = category, isLoading = true) }
        viewModelScope.launch {
            runCatching {
                ncmClient.recommend.fetchCategoryPlaylists(category = category, limit = 30)
            }.onSuccess { list ->
                _uiState.update { it.copy(isLoading = false, playlists = list) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
            }
        }
    }
}
