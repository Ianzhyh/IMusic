package com.ianmusica.android.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Embedded
import androidx.room.Relation
import androidx.room.Junction

@Entity(
    tableName = "songs",
    indices = [Index(value = ["playCount"])]
)
data class SongEntity(
    @PrimaryKey val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val playCount: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlists",
    indices = [
        Index(value = ["isSystemPlaylist", "createdAt"]),
        Index(value = ["name"]),
    ]
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isSystemPlaylist: Boolean = false, // true for "Favorites" and "Recent"
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * 该本地歌单在 QQ 音乐云端对应的自建歌单 `dirId`（0 = 尚未绑定）。
     *
     * 用途：本地新建歌单时会同步在云端建一份，把 dirId 记下来，之后每次往本地歌单加/删歌
     * 才能把同样的变更写回云端；否则云端那份会永远是个空壳。
     *
     * `defaultValue` 必须显式声明：迁移用 `ALTER TABLE ADD COLUMN ... NOT NULL DEFAULT`，
     * 只有实体上声明了同样的默认值，Room 升级库与新装库的 `TableInfo` 才会逐字段一致。
     */
    @ColumnInfo(defaultValue = "0")
    val cloudDirId: Int = 0,
    /** 对应云端歌单的 `dissId`（展示/跳转用，空串 = 未绑定）。 */
    @ColumnInfo(defaultValue = "''")
    val cloudDissId: String = "",
)

data class PlaylistWithCover(
    @Embedded val playlist: PlaylistEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "songmid",
        associateBy = Junction(
            value = PlaylistSongCrossRef::class,
            parentColumn = "playlistId",
            entityColumn = "songmid"
        )
    )
    val songs: List<SongEntity>
) {
    val coverUrl: String? get() = songs.firstOrNull()?.albumUrl
}

/** 轻量歌单卡片投影：直接通过 SQL 聚合曲目数与首曲封面，避免 `@Relation` 全量加载每个歌单的整张歌曲表。 */
data class CustomPlaylistSummary(
    val id: Long,
    val name: String,
    val cloudDirId: Int,
    val cloudDissId: String,
    val songCount: Int,
    val coverUrl: String?,
)

@Entity(
    tableName = "playlist_song_cross_ref",
    primaryKeys = ["playlistId", "songmid"],
    indices = [
        Index(value = ["songmid"]),
        Index(value = ["playlistId", "position"]),
    ]
)
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songmid: String,
    val position: Int = 0 // To maintain custom ordering
)

@Entity(tableName = "lyrics")
data class LyricEntity(
    @PrimaryKey val songmid: String,
    val lyricsJson: String,
    val fetchedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stream_url_cache",
    primaryKeys = ["songmid", "mediaMid", "quality"],
    indices = [Index(value = ["fetchedAt"])]
)
data class StreamUrlCache(
    val songmid: String,
    val mediaMid: String,
    val url: String,
    val quality: String,
    val fetchedAt: Long = System.currentTimeMillis()
)

/**
 * 待写回 QQ 音乐云端「我喜欢」的红心变更队列（离线 / 网络异常 / 凭据过期时的落盘缓冲）。
 *
 * 语义：同一 songmid 只保留**最后一次**用户意图（`OnConflictStrategy.REPLACE`），
 * 因此「点了又取消」不会在队列里留下两条互相抵消的记录。
 * `attempts` 用于指数退避与放弃判定，避免一条永远失败的歌把队列彻底堵死。
 * `accountUin`（v13）标记归属账号，空串代表未登录游客态，防止切换账号后跨号污染。
 */
@Entity(tableName = "pending_like_sync")
data class PendingLikeSyncEntity(
    @PrimaryKey val songmid: String,
    val liked: Boolean,
    val attempts: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''")
    val accountUin: String = "",
)

/**
 * 已下载（离线）的歌曲，对齐桌面端 DownloadPanel 的下载索引。
 *
 * 音频字节存在 `filesDir/downloads/{songmid}.audio`，这里只存元数据与文件信息；
 * 播放时由 `MediaUriResolver` 走 `file://` 本地路径，不经过网络与流媒体缓存。
 */
@Entity(tableName = "downloaded_songs")
data class DownloadedSongEntity(
    @PrimaryKey val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val mediaMid: String = "",
    val filePath: String,
    val sizeBytes: Long = 0L,
    val downloadedAt: Long = System.currentTimeMillis()
)

/**
 * 通用离线写回队列（v12 新增，v13 补充 accountUin 隔离）。
 *
 * 与只处理红心的 [PendingLikeSyncEntity] 并存：
 * - 后者是历史实现，已有数据与补推逻辑保持不变；
 * - 本表承载**其余所有**云端写操作（歌单增删、收藏专辑/歌单、关注歌手、不喜欢）。
 */
@Entity(tableName = "pending_cloud_op")
data class PendingCloudOpEntity(
    @PrimaryKey val opKey: String,
    /** [com.ianmusica.android.domain.PendingOpType] 的名称。 */
    val type: String,
    val targetId: String,
    val enabled: Boolean,
    /** 附加参数（JSON 或简单分隔串），由各类型的派发函数自行解释。 */
    val payload: String = "",
    val attempts: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''")
    val accountUin: String = "",
)
