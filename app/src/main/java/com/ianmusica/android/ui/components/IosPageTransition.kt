package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * iOS 原生层级页面推入 / 返回转场容器：
 * - Push（前进）：新页从右侧 100% 滑入，旧页向左 28% 视差位移并轻柔压暗（alpha 0.82）；
 * - Pop（返回）：顶页向右 100% 滑出，底层旧页从左侧 -28% 视差复位并恢复不透明度；
 * - 通过 `targetContentZIndex` 确保 Push 时新页在上层、Pop 时退场页在上层，避免视觉穿插。
 */
@Composable
fun <T> IosPushAnimatedContent(
    targetState: T,
    isForward: (initial: T, target: T) -> Boolean,
    modifier: Modifier = Modifier,
    label: String = "IosPushAnimatedContent",
    content: @Composable (T) -> Unit,
) {
    val routeTransition = updateTransition(targetState = targetState, label = label)
    routeTransition.AnimatedContent(
        modifier = modifier,
        transitionSpec = {
            val forward = isForward(initialState, targetState)
            val slideSpec = SpringPresets.pageParallax<androidx.compose.ui.unit.IntOffset>()
            val fadeSpec = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)

            val transform: ContentTransform = if (forward) {
                (slideInHorizontally(animationSpec = slideSpec) { fullWidth -> fullWidth } +
                    fadeIn(tween(180, easing = FastOutSlowInEasing)))
                    .togetherWith(
                        slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> (-fullWidth * 0.28f).roundToInt() } +
                            fadeOut(fadeSpec, targetAlpha = 0.82f),
                    )
            } else {
                (slideInHorizontally(animationSpec = slideSpec) { fullWidth -> (-fullWidth * 0.28f).roundToInt() } +
                    fadeIn(fadeSpec, initialAlpha = 0.82f))
                    .togetherWith(
                        slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> fullWidth } +
                            fadeOut(tween(200, easing = FastOutSlowInEasing)),
                    )
            }
            transform.apply {
                targetContentZIndex = if (forward) 1f else 0f
            }
        },
    ) { state ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    compositingStrategy = if (routeTransition.isRunning) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                },
        ) {
            content(state)
        }
    }
}

/**
 * iOS 风格左边缘右滑返回手势（带甩动速度识别与防松手回弹跳闪）：
 * - 仅在屏幕左侧 [edgeWidth] 内起手右滑时激活，跟随手指平滑位移并带柔和侧边阴影；
 * - 超过 [triggerThreshold] 或右滑速度 ≥ 750 px/s 时直接触发 [onBack]，**不再把 `offsetX` 反向拉回 `0f`**
 *   （彻底修复旧版触发返回瞬间页面向左倒拉闪跳的动画 bug）；
 * - 未达阈值取消时以 [SpringPresets.liquidDroplet] 弹性回位。
 */
fun Modifier.iosSwipeBack(
    enabled: Boolean,
    edgeWidth: Dp = 36.dp,
    triggerThreshold: Dp = 96.dp,
    onBack: () -> Unit,
): Modifier = composed {
    if (!enabled) return@composed this
    val density = LocalDensity.current
    val edgePx = with(density) { edgeWidth.toPx() }
    val thresholdPx = with(density) { triggerThreshold.toPx() }
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    this
        .pointerInput(enabled, edgePx, thresholdPx) {
            var activeEdgeDrag = false
            val velocityTracker = VelocityTracker()
            detectHorizontalDragGestures(
                onDragStart = { startOffset ->
                    activeEdgeDrag = startOffset.x <= edgePx
                    velocityTracker.resetTracking()
                },
                onDragCancel = {
                    if (activeEdgeDrag) {
                        activeEdgeDrag = false
                        scope.launch {
                            offsetX.animateTo(0f, SpringPresets.liquidDroplet())
                        }
                    }
                },
                onDragEnd = {
                    if (activeEdgeDrag) {
                        activeEdgeDrag = false
                        val velocityX = velocityTracker.calculateVelocity().x
                        val shouldPop = offsetX.value >= thresholdPx || (offsetX.value > 24f && velocityX >= 750f)
                        if (shouldPop) {
                            // 保持当前拖拽位置直接交由页面 Pop 动画继续向右滑出，绝不反向回弹 0f 造成闪跳
                            onBack()
                        } else {
                            scope.launch {
                                offsetX.animateTo(0f, SpringPresets.liquidDroplet())
                            }
                        }
                    }
                },
                onHorizontalDrag = { change, dragAmount ->
                    if (activeEdgeDrag) {
                        velocityTracker.addPointerInputChange(change)
                        val next = (offsetX.value + dragAmount).coerceAtLeast(0f)
                        scope.launch { offsetX.snapTo(next) }
                    }
                },
            )
        }
        .graphicsLayer {
            val dx = offsetX.value
            translationX = dx
            if (dx > 0.5f) {
                shadowElevation = 12.dp.toPx()
            }
        }
}
