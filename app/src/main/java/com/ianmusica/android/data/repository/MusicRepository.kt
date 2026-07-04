@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ianmusica.android.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import com.ianmusica.android.data.local.IanMusicDatabase
import com.ianmusica.android.data.local.PlaylistEntity
import com.ianmusica.android.data.local.PlaylistSongCrossRef
import com.ianmusica.android.data.local.SongEntity
import com.ianmusica.android.data.local.PlaylistWithCover
import com.ianmusica.android.domain.PlaylistItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.ianmusica.android.domain.PlaylistCard

import com.ianmusica.android.data.local.MusicDao
import com.ianmusica.android.di.ApplicationScope
import androidx.room.withTransaction

/**
 * 歌单仓库：管理系统歌单（Favorites/Recent）初始化、收藏/最近播放歌曲管理、自定义歌单 CRUD。
 *
 * 歌词缓存见 [LyricsCacheRepository]，流地址缓存见 [StreamUrlCacheRepository]。
 */
@Singleton
class MusicRepository @Inject constructor(
    private val dao: MusicDao,
    private val db: IanMusicDatabase,
    @ApplicationScope private val scope: CoroutineScope
) {

    companion object {
        const val PLAYLIST_FAVORITES = "Favorites"
        const val PLAYLIST_RECENT = "Recent"
        private const val MAX_RECENT_SONGS = 50
    }

    private val _favoritesPlaylistId = MutableStateFlow(0L)
    private val _recentPlaylistId = MutableStateFlow(0L)

    private val initJob = scope.launch {
        val systemPlaylists = dao.getPlaylistsByNames(listOf(PLAYLIST_FAVORITES, PLAYLIST_RECENT))
        var fav = systemPlaylists.find { it.name == PLAYLIST_FAVORITES }
        if (fav == null) {
            val id = dao.insertPlaylist(PlaylistEntity(name = PLAYLIST_FAVORITES, isSystemPlaylist = true))
            fav = PlaylistEntity(id = id, name = PLAYLIST_FAVORITES, isSystemPlaylist = true)
        }
        _favoritesPlaylistId.value = fav.id

        var rec = systemPlaylists.find { it.name == PLAYLIST_RECENT }
        if (rec == null) {
            val id = dao.insertPlaylist(PlaylistEntity(name = PLAYLIST_RECENT, isSystemPlaylist = true))
            rec = PlaylistEntity(id = id, name = PLAYLIST_RECENT, isSystemPlaylist = true)
        }
        _recentPlaylistId.value = rec.id
    }

    val favoriteSongsFlow: Flow<List<PlaylistItem>> = _favoritesPlaylistId
        .filter { it > 0L }
        .flatMapLatest { id ->
            dao.getSongsInPlaylistFlow(id).map { entities ->
                entities.map { it.toPlaylistItem() }
            }
        }
        .flowOn(Dispatchers.IO)

    val recentSongsFlow: Flow<List<PlaylistItem>> = _recentPlaylistId
        .filter { it > 0L }
        .flatMapLatest { id ->
            dao.getSongsInPlaylistFlow(id).map { entities ->
                entities.map { it.toPlaylistItem() }.reversed()
            }
        }
        .flowOn(Dispatchers.IO)

    suspend fun toggleFavoriteSong(item: PlaylistItem) {
        initJob.join()
        val id = _favoritesPlaylistId.value

        db.withTransaction {
            dao.insertSong(item.toEntity())
            if (dao.isSongInPlaylist(id, item.songmid)) {
                dao.removeSongFromPlaylist(id, item.songmid)
            } else {
                dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(id, item.songmid))
            }
        }
    }

    suspend fun addRecentSong(item: PlaylistItem) {
        initJob.join()
        val id = _recentPlaylistId.value

        db.withTransaction {
            dao.insertSong(item.toEntity())
            dao.removeSongFromPlaylist(id, item.songmid)

            val recentEntities = dao.getSongsInPlaylist(id)
            val nextPosition = recentEntities.size

            dao.insertPlaylistSongCrossRef(PlaylistSongCrossRef(id, item.songmid, position = nextPosition))

            if (recentEntities.size >= MAX_RECENT_SONGS) {
                val oldest = recentEntities.first()
                dao.removeSongFromPlaylist(id, oldest.songmid)
            }
        }
    }

    // Custom Playlists
    val customPlaylistsFlow: Flow<List<PlaylistEntity>> = dao.getCustomPlaylistsFlow()
        .flowOn(Dispatchers.IO)
    val customPlaylistsWithCoverFlow: Flow<List<PlaylistCard>> = dao.getCustomPlaylistsWithCoverFlow()
        .map { entities -> entities.map { it.toDomain() } }
        .flowOn(Dispatchers.IO)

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

    suspend fun addSongsToPlaylist(playlistId: Long, items: List<PlaylistItem>) {
        if (items.isEmpty()) return
        db.withTransaction {
            val songEntities = items.map { it.toEntity() }
            dao.insertSongs(songEntities)
            items.forEach { item ->
                dao.removeSongFromPlaylist(playlistId, item.songmid)
            }
            val currentSongs = dao.getSongsInPlaylist(playlistId)
            val startPosition = currentSongs.size
            val crossRefs = items.mapIndexed { index, item ->
                PlaylistSongCrossRef(playlistId, item.songmid, startPosition + index)
            }
            dao.insertPlaylistSongCrossRefs(crossRefs)
        }
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songmid: String) {
        dao.removeSongFromPlaylist(playlistId, songmid)
    }

    fun getSongsInPlaylistFlow(playlistId: Long): Flow<List<PlaylistItem>> {
        return dao.getSongsInPlaylistFlow(playlistId).map { entities ->
            entities.map { it.toPlaylistItem() }
        }.flowOn(Dispatchers.IO)
    }

    private fun SongEntity.toPlaylistItem() = PlaylistItem(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl
    )

    private fun PlaylistItem.toEntity() = SongEntity(
        songmid = songmid,
        title = title,
        artist = artist,
        albumUrl = albumUrl
    )

    private fun PlaylistWithCover.toDomain() = PlaylistCard(
        id = playlist.id,
        name = playlist.name,
        coverUrl = coverUrl ?: "",
        songCount = songs.size
    )
}
