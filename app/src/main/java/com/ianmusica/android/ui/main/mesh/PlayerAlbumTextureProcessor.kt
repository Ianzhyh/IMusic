package com.ianmusica.android.ui.main.mesh

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * 封面纹理预处理管线（移植自 MeiloX `AlbumTextureProcessor` / AMLL）：
 * - 将任意封面下采样为 32×32，按 AMLL 曲线提饱和并保护过亮红/玫红色不刺眼；
 * - 产出双档柔化纹理：歌词态（2 次浮点盒式模糊，保留空间层次与褶皱光感）与封面态（4 次柔化，更柔和）。
 */
internal object PlayerAlbumTextureProcessor {
    private const val MAX_RED_SATURATION = 0.6f
    private const val MAX_RED_LUMINANCE = 0.16

    fun processVariants(bitmap: Bitmap): Pair<Bitmap, Bitmap> {
        val lyricsTexture = soften(prepareTexture(bitmap), passes = 2)
        val artworkCopy = checkNotNull(lyricsTexture.copy(Bitmap.Config.ARGB_8888, false))
        val artworkTexture = soften(artworkCopy, passes = 2)
        return artworkTexture to lyricsTexture
    }

    private fun soften(bitmap: Bitmap, passes: Int): Bitmap {
        var texture = bitmap
        repeat(passes) { texture = stackBlur(texture, 2) }
        return texture
    }

    private fun prepareTexture(bitmap: Bitmap): Bitmap {
        if (bitmap.isRecycled) {
            return Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(28, 28, 38))
            }
        }
        val w = 32
        val h = 32
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h)
        try {
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        }

        val hsl = FloatArray(3)
        for (i in pixels.indices) {
            val source = pixels[i]
            val original = processColor(source, saturation = 3f)
            ColorUtils.colorToHSL(source, hsl)
            val strength = redCorrectionStrength(hsl[0], hsl[1])
            if (strength == 0f) {
                pixels[i] = original
                continue
            }

            ColorUtils.colorToHSL(processColor(source, saturation = 1.25f), hsl)
            hsl[1] = hsl[1].coerceAtMost(MAX_RED_SATURATION)
            val softened = ColorUtils.HSLToColor(hsl)
            var lowerScale = 0f
            var upperScale = 1f
            var scale = 1f
            if (ColorUtils.calculateLuminance(softened) > MAX_RED_LUMINANCE) {
                repeat(10) {
                    val candidateScale = (lowerScale + upperScale) * 0.5f
                    val candidate = Color.rgb(
                        (Color.red(softened) * candidateScale).toInt(),
                        (Color.green(softened) * candidateScale).toInt(),
                        (Color.blue(softened) * candidateScale).toInt(),
                    )
                    if (ColorUtils.calculateLuminance(candidate) <= MAX_RED_LUMINANCE) {
                        lowerScale = candidateScale
                    } else {
                        upperScale = candidateScale
                    }
                }
                scale = lowerScale
            }
            pixels[i] = Color.argb(
                Color.alpha(source),
                (Color.red(original) + (Color.red(softened) * scale - Color.red(original)) * strength).toInt().coerceIn(0, 255),
                (Color.green(original) + (Color.green(softened) * scale - Color.green(original)) * strength).toInt().coerceIn(0, 255),
                (Color.blue(original) + (Color.blue(softened) * scale - Color.blue(original)) * strength).toInt().coerceIn(0, 255),
            )
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    private fun redCorrectionStrength(hue: Float, saturation: Float): Float {
        val hueWeight = when {
            hue <= 10f || hue >= 320f -> 1f
            hue < 25f -> smoothStep((25f - hue) / 15f)
            hue > 300f -> smoothStep((hue - 300f) / 20f)
            else -> 0f
        }
        return hueWeight * smoothStep((saturation - 0.35f) / 0.3f)
    }

    private fun smoothStep(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun processColor(color: Int, saturation: Float): Int {
        var r = (Color.red(color) - 128f) * 0.4f + 128f
        var g = (Color.green(color) - 128f) * 0.4f + 128f
        var b = (Color.blue(color) - 128f) * 0.4f + 128f
        val gray = r * 0.3f + g * 0.59f + b * 0.11f
        r = gray * (1f - saturation) + r * saturation
        g = gray * (1f - saturation) + g * saturation
        b = gray * (1f - saturation) + b * saturation
        r = ((r - 128f) * 1.7f + 128f) * 0.75f
        g = ((g - 128f) * 1.7f + 128f) * 0.75f
        b = ((b - 128f) * 1.7f + 128f) * 0.75f
        return Color.argb(
            Color.alpha(color),
            r.toInt().coerceIn(0, 255),
            g.toInt().coerceIn(0, 255),
            b.toInt().coerceIn(0, 255),
        )
    }

    internal fun stackBlur(bitmap: Bitmap, radius: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val src = IntArray(w * h)
        bitmap.getPixels(src, 0, w, 0, 0, w, h)

        val r = radius.coerceAtLeast(1)
        val invSize = 1f / (r * 2 + 1)

        val hR = FloatArray(w * h)
        val hG = FloatArray(w * h)
        val hB = FloatArray(w * h)
        val hA = FloatArray(w * h)

        for (y in 0 until h) {
            for (x in 0 until w) {
                var rr = 0f; var gg = 0f; var bb = 0f; var aa = 0f
                for (kx in -r..r) {
                    val sx = (x + kx).coerceIn(0, w - 1)
                    val pixel = src[y * w + sx]
                    rr += Color.red(pixel).toFloat()
                    gg += Color.green(pixel).toFloat()
                    bb += Color.blue(pixel).toFloat()
                    aa += Color.alpha(pixel).toFloat()
                }
                val idx = y * w + x
                hR[idx] = rr * invSize
                hG[idx] = gg * invSize
                hB[idx] = bb * invSize
                hA[idx] = aa * invSize
            }
        }

        val dst = IntArray(w * h)
        for (x in 0 until w) {
            for (y in 0 until h) {
                var rr = 0f; var gg = 0f; var bb = 0f; var aa = 0f
                for (ky in -r..r) {
                    val sy = (y + ky).coerceIn(0, h - 1)
                    val idx = sy * w + x
                    rr += hR[idx]; gg += hG[idx]
                    bb += hB[idx]; aa += hA[idx]
                }
                dst[y * w + x] = Color.argb(
                    (aa * invSize + 0.5f).toInt().coerceIn(0, 255),
                    (rr * invSize + 0.5f).toInt().coerceIn(0, 255),
                    (gg * invSize + 0.5f).toInt().coerceIn(0, 255),
                    (bb * invSize + 0.5f).toInt().coerceIn(0, 255),
                )
            }
        }

        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(dst, 0, w, 0, 0, w, h)
        if (bitmap !== result && !bitmap.isRecycled) bitmap.recycle()
        return result
    }
}
