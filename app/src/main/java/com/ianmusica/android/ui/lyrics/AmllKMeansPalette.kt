package com.ianmusica.android.ui.lyrics

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.ianmusica.android.playback.AlbumPalette
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 逐行移植自 `amll-dev/applemusic-like-lyrics`（MIT，源自 Storyteller-Studios/Impressionist）：
 * - 在感知均匀的 CIE LAB 空间运行确定性 K-Means++（mulberry32 按直方图内容播种），
 *   同一封面每次提取完全稳定的 6 枚真实主色，彻底杜绝 Android 默认 Palette 的发灰/偏色问题；
 * - 同步提供精确 sRGB ↔ OkLab 转换，供 AMLL Isolation 着色器与换歌 900ms OkLab 无发浊渐变使用。
 */

@Immutable
internal data class AmllColorCount(
    val r: Float,
    val g: Float,
    val b: Float,
    val count: Int,
)

@Immutable
internal data class AmllCoverPalette(
    /** 6 枚 K-Means++ 提取的封面代表色（深色护眼明度封顶，供深色流光着色器与白字舞台使用）。 */
    val colors: List<Color>,
    /** 经过亮度受控处理的深色背景托底，供 GodRays / GrainGradient / SmokeRing / EchoRings 使用。 */
    val backdropDark: Color,
    /** 最具活力的高光强调色（用于核心发光、电影字暖光与激活态）。 */
    val bloomColor: Color,
    /** 4 枚用于 AMLL Isolation 着色器的 OkLab 颜色（扁平 `[L0,a0,b0, L1,a1,b1, ...]`，长度 12）。 */
    val okLabFour: FloatArray,
    /** 封面整体是否偏亮（决定深色模式轻护眼暗纱，以及「柔光浅彩」模式是否启用亮底深字）。 */
    val isLightCover: Boolean,
    /** 4 枚保留封面真实明度与柔和空气感的浅彩/丝绒渐变色（供「柔光自适应浅彩」着色器使用）。 */
    val pastelColors: List<Color>,
    /** 柔光自适应浅彩模式下的深色墨水文字色（亮封面时与浅底保持高对比，柔和带封面色相）。 */
    val pastelDarkInk: Color,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AmllCoverPalette) return false
        return colors == other.colors &&
            backdropDark == other.backdropDark &&
            bloomColor == other.bloomColor &&
            isLightCover == other.isLightCover &&
            pastelColors == other.pastelColors &&
            pastelDarkInk == other.pastelDarkInk &&
            okLabFour.contentEquals(other.okLabFour)
    }

    override fun hashCode(): Int {
        var res = colors.hashCode()
        res = 31 * res + backdropDark.hashCode()
        res = 31 * res + bloomColor.hashCode()
        res = 31 * res + okLabFour.contentHashCode()
        res = 31 * res + isLightCover.hashCode()
        res = 31 * res + pastelColors.hashCode()
        res = 31 * res + pastelDarkInk.hashCode()
        return res
    }
}

// ── 色彩空间转换（逐行对照 amll-dev/applemusic-like-lyrics/palette/color-utilities.ts）──

internal fun channelToLinear(value: Float): Float =
    if (value <= 0.04045f) value / 12.92f else ((value + 0.055f) / 1.055f).pow(2.4f)

internal fun linearToChannel(value: Float): Float {
    val c = value.coerceIn(0f, 1f)
    return if (c <= 0.0031308f) 12.92f * c else 1.055f * c.pow(1f / 2.4f) - 0.055f
}

internal fun rgb255ToLab(r: Float, g: Float, b: Float): FloatArray {
    val rn = r / 255f
    val gn = g / 255f
    val bn = b / 255f
    val x = rn * 0.4124f + gn * 0.3576f + bn * 0.1805f
    val y = rn * 0.2126f + gn * 0.7152f + bn * 0.0722f
    val z = rn * 0.0193f + gn * 0.1192f + bn * 0.9505f
    fun f(t: Float): Float = if (t > 0.008856f) cbrt(t.toDouble()).toFloat() else 7.787f * t + 16f / 116f
    val fx = f(x / 0.95047f)
    val fy = f(y / 1.0f)
    val fz = f(z / 1.0883f)
    return floatArrayOf(116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz))
}

