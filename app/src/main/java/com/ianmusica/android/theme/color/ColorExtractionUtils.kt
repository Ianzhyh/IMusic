package com.ianmusica.android.theme.color

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import com.materialkolor.hct.Hct
import kotlin.math.abs
import kotlin.math.pow

/**
 * 封面取色与对比度修正。
 *
 * 移植自 MeiloX `utils/color/ColorExtractionUtils.kt`（同一套 Material Color Utilities 算法），
 * 但把 `androidx.core.graphics.ColorUtils` 换成了**自有纯 Kotlin HSL 实现**：
 *
 * - 那个类在纯 JVM 单测里是空实现（`colorToHSL` 输出全零，`HSLToColor` 返回 0），
 *   于是整条取色链在测试中恒等于黑色，等于无法验证。
 * - HSL 换算本来就是二十行算术，没必要为了它绑 Android stub。
 *
 * 保留的能力：
 * - [themeAccentColor] —— 主题强调色，保证在「起始底色 → 结束底色」这条渐变上 ≥ 4.5:1。
 * - [detailBackgroundColor] —— 背景色，保留封面 RGB 色相，把饱和度与感知亮度钉在可控区间。
 * - [detailBackgroundEndColor] —— 渐变终点：线性 RGB ×0.95。
 * - [accentContentColor] —— 强调色上的文字颜色（黑或白）。
 * - [extractSeedColor] —— Palette 按「鲜艳优先」抽种子色。
 */
object ColorExtractionUtils {

    /** 详情页浮层的强调色：不保留原始 chroma，拉到 1.2 倍以便在小面积上辨识。 */
    fun detailAccentColor(
        seedColor: Color,
        backgroundColor: Color,
        backgroundEndColor: Color,
    ): Color = contrastingAccentColor(
        seedColor = seedColor,
        backgroundColor = backgroundColor,
        backgroundEndColor = backgroundEndColor,
        preserveSeed = false,
    )

    /** 主题强调色：优先保留种子色本身，只在不可读时才改。 */
    fun themeAccentColor(seedColor: Color, isDark: Boolean): Color = contrastingAccentColor(
        seedColor = seedColor,
        backgroundColor = if (isDark) Color.Black else Color.White,
        backgroundEndColor = if (isDark) Color(0xFF3A3A3C) else Color(0xFFF2F2F7),
        preserveSeed = true,
    )

    fun accentContentColor(accentColor: Color): Color =
        if (accentColor.luminance() < CoverBrightness.DARK_LUMINANCE_THRESHOLD) Color.White else Color.Black

    /**
     * 在 HCT 空间里找一个「既不丢色相、又读得清」的颜色。
     *
     * 先试原色；不行就在色相固定的前提下二分 tone（0=黑, 100=白），
     * 取满足 4.5:1 的那一端。12 次二分后 tone 精度 < 0.03。
     */
    private fun contrastingAccentColor(
        seedColor: Color,
        backgroundColor: Color,
        backgroundEndColor: Color,
        preserveSeed: Boolean,
    ): Color {
        val seed = Hct.fromInt(seedColor.toArgb())
        val chroma = when {
            seed.chroma < 4.0 -> 0.0
            preserveSeed -> seed.chroma
            else -> (seed.chroma * 1.2).coerceAtMost(72.0)
        }
        val startLuminance = backgroundColor.convert(ColorSpaces.Srgb).luminance().toDouble()
        val endLuminance = backgroundEndColor.convert(ColorSpaces.Srgb).luminance().toDouble()

        fun minimumContrast(color: Color): Double {
            val luminance = color.luminance().toDouble()
            fun contrast(background: Double): Double =
                (maxOf(luminance, background) + 0.05) / (minOf(luminance, background) + 0.05)
            return minOf(contrast(startLuminance), contrast(endLuminance))
        }

        val opaqueSeed = seedColor.copy(alpha = 1f)
        if (preserveSeed && minimumContrast(opaqueSeed) >= 4.5) return opaqueSeed

        val darkContrast = minimumContrast(Color.Black)
        val lightContrast = minimumContrast(Color.White)
        val useLightAccent = lightContrast > darkContrast
        val preferredTone = if (preserveSeed) seed.tone else if (useLightAccent) 65.0 else 40.0

        fun colorAtTone(tone: Double): Color = Color(Hct.from(seed.hue, chroma, tone).toInt())

        val preferredColor = colorAtTone(preferredTone)
        if (minimumContrast(preferredColor) >= 4.5) return preferredColor

        var bestColor = if (useLightAccent) Color.White else Color.Black
        // 渐变跨越明暗两端时可能没有任何单一前景色可读，此时退回纯黑/纯白
        if (minimumContrast(bestColor) < 4.5) return bestColor

        var lowerTone = if (useLightAccent) preferredTone else 0.0
        var upperTone = if (useLightAccent) 100.0 else preferredTone
        repeat(12) {
            val tone = (lowerTone + upperTone) / 2.0
            val candidate = colorAtTone(tone)
            val readable = minimumContrast(candidate) >= 4.5
            if (readable) bestColor = candidate
            if (readable == useLightAccent) upperTone = tone else lowerTone = tone
        }
        return bestColor
    }

