package com.ianmusica.android.ui.components

import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.tanh

/**
 * 纯 Kotlin 彩色液态光学与物理数学核（无 Android 依赖，供 JVM 单测与交互组件共用）：
 * - 多项式平滑并集 [smoothMin]（Inigo Quilez），同步输出弯月面混色权重 `h`；
 * - Oklab 感知均匀色彩空间转换与混色（消除 sRGB 互补色混合时的脏灰带）；
 * - `tanh` 柔韧拖拽阻尼（Toast 上滑关闭、歌曲行左右滑液滴槽）；
 * - 余弦响度淡出曲线（睡眠定时最后 15 秒渐弱）。
 *
 * 注：彩色 ↔ 透明胶囊的真折射液态玻璃粘连已直接集成进 Glasmio 原生 `BottomNavigationContact`
 *（`ContactOklabTintShader` 跑在真实折射 `LiquidContactShape` 的 `backgroundOverlay` 内）。
 */
object ColoredLiquidContactMath {

    data class SminResult(val distance: Float, val blend: Float)

    data class LinearRgb(val r: Float, val g: Float, val b: Float)

    data class Oklab(val l: Float, val a: Float, val b: Float)

    data class Rgba(val r: Float, val g: Float, val b: Float, val a: Float)

    fun smoothMin(d1: Float, d2: Float, k: Float): SminResult {
        if (k <= 0.0001f) {
            return if (d1 <= d2) SminResult(d1, 1f) else SminResult(d2, 0f)
        }
        val h = (0.5f + 0.5f * (d2 - d1) / k).coerceIn(0f, 1f)
        val distance = d2 * (1f - h) + d1 * h - k * h * (1f - h)
        return SminResult(distance = distance, blend = h)
    }

    /** 弯月面桥接因子：两端胶囊中心为 0，液态颈部最薄处为 1。 */
    fun bridgeFactor(blend: Float): Float {
        val h = blend.coerceIn(0f, 1f)
        return 4f * h * (1f - h)
    }

    fun srgbToLinear(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    fun linearToSrgb(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
    }

    fun linearToOklab(rgb: LinearRgb): Oklab {
        val l = 0.4122214708f * rgb.r + 0.5363325363f * rgb.g + 0.0514459929f * rgb.b
        val m = 0.2119034982f * rgb.r + 0.6806995451f * rgb.g + 0.1073969566f * rgb.b
        val s = 0.0883024619f * rgb.r + 0.2817188376f * rgb.g + 0.6299787005f * rgb.b
        val lRoot = l.coerceAtLeast(0f).pow(1f / 3f)
        val mRoot = m.coerceAtLeast(0f).pow(1f / 3f)
        val sRoot = s.coerceAtLeast(0f).pow(1f / 3f)
        return Oklab(
            l = 0.2104542553f * lRoot + 0.7936177850f * mRoot - 0.0040720468f * sRoot,
            a = 1.9779984951f * lRoot - 2.4285922050f * mRoot + 0.4505937099f * sRoot,
            b = 0.0259040371f * lRoot + 0.7827717662f * mRoot - 0.8086757660f * sRoot,
        )
    }

    fun oklabToLinear(lab: Oklab): LinearRgb {
        val lRoot = lab.l + 0.3963377774f * lab.a + 0.2158037573f * lab.b
        val mRoot = lab.l - 0.1055613458f * lab.a - 0.0638541728f * lab.b
        val sRoot = lab.l - 0.0894841775f * lab.a - 1.2914855480f * lab.b
        val l = lRoot * lRoot * lRoot
        val m = mRoot * mRoot * mRoot
        val s = sRoot * sRoot * sRoot
        return LinearRgb(
            r = (+4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s).coerceIn(0f, 1f),
            g = (-1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s).coerceIn(0f, 1f),
            b = (-0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s).coerceIn(0f, 1f),
        )
    }

    /** 在 Oklab 空间以权重 `t`（0=first, 1=second）混合两个 RGBA 颜色。 */
    fun mixOklab(first: Rgba, second: Rgba, t: Float): Rgba {
        val clamped = t.coerceIn(0f, 1f)
        val lab1 = linearToOklab(LinearRgb(srgbToLinear(first.r), srgbToLinear(first.g), srgbToLinear(first.b)))
        val lab2 = linearToOklab(LinearRgb(srgbToLinear(second.r), srgbToLinear(second.g), srgbToLinear(second.b)))
        val mixed = Oklab(
            l = lab1.l + (lab2.l - lab1.l) * clamped,
            a = lab1.a + (lab2.a - lab1.a) * clamped,
            b = lab1.b + (lab2.b - lab1.b) * clamped,
        )
        val lin = oklabToLinear(mixed)
        return Rgba(
            r = linearToSrgb(lin.r),
            g = linearToSrgb(lin.g),
            b = linearToSrgb(lin.b),
            a = first.a + (second.a - first.a) * clamped,
        )
    }

    /** 拖拽 `tanh` 弹簧阻尼：小位移跟手，越界后平滑渐近到 `maxPx`。 */
    fun dampedDragOffset(rawPx: Float, maxPx: Float, sensitivity: Float = 1f): Float {
        if (maxPx <= 0f) return 0f
        return maxPx * tanh(sensitivity * rawPx / maxPx)
    }

    /** 睡眠定时余弦淡出曲线（0→1f, 0.5→0.5f, 1→0f），更贴合人耳响度感知。 */
    fun cosineFadeMultiplier(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return (0.5f * (1f + cos(Math.PI.toFloat() * p))).coerceIn(0f, 1f)
    }
}
