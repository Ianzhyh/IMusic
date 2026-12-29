package com.ianmusica.android.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.ianmusica.android.theme.isLightThemeNow

/**
 * 共享的扫光相位（`State<Float>`，0..1 循环）。
 *
 * 将相位以 [State] 传递并推迟到 `drawBehind` 绘制阶段读取，彻底避免加载骨架屏时
 * 父页面与几十个占位块每帧在组合阶段全树重组。
 */
val LocalShimmerProgress = compositionLocalOf<State<Float>?> { null }

/** 统一 iOS 26 骨架屏占位底色（深/浅色均柔和清晰、零突兀色块）。 */
fun skeletonPlaceholderColor(isDark: Boolean): Color =
    if (isDark) Color.White.copy(alpha = 0.085f) else Color(0xFF767680).copy(alpha = 0.115f)

/** 生成一份共享的 0..1 循环相位 [State]（1.45s 一轮），仅在绘制阶段读取。 */
@Composable
fun rememberShimmerProgress(): State<Float> {
    val transition = rememberInfiniteTransition(label = "shimmer_transition")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1450, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_progress",
    )
}

/**
 * 骨架屏扫光（120fps 零重组版：全部读取延迟至 `drawBehind` 阶段，标准自左向右柔光扫过）。
 *
 * 搭配 [skeletonPlaceholderColor] 作为底色：`Modifier.background(skeletonPlaceholderColor(colors.isDark)).shimmerEffect()`。
 */
fun Modifier.shimmerEffect(): Modifier = composed {
    val isLight = isLightThemeNow()
    val shimmerColors = remember(isLight) {
        if (isLight) {
            listOf(
                Color.White.copy(alpha = 0.0f),
                Color.White.copy(alpha = 0.52f),
                Color.White.copy(alpha = 0.0f),
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.0f),
                Color.White.copy(alpha = 0.11f),
                Color.White.copy(alpha = 0.0f),
            )
        }
    }

    val progressState: State<Float> = LocalShimmerProgress.current ?: run {
        val transition = rememberInfiniteTransition(label = "shimmer_transition")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1450, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmer_progress_single",
        )
    }

    drawBehind {
        val width = size.width
        if (width <= 0f) return@drawBehind
        // 标准 iOS 自左向右平滑扫光（-1.2w -> +2.2w）
        val startOffsetX = (-1.2f + 3.4f * progressState.value) * width
        drawRect(
            brush = Brush.linearGradient(
                colors = shimmerColors,
                start = Offset(startOffsetX, 0f),
                end = Offset(startOffsetX + width * 0.9f, size.height * 0.35f),
            ),
        )
    }
}
