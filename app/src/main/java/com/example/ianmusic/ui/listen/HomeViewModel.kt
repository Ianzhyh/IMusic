package com.example.ianmusic.ui.listen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.example.ianmusic.network.*
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import com.example.ianmusic.domain.*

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

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val retrofitClient: RetrofitClient
) : ViewModel() {
    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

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
                        try { retrofitClient.getRecommendPlaylists() } catch (e: Exception) { emptyList() }
                    }
                    val toplistsDeferred = async {
                        try { retrofitClient.getToplist() } catch (e: Exception) { emptyList() }
                    }
                    val newSongsCnDeferred = async {
                        try { retrofitClient.getNewSongs(5) } catch (e: Exception) { emptyList() }
                    }
                    val newSongsEnDeferred = async {
                        try { retrofitClient.getNewSongs(3) } catch (e: Exception) { emptyList() }
                    }
                    val hotSongsDeferred = async {
                        try {
                            val response = retrofitClient.apiService.search("热门")
                            response.data?.song?.list ?: emptyList()
                        } catch (e: Exception) { emptyList() }
                    }

                    _uiState.update {
                        HomeUiState.Success(
                            playlists = playlistsDeferred.await().map { it.toDomainModel() },
                            toplists = toplistsDeferred.await().map { it.toDomainModel() },
                            newSongsCn = newSongsCnDeferred.await().map { it.toQQSong().toDomainModel() },
                            newSongsEn = newSongsEnDeferred.await().map { it.toQQSong().toDomainModel() },
                            hotSongs = hotSongsDeferred.await().map { it.toDomainModel() }
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update { HomeUiState.Error(message = e.message ?: "加载失败") }
            }
        }
    }

    suspend fun searchCategory(category: String): List<Song> {
        return try {
            val response = retrofitClient.apiService.search(category)
            response.data?.song?.list?.map { it.toDomainModel() } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getPlaylistDetail(dissId: String): List<Song> {
        return try {
            retrofitClient.getPlaylistDetail(dissId).map { it.toQQSong().toDomainModel() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getToplistDetail(topId: Int): List<Song> {
        return try {
            retrofitClient.getNewSongs(topId).map { it.toQQSong().toDomainModel() }
        } catch (e: Exception) {
            emptyList()
        }
    }

}
