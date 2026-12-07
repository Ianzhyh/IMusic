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

    fun loadPlaylist(dissId: String, url: String? = null) {
        lastLoader = { loadPlaylist(dissId, url) }
        _uiState.update { PlaylistDetailUiState.Loading }
        viewModelScope.launch {
            try {
                if (url != null) {
                    val songs = playlistProtocol.getPlaylistSongs(url)?.second ?: emptyList()
                    _uiState.update { PlaylistDetailUiState.Success(songs) }
                } else {
                    val info = playlistProtocol.getPlaylistDetailInfo(dissId)
                    _uiState.update { PlaylistDetailUiState.Success(songs = info.songs, coverUrl = info.coverUrl) }
                }
            } catch (e: Exception) {
                _uiState.update { PlaylistDetailUiState.Error(e.message ?: "加载失败") }
            }
        }
    }

    fun loadToplist(topId: Int) {
        lastLoader = { loadToplist(topId) }
        _uiState.update { PlaylistDetailUiState.Loading }
        viewModelScope.launch {
            try {
                val songs = playlistProtocol.getNewSongs(topId)
                _uiState.update { PlaylistDetailUiState.Success(songs) }
            } catch (e: Exception) {
                _uiState.update { PlaylistDetailUiState.Error(e.message ?: "加载失败") }
            }
        }
    }

    fun retry() {
        lastLoader?.invoke()
    }
}
