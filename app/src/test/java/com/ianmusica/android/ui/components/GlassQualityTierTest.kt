package com.ianmusica.android.ui.components

import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 针对 GlassQualityTier 分级逻辑的单测。
 *
 * 验证低端设备（isLowRamDevice=true）不会被误分到高级玻璃档位，
 * 避免 OOM/卡死（对应 REFERENCE.md 章节 6.1 硬约束：低端设备不分配离屏缓冲）。
 *
 * 设计说明：分级核心逻辑抽取为纯函数 [resolveGlassQualityTier]，接受
 * (sdkInt, isLowRamDevice) 两个输入，便于精确控制测试条件，无需 mock
 * 难以拦截的 Build.VERSION.SDK_INT 静态字段。
 */
class GlassQualityTierTest {

    @Test
    fun `低端设备 isLowRamDevice 为 true 时分级为 Fallback`() {
        // 即使 SDK 足够高（TIRAMISU=33），低端设备也应降到 Fallback
        val tier = resolveGlassQualityTier(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            isLowRamDevice = true
        )
        assertEquals(GlassQualityTier.Fallback, tier)
    }

    @Test
    fun `高端设备 isLowRamDevice 为 false 且 SDK 不小于 TIRAMISU 时分级为 Full`() {
        val tier = resolveGlassQualityTier(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            isLowRamDevice = false
        )
        assertEquals(GlassQualityTier.Full, tier)
    }

    @Test
    fun `高端设备 isLowRamDevice 为 false 且 SDK 为 S 时分级为 Medium`() {
        val tier = resolveGlassQualityTier(
            sdkInt = Build.VERSION_CODES.S,
            isLowRamDevice = false
        )
        assertEquals(GlassQualityTier.Medium, tier)
    }

    @Test
    fun `低端设备 isLowRamDevice 为 true 时分级不是 Full`() {
        val tier = resolveGlassQualityTier(
            sdkInt = Build.VERSION_CODES.TIRAMISU,
            isLowRamDevice = true
        )
        assertNotEquals(GlassQualityTier.Full, tier)
    }
}
