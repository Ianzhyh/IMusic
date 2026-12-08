package com.ianmusica.android.playback.vendor

import com.ianmusica.android.domain.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 歌词定位是各厂商岛共用的核心逻辑，必须纯函数可测：
 * 二分定位错了，所有厂商的「当前句」都会错。
 */
class LyricCursorTest {

    private fun lines(vararg times: Long) = times.map { LyricLine(timeMs = it, text = "t$it") }

    @Test
    fun `空歌词返回负一`() {
        assertEquals(-1, LyricCursor.currentIndex(emptyList(), 0L))
        assertEquals(-1, LyricCursor.currentIndex(emptyList(), 10_000L))
    }

    @Test
    fun `位置早于首行返回负一`() {
        val lyrics = lines(1_000L, 2_000L)
        assertEquals(-1, LyricCursor.currentIndex(lyrics, 0L))
        assertEquals(-1, LyricCursor.currentIndex(lyrics, 999L))
    }

    @Test
    fun `行首边界取当前行`() {
        val lyrics = lines(1_000L, 2_000L, 3_000L)
        assertEquals(0, LyricCursor.currentIndex(lyrics, 1_000L))
        assertEquals(1, LyricCursor.currentIndex(lyrics, 2_000L))
        assertEquals(2, LyricCursor.currentIndex(lyrics, 9_999L))
    }

    @Test
    fun `二分结果与线性扫描一致`() {
        val lyrics = (0 until 5_000).map { LyricLine(timeMs = it * 137L, text = "line$it") }
        for (position in 0L..(5_000L * 137L) step 997L) {
            val expected = lyrics.indexOfLast { it.timeMs <= position }
            assertEquals("position=$position", expected, LyricCursor.currentIndex(lyrics, position))
        }
    }

    @Test
    fun `下一行越界返回负一`() {
        val lyrics = lines(0L, 1_000L)
        assertEquals(1, LyricCursor.nextIndex(lyrics, 0))
        assertEquals(-1, LyricCursor.nextIndex(lyrics, 1))
        assertEquals(0, LyricCursor.nextIndex(lyrics, -1))
        assertEquals(-1, LyricCursor.nextIndex(emptyList(), -1))
    }

    @Test
    fun `没有显式结束时间时用下一行开始时间兜底`() {
        val lyrics = lines(1_000L, 3_000L)
        assertEquals(3_000L, LyricCursor.lineEndMs(lyrics, 0))
        assertEquals(Long.MAX_VALUE, LyricCursor.lineEndMs(lyrics, 1))
    }

    @Test
    fun `显式结束时间优先于下一行开始时间`() {
        val lyrics = listOf(
            LyricLine(timeMs = 1_000L, text = "a", endTimeMs = 2_500L),
            LyricLine(timeMs = 3_000L, text = "b"),
        )
        assertEquals(2_500L, LyricCursor.lineEndMs(lyrics, 0))
    }

    @Test
    fun `间奏不在任何一行内`() {
        val lyrics = lines(1_000L, 3_000L)
        assertTrue(LyricCursor.isWithinLine(lyrics, 0, 1_500L))
        assertFalse(LyricCursor.isWithinLine(lyrics, 0, 3_000L))
        assertFalse(LyricCursor.isWithinLine(lyrics, -1, 1_500L))
    }
}