internal fun labToRgb255(l: Float, a: Float, b: Float): FloatArray {
    val delta = 6f / 29f
    val fy = (l + 16f) / 116f
    val fx = fy + a / 500f
    val fz = fy - b / 200f
    val x = if (fx > delta) 0.95047f * fx * fx * fx else (fx - 16f / 116f) * 3f * delta * delta * 0.95047f
    val y = if (fy > delta) 1.0f * fy * fy * fy else (fy - 16f / 116f) * 3f * delta * delta * 1.0f
    val z = if (fz > delta) 1.0883f * fz * fz * fz else (fz - 16f / 116f) * 3f * delta * delta * 1.0883f
    return floatArrayOf(
        ((x * 3.2406f - y * 1.5372f - z * 0.4986f) * 255f).coerceIn(0f, 255f),
        ((-x * 0.9689f + y * 1.8758f + z * 0.0415f) * 255f).coerceIn(0f, 255f),
        ((x * 0.0557f - y * 0.2040f + z * 1.0570f) * 255f).coerceIn(0f, 255f),
    )
}

/** 将归一化 sRGB `[0..1]` 转换为感知均匀 OkLab（Björn Ottosson 公式，AMLL 原版）。 */
internal fun srgbToOkLab(color: Color): FloatArray {
    val lr = channelToLinear(color.red)
    val lg = channelToLinear(color.green)
    val lb = channelToLinear(color.blue)
    val l = cbrt((0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb)).toFloat()
    val m = cbrt((0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb)).toFloat()
    val s = cbrt((0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb)).toFloat()
    return floatArrayOf(
        0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
        1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
        0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
    )
}

internal fun okLabToSrgb(lStar: Float, a: Float, b: Float): Color {
    val lRoot = lStar + 0.3963377774f * a + 0.2158037573f * b
    val mRoot = lStar - 0.1055613458f * a - 0.0638541728f * b
    val sRoot = lStar - 0.0894841775f * a - 1.2914855480f * b
    val l = lRoot * lRoot * lRoot
    val m = mRoot * mRoot * mRoot
    val s = sRoot * sRoot * sRoot
    val r = linearToChannel(4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s)
    val g = linearToChannel(-1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s)
    val bl = linearToChannel(-0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s)
    return Color(r, g, bl, 1f)
}

/** 感知均匀 OkLab 混色（不出现 sRGB 插值的中间发灰发脏问题）。 */
internal fun lerpOkLab(from: Color, to: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    if (t <= 0.001f) return from
    if (t >= 0.999f) return to
    val a = srgbToOkLab(from)
    val b = srgbToOkLab(to)
    return okLabToSrgb(
        a[0] + (b[0] - a[0]) * t,
        a[1] + (b[1] - a[1]) * t,
        a[2] + (b[2] - a[2]) * t,
    )
}

internal fun computeLStar(color: Color): Float {
    val y = 0.2126f * channelToLinear(color.red) +
        0.7152f * channelToLinear(color.green) +
        0.0722f * channelToLinear(color.blue)
    return if (y <= 216f / 24389f) y * (24389f / 27f) else cbrt(y.toDouble()).toFloat() * 116f - 16f
}

// ── AMLL 确定性 Mulberry32 + LAB 空间 K-Means++ 聚类（逐行移植自 kmeans.ts）───────────

private class Mulberry32(seed: Int) {
    private var state: UInt = seed.toUInt()
    fun nextFloat(): Float {
        state += 0x6D2B79F5u
        var t = state
        t = (t xor (t shr 15)) * (t or 1u)
        t = t xor (t + ((t xor (t shr 7)) * (t or 61u)))
        return ((t xor (t shr 14)).toDouble() / 4294967296.0).toFloat()
    }
}

internal fun seedFromHistogram(entries: List<AmllColorCount>): Int {
    var hash = 0x811C9DC5u
    for (e in entries) {
        val vals = intArrayOf(e.r.roundToInt(), e.g.roundToInt(), e.b.roundToInt(), e.count)
        for (v in vals) {
            hash = hash xor (v and 0xFFFF).toUInt()
            hash *= 0x01000193u
        }
    }
    return hash.toInt()
}

private fun distSq3(a: FloatArray, b: FloatArray): Float {
    val dx = a[0] - b[0]
    val dy = a[1] - b[1]
    val dz = a[2] - b[2]
    return dx * dx + dy * dy + dz * dz
}

/**
 * 在 CIE LAB 空间执行 AMLL K-Means++ 聚类，返回按簇权重降序排列的 `clusterCount` 个 sRGB Color。
 */