    /**
     * 背景色：保留封面 RGB 色相，限制饱和度与感知亮度。
     *
     * 同等 HSL 饱和度下，绿/黄比蓝紫鲜艳得多，所以再用 HCT chroma 二次校正，
     * 并且在不改 RGB 色相的前提下二分 HSL 亮度去逼近目标 tone。
     */
    fun detailBackgroundColor(seedColor: Color, isDark: Boolean): Color {
        val hsl = seedColor.toHsl()
        val saturation = if (hsl.s < 0.01f) {
            0f
        } else {
            hsl.s.coerceAtMost(if (isDark) 0.60f else 0.90f)
        }
        val tone = if (isDark) 22.0 else 85.0
        // tone → 目标相对亮度（CIE 1931 简化式）
        val targetLuminance = ((tone + 16.0) / 116.0).pow(3.0)

        fun colorAtSaturation(value: Float): Color {
            var lowerLightness = 0f
            var upperLightness = 1f
            var bestColor = seedColor
            var bestDifference = Double.POSITIVE_INFINITY
            repeat(16) {
                val lightness = (lowerLightness + upperLightness) / 2f
                val candidate = hslToColor(hsl.h, value, lightness)
                val luminance = candidate.luminance().toDouble()
                val difference = abs(luminance - targetLuminance)
                if (difference < bestDifference) {
                    bestColor = candidate
                    bestDifference = difference
                }
                if (luminance < targetLuminance) lowerLightness = lightness else upperLightness = lightness
            }
            return bestColor
        }

        val chromaLimit = if (isDark) 28.0 else 30.0
        val initialColor = colorAtSaturation(saturation)
        if (Hct.fromInt(initialColor.toArgb()).chroma <= chromaLimit) return initialColor

        var lowerSaturation = 0f
        var upperSaturation = saturation
        var bestColor = colorAtSaturation(0f)
        repeat(10) {
            val candidateSaturation = (lowerSaturation + upperSaturation) / 2f
            val candidate = colorAtSaturation(candidateSaturation)
            if (Hct.fromInt(candidate.toArgb()).chroma <= chromaLimit) {
                bestColor = candidate
                lowerSaturation = candidateSaturation
            } else {
                upperSaturation = candidateSaturation
            }
        }
        return bestColor
    }

    /** 渐变终点：线性 RGB ×0.95，比起点略暗，避免两段完全同色。 */
    fun detailBackgroundEndColor(backgroundColor: Color): Color {
        val linear = backgroundColor.convert(ColorSpaces.LinearSrgb)
        return Color(
            red = linear.red * 0.95f,
            green = linear.green * 0.95f,
            blue = linear.blue * 0.95f,
            alpha = backgroundColor.alpha,
            colorSpace = ColorSpaces.LinearSrgb,
        ).convert(backgroundColor.colorSpace)
    }

    /**
     * 抽主题种子色：按「鲜艳优先」而不是「面积最大」。
     *
     * 封面大面积是白色 / 皮肤色时 dominant 会抽出近乎无彩的灰；
     * 有记忆点的颜色往往只占一小块。
     */
    fun extractSeedColor(bitmap: Bitmap, fallback: Color): Color {
        val palette = Palette.from(bitmap)
            .maximumColorCount(128)
            .generate()
        val swatch = palette.vibrantSwatch
            ?: palette.lightVibrantSwatch
            ?: palette.darkVibrantSwatch
            ?: palette.dominantSwatch
        return swatch?.let { Color(it.rgb) } ?: fallback
    }
}

