package com.ianmusica.android.playback

import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 占位 URI 的编解码。
 *
 * 队列/恢复态里存占位 URI 而不是真实播放地址，让 ResolvingDataSource 在**读取时**才解析，
 * 从而始终命中 StreamUrlCacheRepository 的 15 分钟 TTL、避免签名过期。
 * 因此这套编解码必须是无损的（否则解析时会取错歌或取错音质档）。
 */
class PlaybackPlaceholderUriTest {

    private val resolver = StreamResolver(mockk(relaxed = true))

    @Test
    fun `不带 mediaMid 时占位 URI 只含 songmid`() {
        val uri = PlaybackConstants.buildPlaceholderUri("001Qu4I30eVFYb")
        assertEquals("ianmusic://songmid/001Qu4I30eVFYb", uri)
        assertTrue(resolver.isPlaceholderUri(uri))
        assertEquals("001Qu4I30eVFYb", resolver.extractSongmid(uri))
        assertNull(resolver.extractMediaMid(uri))
    }

    @Test
    fun `带 mediaMid 时可无损解析回 songmid 与 mediaMid`() {
        val uri = PlaybackConstants.buildPlaceholderUri("001Qu4I30eVFYb", "0039MnYb0qxYhV")
        assertEquals("001Qu4I30eVFYb", resolver.extractSongmid(uri))
        assertEquals("0039MnYb0qxYhV", resolver.extractMediaMid(uri))
    }

    @Test
    fun `空字符串 mediaMid 视为未提供`() {
        val uri = PlaybackConstants.buildPlaceholderUri("s1", "")
        assertEquals("ianmusic://songmid/s1", uri)
        assertNull(resolver.extractMediaMid(uri))
    }

    @Test
    fun `isPlaceholderUri 不误判真实 http 地址`() {
        assertFalse(resolver.isPlaceholderUri("https://dl.stream.qqmusic.qq.com/C400001Qu4I30eVFYb.m4a?vkey=abc"))
        assertFalse(resolver.isPlaceholderUri(""))
    }

    @Test
    fun `真实 http 地址上的 mediaMid 解析不会被误用`() {
        val http = "https://dl.stream.qqmusic.qq.com/x.m4a?vkey=1&mediaMid=zzz"
        assertNull(resolver.extractMediaMid(http).takeIf { resolver.isPlaceholderUri(http) })
    }

    @Test
    fun `songmid 与 mediaMid 编码后能完整往返`() {
        val songmid = "001Qu4I30eVFYb"
        val mediaMid = "0039MnYb0qxYhV"
        val uri = PlaybackConstants.buildPlaceholderUri(songmid, mediaMid)
        // 模拟 ResolvingDataSource 的完整取用路径
        assertTrue(resolver.isPlaceholderUri(uri))
        assertEquals(songmid, resolver.extractSongmid(uri))
        assertEquals(mediaMid, resolver.extractMediaMid(uri))
    }

    @Test
    fun `重载版本和手动目标出现在占位URI中且不改变曲目ID`() {
        val uri = PlaybackConstants.buildPlaceholderUri("s1", "mid1", streamRevision = 7L, maxQuality = com.ianmusica.android.domain.AudioQuality.LOSSLESS)
        assertTrue(resolver.isPlaceholderUri(uri))
        assertEquals("s1", resolver.extractSongmid(uri))
        assertEquals("mid1", resolver.extractMediaMid(uri))
        assertEquals(7L, resolver.extractStreamRevision(uri))
        assertEquals(com.ianmusica.android.domain.AudioQuality.LOSSLESS, resolver.extractMaxQualityOverride(uri))
        // 缓存键仍只取songmid/mediaMid，streamRevision不能混入缓存键。
        assertEquals("s1", resolver.extractSongmid("ianmusic://songmid/s1?streamRevision=7&maxQuality=lossless"))
    }
}
