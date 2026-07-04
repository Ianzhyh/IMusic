package com.ianmusica.android.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SongEntity::class, PlaylistEntity::class, PlaylistSongCrossRef::class, LyricEntity::class, StreamUrlCache::class],
    version = 6,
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
    }
}