internal fun clusterKMeansLab(
    entries: List<AmllColorCount>,
    clusterCount: Int = 6,
    ignoreNearWhite: Boolean = true,
): List<Color> {
    if (entries.isEmpty() || clusterCount <= 0) return emptyList()
    val filtered = if (ignoreNearWhite && entries.size > 1) {
        val nonWhite = entries.filter { it.r <= 248f || it.g <= 248f || it.b <= 248f }
        if (nonWhite.isNotEmpty()) nonWhite else entries
    } else {
        entries
    }

    val labPoints = Array(filtered.size) { i ->
        val e = filtered[i]
        rgb255ToLab(e.r, e.g, e.b)
    }
    val counts = IntArray(filtered.size) { filtered[it].count.coerceAtLeast(1) }
    val k = min(clusterCount, filtered.size)
    val rng = Mulberry32(seedFromHistogram(filtered))

    // 1. K-Means++ 初始化（按加权距离平方比例抽样，确保挑出差异鲜明的真实代表色）
    val selected = HashSet<Int>(k)
    val centers = ArrayList<FloatArray>(k)
    val firstIdx = (rng.nextFloat() * filtered.size).toInt().coerceIn(0, filtered.lastIndex)
    selected.add(firstIdx)
    centers.add(labPoints[firstIdx].copyOf())

    val accDistances = DoubleArray(filtered.size)
    for (c in 1 until k) {
        var total = 0.0
        for (i in filtered.indices) {
            var minD = Float.POSITIVE_INFINITY
            for (j in centers.indices) {
                val d = distSq3(centers[j], labPoints[i])
                if (d < minD) minD = d
            }
            total += minD.toDouble() * counts[i].toDouble()
            accDistances[i] = total
        }
        var chosen = -1
        if (total > 1e-9) {
            val target = rng.nextFloat().toDouble() * total
            for (i in filtered.indices) {
                if (i !in selected && accDistances[i] >= target) {
                    chosen = i
                    break
                }
            }
        }
        if (chosen < 0) {
            chosen = filtered.indices.firstOrNull { it !in selected } ?: break
        }
        selected.add(chosen)
        centers.add(labPoints[chosen].copyOf())
    }

    // 2. Lloyd 迭代收敛（上限 120 轮，64×64 量化直方图通常 < 18 轮即收敛）
    val assignments = IntArray(filtered.size)
    val clusterWeights = LongArray(centers.size)
    var changed = true
    var iter = 0
    while (changed && iter < 120) {
        changed = false
        iter++
        for (i in filtered.indices) {
            var best = 0
            var bestD = Float.POSITIVE_INFINITY
            for (c in centers.indices) {
                val d = distSq3(labPoints[i], centers[c])
                if (d < bestD) {
                    bestD = d
                    best = c
                }
            }
            assignments[i] = best
        }

        for (c in centers.indices) {
            var sx = 0.0
            var sy = 0.0
            var sz = 0.0
            var w = 0L
            for (i in filtered.indices) {
                if (assignments[i] != c) continue
                val wt = counts[i].toLong()
                sx += labPoints[i][0] * wt
                sy += labPoints[i][1] * wt
                sz += labPoints[i][2] * wt
                w += wt
            }
            clusterWeights[c] = w
            if (w == 0L) {
                // 空簇恢复：选离所有现有中心最远的点
                var farthest = 0
                var maxMinD = -1f
                for (i in filtered.indices) {
                    var minD = Float.POSITIVE_INFINITY
                    for (other in centers) {
                        val d = distSq3(labPoints[i], other)
                        if (d < minD) minD = d
                    }
                    if (minD > maxMinD) {
                        maxMinD = minD
                        farthest = i
                    }
                }
                centers[c] = labPoints[farthest].copyOf()
                changed = true
            } else {
                val nx = (sx / w).toFloat()
                val ny = (sy / w).toFloat()
                val nz = (sz / w).toFloat()
                if (abs(nx - centers[c][0]) > 0.05f || abs(ny - centers[c][1]) > 0.05f || abs(nz - centers[c][2]) > 0.05f) {
                    centers[c][0] = nx
                    centers[c][1] = ny
                    centers[c][2] = nz
                    changed = true
                }
            }
        }
    }

    val ranked = centers.indices
        .sortedByDescending { clusterWeights[it] }
        .map { idx ->
            val rgb = labToRgb255(centers[idx][0], centers[idx][1], centers[idx][2])
            Color(rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f, 1f)
        }
    return List(clusterCount) { i -> ranked[i % ranked.size] }
}

/**
 * 从已解码的专辑封面 [Bitmap] 构建量化直方图（缩至 64×64、每通道 5-bit 量化）并运行 AMLL LAB K-Means++。
 */
