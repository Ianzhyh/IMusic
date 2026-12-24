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

    @Suppress("DEPRECATION")
    private val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.IS_MUSIC,
        MediaStore.Audio.Media.MIME_TYPE,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.RELATIVE_PATH,
        MediaStore.Audio.Media.DATA,
    )

    suspend fun queryLocalSongs(): List<Song> = queryLocalSongsWithPaths().map { it.first }

    /** 查询本地歌曲并附带可读磁盘路径（用于查找同目录伴生 `.lrc` 歌词文件）。 */
    suspend fun queryLocalSongsWithPaths(): List<Pair<Song, String?>> = withContext(Dispatchers.IO) {
        try {
            val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
            val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                mapCursorRows(cursor).map { it.toSong(collection) to it.filePath }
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
        val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC).takeIf { it >= 0 }
        val mimeCol = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE).takeIf { it >= 0 }
        val nameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME).takeIf { it >= 0 }
        val relativeCol = cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH).takeIf { it >= 0 }
        @Suppress("DEPRECATION")
        val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA).takeIf { it >= 0 }

        val out = mutableListOf<LocalSongRow>()
        while (cursor.moveToNext() && out.size < MAX_SONGS) {
            val rawTitle = cursor.getString(titleCol).orEmpty()
            if (rawTitle.isBlank()) continue
            val durationMs = cursor.getLong(durationCol)
            // Legacy/test cursors may not expose optional columns; absent metadata keeps the IS_MUSIC-only behavior.
            val isMusicFlag = if (isMusicCol != null) runCatching { cursor.getInt(isMusicCol) != 0 }.getOrDefault(true) else true
            val mime = if (mimeCol != null) runCatching { cursor.getString(mimeCol) }.getOrNull() else null
            val displayName = if (nameCol != null) runCatching { cursor.getString(nameCol) }.getOrNull() else null
            val relativePath = if (relativeCol != null) runCatching { cursor.getString(relativeCol) }.getOrNull() else null
            val filePath = if (dataCol != null) runCatching { cursor.getString(dataCol) }.getOrNull() else null
            if (!LocalMusicFilter.isMusic(mime, relativePath, rawTitle, durationMs, isMusicFlag, displayName)) continue
            val rawArtist = cursor.getString(artistCol).orEmpty()
            val cleaned = LocalTrackMetadataParser.cleanLocalMetadata(
                rawTitle = rawTitle,
                rawArtist = rawArtist,
                displayName = displayName,
            )
            val rawAlbum = cursor.getString(albumCol).orEmpty().takeIf { it != "<unknown>" }.orEmpty()
            out.add(
                LocalSongRow(
                    mediaId = cursor.getLong(idCol),
                    title = cleaned.title,
                    artist = cleaned.artist,
                    album = rawAlbum,
                    albumId = cursor.getLong(albumIdCol),
                    durationMs = durationMs,
                    filePath = filePath,
                )
            )
        }
        return out
    }
    private fun LocalSongRow.toSong(collection: Uri): Song {
        val artUri = if (albumId > 0L) albumArtUri(albumId).toString() else ""
        return Song(
            id = "local:$mediaId",
            title = title,
            artist = artist,
            albumUrl = artUri,
            mediaMid = "",
            interval = (durationMs / 1000L).toInt(),
            albumUrlLarge = artUri,
            albumName = album,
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
    val durationMs: Long,
    val filePath: String? = null,
)
