package com.ianmusica.android.domain

import io.github.neoruaa.glasmio.core.DefaultGlassDiffusion
import io.github.neoruaa.glasmio.core.GlassAppearance

/**
 * 全局玻璃材质模式（设置 -> 外观内四档实时切换）。
 *
 * 严格映射到 Glasmio 原生 [GlassAppearance] 光学着色器配置：
 * - [CLEAR] 通透：开启液态折射 + 极低雾度扩散 (`0.08f`)，晶莹澄澈。
 * - [DEFAULT] 默认：iOS 26 原生液态玻璃均衡标准 (`DefaultGlassDiffusion = 0.50f`)。
 * - [GAUSSIAN_BLUR] 高斯模糊：关闭液态边缘折射，高雾度磨砂高斯模糊 (`0.90f`)。
 * - [SOLID] 实心：关闭背景透传与折射（无透视实心卡片）。
 */
enum class GlassEffectMode(val key: String) {
    CLEAR("clear"),
    DEFAULT("default"),
    GAUSSIAN_BLUR("gaussian_blur"),
    SOLID("solid");

    fun toGlassAppearance(): GlassAppearance = when (this) {
        CLEAR -> GlassAppearance(
            liquidGlassEnabled = true,
            reduceTransparency = false,
            glassDiffusion = 0.08f,
        )
        DEFAULT -> GlassAppearance(
            liquidGlassEnabled = true,
            reduceTransparency = false,
            glassDiffusion = DefaultGlassDiffusion,
        )
        GAUSSIAN_BLUR -> GlassAppearance(
            liquidGlassEnabled = false,
            reduceTransparency = false,
            glassDiffusion = 0.90f,
        )
        SOLID -> GlassAppearance(
            liquidGlassEnabled = false,
            reduceTransparency = true,
            glassDiffusion = 1.0f,
        )
    }

    companion object {
        fun fromKey(key: String?): GlassEffectMode =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * 抽屉玻璃实时折射档位（设置 -> 外观）：
 * - [AUTO] 自动：API 33+ 且非低内存设备开启大抽屉实时液态折射，低端设备自动回退轻盈实心/磨砂底。
 * - [REALTIME] 实时折射：所有底部抽屉（含评论/队列等大抽屉）实时折射并模糊下层动态内容。
 * - [PERFORMANCE] 流畅省电：大抽屉保持轻盈不透明底板，降低中低端机 GPU 离屏开销。
 */
enum class SheetGlassQuality(val key: String) {
    AUTO("auto"),
    REALTIME("realtime"),
    PERFORMANCE("performance");

    fun resolveRealtime(sdkInt: Int, isLowRamDevice: Boolean): Boolean = when (this) {
        AUTO -> !isLowRamDevice && sdkInt >= android.os.Build.VERSION_CODES.TIRAMISU
        REALTIME -> true
        PERFORMANCE -> false
    }

    companion object {
        fun fromKey(key: String?): SheetGlassQuality =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}
