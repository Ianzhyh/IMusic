package com.ianmusica.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicDao {

    // Songs
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSong(song: SongEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<SongEntity>)

    @Query("SELECT * FROM songs WHERE songmid = :songmid")
    suspend fun getSong(songmid: String): SongEntity?

    // Playlists
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylist(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE name = :name LIMIT 1")
    suspend fun getPlaylistByName(name: String): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE name IN (:names)")
    suspend fun getPlaylistsByNames(names: List<String>): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE isSystemPlaylist = 0 ORDER BY createdAt DESC")
    fun getCustomPlaylistsFlow(): Flow<List<PlaylistEntity>>

    @Transaction
    @Query("SELECT * FROM playlists WHERE isSystemPlaylist = 0 ORDER BY createdAt DESC")
    fun getCustomPlaylistsWithCoverFlow(): Flow<List<PlaylistWithCover>>

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    // Cross Ref
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSongCrossRef(crossRef: PlaylistSongCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSongCrossRefs(refs: List<PlaylistSongCrossRef>)

    @Query("DELETE FROM playlist_song_cross_ref WHERE playlistId = :playlistId AND songmid = :songmid")
    suspend fun removeSongFromPlaylist(playlistId: Long, songmid: String)

    @Query("DELETE FROM playlist_song_cross_ref WHERE playlistId = :playlistId")
    suspend fun clearPlaylist(playlistId: Long)

    // Relationships
    @Transaction
    @Query("""
        SELECT songs.* FROM songs 
        INNER JOIN playlist_song_cross_ref ON songs.songmid = playlist_song_cross_ref.songmid 
        WHERE playlist_song_cross_ref.playlistId = :playlistId 
        ORDER BY playlist_song_cross_ref.position ASC, playlist_song_cross_ref.songmid ASC
    """)
    fun getSongsInPlaylistFlow(playlistId: Long): Flow<List<SongEntity>>

    @Transaction
    @Query("""
        SELECT songs.* FROM songs 
        INNER JOIN playlist_song_cross_ref ON songs.songmid = playlist_song_cross_ref.songmid 
        WHERE playlist_song_cross_ref.playlistId = :playlistId 
        ORDER BY playlist_song_cross_ref.position ASC, playlist_song_cross_ref.songmid ASC
    """)
    suspend fun getSongsInPlaylist(playlistId: Long): List<SongEntity>
    
    @Query("SELECT EXISTS(SELECT 1 FROM playlist_song_cross_ref WHERE playlistId = :playlistId AND songmid = :songmid)")
    suspend fun isSongInPlaylist(playlistId: Long, songmid: String): Boolean

    // Lyrics
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLyric(lyric: LyricEntity)

    @Query("SELECT * FROM lyrics WHERE songmid = :songmid")
    suspend fun getLyric(songmid: String): LyricEntity?

    @Query("DELETE FROM lyrics")
    suspend fun clearAllLyrics()

    // Stream URL Cache
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStreamUrl(cache: StreamUrlCache)

    @Query("SELECT * FROM stream_url_cache WHERE songmid = :songmid AND mediaMid = :mediaMid AND quality = :quality")
    suspend fun getStreamUrlCache(songmid: String, mediaMid: String, quality: String): StreamUrlCache?

    @Query("DELETE FROM stream_url_cache WHERE fetchedAt < :beforeTimestamp")
    suspend fun clearExpiredStreamUrls(beforeTimestamp: Long)
}

