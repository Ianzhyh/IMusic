package com.ianmusica.android.ui.components

import com.ianmusica.android.domain.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 歌词行定位。
 *
 * 这段决定「哪一句被高亮」，边界写错用户立刻能看出来：
 * 第一句之前、正好命中某句、最后一句之后、以及重复时间戳。
 */
class LyricIndexTest {

    private val lyrics = listOf(
        LyricLine(timeMs = 0, text = "第一句"),
        LyricLine(timeMs = 5_000, text = "第二句"),
        LyricLine(timeMs = 12_000, text = "第三句"),
        LyricLine(timeMs = 12_000, text = "第三句重复时间戳"),
        LyricLine(timeMs = 30_000, text = "第五句")
    )

    @Test
    fun `空歌词返回 0`() {
        assertEquals(0, lyricIndexAt(emptyList(), 1_000))
    }

    @Test
    fun `正好命中某句时返回该句`() {
        assertEquals(0, lyricIndexAt(lyrics, 0))
        assertEquals(1, lyricIndexAt(lyrics, 5_000))
        // 12_000 有两行（对唱），按「取最后一条」的规则命中 index 3
        assertEquals(3, lyricIndexAt(lyrics, 12_000))
        assertEquals(4, lyricIndexAt(lyrics, 30_000))
    }

    @Test
    fun `两句之间返回前一句`() {
        assertEquals(0, lyricIndexAt(lyrics, 1))
        assertEquals(0, lyricIndexAt(lyrics, 4_999))
        assertEquals(1, lyricIndexAt(lyrics, 5_001))
        assertEquals(1, lyricIndexAt(lyrics, 11_999))
    }

    @Test
    fun `第一句之前返回 0 而不是负数`() {
        // 前奏/偏移导致位置小于第一句时间戳，此时应高亮第一句
        assertEquals(0, lyricIndexAt(lyrics, -1))
        assertEquals(0, lyricIndexAt(listOf(LyricLine(timeMs = 1_000, text = "x")), 0))
    }

    @Test
    fun `最后一句之后停在最后一句`() {
        assertEquals(4, lyricIndexAt(lyrics, 999_999))
    }

    @Test
    fun `重复时间戳取最后一条`() {
        // 同一时间戳的多行（对唱/双行）应取靠后的那条，保证不会来回跳
        assertEquals(3, lyricIndexAt(lyrics, 12_000))
        assertEquals(3, lyricIndexAt(lyrics, 20_000))
    }

    @Test
    fun `单句歌词任何位置都返回 0`() {
        val single = listOf(LyricLine(timeMs = 2_000, text = "唯一一句"))
        assertEquals(0, lyricIndexAt(single, 0))
        assertEquals(0, lyricIndexAt(single, 2_000))
        assertEquals(0, lyricIndexAt(single, 99_999))
    }

    @Test
    fun `单调递增：位置推进时行号不回退`() {
        var last = 0
        var position = 0L
        while (position <= 35_000L) {
            val index = lyricIndexAt(lyrics, position)
            org.junit.Assert.assertTrue(
                "位置 $position 时行号 $index 小于上一次 $last",
                index >= last
            )
            last = index
            position += 250L
        }
        assertEquals(4, last)
    }
}
