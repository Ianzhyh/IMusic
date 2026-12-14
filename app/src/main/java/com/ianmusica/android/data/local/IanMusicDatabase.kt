package com.ianmusica.android.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        LyricEntity::class,
        StreamUrlCache::class,
        DownloadedSongEntity::class,
        PendingLikeSyncEntity::class,
        PendingCloudOpEntity::class
    ],
    version = 13,
    exportSchema = false
)
abstract class IanMusicDatabase : RoomDatabase() {

    abstract fun musicDao(): MusicDao

    companion object {
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Recreate stream_url_cache with new composite primary key (songmid, mediaMid, quality)
                db.execSQL("CREATE TABLE stream_url_cache_new (songmid TEXT NOT NULL, mediaMid TEXT NOT NULL, url TEXT NOT NULL, quality TEXT NOT NULL, fetchedAt INTEGER NOT NULL, PRIMARY KEY(songmid, mediaMid, quality))")
                db.execSQL("INSERT INTO stream_url_cache_new (songmid, mediaMid, url, quality, fetchedAt) SELECT songmid, songmid, url, quality, fetchedAt FROM stream_url_cache")
                db.execSQL("DROP TABLE stream_url_cache")
                db.execSQL("ALTER TABLE stream_url_cache_new RENAME TO stream_url_cache")

                // Remove streamUrl column from songs table
                db.execSQL("CREATE TABLE songs_new (songmid TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, albumUrl TEXT NOT NULL, addedAt INTEGER NOT NULL, PRIMARY KEY(songmid))")
                db.execSQL("INSERT INTO songs_new (songmid, title, artist, albumUrl, addedAt) SELECT songmid, title, artist, albumUrl, addedAt FROM songs")
                db.execSQL("DROP TABLE songs")
                db.execSQL("ALTER TABLE songs_new RENAME TO songs")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lyrics ADD COLUMN fetchedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE songs ADD COLUMN playCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 新增离线下载索引表。
         *
         * 列定义刻意与 Room 为**全新安装**生成的建表语句保持完全一致（不带 DEFAULT），
         * 这样「升级上来的库」和「新装的库」结构逐字节相同，避免迁移校验出现细微差异。
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS downloaded_songs (
                        songmid TEXT NOT NULL,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        albumUrl TEXT NOT NULL,
                        mediaMid TEXT NOT NULL,
                        filePath TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        downloadedAt INTEGER NOT NULL,
                        PRIMARY KEY(songmid)
                    )
                    """.trimIndent()
                )
            }
        }
        /**
         * 新增「待同步红心队列」表：离线点击红心、云端写回失败或凭据过期时把意图落盘，
         * 下次登录 / 冷启动自动按退避重推，避免用户的喜欢在弱网下静默丢失。
         *
         * 列定义与 Room 为全新安装生成的建表语句逐字一致（带 default，但列顺序一致），
         * 保证升级库与新装库结构相同。
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pending_like_sync (
                        songmid TEXT NOT NULL,
                        liked INTEGER NOT NULL,
                        attempts INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(songmid)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * 本地歌单绑定云端自建歌单：新增 `cloudDirId` / `cloudDissId`。
         *
         * 只有绑定成功后，往本地歌单加/删歌才能同步写回云端那份，否则云端歌单永远是空壳。
         * 默认值必须与实体上的 `@ColumnInfo(defaultValue = ...)` 一致，否则 Room 升级校验会失败。
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN cloudDirId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN cloudDissId TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 清空旧歌词缓存：升级前缓存的歌词可能没有翻译文本，且过期时间长达 7 天。
         * 一次性删除后，下次播放会重新拉取带 `trans` 的歌词。
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM lyrics")
            }
        }

        /**
         * 新增「通用离线写回队列」表（v12）。
         *
         * 与只处理红心的 `pending_like_sync` 并存：后者保留历史数据与补推逻辑，
         * 本表承载歌单增删、收藏专辑/歌单、关注歌手、不喜欢五类写操作的重试。
         *
         * 列定义与 Room 为全新安装生成的建表语句逐字一致（含默认值与列顺序），
         * 保证升级库与新装库的 `TableInfo` 完全相同，否则 Room 迁移校验会失败。
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pending_cloud_op (
                        opKey TEXT NOT NULL,
                        type TEXT NOT NULL,
                        targetId TEXT NOT NULL,
                        enabled INTEGER NOT NULL,
                        payload TEXT NOT NULL,
                        attempts INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        PRIMARY KEY(opKey)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * v13 性能优化与跨账号队列隔离迁移：
         * 1. 为高频查询/清理路径补齐 5 条复合/单列索引（stream_url_cache.fetchedAt、
         *    playlist_song_cross_ref(playlistId, position)、playlists(isSystemPlaylist, createdAt)、
         *    playlists(name)、songs(playCount)）；
         * 2. 为两张离线待同步队列补充 `accountUin` 字段（与 `@ColumnInfo(defaultValue = "''")` 严格一致）。
         */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_playCount ON songs (playCount)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlists_isSystemPlaylist_createdAt ON playlists (isSystemPlaylist, createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlists_name ON playlists (name)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_song_cross_ref_playlistId_position ON playlist_song_cross_ref (playlistId, position)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stream_url_cache_fetchedAt ON stream_url_cache (fetchedAt)")
                db.execSQL("ALTER TABLE pending_like_sync ADD COLUMN accountUin TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE pending_cloud_op ADD COLUMN accountUin TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
