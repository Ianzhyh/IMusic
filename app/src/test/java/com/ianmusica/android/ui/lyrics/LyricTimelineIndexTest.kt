package com.ianmusica.android.ui.lyrics

import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证 O(log N) + O(1) [LyricTimelineIndex] 与线性基线函数在所有对唱/和声/边界场景下结果 100% 严格等价。
 */
class LyricTimelineIndexTest {

    private fun mainLine(
        start: Int,
        end: Int,
        alignment: KaraokeAlignment = KaraokeAlignment.Start,
    ): KaraokeLine.MainKaraokeLine = KaraokeLine.MainKaraokeLine(
        syllables = listOf(KaraokeSyllable("A", start, end)),
        translation = null,
        alignment = alignment,
        start = start,
        end = end,
    )

    private fun accLine(start: Int, end: Int): KaraokeLine.AccompanimentKaraokeLine =
        KaraokeLine.AccompanimentKaraokeLine(
            syllables = listOf(KaraokeSyllable("oh", start, end)),
            translation = null,
            alignment = KaraokeAlignment.Start,
            start = start,
            end = end,
        )

    @Test
    fun `duet and accompaniment parity across every millisecond boundary`() {
        val lines: List<ISyncedLine> = listOf(
            accLine(500, 900),
            mainLine(1000, 3000, KaraokeAlignment.Start),
            accLine(2800, 3600),
            mainLine(3200, 5000, KaraokeAlignment.End),
            mainLine(5500, 8000, KaraokeAlignment.Start),
            accLine(7900, 8600),
            mainLine(9000, 11000, KaraokeAlignment.End),
            accLine(11200, 11800),
        )
        val owners = lyricAccompanimentOwners(lines)
        val index = LyricTimelineIndex(lines)

        // 和声归属最近主唱行
        assertEquals(1, owners[0])
        assertEquals(3, owners[2]) // |2800-1000|=1800 > |3200-2800|=400 -> 归 3
        assertEquals(6, owners[5]) // |7900-5500|=2400 > |9000-7900|=1100 -> 归 6
        assertEquals(6, owners[7])

        // 覆盖全部关键时间点，逐毫秒检验等价性
        val checkpoints = listOf(
            0, 499, 500, 999, 1000, 2799, 2800, 3000, 3199, 3200, 3599, 3600,
            4999, 5000, 5499, 5500, 7999, 8000, 8599, 8600, 9000, 11000, 11500, 15000,
        )
        for (pos in checkpoints) {
            assertEquals("latestMain@$pos", latestMainLyricLineIndices(lines, pos), index.latestMainIndices(pos))
            assertEquals("activeMain@$pos", activeMainLyricLineIndices(lines, pos, owners), index.activeMainIndices(pos))
            assertEquals("upcoming@$pos", upcomingMainLyricLineIndex(lines, pos), index.upcomingMainIndex(pos))
            assertEquals("focus@$pos", lyricFocusLineIndex(lines, pos, owners), index.focusLineIndex(pos))
        }
    }

    @Test
    fun `empty lines returns safe defaults without crashing`() {
        val index = LyricTimelineIndex(emptyList())
        assertTrue(index.latestMainIndices(0).isEmpty())
        assertTrue(index.activeMainIndices(500).isEmpty())
        assertEquals(0, index.upcomingMainIndex(500))
        assertEquals(0, index.focusLineIndex(500))
    }

    @Test
    fun `large 4000 line stress query matches linear baseline`() {
        val lines = ArrayList<ISyncedLine>(4000)
        for (i in 0 until 4000) {
            val start = i * 1000
            val end = start + 800
            lines += if (i % 7 == 0) {
                SyncedLine("line $i", null, start, end)
            } else {
                mainLine(start, end, if (i % 2 == 0) KaraokeAlignment.Start else KaraokeAlignment.End)
            }
        }
        val owners = lyricAccompanimentOwners(lines)
        val index = LyricTimelineIndex(lines)

        for (pos in listOf(0, 500, 123_456, 2_000_000, 3_999_500, 5_000_000)) {
            assertEquals(latestMainLyricLineIndices(lines, pos), index.latestMainIndices(pos))
            assertEquals(activeMainLyricLineIndices(lines, pos, owners), index.activeMainIndices(pos))
            assertEquals(upcomingMainLyricLineIndex(lines, pos), index.upcomingMainIndex(pos))
            assertEquals(lyricFocusLineIndex(lines, pos, owners), index.focusLineIndex(pos))
        }
    }
}
