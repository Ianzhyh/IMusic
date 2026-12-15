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

/** 生成一份共享的 0..1 循环相位 [State]（1.5s 一轮），仅在绘制阶段读取。 */
@Composable
fun rememberShimmerProgress(): State<Float> {
    val transition = rememberInfiniteTransition(label = "shimmer_transition")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_progress",
    )
}

/**
 * 骨架屏扫光（120fps 零重组版：全部读取延迟至 `drawBehind` 阶段）。
 *
 * ⚠️ 这个 modifier 只负责画**扫光渐变**，它本身几乎透明（3%~8%），
 * 必须先铺一层不透明底色再用它：`Modifier.background(底色).shimmerEffect()`。
 */
fun Modifier.shimmerEffect(): Modifier = composed {
    val isLight = isLightThemeNow()
    val shimmerColors = remember(isLight) {
        val base = if (isLight) Color(0xFF0F172A) else Color.White
        listOf(
            base.copy(alpha = 0.03f),
            base.copy(alpha = 0.08f),
            base.copy(alpha = 0.03f),
        )
    }

    val progressState: State<Float> = LocalShimmerProgress.current ?: run {
        val transition = rememberInfiniteTransition(label = "shimmer_transition")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "shimmer_progress_single",
        )
    }

    drawBehind {
        val width = size.width
        if (width <= 0f) return@drawBehind
        val startOffsetX = (2f - 4f * progressState.value) * width
        drawRect(
            brush = Brush.linearGradient(
                colors = shimmerColors,
                start = Offset(startOffsetX, 0f),
                end = Offset(startOffsetX + width, size.height),
            ),
        )
    }
}
