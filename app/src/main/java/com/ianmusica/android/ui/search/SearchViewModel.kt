package com.ianmusica.android.ui.search

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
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

/** 搜索类型：全面覆盖单曲 / 歌手 / 专辑 / 歌单 / MV / 歌词。 */
enum class SearchType { SONG, ARTIST, ALBUM, PLAYLIST, MV, LYRIC }

@Immutable
data class SearchUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val songs: List<Song> = emptyList(),
    val artists: List<ArtistPreview> = emptyList(),
    val albums: List<AlbumPreview> = emptyList(),
    val playlists: List<PlaylistPreview> = emptyList(),
    val mvs: List<MvPreview> = emptyList(),
    val lyricMatches: List<LyricSearchMatch> = emptyList(),
    val searchType: SearchType = SearchType.SONG,
    val error: String? = null,
    val searchHistory: List<String> = emptyList(),
    /** 热搜词：空搜索页展示，来自 QQ 音乐热搜接口。 */
    val hotWords: List<String> = emptyList(),
    /** 输入联想：用户还在输入、尚未提交搜索时展示。 */
    val suggestions: List<String> = emptyList(),
    /** 是否已经提交过搜索（提交后不再显示联想，改显示结果）。 */
    val submitted: Boolean = false
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val appPreferences: AppPreferences,
    private val searchProtocol: SearchRepository
) : ViewModel() {
    companion object {
        private const val SEARCH_DEBOUNCE_MS = 500L
        private const val SUGGEST_DEBOUNCE_MS = 220L
    }

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var suggestionJob: Job? = null
    private var hotWordsRequested = false

    init {
        viewModelScope.launch {
            appPreferences.searchHistoryFlow.collect { history ->
                _uiState.update { it.copy(searchHistory = history) }
            }
        }
    }

    /** 懒加载热搜词：仅在进入搜索页或打开平板侧边栏搜索时拉一次，冷启动停在首页时不发多余网络请求。 */
    fun ensureHotSearchLoaded() {
        if (hotWordsRequested) return
        hotWordsRequested = true
        loadHotWords()
    }

    private fun loadHotWords() {
        viewModelScope.launch {
            val words = try {
                searchProtocol.hotSearchWords()
            } catch (e: CancellationException) {
                hotWordsRequested = false
                throw e
            } catch (e: Exception) {
                Log.w("SearchViewModel", "hotSearchWords failed", e)
                hotWordsRequested = false
                emptyList()
            }
            if (words.isEmpty()) hotWordsRequested = false
            _uiState.update { it.copy(hotWords = words) }
        }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query, submitted = false) }
        scheduleSuggestions(query)
    }

    /**
     * 输入联想：停止输入 220ms 后才请求，避免每个按键打一次接口；
     * 词太短（1 个字符）也照样请求，QQ 音乐同样会给结果。
     */
    private fun scheduleSuggestions(query: String) {
        suggestionJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MS)
            val result = try {
                searchProtocol.suggestions(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SearchViewModel", "suggestions failed: $query", e)
                emptyList()
            }
            // 请求返回时用户可能已经继续输入或已提交搜索
            if (_uiState.value.query == query && !_uiState.value.submitted) {
                _uiState.update { it.copy(suggestions = result) }
            }
        }
    }

    /** 切换搜索类型；若已有查询词则立即按新类型重搜（切 Tab 零防抖延迟）。 */
    fun setSearchType(type: SearchType) {
        if (_uiState.value.searchType == type) return
        _uiState.update { it.copy(searchType = type) }
        val query = _uiState.value.query
        if (query.isNotBlank()) search(query, debounceMs = 0L) else clearResults()
    }

    private fun clearResults() {
        _uiState.update {
            it.copy(
                songs = emptyList(),
                artists = emptyList(),
                albums = emptyList(),
                playlists = emptyList(),
                mvs = emptyList(),
                lyricMatches = emptyList(),
                error = null,
                isLoading = false
            )
        }
    }

    fun search(query: String, debounceMs: Long = SEARCH_DEBOUNCE_MS) {
        _uiState.update { it.copy(query = query, submitted = true, suggestions = emptyList()) }
        suggestionJob?.cancel()
        searchJob?.cancel()
        if (query.isBlank()) {
            clearResults()
            return
        }

        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)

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

                    SearchType.PLAYLIST -> {
                        val playlists = searchProtocol.searchPlaylistPreviews(query)
                        _uiState.update { it.copy(playlists = playlists, isLoading = false, error = null) }
                    }

                    SearchType.MV -> {
                        val mvs = searchProtocol.searchMvPreviews(query)
                        _uiState.update { it.copy(mvs = mvs, isLoading = false, error = null) }
                    }

                    SearchType.LYRIC -> {
                        val matches = searchProtocol.searchLyricMatches(query)
                        _uiState.update { it.copy(lyricMatches = matches, isLoading = false, error = null) }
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

    fun removeSearchHistory(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            appPreferences.removeSearchHistory(query)
        }
    }

    fun clearSearchHistory() {
        viewModelScope.launch {
            appPreferences.clearSearchHistory()
        }
    }
}
