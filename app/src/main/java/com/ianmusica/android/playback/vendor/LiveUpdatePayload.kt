package com.ianmusica.android.playback.vendor

import java.text.BreakIterator
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Android 16 Live Updates 的纯函数部分。
 *
 * 三条来自 NeriPlayer 真机实测的约束：
 * 1. 状态栏胶囊约 96dp ≈ 5 个汉字宽，放不下时系统**不截断而是只显示图标**，必须自己按字素预截断；
 * 2. 系统不会为 `ProgressStyle` 插值，进度只能靠每秒重发推进；
 * 3. 计时器与真实进度偏差超过 1.5 秒才改写 `when`，否则每个节拍都会重发。
 */
object LiveUpdatePayload {

    const val CHIP_MAX_WIDTH_EM = 5f
    const val CHRONOMETER_DRIFT_TOLERANCE_MS = 1_500L

    private const val ELLIPSIS = "…"
    /** 低于这个饱和度的封面取色视为灰阶，硬提饱和会凭空染出别的颜色。 */
    private const val NEUTRAL_SATURATION = 0.12
    private const val MIN_SATURATION = 0.55
    private const val MIN_LIGHTNESS = 0.48
    private const val MAX_LIGHTNESS = 0.62
    private const val MIN_SURFACE_CONTRAST = 1.3
    private const val LIGHT_SURFACE = 0xFFFFFFFF.toInt()
    private const val DARK_SURFACE = 0xFF1F1F1F.toInt()
    private const val LIGHTNESS_STEP = 0.02
    private const val CONTRAST_MAX_STEPS = 25

    /** 生产环境可用 TextPaint 实测宽度；默认按字符类型估算（CJK 1em、拉丁 ~0.55em）。 */
    fun estimateWidthEm(text: String): Float {
        var width = 0f
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            width += if (isWide(codePoint)) 1f else 0.55f
            index += Character.charCount(codePoint)
        }
        return width
    }

    /**
     * 按显示宽度截断胶囊文字；放不下时按字素回退（不拆 emoji / 组合字符），
     * 一个字素加省略号都放不下时返回 null，交给系统显示计时器。
     */
    fun shortCriticalText(
        text: String?,
        maxWidthEm: Float = CHIP_MAX_WIDTH_EM,
        measurer: (String) -> Float = ::estimateWidthEm,
    ): String? {
        val normalized = text?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (measurer(normalized) <= maxWidthEm) return normalized
        val iterator = BreakIterator.getCharacterInstance().apply { setText(normalized) }
        var fitted: String? = null
        var end = iterator.next()
        while (end != BreakIterator.DONE && end < normalized.length) {
            val candidate = normalized.substring(0, end).trimEnd() + ELLIPSIS
            if (measurer(candidate) > maxWidthEm) break
            fitted = candidate
            end = iterator.next()
        }
        return fitted
    }

    fun progressPercent(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0L) return 0
        return ((positionMs * 100) / durationMs).toInt().coerceIn(0, 100)
    }

    /** 当前 `when` 与真实进度推算值偏差是否超过容差。 */
    fun shouldRewriteWhen(whenMs: Long, expectedMs: Long, toleranceMs: Long = CHRONOMETER_DRIFT_TOLERANCE_MS): Boolean =
        abs(whenMs - expectedMs) > toleranceMs

    /**
     * 把封面取色调成适合状态栏 chip / 进度环的颜色：
     * 灰阶色直接放弃（返回品牌色），其余提到中等明度与较高饱和度，
     * 并保证与浅色、深色卡片背景的对比度都 ≥ 1.3:1。
     */
    fun sanitizeAccent(argb: Int, fallback: Int): Int {
        val hsl = rgbToHsl(argb)
        if (hsl[1] < NEUTRAL_SATURATION) return fallback
        val saturation = max(hsl[1], MIN_SATURATION)
        var lightness = hsl[2].coerceIn(MIN_LIGHTNESS, MAX_LIGHTNESS)
        var candidate = hslToRgb(hsl[0], saturation, lightness)
        repeat(CONTRAST_MAX_STEPS) {
            val step = when {
                contrastRatio(candidate, LIGHT_SURFACE) < MIN_SURFACE_CONTRAST -> -LIGHTNESS_STEP
                contrastRatio(candidate, DARK_SURFACE) < MIN_SURFACE_CONTRAST -> LIGHTNESS_STEP
                else -> return candidate
            }
            lightness = (lightness + step).coerceIn(0.0, 1.0)
            candidate = hslToRgb(hsl[0], saturation, lightness)
        }
        return candidate
    }

    private fun isWide(codePoint: Int): Boolean =
        codePoint in 0x1100..0x115F ||
            codePoint in 0x2E80..0xA4CF ||
            codePoint in 0xAC00..0xD7A3 ||
            codePoint in 0xF900..0xFAFF ||
            codePoint in 0xFE30..0xFE4F ||
            codePoint in 0xFF00..0xFF60 ||
            codePoint in 0xFFE0..0xFFE6 ||
            codePoint in 0x1F300..0x1FAFF

    private fun rgbToHsl(argb: Int): DoubleArray {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        val maxValue = max(r, max(g, b))
        val minValue = min(r, min(g, b))
        val lightness = (maxValue + minValue) / 2
        if (maxValue == minValue) return doubleArrayOf(0.0, 0.0, lightness)
        val delta = maxValue - minValue
        val saturation = if (lightness > 0.5) delta / (2 - maxValue - minValue) else delta / (maxValue + minValue)
        val hue = when (maxValue) {
            r -> ((g - b) / delta + if (g < b) 6 else 0) / 6
            g -> ((b - r) / delta + 2) / 6
            else -> ((r - g) / delta + 4) / 6
        }
        return doubleArrayOf(hue, saturation, lightness)
    }

    private fun hslToRgb(h: Double, s: Double, l: Double): Int {
        fun hue2rgb(p: Double, q: Double, t0: Double): Double {
            var t = t0
            if (t < 0) t += 1.0
            if (t > 1) t -= 1.0
            return when {
                t < 1.0 / 6 -> p + (q - p) * 6 * t
                t < 1.0 / 2 -> q
                t < 2.0 / 3 -> p + (q - p) * (2.0 / 3 - t) * 6
                else -> p
            }
        }
        val q = if (l < 0.5) l * (1 + s) else l + s - l * s
        val p = 2 * l - q
        val r = (hue2rgb(p, q, h + 1.0 / 3) * 255).toInt().coerceIn(0, 255)
        val g = (hue2rgb(p, q, h) * 255).toInt().coerceIn(0, 255)
        val b = (hue2rgb(p, q, h - 1.0 / 3) * 255).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** WCAG 相对亮度对比度。 */
    fun contrastRatio(first: Int, second: Int): Double {
        val l1 = relativeLuminance(first)
        val l2 = relativeLuminance(second)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(argb: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }
}