/** 亮度阈值：低于此值的强调色上必须用白字。 */
object CoverBrightness {
    const val DARK_LUMINANCE_THRESHOLD = 0.5f
}

// ---- 纯 Kotlin HSL 换算（不依赖 Android stub，可在 JVM 单测里跑）----

/** HSL：色相 0..360，饱和/亮度 0..1。 */
data class Hsl(val h: Float, val s: Float, val l: Float)

fun Color.toHsl(): Hsl {
    val r = red
    val g = green
    val b = blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val lightness = (max + min) / 2f
    if (max - min < 1e-6f) return Hsl(0f, 0f, lightness)

    val d = max - min
    val saturation = if (lightness > 0.5f) d / (2f - max - min) else d / (max + min)
    val hue = when (max) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }
    return Hsl((hue + 360f) % 360f, saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))
}

fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 360f) + 360f) % 360f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)
    if (sat <= 1e-6f) return Color(light, light, light, 1f)

    val c = (1f - abs(2f * light - 1f)) * sat
    val hp = hue / 60f
    val x = c * (1f - abs((hp % 2f) - 1f))
    val m = light - c / 2f
    val (r1, g1, b1) = when {
        hp < 1f -> Triple(c, x, 0f)
        hp < 2f -> Triple(x, c, 0f)
        hp < 3f -> Triple(0f, c, x)
        hp < 4f -> Triple(0f, x, c)
        hp < 5f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        (r1 + m).coerceIn(0f, 1f),
        (g1 + m).coerceIn(0f, 1f),
        (b1 + m).coerceIn(0f, 1f),
        1f
    )
}

// ---- Color 扩展（HSL 空间微调）----

fun Color.isGrayscale(threshold: Float = 0.15f): Boolean = toHsl().s < threshold

fun Color.boostSaturation(multiplier: Float): Color {
    val hsl = toHsl()
    // 灰阶颜色（s=0）乘任何倍数仍是灰，必须先给一个下限才有效果
    val baseSaturation = if (hsl.s < 0.01f) MIN_BOOSTED_SATURATION else hsl.s
    val lightness = if (hsl.l < 0.2f) 0.2f else hsl.l
    val saturation = (baseSaturation * multiplier).coerceIn(0f, 1f)
    return hslToColor(hsl.h, saturation, lightness)
}

fun Color.darken(factor: Float): Color {
    val hsl = toHsl()
    return hslToColor(hsl.h, hsl.s, (hsl.l * (1f - factor)).coerceIn(0f, 1f))
}

fun Color.lighten(factor: Float): Color {
    val hsl = toHsl()
    return hslToColor(hsl.h, hsl.s, (hsl.l + (1f - hsl.l) * factor).coerceIn(0f, 1f))
}

fun Color.shiftHue(amount: Float): Color {
    val hsl = toHsl()
    return hslToColor(hsl.h + amount, hsl.s, hsl.l)
}

/**
 * 灰阶颜色的色相是未定义的（HSL 里 h=0）。给它一个固定的品红向色相，
 * 这样提饱和后得到的是可预期的颜色，而不是"随机红"。
 */
private const val MIN_BOOSTED_SATURATION = 0.18f

/**
 * 由种子色生成 4 色渐变（网格背景用色）。
 *
 * C1 = 种子（灰阶则提饱和）、C2 = 明暗变体、C3 = +45° 色相、C4 = -30° 色相提亮。
 */
fun generateMeshPalette(seedColor: Color, isDark: Boolean): List<Color> {
    var c1 = seedColor
    if (c1.isGrayscale()) c1 = c1.boostSaturation(2.5f)
    val c2 = if (isDark) c1.darken(0.4f) else c1.lighten(0.3f)
    val c3 = c1.shiftHue(45f)
    val c4 = c1.shiftHue(-30f).lighten(0.1f)
    return listOf(c1, c2, c3, c4)
}