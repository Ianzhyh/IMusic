package com.ianmusica.android.ui.lyrics

import com.ianmusica.android.domain.LyricChar
import com.ianmusica.android.domain.LyricLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [LyricMapping] 与 MeiloX 时间轴算法（间奏呼吸等待球、真实结束时间）单元测试。
 */
class LyricMappingTest {

    @Test
    fun `空列表映射出空 SyncedLyrics`() {
        val result = LyricMapping.toSyncedLyrics(emptyList())
        assertTrue(result.lines.isEmpty())
    }

    @Test
    fun `纯 LRC（无逐字）映射为 SyncedLine 对齐 MeiloX`() {
        val lines = listOf(
            LyricLine(timeMs = 0, text = "第一句"),
            LyricLine(timeMs = 4_000, text = "第二句"),
        )
        val result = LyricMapping.toSyncedLyrics(lines)
        assertEquals(2, result.lines.size)

        val first = result.lines[0] as SyncedLine
        assertEquals("第一句", first.content)
        assertEquals(0, first.start)
        assertEquals(4_000, first.end)
    }

    @Test
    fun `durationMs 为 0 的音节被补成 1ms 而不是抛异常`() {
        val chars = listOf(
            LyricChar("A", startMs = 1_000, durationMs = 0),
            LyricChar("B", startMs = 1_000, durationMs = 0),
            LyricChar("C", startMs = 2_000, durationMs = 500),
        )
        val lines = listOf(
            LyricLine(timeMs = 1_000, text = "ABC", chars = chars, endTimeMs = 2_500),
            LyricLine(timeMs = 3_000, text = "next"),
        )
        val result = LyricMapping.toSyncedLyrics(lines)
        val first = result.lines[0] as KaraokeLine.MainKaraokeLine

        assertEquals(3, first.syllables.size)
        first.syllables.forEach { syllable ->
            assertTrue(
                "syllable end 必须 > start：${syllable.content} ${syllable.start}..${syllable.end}",
                syllable.end > syllable.start,
            )
        }
        assertEquals(1_001, first.syllables[0].end)
        assertEquals(1_001, first.syllables[1].end)
        assertEquals(2_500, first.syllables[2].end)
        assertEquals(2_500, first.end)
    }

    @Test
    fun `最后一行用兜底时长，不会被裁成 0`() {
        val lines = listOf(LyricLine(timeMs = 10_000, text = "only"))
        val result = LyricMapping.toSyncedLyrics(lines)
        val only = result.lines[0] as SyncedLine
        assertEquals(10_000, only.start)
        assertEquals(10_000 + LyricMapping.LAST_LINE_FALLBACK_MS, only.end)
    }

    @Test
    fun `空文本字符列表退化为 SyncedLine`() {
        val chars = listOf(
            LyricChar("", startMs = 0, durationMs = 100),
            LyricChar("  ", startMs = 100, durationMs = 100),
        )
        val lines = listOf(
            LyricLine(timeMs = 0, text = "有字", chars = chars),
            LyricLine(timeMs = 500, text = "next"),
        )
        val result = LyricMapping.toSyncedLyrics(lines)
        val first = result.lines[0] as SyncedLine
        assertEquals("有字", first.content)
    }

    @Test
    fun `负时间被钳到 0`() {
        val chars = listOf(LyricChar("X", startMs = -50, durationMs = 100))
        val lines = listOf(
            LyricLine(timeMs = -100, text = "X", chars = chars),
            LyricLine(timeMs = 200, text = "next"),
        )
        val result = LyricMapping.toSyncedLyrics(lines)
        val first = result.lines[0] as KaraokeLine.MainKaraokeLine
        assertEquals(0, first.start)
        assertEquals(0, first.syllables[0].start)
    }

    @Test
    fun `翻译被带到 SyncedLine 与 KaraokeLine 上`() {
        val lrcLines = listOf(LyricLine(timeMs = 0, text = "hello", trans = "你好"))
        val lrcFirst = LyricMapping.toSyncedLyrics(lrcLines).lines[0] as SyncedLine
        assertEquals("你好", lrcFirst.translation)

        val qrcLines = listOf(
            LyricLine(
                timeMs = 0,
                text = "hello",
                chars = listOf(LyricChar("hello", 0, 1000)),
                trans = "你好",
                endTimeMs = 1000,
            ),
        )
        val qrcFirst = LyricMapping.toSyncedLyrics(qrcLines).lines[0] as KaraokeLine.MainKaraokeLine
        assertEquals("你好", qrcFirst.translation)
    }

    @Test
    fun `空白翻译按无翻译处理`() {
        val lines = listOf(LyricLine(timeMs = 0, text = "hello", trans = "   "))
        val first = LyricMapping.toSyncedLyrics(lines).lines[0] as SyncedLine
        assertEquals(null, first.translation)
    }

    @Test
    fun `QRC 保留真实唱段结束时间并在前奏与间奏触发三点呼吸等待球区间`() {
        val lines = listOf(
            LyricLine(
                timeMs = 8_000,
                text = "第一句",
                chars = listOf(LyricChar("第一句", startMs = 8_000, durationMs = 3_000)),
                endTimeMs = 11_000,
            ),
            LyricLine(
                timeMs = 22_000,
                text = "间奏后的第二句",
                chars = listOf(LyricChar("间奏后的第二句", startMs = 22_000, durationMs = 4_000)),
                endTimeMs = 26_000,
            ),
        )
        val synced = LyricMapping.toSyncedLyrics(lines)
        val quiet = lyricQuietIntervals(synced.lines)

        // 0..7999 (8s 前奏) + 11000..21999 (11s 间奏)
        assertEquals(2, quiet.size)
        assertEquals(0 until 8_000, quiet[0])
        assertEquals(11_000 until 22_000, quiet[1])
        assertNotNull("间奏 15s 应命中呼吸等待球", lyricQuietIntervalAt(quiet, 15_000))
        // 间奏期焦点指向下一句，且当前活跃句为空（上一句柔和压暗）
        assertTrue(activeMainLyricLineIndices(synced.lines, 15_000).isEmpty())
        assertEquals(1, lyricFocusLineIndex(synced.lines, 15_000))
    }
}
