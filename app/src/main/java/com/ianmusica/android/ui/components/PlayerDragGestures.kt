package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 全屏播放器的统一拖拽手势 Modifier：
 * - 向下拖拽直接驱动外层液态壳体收缩进度（[onVerticalDragProgress] / [onVerticalDragEnd]），
 *   跟手缩回 Mini 播放器真实胶囊位置与圆角，零松手闪回跳帧；
 * - 左右滑动切换上一首 / 下一首，松手按物理弹簧顺滑回位。
 */
@Composable
fun rememberPlayerDragGestures(
    dragOffsetX: Animatable<Float, *>,
    dragOffsetY: Animatable<Float, *>,
    pageOffsetY: Animatable<Float, *>,
    onCollapse: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onVerticalDragProgress: ((draggedDownPx: Float) -> Unit)? = null,
    onVerticalDragEnd: ((totalDragDownPx: Float, velocityY: Float) -> Unit)? = null,
): Modifier {
    val coroutineScope = rememberCoroutineScope()
    val currentOnCollapse by rememberUpdatedState(onCollapse)
    val currentOnSkipNext by rememberUpdatedState(onSkipNext)
    val currentOnSkipPrevious by rememberUpdatedState(onSkipPrevious)
    val currentOnVerticalProgress by rememberUpdatedState(onVerticalDragProgress)
    val currentOnVerticalEnd by rememberUpdatedState(onVerticalDragEnd)

    return Modifier.pointerInput(Unit) {
        var isDragging = false
        var dragAxis = 0 // 0=未定 1=横向切歌 2=纵向收折
        var totalDragX = 0f
        var totalDragY = 0f
        val velocityTracker = VelocityTracker()

        detectDragGestures(
            onDragStart = {
                isDragging = true
                dragAxis = 0
                totalDragX = 0f
                totalDragY = 0f
                velocityTracker.resetTracking()
            },
            onDragEnd = {
                if (!isDragging) return@detectDragGestures
                isDragging = false
                val axis = dragAxis
                val dx = totalDragX
                val dy = totalDragY
                val velocityY = velocityTracker.calculateVelocity().y
                dragAxis = 0
                totalDragX = 0f
                totalDragY = 0f

                if (axis == 2 && currentOnVerticalEnd != null) {
                    currentOnVerticalEnd?.invoke(dy.coerceAtLeast(0f), velocityY)
                    coroutineScope.launch {
                        dragOffsetX.snapTo(0f)
                        dragOffsetY.snapTo(0f)
                    }
                    return@detectDragGestures
                }

                coroutineScope.launch {
                    if (axis == 2 && (dy > 200f || velocityY > 900f)) {
                        currentOnCollapse()
                        dragOffsetY.snapTo(0f)
                        pageOffsetY.snapTo(0f)
                    } else if (axis == 1 && dx < -140f) {
                        dragOffsetX.animateTo(-900f, tween(170))
                        currentOnSkipNext()
                        dragOffsetX.snapTo(900f)
                        dragOffsetX.animateTo(0f, SpringPresets.liquidSheet())
                    } else if (axis == 1 && dx > 140f) {
                        dragOffsetX.animateTo(900f, tween(170))
                        currentOnSkipPrevious()
                        dragOffsetX.snapTo(-900f)
                        dragOffsetX.animateTo(0f, SpringPresets.liquidSheet())
                    } else {
                        launch { dragOffsetX.animateTo(0f, SpringPresets.liquidDroplet()) }
                        launch { dragOffsetY.animateTo(0f, SpringPresets.liquidDroplet()) }
                        launch { pageOffsetY.animateTo(0f, SpringPresets.liquidSheet()) }
                    }
                }
            },
            onDragCancel = {
                val axis = dragAxis
                isDragging = false
                dragAxis = 0
                totalDragX = 0f
                totalDragY = 0f
                if (axis == 2 && currentOnVerticalEnd != null) {
                    currentOnVerticalEnd?.invoke(0f, 0f)
                }
                coroutineScope.launch {
                    launch { dragOffsetX.animateTo(0f, SpringPresets.liquidDroplet()) }
                    launch { dragOffsetY.animateTo(0f, SpringPresets.liquidDroplet()) }
                    launch { pageOffsetY.animateTo(0f, SpringPresets.liquidSheet()) }
                }
            },
        ) { change, dragAmount ->
            change.consume()
            velocityTracker.addPointerInputChange(change)
            totalDragX += dragAmount.x
            totalDragY += dragAmount.y
            if (dragAxis == 0 && (abs(totalDragX) > 10f || abs(totalDragY) > 10f)) {
                dragAxis = if (abs(totalDragY) >= abs(totalDragX)) 2 else 1
            }
            if (dragAxis == 2) {
                val liveHook = currentOnVerticalProgress
                if (liveHook != null) {
                    // 同步回传拖拽进度，杜绝异步 launch 晚于 onDragEnd 触发把 isDraggingPlayer 重新置回 true
                    liveHook(totalDragY.coerceAtLeast(0f))
                } else {
                    coroutineScope.launch {
                        dragOffsetY.snapTo(totalDragY.coerceAtLeast(0f))
                        pageOffsetY.snapTo(totalDragY.coerceAtLeast(0f))
                    }
                }
            } else if (dragAxis == 1) {
                coroutineScope.launch {
                    dragOffsetX.snapTo(totalDragX)
                }
            }
        }
    }
}
