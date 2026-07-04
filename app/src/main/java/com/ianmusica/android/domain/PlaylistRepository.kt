package com.ianmusica.android.domain

interface PlaylistRepository {
    suspend fun getPlaylistSongs(url: String): Pair<String, List<Song>>?
    suspend fun getRecommendPlaylists(): List<PlaylistPreview>
    suspend fun getToplist(): List<ToplistPreview>
    suspend fun getNewSongs(topId: Int = 27): List<Song>
    suspend fun getPlaylistDetail(dissId: String): List<Song>
}
