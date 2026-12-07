package com.ianmusica.android.theme.color

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ColorExtractionUtils] 的契约测试。
 *
 * 重点不是"颜色好看"（无法断言），而是**三条硬约束**：
 * 1. 对比度兜底：任何种子色，出来的强调色都必须能读（≥ 4.5:1）。
 * 2. 亮度受控：背景色不能因为封面很亮就变成刺眼的白。
 * 3. 色相保留：背景色的 RGB 色相要跟着种子走，不能一律变成灰。
 */
class ColorExtractionUtilsTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun `纯白种子在深色背景下仍能读出`() {
        val accent = ColorExtractionUtils.themeAccentColor(Color.White, isDark = true)
        val bg = Color.Black
        val end = Color(0xFF3A3A3C)
        val minContrast = minOf(contrast(accent, bg), contrast(accent, end))
        assertTrue(
            "accent=$accent 在渐变黑..$end 上对比度 $minContrast < 4.5",
            minContrast >= 4.5
        )
    }

    @Test
    fun `纯黑种子在浅色背景下仍能读出`() {
        val accent = ColorExtractionUtils.themeAccentColor(Color.Black, isDark = false)
        val bg = Color.White
        val end = Color(0xFFF2F2F7)
        val minContrast = minOf(contrast(accent, bg), contrast(accent, end))
        assertTrue(
            "accent=$accent 在渐变白..$end 上对比度 $minContrast < 4.5",
            minContrast >= 4.5
        )
    }

    @Test
    fun `本来就可读的种子色不被改动`() {
        // 亮琥珀色对纯黑与 #3A3A3C 两端都已 >= 4.5:1，应原样返回。
        // 注意 #FF5252 这类中亮度红不够 —— 它对 #3A3A3C 只有 3.7，会被改动是对的。
        val seed = Color(0xFFFFD54F)
        val accent = ColorExtractionUtils.themeAccentColor(seed, isDark = true)
        assertEquals(seed, accent)
    }

    @Test
    fun `中亮度种子会被抬到可读`() {
        // 反例保护：这个色在暗色渐变上读不清，必须被改
        val seed = Color(0xFFFF5252)
        val accent = ColorExtractionUtils.themeAccentColor(seed, isDark = true)
        val minContrast = minOf(
            contrast(accent, Color.Black),
            contrast(accent, Color(0xFF3A3A3C))
        )
        assertTrue("应被修正到 >= 4.5，实际 $minContrast", minContrast >= 4.5)
        assertNotEquals("不改就等于没做对比度兜底", seed, accent)
    }

    @Test
    fun `无彩种子不会产生彩色强调色`() {
        // 中灰种子的 chroma < 4，应保持零 chroma（不硬塞颜色）
        val accent = ColorExtractionUtils.themeAccentColor(Color(0xFF808080), isDark = true)
        val channels = listOf(accent.red, accent.green, accent.blue)
        val spread = channels.max() - channels.min()
        assertTrue("灰种子出来的 accent 不应有明显色偏，spread=$spread", spread < 0.02f)
    }

    @Test
    fun `亮色封面在暗色主题下的背景不会刺眼`() {
        val bg = ColorExtractionUtils.detailBackgroundColor(Color(0xFFFFFFE0), isDark = true)
        assertTrue(
            "亮色封面在暗色主题下背景亮度 ${bg.luminance()} 过高",
            bg.luminance() < 0.12f
        )
    }

    @Test
    fun `暗色封面在浅色主题下的背景不会糊成黑`() {
        val bg = ColorExtractionUtils.detailBackgroundColor(Color(0xFF101830), isDark = false)
        assertTrue(
            "暗色封面在浅色主题下背景亮度 ${bg.luminance()} 过低",
            bg.luminance() > 0.45f
        )
    }

    @Test
    fun `背景色保留种子色相`() {
        val red = ColorExtractionUtils.detailBackgroundColor(Color(0xFFE53935), isDark = true)
        val blue = ColorExtractionUtils.detailBackgroundColor(Color(0xFF1E88E5), isDark = true)
        assertTrue("红蓝封面应产出不同背景色", red != blue)
        // 红色通道应仍是最大
        assertTrue("红色封面背景的 red 通道应最大", red.red > red.blue)
        assertTrue("蓝色封面背景的 blue 通道应最大", blue.blue > blue.red)
    }

    @Test
    fun `渐变终点比起点暗一点但不至于黑`() {
        val start = Color(0xFF3A5A80)
        val end = ColorExtractionUtils.detailBackgroundEndColor(start)
        assertNotEquals(start, end)
        assertTrue("终点应比起点暗", end.luminance() < start.luminance())
        assertTrue("终点不应直接变黑", end.luminance() > start.luminance() * 0.5f)
    }

    @Test
    fun `accentContentColor 按亮度选黑白`() {
        assertEquals(Color.White, ColorExtractionUtils.accentContentColor(Color(0xFF101010)))
        assertEquals(Color.Black, ColorExtractionUtils.accentContentColor(Color(0xFFF0F0F0)))
    }

    @Test
    fun `灰阶种子提饱和后不再是灰`() {
        val gray = Color(0xFF707070)
        assertTrue(gray.isGrayscale())
        val boosted = gray.boostSaturation(2.5f)
        assertTrue("提饱和后应脱离灰阶", !boosted.isGrayscale(threshold = 0.05f))
    }

    @Test
    fun `mesh palette 产出四个互相不同的颜色`() {
        val palette = generateMeshPalette(Color(0xFF7E57C2), isDark = true)
        assertEquals(4, palette.size)
        assertEquals(4, palette.toSet().size)
        // C1 必须等于（或提饱和后的）种子
        assertNotEquals(palette[0], palette[1])
    }
}