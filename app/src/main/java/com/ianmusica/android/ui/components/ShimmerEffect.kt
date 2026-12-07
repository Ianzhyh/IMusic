package com.ianmusica.android.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import com.ianmusica.android.theme.isLightThemeNow

/**
 * 共享的扫光相位（0..1，循环）。
 *
 * 骨架屏往往是几十个方块，如果每个方块各自 `rememberInfiniteTransition`，
 * 就会同时跑几十个无限动画、每帧重建一次 Brush —— 而它们画的是同一个效果。
 * 由骨架屏容器用 [rememberShimmerProgress] 提供一个相位，所有方块共用。
 */
val LocalShimmerProgress = compositionLocalOf<Float?> { null }

/** 生成一份共享的 0..1 循环相位（1.5s 一轮，对齐桌面端 `shimmer 1.5s infinite`）。 */
@Composable
fun rememberShimmerProgress(): Float {
    val transition = rememberInfiniteTransition(label = "shimmer_transition")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_progress"
    )
    return progress
}

/**
 * 骨架屏扫光，对齐桌面端 `.shimmer-skeleton`（global.css）：
 *
 * ```css
 * background: linear-gradient(90deg,
 *   rgba(255,255,255,0.03) 25%, rgba(255,255,255,0.08) 50%, rgba(255,255,255,0.03) 75%);
 * background-size: 200% 100%;
 * animation: shimmer 1.5s infinite;
 * ```
 *
 * 浅色模式同理，但基色换成 `rgba(15,23,42,…)`（桌面端 tokens 的浅色文字基色）。
 *
 * ⚠️ 这个 modifier 只负责画**扫光渐变**，它本身几乎透明（3%~8%），
 * 必须先铺一层不透明底色再用它，否则看不见：
 * `Modifier.background(底色).shimmerEffect()`。
 * 反过来写（`shimmerEffect().background(底色)`）的话，后写的背景会盖在上面，
 * 扫光被完全挡住 —— 首页骨架屏之前就是这样，静态灰块 + 白跑几十个动画。
 */
fun Modifier.shimmerEffect(): Modifier = composed {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val isLight = isLightThemeNow()

    // 桌面端骨架色：深色用白 3%/8%，浅色用 #0F172A 3%/8%
    val base = if (isLight) Color(0xFF0F172A) else Color.White
    val shimmerColors = listOf(
        base.copy(alpha = 0.03f),
        base.copy(alpha = 0.08f),
        base.copy(alpha = 0.03f),
    )

    // 有容器提供的共享相位就用它；没有则退化成一个节点自己的循环（保持老行为）
    val sharedProgress = LocalShimmerProgress.current
    val progress: Float = sharedProgress ?: run {
        val transition = rememberInfiniteTransition(label = "shimmer_transition")
        val own by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_progress_single"
        )
        own
    }

    // 桌面端 background-size 200%，扫光从 200% 走到 -200%
    val width = size.width.toFloat()
    val startOffsetX = (2f - 4f * progress) * width

    background(
        brush = Brush.linearGradient(
            colors = shimmerColors,
            start = Offset(startOffsetX, 0f),
            end = Offset(startOffsetX + width, size.height.toFloat())
        )
    ).onGloballyPositioned {
        size = it.size
    }
}
