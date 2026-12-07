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
}
