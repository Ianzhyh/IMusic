package com.example.ianmusic.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import com.example.ianmusic.data.AppPreferences
import com.example.ianmusic.data.local.IanMusicDatabase
import com.example.ianmusic.data.local.PlaylistEntity
import com.example.ianmusic.data.local.PlaylistSongCrossRef
import com.example.ianmusic.data.local.SongEntity
import com.example.ianmusic.playback.PlaylistItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import com.example.ianmusic.network.RetrofitClient
import com.example.ianmusic.network.LyricLine
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.example.ianmusic.data.local.LyricEntity
import com.example.ianmusic.data.local.StreamUrlCache

import com.example.ianmusic.data.local.MusicDao

@Singleton
class MusicRepository @Inject constructor(
    private val dao: MusicDao,
    private val prefs: AppPreferences,
    private val retrofitClient: RetrofitClient
) {

    companion object {
        const val PLAYLIST_FAVORITES = "Favorites"
        const val PLAYLIST_RECENT = "Recent"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var favoritesPlaylistId: Long = 0L
    private var recentPlaylistId: Long = 0L

    private val favoritesPlaylistIdFlow = kotlinx.coroutines.flow.MutableStateFlow(0L)
    private val recentPlaylistIdFlow = kotlinx.coroutines.flow.MutableStateFlow(0L)

    init {
        scope.launch {
            val systemPlaylists = dao.getPlaylistsByNames(listOf(PLAYLIST_FAVORITES, PLAYLIST_RECENT))
            var fav = systemPlaylists.find { it.name == PLAYLIST_FAVORITES }
            if (fav == null) {
                val id = dao.insertPlaylist(PlaylistEntity(name = PLAYLIST_FAVORITES, isSystemPlaylist = true))
                fav = PlaylistEntity(id = id, name = PLAYLIST_FAVORITES, isSystemPlaylist = true)
            }
            favoritesPlaylistId = fav.id
            favoritesPlaylistIdFlow.value = fav.id

            var rec = systemPlaylists.find { it.name == PLAYLIST_RECENT }
            if (rec == null) {
                val id = dao.insertPlaylist(PlaylistEntity(name = PLAYLIST_RECENT, isSystemPlaylist = true))
                rec = PlaylistEntity(id = id, name = PLAYLIST_RECENT, isSystemPlaylist = true)
            }
            recentPlaylistId = rec.id
            recentPlaylistIdFlow.value = rec.id
        }
    }

    @kotlinx.coroutines.ExperimentalCoroutinesApi
    val favoriteSongsFlow: Flow<List<PlaylistItem>> = favoritesPlaylistIdFlow
        .filter { it > 0L }
        .flatMapLatest { id ->
            dao.getSongsInPlaylistFlow(id).map { entities ->
                entities.map { it.toPlaylistItem() }
            }
        }
        .flowOn(Dispatchers.IO)

    @kotlinx.coroutines.ExperimentalCoroutinesApi
    val recentSongsFlow: Flow<List<PlaylistItem>> = recentPlaylistIdFlow
        .filter { it > 0L }
        .flatMapLatest { id ->
            dao.getSongsInPlaylistFlow(id).map { entities ->
                entities.map { it.toPlaylistItem() }.reversed()
            }
        }
        .flowOn(Dispatchers.IO)

    suspend fun toggleFavoriteSong(item: PlaylistItem) {
        val id = favoritesPlaylistId
        if (id == 0L) return
        
        dao.insertSong(item.toEntity())
        val count = dao.isSongInPlaylist(id, item.songmid)
        if (count > 0) {
            dao.removeSongFromPlaylist(id, item.songmid)
        } else {
            dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(id, item.songmid))
        }
    }

    suspend fun addRecentSong(item: PlaylistItem) {
        val id = recentPlaylistId
        if (id == 0L) return

        dao.insertSong(item.toEntity())
        dao.removeSongFromPlaylist(id, item.songmid)
        
        val recentEntities = dao.getSongsInPlaylist(id)
        val nextPosition = (recentEntities.size)
        
        dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(id, item.songmid, position = nextPosition))
        
        if (recentEntities.size >= 50) {
            val oldest = recentEntities.first()
            dao.removeSongFromPlaylist(id, oldest.songmid)
        }
    }

    // Custom Playlists
    val customPlaylistsFlow: Flow<List<PlaylistEntity>> = dao.getCustomPlaylistsFlow()
    val customPlaylistsWithCoverFlow: Flow<List<com.example.ianmusic.data.local.PlaylistWithCover>> = dao.getCustomPlaylistsWithCoverFlow()

    suspend fun createCustomPlaylist(name: String): Long {
        return dao.insertPlaylist(PlaylistEntity(name = name, isSystemPlaylist = false))
    }

    suspend fun deleteCustomPlaylist(id: Long) {
        dao.clearPlaylist(id)
        dao.deletePlaylist(id)
    }

    suspend fun addSongToPlaylist(playlistId: Long, item: PlaylistItem) {
        dao.insertSong(item.toEntity())
        dao.removeSongFromPlaylist(playlistId, item.songmid)
        val songs = dao.getSongsInPlaylist(playlistId)
        val position = songs.size
        dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(playlistId, item.songmid, position))
    }
    
    suspend fun removeSongFromPlaylist(playlistId: Long, songmid: String) {
        dao.removeSongFromPlaylist(playlistId, songmid)
    }

    fun getSongsInPlaylistFlow(playlistId: Long): Flow<List<PlaylistItem>> {
        return dao.getSongsInPlaylistFlow(playlistId).map { entities ->
            entities.map { it.toPlaylistItem() }
        }
    }

    // Playback state is still best stored in SharedPreferences since it's just a serialized state of the session
    suspend fun savePlaybackState(playlist: List<PlaylistItem>, currentIndex: Int, positionMs: Long) {
        prefs.savePlaybackState(playlist, currentIndex, positionMs)
    }

    val playbackStateFlow: Flow<Triple<List<PlaylistItem>, Int, Long>?> = prefs.playbackStateFlow

    suspend fun getLyrics(songmid: String): List<LyricLine> {
        val cached = dao.getLyric(songmid)
        if (cached != null) {
            return try {
                val type = object : TypeToken<List<LyricLine>>() {}.type
                Gson().fromJson(cached.lyricsJson, type)
            } catch (e: Exception) {
                emptyList()
            }
        }
        val fetched = retrofitClient.getLyrics(songmid)
        if (fetched.isNotEmpty()) {
            val json = Gson().toJson(fetched)
            dao.insertLyric(LyricEntity(songmid, json))
        }
        return fetched
    }

    /** 清除所有歌词缓存（用于翻译功能修复后强制刷新） */
    suspend fun clearLyricsCache() {
        dao.clearAllLyrics()
    }

    suspend fun getStreamUrl(songmid: String, mediaMid: String? = null): String? {
        // Check cache first — stream URLs expire, use 15-minute TTL
        val currentQuality = prefs.audioQualityStateFlow.value
        val cached = dao.getStreamUrlCache(songmid)
        if (cached != null && cached.quality == currentQuality) {
            val ageMs = System.currentTimeMillis() - cached.fetchedAt
            if (ageMs < 15 * 60 * 1000L) {
                return cached.url
            }
        }

        val url = retrofitClient.getStreamUrl(songmid, mediaMid)
        if (url != null) {
            dao.insertStreamUrl(StreamUrlCache(
                songmid = songmid,
                url = url,
                quality = currentQuality,
                fetchedAt = System.currentTimeMillis()
            ))
        }
        return url
    }

    private fun SongEntity.toPlaylistItem() = PlaylistItem(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl,
        streamUrl = streamUrl
    )

    private fun PlaylistItem.toEntity() = SongEntity(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl,
        streamUrl = streamUrl
    )
}
