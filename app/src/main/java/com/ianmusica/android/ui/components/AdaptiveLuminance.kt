package com.ianmusica.android.ui.components

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.isActive

/**
 * 缩放 ImageBitmap 到指定尺寸(Android 实现,等价参考仓库 catalog.utils.scale)。
 */
fun ImageBitmap.scaleTo(width: Int, height: Int): ImageBitmap {
    return Bitmap.createScaledBitmap(asAndroidBitmap(), width, height, false)
        .copy(Bitmap.Config.ARGB_8888, false)
        .asImageBitmap()
}

/**
 * 创建 luminance 录制器与自适应亮度 state(0=暗,1=亮)。
 *
 * 用法:在 drawBackdrop 的 onDrawBackdrop 里调用返回的 record lambda,传入 DrawScope.size:
 * `onDrawBackdrop = { drawBackdrop -> drawBackdrop(); record(size) { drawBackdrop() } }`
 *
 * 注意:第二个参数必须是 `DrawScope.() -> Unit`(而非 `() -> Unit`),否则 lambda 会捕获
 * 外层 onDrawBackdrop 的 DrawScope receiver,导致 drawBackdrop 画到原 canvas 而非 record
 * 的新 canvas,luminance 永远录不到内容。
 *
 * @return Pair(record, luminanceState):record 接收(IntSize, backdrop 绘制 lambda)录制到 GraphicsLayer
 */
@Composable
fun rememberAdaptiveLuminance(): Pair<((IntSize, (DrawScope.() -> Unit)) -> Unit), State<Float>> {
    val layer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val luminance = remember { Animatable(0.5f) }
    LaunchedEffect(layer) {
        val buffer = IntArray(25)
        while (isActive) {
            try {
                val imageBitmap = layer.toImageBitmap()
                if (imageBitmap.width > 0 && imageBitmap.height > 0) {
                    val thumbnail = imageBitmap.scaleTo(5, 5)
                    thumbnail.readPixels(buffer)
                    val averageLuminance = buffer.sumOf { argb ->
                        val r = (argb shr 16 and 0xFF) / 255.0
                        val g = (argb shr 8 and 0xFF) / 255.0
                        val b = (argb and 0xFF) / 255.0
                        0.2126 * r + 0.7152 * g + 0.0722 * b
                    } / buffer.size
                    luminance.animateTo(averageLuminance.toFloat(), tween(1000))
                }
            } catch (e: Exception) {
                // layer 未就绪或读像素失败,跳过本轮
                Log.w("AdaptiveLuminance", "读像素失败，跳过本轮", e)
            }
        }
    }
    val record: (IntSize, (DrawScope.() -> Unit)) -> Unit = { size, drawBackdrop ->
        layer.record(density, layoutDirection, size) { drawBackdrop() }
    }
    return record to luminance.asState()
}

/**
 * 根据 luminance(0-1) 返回 colorControls 的 brightness/contrast 与 blur 值。
 *
 * - l > 0(亮背景)：brightness 0.1→0.5，模糊放大至 2x（亮背景更糊，压住杂色）
 * - l < 0(暗背景)：brightness 0.1→-0.2，模糊缩小至 0.25x
 *
 * 注：档位的"模糊下限"由 GlassRole.minBlurFactor 控制（Sheet 不允许变弱，Panel 维持原行为）。
 */
data class AdaptiveLuminanceParams(
    val brightness: Float,
    val contrast: Float,
    val blurPx: Float
)

fun adaptiveLuminanceParams(luminance: Float, baseBlurPx: Float): AdaptiveLuminanceParams {
    val x = luminance * 2f - 1f
    val l = kotlin.math.sign(x) * x * x
    return if (l > 0f) {
        AdaptiveLuminanceParams(
            brightness = androidx.compose.ui.util.lerp(0.1f, 0.5f, l),
            contrast = androidx.compose.ui.util.lerp(1f, 0f, l),
            blurPx = androidx.compose.ui.util.lerp(baseBlurPx, baseBlurPx * 2f, l)
        )
    } else {
        AdaptiveLuminanceParams(
            brightness = androidx.compose.ui.util.lerp(0.1f, -0.2f, -l),
            contrast = 1f,
            blurPx = androidx.compose.ui.util.lerp(baseBlurPx, baseBlurPx * 0.25f, -l)
        )
    }
}
