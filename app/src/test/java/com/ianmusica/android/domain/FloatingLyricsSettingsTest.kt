package com.ianmusica.android.domain

import androidx.compose.ui.graphics.Color
import com.ianmusica.android.playback.floating.FloatingLyricsUiState
import com.ianmusica.android.playback.floating.adaptThemeColorForFloatingLyric
import com.ianmusica.android.playback.floating.computeLineCharProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingLyricsSettingsTest {

    @Test
    fun `JSON 序列化与反序列化完整保真`() {
        val original = FloatingLyricsSettings(
            enabled = true,
            style = FloatingLyricsStyle.BORDERLESS_GLOW,
            fontSizeSp = 22.5f,
            showTranslation = false,
            locked = true,
            yFraction = 0.42f,
            backgroundAlpha = 0.60f,
        )
        val restored = FloatingLyricsSettings.parse(original.toJson())
        assertEquals(original, restored)
    }

    @Test
    fun `越界数值自动安全夹紧且损坏 JSON 安全回退默认值`() {
        val raw = """{"enabled":true,"style":"unknown","fontSizeSp":99,"yFraction":-2.5,"backgroundAlpha":5.0}"""
        val parsed = FloatingLyricsSettings.parse(raw)
        assertTrue(parsed.enabled)
        assertEquals(FloatingLyricsStyle.FROSTED_CAPSULE, parsed.style)
        assertEquals(FloatingLyricsSettings.MAX_FONT_SP, parsed.fontSizeSp, 0.001f)
        assertEquals(FloatingLyricsSettings.MIN_Y_FRACTION, parsed.yFraction, 0.001f)
        assertEquals(FloatingLyricsSettings.MAX_BG_ALPHA, parsed.backgroundAlpha, 0.001f)

        val broken = FloatingLyricsSettings.parse("{not-json")
        assertFalse(broken.enabled)
        assertEquals(FloatingLyricsSettings(), broken)
    }

    @Test
    fun `adaptThemeColorForFloatingLyric 提亮深暗封面色并保持高对比通透感`() {
        val deepNavy = Color(0xFF10182F)
        val adapted = adaptThemeColorForFloatingLyric(deepNavy)
        val maxChannel = maxOf(adapted.red, adapted.green, adapted.blue)
        assertTrue("深海蓝封面主色应被提亮至高可读区间", maxChannel >= 0.72f)
        assertTrue("应保留蓝色相占优", adapted.blue > adapted.red)

        val gray = Color(0xFF3A3A3A)
        val adaptedGray = adaptThemeColorForFloatingLyric(gray)
        assertTrue("低饱和灰白封面应自动赋予月光微蓝提亮", adaptedGray.blue >= 0.80f)
    }

    @Test
    fun `computeLineCharProgress 逐字音节与纯 LRC 均连续单调推进`() {
        val qrcLine = LyricLine(
            timeMs = 1000L,
            text = "晴天真好",
            chars = listOf(
                LyricChar("晴", 1000L, 400L),
                LyricChar("天", 1400L, 400L),
                LyricChar("真", 1800L, 400L),
                LyricChar("好", 2200L, 400L),
            ),
            endTimeMs = 2600L,
        )
        assertEquals(0.5f, computeLineCharProgress(qrcLine, qrcLine.text, 4000L, 1200L), 0.01f)
        assertEquals(2.5f, computeLineCharProgress(qrcLine, qrcLine.text, 4000L, 2000L), 0.01f)
        assertEquals(4.0f, computeLineCharProgress(qrcLine, qrcLine.text, 4000L, 2700L), 0.01f)

        val lrcLine = LyricLine(timeMs = 5000L, text = "HelloWorld", endTimeMs = 9000L)
        assertEquals(5.0f, computeLineCharProgress(lrcLine, lrcLine.text, 10000L, 7000L), 0.05f)
    }

    @Test
    fun `FloatingLyricsUiState 播放时按单调时钟平滑外推且暂停时定格`() {
        val playing = FloatingLyricsUiState(
            isPlaying = true,
            anchorPositionMs = 10_000L,
            anchorElapsedRealtimeMs = 1_000L,
            playbackSpeed = 1f,
        )
        assertEquals(10_250L, playing.interpolatedPositionMs(nowElapsedRealtimeMs = 1_250L))

        val paused = playing.copy(isPlaying = false)
        assertEquals(10_000L, paused.interpolatedPositionMs(nowElapsedRealtimeMs = 2_500L))
    }

    @Test
    fun `自定义歌词颜色与是否跟随主题色序列化保真且强制不透明`() {
        val custom = FloatingLyricsSettings(
            enabled = true,
            followThemeColor = false,
            customColorArgb = 0x005EEAD4L, // 缺少 alpha 通道时应自动补全为 0xFF
        )
        val restored = FloatingLyricsSettings.parse(custom.toJson())
        assertFalse(restored.followThemeColor)
        assertEquals(0xFF5EEAD4L, restored.customColorArgb)

        // 旧版 JSON 缺省字段时默认保持「跟随歌曲主题色」开启
        val legacy = FloatingLyricsSettings.parse("""{"enabled":true,"fontSizeSp":20}""")
        assertTrue(legacy.followThemeColor)
        assertEquals(FloatingLyricsSettings.DEFAULT_CUSTOM_COLOR_ARGB, legacy.customColorArgb)
    }
}
