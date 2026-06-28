package com.example.ianmusic.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SongEntity::class, PlaylistEntity::class, PlaylistSongCrossRef::class, LyricEntity::class, StreamUrlCache::class],
    version = 4,
    exportSchema = false
)
abstract class IanMusicDatabase : RoomDatabase() {

    abstract fun musicDao(): MusicDao

}