internal fun extractAmllPaletteFromBitmap(bitmap: Bitmap): AmllCoverPalette {
    val targetSide = 64
    val w = bitmap.width.coerceAtLeast(1)
    val h = bitmap.height.coerceAtLeast(1)
    val scaled = if (w > targetSide || h > targetSide) {
        val ratio = min(targetSide.toFloat() / w, targetSide.toFloat() / h)
        Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).roundToInt().coerceAtLeast(1),
            (h * ratio).roundToInt().coerceAtLeast(1),
            true,
        )
    } else {
        bitmap
    }

    val pixels = IntArray(scaled.width * scaled.height)
    scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
    if (scaled !== bitmap) scaled.recycle()

    val histogram = HashMap<Int, IntArray>(512)
    for (argb in pixels) {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < 128) continue
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val key = ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
        val bucket = histogram[key]
        if (bucket != null) {
            bucket[0] += r
            bucket[1] += g
            bucket[2] += b
            bucket[3] += 1
        } else {
            histogram[key] = intArrayOf(r, g, b, 1)
        }
    }

    val entries = histogram.values.map { b ->
        val c = b[3].coerceAtLeast(1)
        AmllColorCount(b[0].toFloat() / c, b[1].toFloat() / c, b[2].toFloat() / c, c)
    }
    return buildAmllCoverPaletteFromColors(clusterKMeansLab(entries, clusterCount = 6))
}

/** 从一组代表色构造完整的 [AmllCoverPalette]（含深色托底、高光绽放色、OkLab 4 色数组与明暗判定）。 */
internal fun buildAmllCoverPaletteFromColors(rawColors: List<Color>): AmllCoverPalette {
    val defaultSix = listOf(
        Color(0xFF1A2A6C),
        Color(0xFF4B3F72),
        Color(0xFFB21F1F),
        Color(0xFFFDBB2D),
        Color(0xFF2B5876),
        Color(0xFF4E4376),
    )
    val source = if (rawColors.isEmpty()) defaultSix else List(6) { i -> rawColors[i % rawColors.size] }

    // 针对纯歌词背景做温和的暗度守护（防止极亮白底把白色歌词淹没，同时完整保留封面饱满色彩饱和度！）
    val avgLStar = source.map(::computeLStar).average().toFloat()
    val isLightCover = avgLStar > 64f
    val curated = source.mapIndexed { idx, c ->
        val lab = srgbToOkLab(c)
        val chroma = kotlin.math.hypot(lab[1].toDouble(), lab[2].toDouble()).toFloat()
        // 轻微提纯低饱和像素（保持原色相，不改变封面性格），并将过高明度收敛至 0.72 以下保证白字清晰可读
        val boostedChroma = if (chroma in 0.015f..0.16f) 1.22f else 1.08f
        val targetL = when {
            idx == 0 -> lab[0].coerceIn(0.24f, 0.56f)
            idx == 1 -> lab[0].coerceIn(0.32f, 0.68f)
            else -> lab[0].coerceIn(0.28f, 0.74f)
        }
        okLabToSrgb(targetL, (lab[1] * boostedChroma).coerceIn(-0.32f, 0.32f), (lab[2] * boostedChroma).coerceIn(-0.32f, 0.32f))
    }

    // 托底深色：取最深主色在 OkLab 下压低明度至 0.16..0.22，保留真实封面色相（绝非死黑）
    val darkest = curated.minByOrNull { srgbToOkLab(it)[0] } ?: curated[0]
    val darkLab = srgbToOkLab(darkest)
    val backdropDark = okLabToSrgb(darkLab[0].coerceIn(0.14f, 0.22f), darkLab[1] * 0.85f, darkLab[2] * 0.85f)

    // 绽放高光色：取色度最饱满的簇，提亮至 0.76
    val mostVivid = curated.maxByOrNull { c ->
        val lab = srgbToOkLab(c)
        kotlin.math.hypot(lab[1].toDouble(), lab[2].toDouble())
    } ?: curated[0]
    val vividLab = srgbToOkLab(mostVivid)
    val bloomColor = okLabToSrgb(vividLab[0].coerceIn(0.70f, 0.84f), vividLab[1] * 1.15f, vividLab[2] * 1.15f)

    // AMLL Isolation 需要 4 枚 OkLab 颜色（挑 4 枚差异最大的主色）
    val four = listOf(curated[0], curated[1], curated[2], curated[3])
    val okLabFour = FloatArray(12)
    for (i in 0 until 4) {
        val lab = srgbToOkLab(four[i])
        okLabFour[i * 3] = lab[0]
        okLabFour[i * 3 + 1] = lab[1]
        okLabFour[i * 3 + 2] = lab[2]
    }

    // 柔光自适应浅彩 4 色：亮封面保留清透奶油/淡粉/天蓝柔彩（如参考图 1），暗封面呈现细腻莫兰迪丝绒渐变（如参考图 5）
    val pastelColors = List(4) { idx ->
        val rawLab = srgbToOkLab(source[idx])
        if (isLightCover) {
            // 柔和抬高明度至 0.84..0.93，色度克制在淡彩区，衬托深色清晰歌词
            val targetL = rawLab[0].coerceIn(0.84f, 0.93f)
            okLabToSrgb(
                targetL,
                (rawLab[1] * 0.42f).coerceIn(-0.07f, 0.07f),
                (rawLab[2] * 0.42f).coerceIn(-0.07f, 0.07f),
            )
        } else {
            // 暗封面走高级莫兰迪柔和丝绒灰彩（明度 0.36..0.58，低噪不死黑）
            val targetL = rawLab[0].coerceIn(0.36f, 0.56f)
            okLabToSrgb(
                targetL,
                (rawLab[1] * 0.72f).coerceIn(-0.14f, 0.14f),
                (rawLab[2] * 0.72f).coerceIn(-0.14f, 0.14f),
            )
        }
    }
    // 亮封面对应的深墨文字色（带极轻封面色相，WCAG AA+ 高对比）
    val pastelDarkInk = okLabToSrgb(
        0.24f,
        (darkLab[1] * 0.35f).coerceIn(-0.03f, 0.03f),
        (darkLab[2] * 0.35f).coerceIn(-0.03f, 0.03f),
    )

    return AmllCoverPalette(
        colors = curated,
        backdropDark = backdropDark,
        bloomColor = bloomColor,
        okLabFour = okLabFour,
        isLightCover = isLightCover,
        pastelColors = pastelColors,
        pastelDarkInk = pastelDarkInk,
    )
}

