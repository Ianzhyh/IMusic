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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongIfAbsent(song: SongEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongsIfAbsent(songs: List<SongEntity>)

    @Query("SELECT * FROM songs WHERE songmid = :songmid")
    suspend fun getSong(songmid: String): SongEntity?

    // Playlists
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylist(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE name = :name LIMIT 1")
    suspend fun getPlaylistByName(name: String): PlaylistEntity?

    /** 记录本地歌单与云端自建歌单的绑定关系（新建歌单成功后调用）。 */
    @Query("UPDATE playlists SET cloudDirId = :dirId, cloudDissId = :dissId WHERE id = :playlistId")
    suspend fun bindPlaylistToCloud(playlistId: Long, dirId: Int, dissId: String)

    /** 切换账号时解除旧账号的云端歌单绑定，防止新账号误把写请求打到旧账号的 dirId 上。 */
    @Query("UPDATE playlists SET cloudDirId = 0, cloudDissId = '' WHERE cloudDirId > 0")
    suspend fun clearAllCloudPlaylistBindings()

    @Query("SELECT * FROM playlists WHERE name IN (:names)")
    suspend fun getPlaylistsByNames(names: List<String>): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE isSystemPlaylist = 0 ORDER BY createdAt DESC")
    fun getCustomPlaylistsFlow(): Flow<List<PlaylistEntity>>

    @Transaction
    @Query("SELECT * FROM playlists WHERE isSystemPlaylist = 0 ORDER BY createdAt DESC")
    fun getCustomPlaylistsWithCoverFlow(): Flow<List<PlaylistWithCover>>

    /** 轻量查询自定义歌单列表（仅返回曲目数与首曲封面，不加载每张歌单的完整歌曲明细）。 */
    @Query("""
        SELECT
            p.id AS id,
            p.name AS name,
            p.cloudDirId AS cloudDirId,
            p.cloudDissId AS cloudDissId,
            (SELECT COUNT(*) FROM playlist_song_cross_ref r WHERE r.playlistId = p.id) AS songCount,
            (
                SELECT s.albumUrl FROM songs s
                INNER JOIN playlist_song_cross_ref r ON s.songmid = r.songmid
                WHERE r.playlistId = p.id
                ORDER BY r.position ASC, r.songmid ASC
                LIMIT 1
            ) AS coverUrl
        FROM playlists p
        WHERE p.isSystemPlaylist = 0
        ORDER BY p.createdAt DESC
    """)
    fun getCustomPlaylistsSummaryFlow(): Flow<List<CustomPlaylistSummary>>

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    // Cross Ref
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSongCrossRef(crossRef: PlaylistSongCrossRef)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSongCrossRefs(refs: List<PlaylistSongCrossRef>)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_song_cross_ref WHERE playlistId = :playlistId")
    suspend fun getMaxPositionInPlaylist(playlistId: Long): Int

    @Query("SELECT COUNT(*) FROM playlist_song_cross_ref WHERE playlistId = :playlistId")
    suspend fun getPlaylistSongCount(playlistId: Long): Int

    @Query("""
        DELETE FROM playlist_song_cross_ref
        WHERE playlistId = :playlistId
          AND songmid NOT IN (
              SELECT songmid FROM playlist_song_cross_ref
              WHERE playlistId = :playlistId
              ORDER BY position DESC, songmid DESC
              LIMIT :keepCount
          )
    """)
    suspend fun trimPlaylistToLatest(playlistId: Long, keepCount: Int)

    @Query("DELETE FROM playlist_song_cross_ref WHERE playlistId = :playlistId AND songmid = :songmid")
    suspend fun removeSongFromPlaylist(playlistId: Long, songmid: String)

    /** 批量移除（多选批量操作）。单条 SQL，避免逐条往返。 */
    @Query("DELETE FROM playlist_song_cross_ref WHERE playlistId = :playlistId AND songmid IN (:songmids)")
    suspend fun removeSongsFromPlaylist(playlistId: Long, songmids: List<String>)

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

    /** 仅投影 songmid（纯主索引覆盖扫描，零 songs 表 JOIN，10000 首歌单内存开销降 10 倍）。 */
    @Query("SELECT songmid FROM playlist_song_cross_ref WHERE playlistId = :playlistId")
    suspend fun getSongmidsInPlaylist(playlistId: Long): List<String>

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

    @Query("DELETE FROM stream_url_cache WHERE songmid = :songmid")
    suspend fun deleteStreamUrlCacheForSong(songmid: String)

    // Play Count
    @Query("UPDATE songs SET playCount = playCount + 1 WHERE songmid = :songmid")
    suspend fun incrementPlayCount(songmid: String)

    /** 刷新曲目最新时间戳（用于最近播放云端与本地按最新数据合并排序）。 */
    @Query("UPDATE songs SET addedAt = CASE WHEN addedAt < :timestampMs THEN :timestampMs ELSE addedAt END WHERE songmid = :songmid")
    suspend fun updateSongTimestampAtLeast(songmid: String, timestampMs: Long)

    /** 合并云端播放次数（取本地与云端较大值，绝不覆盖本地更高计数）。 */
    @Query("UPDATE songs SET playCount = CASE WHEN playCount < :count THEN :count ELSE playCount END WHERE songmid = :songmid")
    suspend fun updatePlayCountAtLeast(songmid: String, count: Int)

    @Query("SELECT playCount FROM songs WHERE songmid = :songmid")
    suspend fun getPlayCount(songmid: String): Int?

    @Query("SELECT songmid, playCount FROM songs WHERE playCount > 0")
    fun getPlayCountsFlow(): Flow<List<SongPlayCount>>

    // ---- 待同步红心队列（离线/异常时落盘，登录后自动补推） ----

    /** 入队或覆盖同一歌曲的待同步意图（REPLACE 语义 = 以最后一次点击为准）。 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingLikeSync(entity: PendingLikeSyncEntity)

    @Query("SELECT * FROM pending_like_sync WHERE attempts < :maxAttempts ORDER BY updatedAt ASC LIMIT :limit")
    suspend fun getPendingLikeSync(maxAttempts: Int, limit: Int): List<PendingLikeSyncEntity>

    @Query("SELECT COUNT(*) FROM pending_like_sync")
    suspend fun countPendingLikeSync(): Int

    @Query("DELETE FROM pending_like_sync WHERE songmid = :songmid")
    suspend fun deletePendingLikeSync(songmid: String)

    @Query("DELETE FROM pending_like_sync WHERE attempts >= :maxAttempts")
    suspend fun deleteExhaustedPendingLikeSync(maxAttempts: Int)

    @Query("UPDATE pending_like_sync SET attempts = attempts + 1, updatedAt = :now WHERE songmid = :songmid")
    suspend fun bumpPendingLikeSyncAttempt(songmid: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM pending_like_sync")
    suspend fun clearPendingLikeSync()

    /** 供单测/调试观察队列内容的快照（按入队顺序）。 */
    @Query("SELECT * FROM pending_like_sync ORDER BY updatedAt ASC")
    suspend fun getAllPendingLikeSync(): List<PendingLikeSyncEntity>

    // ---- 离线下载 ----

    @Query("SELECT * FROM downloaded_songs ORDER BY downloadedAt DESC")
    fun getDownloadedSongsFlow(): kotlinx.coroutines.flow.Flow<List<DownloadedSongEntity>>

    @Query("SELECT * FROM downloaded_songs ORDER BY downloadedAt DESC")
    suspend fun getDownloadedSongs(): List<DownloadedSongEntity>

    @Query("SELECT * FROM downloaded_songs WHERE songmid = :songmid LIMIT 1")
    suspend fun getDownloadedSong(songmid: String): DownloadedSongEntity?

    @Query("SELECT songmid FROM downloaded_songs")
    suspend fun getDownloadedSongmids(): List<String>

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadedSong(entity: DownloadedSongEntity)

    @Query("DELETE FROM downloaded_songs WHERE songmid = :songmid")
    suspend fun deleteDownloadedSong(songmid: String)

    @Query("DELETE FROM downloaded_songs")
    suspend fun clearDownloadedSongs()

    // ---- 通用离线写回队列（v12） ----

    /**
     * 入队 / 覆盖同 key 条目。
     *
     * 用 `REPLACE` 实现「同类型同目标只留一条」：用户「点了又取消」时
     * 直接覆盖成最后一次意图，而不是追加两条互相抵消的记录。
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingCloudOp(entity: PendingCloudOpEntity)

    @Query("SELECT * FROM pending_cloud_op ORDER BY updatedAt ASC")
    suspend fun getAllPendingCloudOps(): List<PendingCloudOpEntity>

    @Query("SELECT * FROM pending_cloud_op WHERE attempts < :maxAttempts ORDER BY updatedAt ASC LIMIT :limit")
    suspend fun getPendingCloudOps(maxAttempts: Int, limit: Int): List<PendingCloudOpEntity>

    @Query("SELECT COUNT(*) FROM pending_cloud_op")
    suspend fun countPendingCloudOps(): Int

    @Query("DELETE FROM pending_cloud_op WHERE opKey = :opKey")
    suspend fun deletePendingCloudOp(opKey: String)

    @Query("UPDATE pending_cloud_op SET attempts = attempts + 1, updatedAt = :now WHERE opKey = :opKey")
    suspend fun bumpPendingCloudOpAttempt(opKey: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM pending_cloud_op WHERE attempts >= :maxAttempts")
    suspend fun deleteExhaustedPendingCloudOps(maxAttempts: Int)

    @Query("DELETE FROM pending_cloud_op")
    suspend fun clearPendingCloudOps()
}

data class SongPlayCount(
    val songmid: String,
    val playCount: Int,
)