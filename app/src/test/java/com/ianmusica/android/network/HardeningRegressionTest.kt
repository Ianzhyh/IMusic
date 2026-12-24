package com.ianmusica.android.network

import com.ianmusica.android.domain.AudioQuality
import com.ianmusica.android.domain.FloatingLyricsSettings
import com.ianmusica.android.playback.MediaDownloadCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 覆盖本次全仓深度审计修复的关键回归点（零网络依赖）。 */
class HardeningRegressionTest {

    @Test
    fun `isVkeysAuthOrRiskFailure 单一真相源不误判单曲空返回`() {
        assertFalse(isVkeysAuthOrRiskFailure(110000, "获取失败，接口返回为空"))
        assertFalse(AudioStreamCandidate.isVkeysAuthOrRiskFailure(110000, "获取失败，接口返回为空"))
        assertTrue(AudioStreamCandidate.isVkeysAuthOrRiskFailure(110001, "cookie异常：账号被风控"))
        assertTrue(AudioStreamCandidate.isVkeysAuthOrRiskFailure(110000, "HTTP客户端异常：未知错误：500011"))
    }

    @Test
    fun `AudioQuality fromPrefKeyOrNull 不把未知键或 auto 兜底为 HIGH`() {
        assertNull(AudioQuality.fromPrefKeyOrNull(null))
        assertNull(AudioQuality.fromPrefKeyOrNull(""))
        assertNull(AudioQuality.fromPrefKeyOrNull(AudioQuality.PREF_AUTO))
        assertNull(AudioQuality.fromPrefKeyOrNull("unknown_tier"))
        assertEquals(AudioQuality.LOSSLESS, AudioQuality.fromPrefKeyOrNull("lossless"))
    }

    @Test
    fun `MediaDownloadCache buildCacheKey 区分 C600 与 C400 防止 AAC 字节串流`() {
        val c600 = "https://isure6.stream.qqmusic.qq.com/C600002LVx9W3tbVPn.m4a?vkey=a"
        val c400 = "https://isure6.stream.qqmusic.qq.com/C400002LVx9W3tbVPn.m4a?vkey=b"
        val c600Renewed = "https://ws.stream.qqmusic.qq.com/C600002LVx9W3tbVPn.m4a?vkey=c"
        assertNotEquals(
            MediaDownloadCache.buildCacheKey("002LVx9W3tbVPn", c600),
            MediaDownloadCache.buildCacheKey("002LVx9W3tbVPn", c400),
        )
        assertEquals(
            MediaDownloadCache.buildCacheKey("002LVx9W3tbVPn", c600),
            MediaDownloadCache.buildCacheKey("002LVx9W3tbVPn", c600Renewed),
        )
    }

    @Test
    fun `FloatingLyricsSettings sanitized 拦截 Float NaN`() {
        val raw = FloatingLyricsSettings(
            fontSizeSp = Float.NaN,
            yFraction = Float.NaN,
            backgroundAlpha = Float.NaN,
        )
        val clean = raw.sanitized()
        assertEquals(FloatingLyricsSettings.DEFAULT_FONT_SP, clean.fontSizeSp, 0.001f)
        assertEquals(FloatingLyricsSettings.DEFAULT_Y_FRACTION, clean.yFraction, 0.001f)
        assertEquals(FloatingLyricsSettings.DEFAULT_BG_ALPHA, clean.backgroundAlpha, 0.001f)
    }
}
