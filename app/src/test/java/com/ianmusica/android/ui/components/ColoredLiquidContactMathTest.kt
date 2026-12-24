package com.ianmusica.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColoredLiquidContactMathTest {

    @Test
    fun `smoothMin k 为 0 时退化为硬最小并集`() {
        val r1 = ColoredLiquidContactMath.smoothMin(2f, 5f, 0f)
        assertEquals(2f, r1.distance, 0.0001f)
        assertEquals(1f, r1.blend, 0.0001f)

        val r2 = ColoredLiquidContactMath.smoothMin(5f, 2f, 0f)
        assertEquals(2f, r2.distance, 0.0001f)
        assertEquals(0f, r2.blend, 0.0001f)
    }

    @Test
    fun `smoothMin 等距点形成弯月面平滑凹陷且桥接权重为 1`() {
        val res = ColoredLiquidContactMath.smoothMin(4f, 4f, 16f)
        assertEquals(0.5f, res.blend, 0.0001f)
        assertEquals(0f, res.distance, 0.0001f) // 4 - 16 * 0.25 = 0
        assertEquals(1f, ColoredLiquidContactMath.bridgeFactor(res.blend), 0.0001f)
    }

    @Test
    fun `Oklab 互补色混合亮度高于 sRGB 脏灰带且端点精确`() {
        val red = ColoredLiquidContactMath.Rgba(0.98f, 0.18f, 0.28f, 1f)
        val cyan = ColoredLiquidContactMath.Rgba(0.10f, 0.80f, 0.78f, 1f)
        val start = ColoredLiquidContactMath.mixOklab(red, cyan, 0f)
        val end = ColoredLiquidContactMath.mixOklab(red, cyan, 1f)
        assertTrue(abs(start.r - red.r) < 0.01f && abs(start.g - red.g) < 0.01f && abs(start.b - red.b) < 0.01f)
        assertTrue(abs(end.r - cyan.r) < 0.01f && abs(end.g - cyan.g) < 0.01f && abs(end.b - cyan.b) < 0.01f)

        val midOklab = ColoredLiquidContactMath.mixOklab(red, cyan, 0.5f)
        val midSrgbLuma = 0.2126f * ((red.r + cyan.r) * 0.5f) +
            0.7152f * ((red.g + cyan.g) * 0.5f) +
            0.0722f * ((red.b + cyan.b) * 0.5f)
        val midOklabLuma = 0.2126f * midOklab.r + 0.7152f * midOklab.g + 0.0722f * midOklab.b
        assertTrue("Oklab 中间色亮度($midOklabLuma)应高于 sRGB 直混($midSrgbLuma)", midOklabLuma > midSrgbLuma)
    }

    @Test
    fun `余弦淡出曲线与 tanh 阻尼边界正确`() {
        assertEquals(1f, ColoredLiquidContactMath.cosineFadeMultiplier(0f), 0.0001f)
        assertEquals(0.5f, ColoredLiquidContactMath.cosineFadeMultiplier(0.5f), 0.0001f)
        assertEquals(0f, ColoredLiquidContactMath.cosineFadeMultiplier(1f), 0.0001f)
        assertEquals(0f, ColoredLiquidContactMath.dampedDragOffset(0f, 80f), 0.0001f)
        val huge = ColoredLiquidContactMath.dampedDragOffset(10_000f, 80f)
        assertTrue(huge > 79.9f && huge <= 80f)
    }
}
