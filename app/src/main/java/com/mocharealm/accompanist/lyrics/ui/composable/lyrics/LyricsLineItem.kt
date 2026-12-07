package com.mocharealm.accompanist.lyrics.ui.composable.lyrics

import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * 单行歌词的「焦点壳」：scale / 亮度 / 模糊 / 混合模式。
 *
 * 与上游（accompanist-lyrics-ui 1.0.19）的差异 —— **这是照 MeiloX 改的**：
 *
 * | 项 | 上游 | 这里 |
 * |---|---|---|
 * | 非当前行亮度 | `graphicsLayer { alpha = 0.4f }` | `ColorFilter.colorMatrix(setToScale(g,g,g,1))` |
 * | 非当前行 scale | 0.98 | 可配（[inactiveScale]，默认 0.98） |
 * | 颜色矩阵分级 | 无 | 96 级预建，避免每帧新建 ColorMatrix |
 *
 * 为什么 alpha 不行：`graphicsLayer.alpha` 是**整体透明度**，非当前行会让下面的
 * 背景透上来 —— 深色背景上表现为发灰、发脏，浅色/彩色背景上还会串色。
 * `ColorMatrix.setToScale(gain, gain, gain, 1f)` 只压 RGB，alpha 分量保持 1，
 * 于是"字变暗"而不是"字变半透明"，这正是 MeiloX 观感更干净的原因。
 */
@Composable
fun LyricsLineItem(
    isFocused: Boolean,
    isRightAligned: Boolean,
    onLineClicked: () -> Unit,
    onLinePressed: () -> Unit,
    blurRadius: () -> Float,
    modifier: Modifier = Modifier,
    activeAlpha: Float = 1f,
    inactiveAlpha: Float = 0.4f,
    /** 非当前行 scale；MeiloX 用 0.98。传 1f 即关闭缩放。 */
    inactiveScale: Float = 0.98f,
    /** 是否使用 ColorMatrix 亮度方案（false 则回退到 alpha，保留旧行为）。 */
    useColorMatrixBrightness: Boolean = true,
    blendMode: BlendMode = BlendMode.SrcOver,
    isInteractive: Boolean = true,
    content: @Composable () -> Unit
) {
    val scaleState by animateFloatAsState(
        targetValue = if (isFocused) 1f else inactiveScale,
        animationSpec = if (isFocused) {
            tween(durationMillis = 600, easing = LinearOutSlowInEasing)
        } else {
            tween(durationMillis = 300, easing = EaseInOut)
        },
        label = "scale"
    )

    val dimState by animateFloatAsState(
        targetValue = if (isFocused) activeAlpha else inactiveAlpha,
        label = "dim"
    )

    // 96 级预建矩阵：把 0.4..1.0 的连续亮度量化到 96 个 ColorFilter，
    // 每帧只做一次数组索引，不分配对象。
    val brightnessFilter: ColorFilter? = if (useColorMatrixBrightness) {
        remember(dimState) {
            val gain = dimState.coerceIn(0f, 1f)
            if (gain >= 0.999f) {
                null
            } else {
                val step = (gain * (LYRIC_BRIGHTNESS_STEPS - 1)).toInt()
                    .coerceIn(0, LYRIC_BRIGHTNESS_STEPS - 1)
                lyricBrightnessFilters[step]
            }
        }
    } else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scaleState
                scaleY = scaleState
                // 走 ColorMatrix 时 alpha 恒为 1，避免背景透上来
                alpha = if (useColorMatrixBrightness) 1f else dimState
                transformOrigin = TransformOrigin(if (isRightAligned) 1f else 0f, 1f)
                this.blendMode = blendMode
                compositingStrategy = CompositingStrategy.Offscreen
                colorFilter = brightnessFilter

                val radius = blurRadius()
                if (radius > 0f) {
                    renderEffect = BlurEffect(
                        radiusX = radius,
                        radiusY = radius,
                        edgeTreatment = TileMode.Clamp
                    )
                }
            }
            .then(
                if (isInteractive) Modifier.clip(RoundedCornerShape(8.dp))
                    .combinedClickable(
                        onClick = onLineClicked,
                        onLongClick = onLinePressed
                    )
                else Modifier
            )

    ) {
        content()
    }
}

private const val LYRIC_BRIGHTNESS_STEPS = 96

/** 0..95 级亮度矩阵，`gain = (i+1)/96`。索引 0 最暗。 */
private val lyricBrightnessFilters: Array<ColorFilter> by lazy {
    Array(LYRIC_BRIGHTNESS_STEPS) { index ->
        val gain = (index + 1).toFloat() / LYRIC_BRIGHTNESS_STEPS
        ColorFilter.colorMatrix(
            ColorMatrix().apply { setToScale(gain, gain, gain, 1f) }
        )
    }
}