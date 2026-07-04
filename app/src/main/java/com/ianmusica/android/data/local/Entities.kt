package com.ianmusica.android.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Embedded
import androidx.room.Relation
import androidx.room.Junction

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val songmid: String,
    val title: String,
    val artist: String,
    val albumUrl: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isSystemPlaylist: Boolean = false, // true for "Favorites" and "Recent"
    val createdAt: Long = System.currentTimeMillis()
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

@Entity(
    tableName = "playlist_song_cross_ref",
    primaryKeys = ["playlistId", "songmid"],
    indices = [androidx.room.Index(value = ["songmid"])]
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

@Entity(tableName = "stream_url_cache", primaryKeys = ["songmid", "mediaMid", "quality"])
data class StreamUrlCache(
    val songmid: String,
    val mediaMid: String,
    val url: String,
    val quality: String,
    val fetchedAt: Long = System.currentTimeMillis()
)
