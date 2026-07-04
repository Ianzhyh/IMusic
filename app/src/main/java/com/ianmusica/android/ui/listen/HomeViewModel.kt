package com.ianmusica.android.ui.listen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.SearchRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import com.ianmusica.android.domain.*

sealed interface HomeUiState {
    object Loading : HomeUiState
    data class Error(val message: String) : HomeUiState
    data class Success(
        val playlists: List<PlaylistPreview> = emptyList(),
        val toplists: List<ToplistPreview> = emptyList(),
        val newSongsCn: List<Song> = emptyList(),
        val newSongsEn: List<Song> = emptyList(),
        val hotSongs: List<Song> = emptyList()
    ) : HomeUiState
}

sealed interface CategorySearchState {
    object Idle : CategorySearchState
    object Loading : CategorySearchState
    data class Success(val songs: List<Song>) : CategorySearchState
    data class Error(val message: String) : CategorySearchState
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val playlistProtocol: PlaylistRepository,
    private val searchProtocol: SearchRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _categorySearchState = MutableStateFlow<CategorySearchState>(CategorySearchState.Idle)
    val categorySearchState: StateFlow<CategorySearchState> = _categorySearchState.asStateFlow()

    init {
        fetchHomeData()
    }

    fun fetchHomeData() {
        _uiState.update { HomeUiState.Loading }
        viewModelScope.launch {
            try {
                // 使用 supervisorScope 避免单个请求失败导致 "Parent job is Cancelling" 连锁崩溃
                kotlinx.coroutines.supervisorScope {
                    val playlistsDeferred = async {
                        playlistProtocol.getRecommendPlaylists()
                    }
                    val toplistsDeferred = async {
                        playlistProtocol.getToplist()
                    }
                    val newSongsCnDeferred = async {
                        playlistProtocol.getNewSongs(5)
                    }
                    val newSongsEnDeferred = async {
                        playlistProtocol.getNewSongs(3)
                    }
                    val hotSongsDeferred = async {
                        searchProtocol.search("热门")
                    }

                    _uiState.update {
                        HomeUiState.Success(
                            playlists = playlistsDeferred.await(),
                            toplists = toplistsDeferred.await(),
                            newSongsCn = newSongsCnDeferred.await(),
                            newSongsEn = newSongsEnDeferred.await(),
                            hotSongs = hotSongsDeferred.await()
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update { HomeUiState.Error(message = e.message ?: "加载失败") }
            }
        }
    }

    fun searchCategory(category: String) {
        _categorySearchState.update { CategorySearchState.Loading }
        viewModelScope.launch {
            try {
                val songs = searchProtocol.search(category)
                _categorySearchState.update { CategorySearchState.Success(songs) }
            } catch (e: Exception) {
                _categorySearchState.update { CategorySearchState.Error(e.message ?: "加载失败") }
            }
        }
    }

    fun clearCategorySearch() {
        _categorySearchState.update { CategorySearchState.Idle }
    }

    suspend fun getPlaylistDetail(dissId: String): List<Song> {
        return playlistProtocol.getPlaylistDetail(dissId)
    }

    suspend fun getToplistDetail(topId: Int): List<Song> {
        return playlistProtocol.getNewSongs(topId)
    }

}
