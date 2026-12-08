package com.ianmusica.android.playback.vendor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Android 16 Live Updates 的纯函数约束：
 * 胶囊文案按显示宽度预截断（系统放不下时只显示图标）、进度按秒推进、
 * 计时器漂移超过 1.5 秒才改写、强调色与深浅背景对比度达标。
 */
class LiveUpdatePayloadTest {

    @Test
    fun `中文字符按一个 em 英文按半个估算`() {
        assertEquals(5f, LiveUpdatePayload.estimateWidthEm("一二三四五"), 0.01f)
        assertEquals(2.2f, LiveUpdatePayload.estimateWidthEm("abcd"), 0.01f)
    }

    @Test
    fun `胶囊宽度内原文返回`() {
        assertEquals("一二三四五", LiveUpdatePayload.shortCriticalText("一二三四五"))
        assertNull(LiveUpdatePayload.shortCriticalText(null))
        assertNull(LiveUpdatePayload.shortCriticalText("   "))
    }

    @Test
    fun `超宽文本截断后不超过上限`() {
        val result = LiveUpdatePayload.shortCriticalText("一二三四五六七八九十")
        assertNotNull(result)
        assertTrue(result!!.endsWith("…"))
        assertTrue(LiveUpdatePayload.estimateWidthEm(result) <= LiveUpdatePayload.CHIP_MAX_WIDTH_EM)
    }

    @Test
    fun `emoji 不被拆在字素中间`() {
        val result = LiveUpdatePayload.shortCriticalText("🎵🎵🎵🎵🎵🎵")
        assertNotNull(result)
        val codePoints = result!!.codePoints().toArray().size
        assertTrue("codePoints=$codePoints", codePoints <= 5)
        assertTrue(result.endsWith("…"))
    }

    @Test
    fun `空标题与单字放不下时返回空`() {
        assertNull(LiveUpdatePayload.shortCriticalText("一", maxWidthEm = 0.5f))
    }

    @Test
    fun `进度在时长未就绪时为零`() {
        assertEquals(0, LiveUpdatePayload.progressPercent(50_000L, 0L))
        assertEquals(0, LiveUpdatePayload.progressPercent(50_000L, -1L))
        assertEquals(50, LiveUpdatePayload.progressPercent(50_000L, 100_000L))
        assertEquals(100, LiveUpdatePayload.progressPercent(200_000L, 100_000L))
    }

    @Test
    fun `计时器漂移超过一点五秒才改写`() {
        assertFalse(LiveUpdatePayload.shouldRewriteWhen(whenMs = 0L, expectedMs = 1_499L))
        assertTrue(LiveUpdatePayload.shouldRewriteWhen(whenMs = 0L, expectedMs = 1_501L))
    }

    @Test
    fun `灰阶颜色回退品牌色`() {
        val fallback = 0xFF3482FF.toInt()
        assertEquals(fallback, LiveUpdatePayload.sanitizeAccent(0xFF808080.toInt(), fallback))
        assertEquals(fallback, LiveUpdatePayload.sanitizeAccent(0xFF000000.toInt(), fallback))
    }

    @Test
    fun `强调色与深浅背景对比度都达标`() {
        val sanitized = LiveUpdatePayload.sanitizeAccent(
            0xFF3482FF.toInt(),
            fallback = 0xFF757575.toInt(),
        )
        assertTrue(LiveUpdatePayload.contrastRatio(sanitized, 0xFFFFFFFF.toInt()) >= 1.29)
        assertTrue(LiveUpdatePayload.contrastRatio(sanitized, 0xFF1F1F1F.toInt()) >= 1.29)
    }

    @Test
    fun `黑白对比度为二十一`() {
        assertEquals(
            21.0,
            LiveUpdatePayload.contrastRatio(0xFF000000.toInt(), 0xFFFFFFFF.toInt()),
            0.1,
        )
    }
}
