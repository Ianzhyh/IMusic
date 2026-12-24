package com.ianmusica.android.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ianmusica.android.R
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon

/**
 * 统一 120fps Apple Music 风格 LazyColumn 手柄拖拽排序状态机：
 * - 通过 `line.3.horizontal` 三道杠抓手即按即拖，不抢占列表其余区域的纵向滚动；
 * - 拖拽位移/缩放/浮起阴影严格在 `graphicsLayer` 绘制期读取，零组合期重组；
 * - 跨槽位实时互换并触发清脆触感反馈（`TextHandleMove`），贴近顶/底缘自动顺滑滚屏。
 */
@Stable
class LazyColumnDragReorderState(
    val listState: LazyListState,
    private val haptics: HapticFeedback,
    private val edgeScrollZonePx: Float,
    private val maxEdgeScrollPxPerFrame: Float,
    private val indexOfKey: (Any) -> Int?,
    private val onMove: (from: Int, to: Int) -> Unit,
    private val onDragStopped: () -> Unit = {},
) {
    /** 当前被拖拽条目的稳定 LazyColumn key（仅用于控制 zIndex 与浮起动画目标，不随帧变化）。 */
    var draggedKey by mutableStateOf<Any?>(null)
        private set

    /** 拖拽中的纵向瞬时偏移量（仅在 `graphicsLayer` 阶段读取，避免触发重组）。 */
    var draggedOffsetY by mutableFloatStateOf(0f)
        private set

    val isDragging: Boolean
        get() = draggedKey != null

    fun isItemDragged(key: Any): Boolean = draggedKey == key

    fun onDragStart(key: Any) {
        if (indexOfKey(key) == null) return
        draggedKey = key
        draggedOffsetY = 0f
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun onDragBy(deltaY: Float) {
        if (draggedKey == null) return
        draggedOffsetY += deltaY
        checkForSwap()
    }

    fun onDragEnd() {
        val wasDragging = draggedKey != null
        draggedKey = null
        draggedOffsetY = 0f
        if (wasDragging) onDragStopped()
    }

    internal suspend fun runAutoScrollLoop() {
        while (draggedKey != null) {
            val scrollSpeed = computeEdgeScrollSpeed()
            if (scrollSpeed != 0f) {
                val consumed = listState.scrollBy(scrollSpeed)
                if (consumed != 0f && draggedKey != null) {
                    draggedOffsetY += consumed
                    checkForSwap()
                }
            }
            withFrameNanos { }
        }
    }

    private fun computeEdgeScrollSpeed(): Float {
        val activeKey = draggedKey ?: return 0f
        val layoutInfo = listState.layoutInfo
        val current = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey } ?: return 0f
        val visualTop = current.offset + draggedOffsetY
        val visualBottom = visualTop + current.size
        val start = layoutInfo.viewportStartOffset.toFloat()
        val end = layoutInfo.viewportEndOffset.toFloat()
        val zone = edgeScrollZonePx.coerceAtLeast(1f)
        return when {
            visualTop < start + zone -> {
                val ratio = ((start + zone - visualTop) / zone).coerceIn(0f, 1f)
                -ratio * maxEdgeScrollPxPerFrame
            }
            visualBottom > end - zone -> {
                val ratio = ((visualBottom - (end - zone)) / zone).coerceIn(0f, 1f)
                ratio * maxEdgeScrollPxPerFrame
            }
            else -> 0f
        }
    }

    private fun checkForSwap() {
        val activeKey = draggedKey ?: return
        val visible = listState.layoutInfo.visibleItemsInfo
        val currentInfo = visible.firstOrNull { it.key == activeKey } ?: return
        val currentIndex = indexOfKey(activeKey) ?: return

        val visualTop = currentInfo.offset + draggedOffsetY
        val visualCenter = visualTop + currentInfo.size * 0.5f

        val targetInfo = (if (draggedOffsetY > 0f) {
            visible.firstOrNull { info ->
                val idx = indexOfKey(info.key) ?: return@firstOrNull false
                idx == currentIndex + 1 && visualCenter > info.offset + info.size * 0.5f
            }
        } else if (draggedOffsetY < 0f) {
            visible.firstOrNull { info ->
                val idx = indexOfKey(info.key) ?: return@firstOrNull false
                idx == currentIndex - 1 && visualCenter < info.offset + info.size * 0.5f
            }
        } else {
            null
        }) ?: return

        val targetIndex = indexOfKey(targetInfo.key) ?: return
        if (targetIndex == currentIndex) return

        // 保持被拖项屏幕视觉位置零跳变：布局槽位跳跃多少，translationY 立即反向补偿多少
        val layoutDelta = (targetInfo.offset - currentInfo.offset).toFloat()
        draggedOffsetY -= layoutDelta
        onMove(currentIndex, targetIndex)
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

/** 记忆并挂载 [LazyColumnDragReorderState]（含自动边缘滚屏协程）。 */
@Composable
fun rememberLazyColumnDragReorderState(
    listState: LazyListState,
    indexOfKey: (Any) -> Int?,
    onMove: (from: Int, to: Int) -> Unit,
    onDragStopped: () -> Unit = {},
    edgeScrollZone: Dp = 64.dp,
): LazyColumnDragReorderState {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestIndexOfKey by rememberUpdatedState(indexOfKey)
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnDragStopped by rememberUpdatedState(onDragStopped)
    val edgeZonePx = with(density) { edgeScrollZone.toPx() }
    val maxScrollPx = with(density) { 12.dp.toPx() }

    val state = remember(listState, haptics, edgeZonePx, maxScrollPx) {
        LazyColumnDragReorderState(
            listState = listState,
            haptics = haptics,
            edgeScrollZonePx = edgeZonePx,
            maxEdgeScrollPxPerFrame = maxScrollPx,
            indexOfKey = { key -> latestIndexOfKey(key) },
            onMove = { from, to -> latestOnMove(from, to) },
            onDragStopped = { latestOnDragStopped() },
        )
    }

    LaunchedEffect(state.draggedKey) {
        if (state.draggedKey != null) {
            state.runAutoScrollLoop()
        }
    }

    return state
}

/**
 * 为可拖拽行赋予 120fps 绘制期浮起位移、微幅放大（1.02×）与柔和投影（零组合期读动画值）。
 */
@Composable
fun Modifier.dragReorderItem(
    state: LazyColumnDragReorderState,
    key: Any,
    liftElevation: Dp = 10.dp,
): Modifier {
    val isDragged = state.isItemDragged(key)
    val scaleState = animateFloatAsState(
        targetValue = if (isDragged) 1.02f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "DragReorderLiftScale",
    )
    val elevationPx = with(LocalDensity.current) { liftElevation.toPx() }
    val elevationProgressState = animateFloatAsState(
        targetValue = if (isDragged) 1f else 0f,
        animationSpec = SpringPresets.liquidPress(),
        label = "DragReorderElevation",
    )
    return this
        .zIndex(if (isDragged) 2f else 0f)
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
            translationY = if (isDragged) state.draggedOffsetY else 0f
            shadowElevation = elevationPx * elevationProgressState.value
        }
}

/**
 * Apple Music / iOS 26 标准右侧三道杠（`line.3.horizontal`）拖拽排序抓手。
 */
@Composable
fun DragReorderHandle(
    state: LazyColumnDragReorderState,
    itemKey: Any,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalGlassColors.current.tertiaryContent,
    iconSize: Dp = 17.dp,
    touchSize: Dp = 40.dp,
) {
    val isDragged = state.isItemDragged(itemKey)
    val accent = LocalGlassColors.current.accent
    Box(
        modifier = modifier
            .size(touchSize)
            .then(
                if (enabled) {
                    Modifier.pointerInput(state, itemKey) {
                        detectDragGestures(
                            onDragStart = { state.onDragStart(itemKey) },
                            onDragEnd = { state.onDragEnd() },
                            onDragCancel = { state.onDragEnd() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                state.onDragBy(dragAmount.y)
                            },
                        )
                    }
                } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = "line.3.horizontal",
            contentDescription = stringResource(R.string.drag_reorder_handle_desc),
            tint = if (isDragged) accent else tint,
            size = iconSize,
        )
    }
}

/** 纯函数列表元素移位（边界安全，供歌单/首页/队列及单测复用）。 */
fun <T> List<T>.moveElement(fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex == toIndex || fromIndex !in indices || toIndex !in indices) return this
    val copy = toMutableList()
    val item = copy.removeAt(fromIndex)
    copy.add(toIndex, item)
    return copy
}
