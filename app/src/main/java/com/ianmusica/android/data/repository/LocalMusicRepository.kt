package com.ianmusica.android.data.repository

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import com.ianmusica.android.domain.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 本地音乐（对齐桌面端 `LocalLibraryPage`）。
 *
 * Android 侧**不另建数据库**：系统 MediaStore 本身就是设备音频的索引，
 * 直接查询它比复制一份更不容易出现「文件已删但库里还在」的不一致。
 *
 * 查询是只读的，不需要任何写权限。
 */
@Singleton
class LocalMusicRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        /** 单次查询上限，避免超大曲库一次性把内存打满。 */
        const val MAX_SONGS = 2000

        /** 需要读取音频的运行时权限（按系统版本区分）。 */
        fun requiredPermission(sdkInt: Int): String =
            if (sdkInt >= 33) "android.permission.READ_MEDIA_AUDIO"
            else "android.permission.READ_EXTERNAL_STORAGE"
    }

    private val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.IS_MUSIC
    )

    suspend fun queryLocalSongs(): List<Song> = withContext(Dispatchers.IO) {
        try {
            val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
            val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                mapCursorRows(cursor).map { it.toSong(collection) }
            } ?: emptyList()
        } catch (e: SecurityException) {
            // 没授权：返回空列表，UI 会引导去授权
            emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Cursor → 中间行对象。
     *
     * 刻意**不碰 `Uri`**：`Uri.parse` / `MediaStore.EXTERNAL_CONTENT_URI` 在 JVM 单测里是
     * stub（返回 null），而列索引与字段归一化恰恰是最容易写错的部分，
     * 拆开之后这部分就能用固定 Cursor 覆盖。
     */
    internal fun mapCursorRows(cursor: Cursor): List<LocalSongRow> {
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
        val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

        val out = mutableListOf<LocalSongRow>()
        while (cursor.moveToNext() && out.size < MAX_SONGS) {
            val title = cursor.getString(titleCol).orEmpty()
            if (title.isBlank()) continue
            out.add(
                LocalSongRow(
                    mediaId = cursor.getLong(idCol),
                    title = title,
                    // MediaStore 对未知歌手会写 <unknown>，这里归一成空串
                    artist = cursor.getString(artistCol).orEmpty().takeIf { it != "<unknown>" }.orEmpty(),
                    album = cursor.getString(albumCol).orEmpty(),
                    albumId = cursor.getLong(albumIdCol),
                    durationMs = cursor.getLong(durationCol)
                )
            )
        }
        return out
    }

    private fun LocalSongRow.toSong(collection: Uri): Song {
        val artUri = albumArtUri(albumId).toString()
        return Song(
            id = "local:$mediaId",
            title = title,
            artist = artist,
            albumUrl = artUri,
            mediaMid = "",
            interval = (durationMs / 1000L).toInt(),
            albumUrlLarge = artUri,
            localUri = ContentUris.withAppendedId(collection, mediaId).toString()
        )
    }

    private fun albumArtUri(albumId: Long): Uri =
        ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)
}

/** MediaStore 一行音频的中间表示（不含任何 Android Uri 依赖，便于单测）。 */
internal data class LocalSongRow(
    val mediaId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long
)
