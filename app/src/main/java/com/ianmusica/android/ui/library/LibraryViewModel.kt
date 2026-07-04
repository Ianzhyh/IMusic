package com.ianmusica.android.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.util.Log
import com.ianmusica.android.data.AppPreferences
import com.ianmusica.android.data.repository.MusicRepository
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.domain.PlaylistRepository
import com.ianmusica.android.ui.components.AppToastManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val playlistProtocol: PlaylistRepository,
    private val appPreferences: AppPreferences
) : ViewModel() {

    private val _recentSongsFlow = MutableStateFlow<List<PlaylistItem>>(emptyList())
    val recentSongsFlow: StateFlow<List<PlaylistItem>> = _recentSongsFlow.asStateFlow()

    private val _favoriteSongsFlow = MutableStateFlow<List<PlaylistItem>>(emptyList())
    val favoriteSongsFlow: StateFlow<List<PlaylistItem>> = _favoriteSongsFlow.asStateFlow()

    private val _customPlaylists = MutableStateFlow<List<PlaylistCard>>(emptyList())
    val customPlaylists: StateFlow<List<PlaylistCard>> = _customPlaylists.asStateFlow()

    init {
        viewModelScope.launch {
            musicRepository.favoriteSongsFlow.collect { _favoriteSongsFlow.value = it }
        }
        viewModelScope.launch {
            musicRepository.recentSongsFlow.collect { _recentSongsFlow.value = it }
        }
        viewModelScope.launch {
            musicRepository.customPlaylistsWithCoverFlow.collect { _customPlaylists.value = it }
        }
    }

    fun createCustomPlaylist(name: String) {
        viewModelScope.launch {
            musicRepository.createCustomPlaylist(name)
        }
    }

    fun importSongsToNewPlaylist(name: String, songs: List<PlaylistItem>) {
        viewModelScope.launch {
            val playlistId = musicRepository.createCustomPlaylist(name)
            if (playlistId > 0) {
                musicRepository.addSongsToPlaylist(playlistId, songs)
            }
        }
    }

    fun getSongsInPlaylistFlow(playlistId: Long): Flow<List<PlaylistItem>> {
        return musicRepository.getSongsInPlaylistFlow(playlistId)
    }

    fun importQQPlaylist(url: String, onResult: (String?, Int) -> Unit) {
        viewModelScope.launch {
            try {
                val result = playlistProtocol.getPlaylistSongs(url) ?: run {
                    onResult(null, 0)
                    return@launch
                }
                val name = result.first
                val songs = result.second
                if (songs.isEmpty()) {
                    onResult(null, 0)
                    return@launch
                }
                val playlistId = musicRepository.createCustomPlaylist(name).takeIf { it > 0 } ?: return@launch
                val items = songs.map { it.toPlaylistItem() }
                musicRepository.addSongsToPlaylist(playlistId, items)
                onResult(name, items.size)
            } catch (e: Exception) {
                Log.e("LibraryViewModel", "获取歌单失败", e)
                onResult(null, 0)
            }
        }
    }

    fun deleteCustomPlaylist(id: Long) {
        viewModelScope.launch {
            musicRepository.deleteCustomPlaylist(id)
        }
    }

    fun addSongToPlaylist(playlistId: Long, item: PlaylistItem) {
        viewModelScope.launch {
            musicRepository.addSongToPlaylist(playlistId, item)
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songmid: String) {
        viewModelScope.launch {
            musicRepository.removeSongFromPlaylist(playlistId, songmid)
        }
    }
}