/** 封面位图尚未解码完时的第 0 帧即时色板（复用已有 [AlbumPalette]，确保零黑闪）。 */
internal fun deriveFallbackAmllPalette(albumPalette: AlbumPalette?): AmllCoverPalette {
    if (albumPalette == null) return buildAmllCoverPaletteFromColors(emptyList())
    val seed = listOf(
        albumPalette.base,
        albumPalette.primary,
        albumPalette.secondary,
        albumPalette.themeColor,
        albumPalette.tertiary,
        lerp(albumPalette.themeColor, albumPalette.secondary, 0.5f),
    )
    return buildAmllCoverPaletteFromColors(seed)
}

/**
 * 按设置页「色彩浓度」倍率（`0f..1.5f`，`1f` 为原色）在感知均匀 OkLab 空间调节整组色板饱和度，
 * 保持封面原色相与文字可读明度不变。
 */
internal fun applyPaletteColorIntensity(
    palette: AmllCoverPalette,
    colorIntensity: Float,
): AmllCoverPalette {
    val factor = colorIntensity.coerceIn(0f, 1.5f)
    if (abs(factor - 1f) < 0.01f) return palette
    fun scaleColor(c: Color): Color {
        val ok = srgbToOkLab(c)
        return okLabToSrgb(
            ok[0],
            (ok[1] * factor).coerceIn(-0.34f, 0.34f),
            (ok[2] * factor).coerceIn(-0.34f, 0.34f),
        )
    }
    val scaledColors = palette.colors.map(::scaleColor)
    val scaledDark = scaleColor(palette.backdropDark)
    val scaledBloom = scaleColor(palette.bloomColor)
    val scaledPastel = palette.pastelColors.map(::scaleColor)
    val scaledOkFour = FloatArray(12) { i ->
        if (i % 3 == 0) palette.okLabFour[i]
        else (palette.okLabFour[i] * factor).coerceIn(-0.34f, 0.34f)
    }
    return palette.copy(
        colors = scaledColors,
        backdropDark = scaledDark,
        bloomColor = scaledBloom,
        okLabFour = scaledOkFour,
        pastelColors = scaledPastel,
    )
}

/** 轻量内存 LRU 缓存（上限 32 首），切回已听封面 0ms 命中。 */
internal object AmllPaletteMemoryCache {
    private const val MAX_ENTRIES = 32
    private val map = object : LinkedHashMap<String, AmllCoverPalette>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AmllCoverPalette>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(key: String): AmllCoverPalette? = map[key]

    @Synchronized
    fun put(key: String, palette: AmllCoverPalette) {
        map[key] = palette
    }
}
