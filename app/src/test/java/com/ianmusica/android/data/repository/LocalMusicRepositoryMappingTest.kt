package com.ianmusica.android.data.repository

import android.content.Context
import android.database.Cursor
import android.provider.MediaStore
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MediaStore 查询结果 → 中间行对象的映射。
 *
 * 列索引写错是这类代码最容易犯且最难发现的问题（值会串列），所以单独钉住；
 * 这里刻意不碰 `Uri`（JVM 单测里 `Uri.parse` 是 stub）。
 */
class LocalMusicRepositoryMappingTest {

    private val repository = LocalMusicRepository(mockk<Context>(relaxed = true))

    /**
     * 忠实模拟 Cursor：值按**当前行位置**读取，而不是按「每列一个取值序列」。
     *
     * 后者在有行被跳过时会错位（生产代码先读 title 再读 id，跳过的行不会读 id），
     * 那是 mock 的缺陷而不是代码的缺陷。
     */
    private fun cursorWith(rows: List<Map<String, Any?>>): Cursor {
        val cursor = mockk<Cursor>(relaxed = true)
        // 列索引故意打乱，确保映射不是靠「列顺序恰好一致」蒙对的
        val colToField = mapOf(
            5 to "id",
            0 to "title",
            3 to "artist",
            1 to "album",
            4 to "albumId",
            2 to "duration"
        )

        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID) } returns 5
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE) } returns 0
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST) } returns 3
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM) } returns 1
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID) } returns 4
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION) } returns 2
        every { cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC) } returns -1
        every { cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE) } returns -1
        every { cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME) } returns -1
        every { cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) } returns -1

        var currentRow = -1
        every { cursor.moveToNext() } answers {
            currentRow++
            currentRow < rows.size
        }

        fun valueAt(col: Int): Any? {
            val field = colToField[col] ?: error("未打桩的列索引 $col")
            return rows[currentRow][field]
        }

        every { cursor.getLong(any()) } answers { valueAt(firstArg()) as Long }
        every { cursor.getString(any()) } answers { valueAt(firstArg()) as String }

        return cursor
    }

    @Test
    fun `映射基本字段`() {
        val cursor = cursorWith(
            listOf(
                mapOf(
                    "id" to 42L,
                    "title" to "本地歌",
                    "artist" to "本地歌手",
                    "album" to "本地专辑",
                    "albumId" to 7L,
                    "duration" to 185_000L
                )
            )
        )

        val rows = repository.mapCursorRows(cursor)

        assertEquals(1, rows.size)
        val row = rows[0]
        assertEquals(42L, row.mediaId)
        assertEquals("本地歌", row.title)
        assertEquals("本地歌手", row.artist)
        assertEquals("本地专辑", row.album)
        assertEquals(7L, row.albumId)
        assertEquals(185_000L, row.durationMs)
    }

    @Test
    fun `unknown 歌手被归一成空串`() {
        val cursor = cursorWith(
            listOf(
                mapOf(
                    "id" to 1L,
                    "title" to "t",
                    "artist" to "<unknown>",
                    "album" to "a",
                    "albumId" to 1L,
                    "duration" to 1000L
                )
            )
        )

        assertEquals("", repository.mapCursorRows(cursor)[0].artist)
    }

    @Test
    fun `空标题的条目被跳过`() {
        val cursor = cursorWith(
            listOf(
                mapOf("id" to 1L, "title" to "", "artist" to "a", "album" to "a", "albumId" to 1L, "duration" to 1L),
                mapOf("id" to 2L, "title" to "有效", "artist" to "a", "album" to "a", "albumId" to 1L, "duration" to 1L)
            )
        )

        val rows = repository.mapCursorRows(cursor)

        assertEquals(1, rows.size)
        assertEquals(2L, rows[0].mediaId)
    }

    @Test
    fun `空结果返回空列表`() {
        assertTrue(repository.mapCursorRows(cursorWith(emptyList())).isEmpty())
    }

    @Test
    fun `多条记录按行顺序映射且不串列`() {
        val cursor = cursorWith(
            listOf(
                mapOf("id" to 10L, "title" to "第一首", "artist" to "A", "album" to "X", "albumId" to 1L, "duration" to 60_000L),
                mapOf("id" to 20L, "title" to "第二首", "artist" to "B", "album" to "Y", "albumId" to 2L, "duration" to 120_000L)
            )
        )

        val rows = repository.mapCursorRows(cursor)

        assertEquals(2, rows.size)
        assertEquals(10L, rows[0].mediaId)
        assertEquals("第一首", rows[0].title)
        assertEquals("A", rows[0].artist)
        assertEquals(1L, rows[0].albumId)
        assertEquals(20L, rows[1].mediaId)
        assertEquals("第二首", rows[1].title)
        assertEquals("B", rows[1].artist)
        assertEquals(2L, rows[1].albumId)
    }

    @Test
    fun `权限按系统版本区分`() {
        assertEquals("android.permission.READ_MEDIA_AUDIO", LocalMusicRepository.requiredPermission(33))
        assertEquals("android.permission.READ_MEDIA_AUDIO", LocalMusicRepository.requiredPermission(34))
        assertEquals("android.permission.READ_EXTERNAL_STORAGE", LocalMusicRepository.requiredPermission(32))
        assertEquals("android.permission.READ_EXTERNAL_STORAGE", LocalMusicRepository.requiredPermission(24))
    }

    private fun filterCursor(rows: List<Map<String, Any?>>): Cursor {
        val cursor = mockk<Cursor>(relaxed = true)
        val colToField = mapOf(
            0 to "id", 1 to "title", 2 to "artist", 3 to "album", 4 to "albumId", 5 to "duration",
            6 to "isMusic", 7 to "mime", 8 to "displayName", 9 to "relativePath"
        )
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID) } returns 0
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE) } returns 1
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST) } returns 2
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM) } returns 3
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID) } returns 4
        every { cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION) } returns 5
        every { cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC) } returns 6
        every { cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE) } returns 7
        every { cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME) } returns 8
        every { cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) } returns 9
        var current = -1
        every { cursor.moveToNext() } answers { current++; current < rows.size }
        every { cursor.getLong(any()) } answers { (rows[current][colToField[firstArg()]!!] as Number).toLong() }
        every { cursor.getInt(any()) } answers { (rows[current][colToField[firstArg()]!!] as? Number)?.toInt() ?: 0 }
        every { cursor.getString(any()) } answers { rows[current][colToField[firstArg()]!!] as? String }
        return cursor
    }

    @Test
    fun `录音铃声通知音不进入本地音乐列表`() {
        val rows = filterCursor(listOf(
            mapOf("id" to 1L, "title" to "我的歌", "artist" to "歌手", "album" to "专辑", "albumId" to 1L, "duration" to 180000L, "isMusic" to 1, "mime" to "audio/flac", "displayName" to "song.flac", "relativePath" to "Music/"),
            mapOf("id" to 2L, "title" to "录音1", "artist" to "我", "album" to "", "albumId" to 0L, "duration" to 30000L, "isMusic" to 1, "mime" to "audio/mp4", "displayName" to "rec.m4a", "relativePath" to "Recordings/"),
            mapOf("id" to 3L, "title" to "memo", "artist" to "", "album" to "", "albumId" to 0L, "duration" to 30000L, "isMusic" to 1, "mime" to "audio/amr", "displayName" to "memo.amr", "relativePath" to "Music/"),
            mapOf("id" to 4L, "title" to "来电", "artist" to "", "album" to "", "albumId" to 0L, "duration" to 5000L, "isMusic" to 1, "mime" to "audio/ogg", "displayName" to "ring.ogg", "relativePath" to "Ringtones/"),
            mapOf("id" to 5L, "title" to "通知音", "artist" to "", "album" to "", "albumId" to 0L, "duration" to 1000L, "isMusic" to 1, "mime" to "audio/ogg", "displayName" to "notify.ogg", "relativePath" to "Notifications/"),
            mapOf("id" to 6L, "title" to "Screen Recording", "artist" to "", "album" to "", "albumId" to 0L, "duration" to 30000L, "isMusic" to 1, "mime" to "audio/mp4", "displayName" to "Screen Recording 1.mp4", "relativePath" to "Movies/"),
            mapOf("id" to 7L, "title" to "语音备忘", "artist" to "", "album" to "", "albumId" to 0L, "duration" to 30000L, "isMusic" to 1, "mime" to "audio/mp4", "displayName" to "a.m4a", "relativePath" to "Music/")
        ))
        val mapped = repository.mapCursorRows(rows)
        assertEquals(listOf(1L), mapped.map { it.mediaId })
    }

    @Test
    fun `纯过滤策略`() {
        assertTrue(LocalMusicFilter.isMusic("audio/flac", "Music/", "晴天", 200000L, true))
        assertTrue(!LocalMusicFilter.isMusic("audio/mp4", "Recordings/", "录音", 200000L, true))
        assertTrue(!LocalMusicFilter.isMusic("audio/ogg", "Ringtones/", "来电", 200000L, true))
        assertTrue(!LocalMusicFilter.isMusic("audio/flac", "Music/", "录音文件", 200000L, true))
        assertTrue(!LocalMusicFilter.isMusic("audio/flac", "Music/", "晴天", 200000L, false))
        // Real phone samples: MediaStore reports IS_MUSIC=1 for these non-music rows.
        assertTrue(!LocalMusicFilter.isMusic("audio/mp4", "Download/WeiXin/", "2026年06月03日 19点52分", 413416L, true, "2026年06月03日 19点52分.m4a"))
        assertTrue(!LocalMusicFilter.isMusic("audio/mp4", "Download/WeiXin/", "06-22-2026 16.46", 606112L, true, "06-22-2026 16.46.m4a"))
        assertTrue(!LocalMusicFilter.isMusic("audio/mp4", "Download/QQ/", "obj_w5rDlsOJwrLDjj7CmsOj_7969198017", 47694L, true, "obj_w5rDlsOJwrLDjj7CmsOj_7969198017.m4a"))
        assertTrue(!LocalMusicFilter.isMusic("audio/mpeg", "Music/_.MscDir/", "MscDIValidatorDat", 0L, true, "MscDIValidatorDat.mp3"))
        assertTrue(!LocalMusicFilter.isMusic("audio/mpeg", "Download/BaiduNetdisk/我的资源/", "风骚律师片头曲电话铃声", 17067L, true, "风骚律师片头曲电话铃声.mp3"))
        // Legitimate local music in Music and in a third-party download folder remains visible.
        assertTrue(LocalMusicFilter.isMusic("audio/mpeg", "Music/", "晴天", 200000L, true, "4_6030374829385852674.mp3"))
        assertTrue(LocalMusicFilter.isMusic("audio/flac", "Download/KuGouLite/Music/", "陶喆 - 飞机场的10：30", 200000L, true, "陶喆 - 飞机场的10：30.kgm.flac"))
        // QQ 音乐加密文件由加密曲库识别后并入本地列表；MediaStore 原始行不直接展示，避免被当成普通音频播放。
        assertTrue(!LocalMusicFilter.isMusic("audio/flac", "Music/QQMusic/song/", "路小雨", 0L, true, "周杰伦 - 路小雨 [mqms2].mflac2.flac"))
    }
}
