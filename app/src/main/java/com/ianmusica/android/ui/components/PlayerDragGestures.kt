package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 全屏播放器的统一拖拽手势 Modifier。
 *
 * 封装下拽关闭、左右滑切换歌曲的逻辑，依赖外部传入的三个 Animatable
 * 来驱动 UI 偏移（dragOffsetX 用于左右滑动过渡，dragOffsetY/pageOffsetY
 * 用于下拽关闭动画）。
 *
 * @param dragOffsetX 横向拖拽偏移（切换歌曲时的滑动过渡）
 * @param dragOffsetY 纵向拖拽偏移
 * @param pageOffsetY 整页纵向偏移（用于下拽关闭时的页面下沉）
 * @param onCollapse 下拽关闭回调
 * @param onSkipNext 左滑下一首回调
 * @param onSkipPrevious 右滑上一首回调
 */
@Composable
fun rememberPlayerDragGestures(
    dragOffsetX: Animatable<Float, *>,
    dragOffsetY: Animatable<Float, *>,
    pageOffsetY: Animatable<Float, *>,
    onCollapse: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit
): Modifier {
    val coroutineScope = rememberCoroutineScope()
    return Modifier.pointerInput(Unit) {
        var isDragging = false
        var totalDragX = 0f
        var totalDragY = 0f

        detectDragGestures(
            onDragStart = { isDragging = true },
            onDragEnd = {
                if (!isDragging) return@detectDragGestures
                isDragging = false
                coroutineScope.launch {
                    val dx = totalDragX
                    val dy = totalDragY
                    if (dy > 200f && abs(dy) > abs(dx)) {
                        // 向下滑动：关闭
                        onCollapse()
                        dragOffsetY.snapTo(0f)
                        pageOffsetY.snapTo(0f)
                    } else if (dx < -150f && abs(dx) > abs(dy)) {
                        // 向左滑动：下一首
                        dragOffsetX.animateTo(-1000f, tween(200))
                        onSkipNext()
                        dragOffsetX.snapTo(1000f)
                        dragOffsetX.animateTo(0f, spring(stiffness = Spring.StiffnessLow))
                    } else if (dx > 150f && abs(dx) > abs(dy)) {
                        // 向右滑动：上一首
                        dragOffsetX.animateTo(1000f, tween(200))
                        onSkipPrevious()
                        dragOffsetX.snapTo(-1000f)
                        dragOffsetX.animateTo(0f, spring(stiffness = Spring.StiffnessLow))
                    } else {
                        // 回弹
                        launch { dragOffsetX.animateTo(0f, spring()) }
                        launch { dragOffsetY.animateTo(0f, spring()) }
                        launch { pageOffsetY.animateTo(0f, spring()) }
                    }
                    totalDragX = 0f
                    totalDragY = 0f
                }
            },
            onDragCancel = {
                isDragging = false
                totalDragX = 0f
                totalDragY = 0f
                coroutineScope.launch {
                    launch { dragOffsetX.animateTo(0f, spring()) }
                    launch { dragOffsetY.animateTo(0f, spring()) }
                    launch { pageOffsetY.animateTo(0f, spring()) }
                }
            }
        ) { change, dragAmount ->
            change.consume()
            totalDragX += dragAmount.x
            totalDragY += dragAmount.y
            coroutineScope.launch {
                dragOffsetX.snapTo(dragOffsetX.value + dragAmount.x)
                dragOffsetY.snapTo(dragOffsetY.value + dragAmount.y)
                if (abs(totalDragY) > abs(totalDragX)) {
                    pageOffsetY.snapTo((pageOffsetY.value + dragAmount.y).coerceAtLeast(0f))
                }
            }
        }
    }
}
