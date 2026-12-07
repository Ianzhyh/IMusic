package com.ianmusica.android.ui.search

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.domain.SearchRepository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import com.ianmusica.android.domain.*

/** 搜索类型，对齐桌面端 SearchPage 的单曲 / 歌手 / 专辑 Tab。 */
enum class SearchType { SONG, ARTIST, ALBUM }

data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val songs: List<Song> = emptyList(),
    val artists: List<ArtistPreview> = emptyList(),
    val albums: List<AlbumPreview> = emptyList(),
    val searchType: SearchType = SearchType.SONG,
    val error: String? = null,
    val searchHistory: List<String> = emptyList()
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val searchProtocol: SearchRepository
) : ViewModel() {
    companion object {
        private const val SEARCH_DEBOUNCE_MS = 500L
    }

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            appPreferences.searchHistoryFlow.collect { history ->
                _uiState.update { it.copy(searchHistory = history) }
            }
        }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    /** 切换搜索类型；若已有查询词则立即按新类型重搜。 */
    fun setSearchType(type: SearchType) {
        if (_uiState.value.searchType == type) return
        _uiState.update { it.copy(searchType = type) }
        val query = _uiState.value.query
        if (query.isNotBlank()) search(query) else clearResults()
    }

    private fun clearResults() {
        _uiState.update {
            it.copy(
                songs = emptyList(),
                artists = emptyList(),
                albums = emptyList(),
                error = null,
                isLoading = false
            )
        }
    }

    fun search(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            clearResults()
            return
        }

        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)

            // 保存搜索历史，单独 try-catch 隔离失败，不影响搜索
            try {
                appPreferences.addSearchHistory(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SearchViewModel", "addSearchHistory failed", e)
            }

            _uiState.update { it.copy(isLoading = true, error = null) } // 真正开始搜索时才显示loading
            val type = _uiState.value.searchType
            try {
                when (type) {
                    SearchType.SONG -> {
                        val songs = searchProtocol.search(query)
                        _uiState.update { it.copy(songs = songs, isLoading = false, error = null) }
                    }

                    SearchType.ARTIST -> {
                        val artists = searchProtocol.searchArtists(query)
                        _uiState.update { it.copy(artists = artists, isLoading = false, error = null) }
                    }

                    SearchType.ALBUM -> {
                        val albums = searchProtocol.searchAlbums(query)
                        _uiState.update { it.copy(albums = albums, isLoading = false, error = null) }
                    }
                }
            } catch (e: CancellationException) {
                throw e // 保留协程取消语义
            } catch (e: Exception) {
                Log.e("SearchViewModel", "search failed", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "搜索失败"
                    )
                }
            }
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            appPreferences.clearSearchHistory()
        }
    }
}
