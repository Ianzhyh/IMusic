package com.ianmusica.android.ui.listen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.domain.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface PlaylistDetailUiState {
    object Loading : PlaylistDetailUiState
    data class Success(val songs: List<Song>, val coverUrl: String = "") : PlaylistDetailUiState
    data class Error(val message: String) : PlaylistDetailUiState
}

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    private val playlistProtocol: PlaylistRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow<PlaylistDetailUiState>(PlaylistDetailUiState.Loading)
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    private var lastLoader: (() -> Unit)? = null
    private var loadJob: kotlinx.coroutines.Job? = null
    private var loadGeneration: Long = 0L

    fun loadPlaylist(dissId: String, url: String? = null) {
        lastLoader = { loadPlaylist(dissId, url) }
        val gen = ++loadGeneration
        loadJob?.cancel()
        _uiState.update { PlaylistDetailUiState.Loading }
        loadJob = viewModelScope.launch {
            try {
                if (url != null) {
                    val result = playlistProtocol.getPlaylistSongs(url)
                    if (gen != loadGeneration) return@launch
                    if (result == null) {
                        _uiState.update { PlaylistDetailUiState.Error("加载歌单失败") }
                    } else {
                        _uiState.update { PlaylistDetailUiState.Success(result.second) }
                    }
                } else {
                    val info = playlistProtocol.getPlaylistDetailInfo(dissId)
                    if (gen != loadGeneration) return@launch
                    _uiState.update { PlaylistDetailUiState.Success(songs = info.songs, coverUrl = info.coverUrl) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == loadGeneration) {
                    _uiState.update { PlaylistDetailUiState.Error(e.message ?: "加载失败") }
                }
            }
        }
    }

    fun loadToplist(topId: Int) {
        lastLoader = { loadToplist(topId) }
        val gen = ++loadGeneration
        loadJob?.cancel()
        _uiState.update { PlaylistDetailUiState.Loading }
        loadJob = viewModelScope.launch {
            try {
                val songs = playlistProtocol.getNewSongs(topId)
                if (gen != loadGeneration) return@launch
                _uiState.update { PlaylistDetailUiState.Success(songs) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gen == loadGeneration) {
                    _uiState.update { PlaylistDetailUiState.Error(e.message ?: "加载失败") }
                }
            }
        }
    }

    fun retry() {
        lastLoader?.invoke()
    }
}
