package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ianmusica.android.R
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private val DefaultDragLiftShape = ContinuousRoundedRectangle(14.dp)

/**
 * 统一 120fps Apple Music 风格 LazyColumn 手柄拖拽排序状态机：
 * - 右侧 `line.3.horizontal` 48dp 热区即按即拖，按下立即消费事件，绝不与列表滚动或底部抽屉下拉关闭抢手势；
 * - 拖拽位移 / 浮起缩放 / 柔和圆角卡片底色与投影全部延后至绘制期读取，零组合期重组；
 * - 严格等待前一次换位进入 `layoutInfo` 后才允许下一次换位（160ms 防死锁兜底），杜绝同帧反复横跳；
 * - 兼容变高条目精确位移补偿、首项换位防列表视口跳滚、松手 `SpringPresets.liquidPress()` 顺滑回弹落位。
 */
@Stable
class LazyColumnDragReorderState(
    val listState: LazyListState,
    private val scope: CoroutineScope,
    private val haptics: HapticFeedback,
    private val edgeScrollZonePx: Float,
    private val maxEdgeScrollPxPerFrame: Float,
    private val indexOfKey: (Any) -> Int?,
    private val onMove: (from: Int, to: Int) -> Unit,
    private val onDragStopped: () -> Unit = {},
) {
    /** 当前被拖拽条目的稳定 LazyColumn key（仅变化于起拖/松手，不随帧重组）。 */
    var draggedKey by mutableStateOf<Any?>(null)
        private set

    /** 刚松手正在弹簧落位的条目 key（保持高 zIndex 与禁用 animateItem 直到回位完成）。 */
    var settlingKey by mutableStateOf<Any?>(null)
        private set

    /** 拖拽中的纵向瞬时偏移量（仅在 `graphicsLayer` 读取）。 */
    var draggedOffsetY by mutableFloatStateOf(0f)
        private set

    /** 松手落位弹簧偏移量（仅在 `graphicsLayer` 读取）。 */
    internal val settlingOffsetY = Animatable(0f)

    private var pendingExpectedLazyIndex: Int? = null
    private var pendingSwapDeadlineNanos: Long = 0L
    private var settleJob: Job? = null

    val isDragging: Boolean
        get() = draggedKey != null

    fun isItemDragged(key: Any): Boolean = draggedKey == key

    /** 被拖中或正在落位回弹中的条目必须关闭 `animateItem()`，避免与手动 `translationY` 双重叠加跳变。 */
    fun isItemActive(key: Any): Boolean = draggedKey == key || settlingKey == key

    fun currentTranslationY(key: Any): Float = when (key) {
        draggedKey -> draggedOffsetY
        settlingKey -> settlingOffsetY.value
        else -> 0f
    }

    fun onDragStart(key: Any) {
        if (indexOfKey(key) == null) return
        settleJob?.cancel()
        settleJob = null
        settlingKey = null
        pendingExpectedLazyIndex = null
        pendingSwapDeadlineNanos = 0L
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
        val activeKey = draggedKey
        val remainingOffset = draggedOffsetY
        draggedKey = null
        draggedOffsetY = 0f
        pendingExpectedLazyIndex = null
        pendingSwapDeadlineNanos = 0L

        if (activeKey != null) {
            if (abs(remainingOffset) > 0.5f) {
                settlingKey = activeKey
                settleJob?.cancel()
                settleJob = scope.launch {
                    try {
                        settlingOffsetY.snapTo(remainingOffset)
                        settlingOffsetY.animateTo(0f, SpringPresets.liquidPress())
                    } finally {
                        if (settlingKey == activeKey) {
                            settlingKey = null
                        }
                    }
                }
            }
            onDragStopped()
        }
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

        // 防同帧未布局二次交换：若上一次 swap 尚未反映到 LazyListLayoutInfo，则等待布局落位（160ms 防死锁兜底）
        val expectedLazy = pendingExpectedLazyIndex
        if (expectedLazy != null) {
            if (currentInfo.index == expectedLazy) {
                pendingExpectedLazyIndex = null
                pendingSwapDeadlineNanos = 0L
            } else if (System.nanoTime() < pendingSwapDeadlineNanos) {
                return
            } else {
                pendingExpectedLazyIndex = null
                pendingSwapDeadlineNanos = 0L
            }
        }

        val currentIndex = indexOfKey(activeKey) ?: return
        val visualTop = currentInfo.offset + draggedOffsetY
        val visualCenter = visualTop + currentInfo.size * 0.5f

        val movingDown = draggedOffsetY > 0f
        val targetInfo = (if (movingDown) {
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

        // 精确计算换位后的新槽位偏移差（兼容等高与变高项），保持屏幕视觉位置零跳变
        val layoutDelta = computeReorderSwapLayoutDelta(
            currentOffset = currentInfo.offset,
            currentSize = currentInfo.size,
            targetOffset = targetInfo.offset,
            targetSize = targetInfo.size,
            movingDown = movingDown,
        )
        val anchorIndex = listState.firstVisibleItemIndex
        val anchorOffset = listState.firstVisibleItemScrollOffset
        val touchesFirstVisible = currentInfo.index == anchorIndex || targetInfo.index == anchorIndex

        draggedOffsetY -= layoutDelta
        pendingExpectedLazyIndex = targetInfo.index
        pendingSwapDeadlineNanos = System.nanoTime() + 160_000_000L

        onMove(currentIndex, targetIndex)
        // 首项交换时锁定视口锚点，防止 Compose LazyColumn 追着原第 0 项把整个列表往下顶跳
        if (touchesFirstVisible) {
            listState.requestScrollToItem(anchorIndex, anchorOffset)
        }
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

/** 计算拖拽换位后被拖项在列表中的精确位移差（纯函数，兼容等高/变高项与间距）。 */
internal fun computeReorderSwapLayoutDelta(
    currentOffset: Int,
    currentSize: Int,
    targetOffset: Int,
    targetSize: Int,
    movingDown: Boolean,
): Float = if (movingDown) {
    (targetOffset + targetSize - currentSize - currentOffset).toFloat()
} else {
    (targetOffset - currentOffset).toFloat()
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
    val scope = rememberCoroutineScope()
    val latestIndexOfKey by rememberUpdatedState(indexOfKey)
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnDragStopped by rememberUpdatedState(onDragStopped)
    val edgeZonePx = with(density) { edgeScrollZone.toPx() }
    val maxScrollPx = with(density) { 12.dp.toPx() }

    val state = remember(listState, scope, haptics, edgeZonePx, maxScrollPx) {
        LazyColumnDragReorderState(
            listState = listState,
            scope = scope,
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
 * 拖拽排序期间阻断父级（如底部抽屉下拉关闭）的嵌套滚动消费，杜绝拖排序时误把抽屉拉关。
 */
@Composable
fun Modifier.blockParentScrollWhileDragging(state: LazyColumnDragReorderState): Modifier {
    val connection = remember(state) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (state.isDragging) available else Offset.Zero

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (state.isDragging) available else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity =
                if (state.isDragging) available else Velocity.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (state.isDragging) available else Velocity.Zero
        }
    }
    return this.nestedScroll(connection)
}

/**
 * 为可拖拽行赋予 120fps 绘制期浮起位移、微幅放大（1.02×）、iOS 26 柔和圆角浮卡与投影（零组合期读动画值、零直角阴影框）。
 */
@Composable
fun Modifier.dragReorderItem(
    state: LazyColumnDragReorderState,
    key: Any,
    liftElevation: Dp = 10.dp,
    liftShape: Shape = DefaultDragLiftShape,
    liftedContainerColor: Color = Color.Unspecified,
): Modifier {
    val colors = LocalGlassColors.current
    val isDragged = state.isItemDragged(key)
    val isActive = state.isItemActive(key)
    val liftProgressState = animateFloatAsState(
        targetValue = if (isDragged) 1f else 0f,
        animationSpec = SpringPresets.liquidPress(),
        label = "DragReorderLiftProgress",
    )
    val elevationPx = with(LocalDensity.current) { liftElevation.toPx() }
    val resolvedLiftBg = if (liftedContainerColor != Color.Unspecified) {
        liftedContainerColor
    } else if (colors.isDark) {
        Color(0xFF2C2C2E).copy(alpha = 0.94f)
    } else {
        Color.White.copy(alpha = 0.96f)
    }
    val ambientShadow = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.14f)
    val spotShadow = Color.Black.copy(alpha = if (colors.isDark) 0.52f else 0.18f)

    return this
        .zIndex(if (isActive) 2f else 0f)
        .graphicsLayer {
            val p = liftProgressState.value.coerceIn(0f, 1.25f)
            val s = 1f + 0.02f * p
            scaleX = s
            scaleY = s
            translationY = if (isActive) state.currentTranslationY(key) else 0f
            shape = liftShape
            shadowElevation = elevationPx * p.coerceIn(0f, 1f)
            ambientShadowColor = ambientShadow
            spotShadowColor = spotShadow
        }
        .drawBehind {
            val p = liftProgressState.value.coerceIn(0f, 1f)
            if (p > 0.01f && resolvedLiftBg.alpha > 0f) {
                val outline = liftShape.createOutline(size, layoutDirection, this)
                drawOutline(outline = outline, color = resolvedLiftBg.copy(alpha = resolvedLiftBg.alpha * p))
            }
        }
}

/**
 * Apple Music / iOS 26 标准右侧三道杠（`line.3.horizontal`）拖拽排序抓手：
 * - 48dp 宽裕触控热区，按下瞬间即刻消费并抓起，绝不与纵向列表滚动或底部抽屉抢手势。
 */
@Composable
fun DragReorderHandle(
    state: LazyColumnDragReorderState,
    itemKey: Any,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = LocalGlassColors.current.tertiaryContent,
    iconSize: Dp = 17.dp,
    touchSize: Dp = 48.dp,
) {
    val isDragged = state.isItemDragged(itemKey)
    val accent = LocalGlassColors.current.accent
    Box(
        modifier = modifier
            .size(touchSize)
            .then(
                if (enabled) {
                    Modifier.pointerInput(state, itemKey) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            state.onDragStart(itemKey)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    val dy = change.positionChange().y
                                    change.consume()
                                    if (dy != 0f) {
                                        state.onDragBy(dy)
                                    }
                                }
                            } finally {
                                state.onDragEnd()
                            }
                        }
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

/** 为含重复 ID 的歌单 / 队列生成稳定唯一的重排 key（`prefix + base#count`）。 */
fun <T> buildStableReorderKeys(
    items: List<T>,
    prefix: String = "",
    keySelector: (T) -> String,
): List<String> {
    if (items.isEmpty()) return emptyList()
    val seen = HashMap<String, Int>(items.size)
    return items.map { item ->
        val base = keySelector(item)
        val count = seen.getOrDefault(base, 0)
        seen[base] = count + 1
        "$prefix${base}#$count"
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
