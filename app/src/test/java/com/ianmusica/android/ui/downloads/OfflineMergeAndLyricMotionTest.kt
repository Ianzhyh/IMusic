package com.ianmusica.android.ui.downloads

import com.ianmusica.android.domain.DownloadedSong
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.lyrics.InactiveLyricAlpha
import com.ianmusica.android.ui.lyrics.WaitingDotsTiming
import com.ianmusica.android.ui.lyrics.continuousUnstartedAlpha
import com.ianmusica.android.ui.lyrics.formatCopyableLyricText
import com.ianmusica.android.ui.lyrics.isLyricLineVisible
import com.ianmusica.android.ui.lyrics.karaokeLiftOffset
import com.ianmusica.android.ui.lyrics.shouldSnapLyricScroll
import com.ianmusica.android.ui.lyrics.timedWordFollowCue
import com.ianmusica.android.ui.lyrics.timedWordRowSpring
import com.ianmusica.android.ui.lyrics.timedWordViewportTarget
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.groupIntoWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMergeAndLyricMotionTest {

    @Test
    fun mergeOfflineTracks_deduplicatesBySongIdAndNormalizedTitleArtist() {
        val downloads = listOf(
            DownloadedSong(
                songmid = "mid_001",
                title = "晴天",
                artist = "周杰伦",
                albumUrl = "https://y.gtimg.cn/cover1.jpg",
                mediaMid = "mid_001",
                filePath = "/data/files/mid_001.flac",
                sizeBytes = 32_000_000L,
                downloadedAt = 1000L,
            ),
            DownloadedSong(
                songmid = "mid_002",
                title = "Night Glow",
                artist = "Luna",
                albumUrl = "",
                mediaMid = "mid_002",
                filePath = "/data/files/mid_002.mp3",
                sizeBytes = 5_000_000L,
                downloadedAt = 900L,
            ),
        )
        val localSongs = listOf(
            // 同歌名同歌手（大小写/空格差异），应被已下载条目优先覆盖去重
            Song(id = "local_100", title = " 晴天 ", artist = "周杰伦", albumUrl = "", localUri = "content://media/100"),
            Song(id = "local_101", title = "night glow", artist = "luna", albumUrl = "", localUri = "content://media/101"),
            // 独立本地音频，应保留在合并列表末尾
            Song(id = "local_102", title = "稻香", artist = "周杰伦", albumUrl = "", localUri = "content://media/102"),
        )

        val merged = mergeOfflineTracks(downloads, localSongs)
        assertEquals(3, merged.size)
        assertTrue(merged[0] is OfflineTrackEntry.Downloaded)
        assertEquals("mid_001", merged[0].songmid)
        assertTrue(merged[1] is OfflineTrackEntry.Downloaded)
        assertEquals("mid_002", merged[1].songmid)
        assertTrue(merged[2] is OfflineTrackEntry.Local)
        assertEquals("local_102", merged[2].songmid)
    }

    @Test
    fun filterOfflineTracks_matchesTitleOrArtistCaseInsensitively() {
        val tracks = mergeOfflineTracks(
            downloads = listOf(
                DownloadedSong("m1", "七里香", "周杰伦", "", "m1", "/a.flac", 10L, 1L),
            ),
            localSongs = listOf(
                Song("local_1", "Bohemian Rhapsody", "Queen", "", localUri = "content://1"),
            ),
        )
        assertEquals(2, filterOfflineTracks(tracks, "").size)
        assertEquals(1, filterOfflineTracks(tracks, "queen").size)
        assertEquals("local_1", filterOfflineTracks(tracks, "rhapsody").first().songmid)
        assertEquals(1, filterOfflineTracks(tracks, "周杰伦").size)
        assertTrue(filterOfflineTracks(tracks, "nonexistent").isEmpty())
    }

    @Test
    fun isLyricLineVisible_excludesKeepAliveBufferEdges() {
        // viewport: 0..1000, keepAliveZone: 300 => visible band is 300..700
        assertFalse(isLyricLineVisible(itemOffset = 100, itemSize = 150, viewportStart = 0, viewportEnd = 1000, keepAliveZonePx = 300))
        assertTrue(isLyricLineVisible(itemOffset = 260, itemSize = 100, viewportStart = 0, viewportEnd = 1000, keepAliveZonePx = 300))
        assertTrue(isLyricLineVisible(itemOffset = 650, itemSize = 100, viewportStart = 0, viewportEnd = 1000, keepAliveZonePx = 300))
        assertFalse(isLyricLineVisible(itemOffset = 720, itemSize = 100, viewportStart = 0, viewportEnd = 1000, keepAliveZonePx = 300))
    }

    @Test
    fun shouldSnapLyricScroll_respectsVisibleLineWindowPlusTwoMargin() {
        val lines = (0 until 15).map { idx ->
            SyncedLine(content = "Line $idx", translation = null, start = idx * 3000, end = (idx + 1) * 3000)
        }
        // visibleLineCount = 4 => window is 4 + 2 = 6 lines; distance 5 should animate, distance 6 should snap
        assertFalse(shouldSnapLyricScroll(lines, fromIndex = 1, toIndex = 6, visibleLineCount = 4))
        assertTrue(shouldSnapLyricScroll(lines, fromIndex = 1, toIndex = 7, visibleLineCount = 4))
        assertFalse(shouldSnapLyricScroll(lines, fromIndex = 2, toIndex = 2, visibleLineCount = 4))
    }

    @Test
    fun karaokeLiftOffset_andContrastAlphaMatchReferencePhysics() {
        assertEquals(0f, karaokeLiftOffset(0f, liftPx = 4f), 0.0001f)
        assertEquals(-4f, karaokeLiftOffset(1f, liftPx = 4f), 0.0001f)
        val mid = karaokeLiftOffset(0.5f, liftPx = 4f)
        assertTrue("Damped harmonic lift at 0.5 should rise smoothly between 0 and -4px, got $mid", mid < -1.5f && mid > -4.5f)
        // 验证 0.20 统一未唱透明度：与外层 0.40 纯净 Alpha 在 BlendMode.Plus 下产出 0.08 清晰对比
        assertEquals(0.20f, InactiveLyricAlpha, 0.0001f)
        assertEquals(0.20f, continuousUnstartedAlpha(0.40f), 0.0001f)
    }

    @Test
    fun timedWordFollowCue_andWaitingDotsTimingBehaveSmoothly() {
        val l1 = KaraokeLine.MainKaraokeLine(
            syllables = listOf(KaraokeSyllable("夜", 1_000, 1_500), KaraokeSyllable("曲", 1_500, 2_000)),
            translation = null,
            alignment = KaraokeAlignment.Start,
            start = 1_000,
            end = 2_000,
        )
        val l2 = KaraokeLine.MainKaraokeLine(
            syllables = listOf(KaraokeSyllable("为", 2_200, 2_600), KaraokeSyllable("你", 2_600, 3_000)),
            translation = null,
            alignment = KaraokeAlignment.Start,
            start = 2_200,
            end = 3_000,
        )
        val cue = timedWordFollowCue(listOf(l1, l2), 0)
        assertTrue("Tight gap should emit predictive cue inside final 500ms window, got $cue", cue != null && cue in 1_500..1_999)
        assertEquals(1, timedWordViewportTarget(0, 0, cue, previousPosition = cue!! - 20, position = cue))
        assertEquals(0, timedWordViewportTarget(0, 1, cue, previousPosition = 1_900, position = 1_200, positionedByCue = true))

        val fastSpring = timedWordRowSpring(200L)
        val slowSpring = timedWordRowSpring(750L)
        assertTrue("Tighter gap must use stiffer spring", fastSpring.stiffness > slowSpring.stiffness)

        val dots = WaitingDotsTiming(0 until 10_000)
        assertEquals(0f, dots.slotProgress(-1), 0.001f)
        assertTrue(dots.slotProgress(1_200) > 0.9f)
        assertTrue(dots.entryOpacity(0, 2_500f) > 0f)
        assertEquals(0f, dots.slotProgress(10_000), 0.001f)
    }

    @Test
    fun groupIntoWords_splitsCjkSyllablesForBalancedWrapAndKeepsPunctuationAttached() {
        val cjkSyllables = listOf(
            KaraokeSyllable("风", 0, 200),
            KaraokeSyllable("吹", 200, 400),
            KaraokeSyllable("过", 400, 600),
            KaraokeSyllable("，", 600, 650),
            KaraokeSyllable("海", 650, 1600),
        )
        val cjkWords = groupIntoWords(cjkSyllables).map { word -> word.joinToString("") { it.content } }
        assertEquals(listOf("风", "吹", "过，", "海"), cjkWords)

        val englishSyllables = listOf(
            KaraokeSyllable("be", 0, 200),
            KaraokeSyllable("au", 200, 400),
            KaraokeSyllable("ti", 400, 600),
            KaraokeSyllable("ful ", 600, 900),
            KaraokeSyllable("day", 900, 1200),
        )
        val enWords = groupIntoWords(englishSyllables).map { word -> word.joinToString("") { it.content } }
        assertEquals(listOf("beautiful ", "day"), enWords)
    }

    @Test
    fun formatCopyableLyricText_joinsSyllablesAndOptionalTranslation() {
        val karaoke = KaraokeLine.MainKaraokeLine(
            syllables = listOf(
                KaraokeSyllable("夜", 0, 300),
                KaraokeSyllable("曲", 300, 600),
            ),
            translation = "Nocturne",
            alignment = KaraokeAlignment.Start,
            start = 0,
            end = 600,
        )
        assertEquals("夜曲\nNocturne", formatCopyableLyricText(karaoke, includeTranslation = true))
        assertEquals("夜曲", formatCopyableLyricText(karaoke, includeTranslation = false))

        val synced = SyncedLine(content = "Hello World", translation = "你好世界", start = 0, end = 1000)
        assertEquals("Hello World\n你好世界", formatCopyableLyricText(synced, includeTranslation = true))
        assertEquals("Hello World", formatCopyableLyricText(synced, includeTranslation = false))
    }
}
