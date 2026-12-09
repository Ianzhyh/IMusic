package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.LocalGlassContentColor
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.glass.DampedDragAnimation
import io.github.neoruaa.glasmio.glass.NativeControlLensStyle
import io.github.neoruaa.glasmio.glass.nativeControlLens
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.drawPlainBackdrop
import kotlin.math.roundToInt

/**
 * 主题色液态分段控件：Glasmio [io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl] 的
 * App 侧移植，**唯一区别是指示器颜色可由调用方指定**。
 *
 * 为什么需要它：Glasmio 原生组件把指示器色写死成 `if (isLight) White else 0xFF636366`（浅色纯白 /
 * 深色系统灰），没有任何参数可以传。歌手页 / 专辑页这类「跟随封面提取色」的页面需要主题色指示器，
 * 原生组件给不了；而直接改 Glasmio 源码会影响全项目 7 处调用。
 *
 * 结构与原生完全同源：三层光学（轨道实底 + 标签平面 + 抬起时的折射指示器）、
 * [DampedDragAnimation] 拖拽选段、`nativeControlLens(SegmentedIndicator)` 按压透镜。
 * 动画值只在 `graphicsLayer` / `drawPlainBackdrop` 里读，零组合期重组。
 *
 * @param indicatorColor 指示器静止色；默认按 Glasmio 原生规则（浅色白 / 深色灰）
 */
@Composable
fun <T> ThemedSegmentedControl(
    items: List<Pair<T, String>>,
    selected: T?,
    onSelected: (T) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    indicatorColor: Color? = null,
    enabled: Boolean = true,
) {
    require(items.isNotEmpty())
    val colors = LocalGlassColors.current
    val appearance = LocalGlassAppearance.current
    val isLight = !colors.isDark
    val selectedIndex = if (selected == null) -1 else items.indexOfFirst { it.first == selected }
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentItems by rememberUpdatedState(items)
    val currentOnSelected by rememberUpdatedState(onSelected)
    val scope = rememberCoroutineScope()
    val tabsBackdrop = rememberLayerBackdrop()
    val trackBackdrop = rememberLayerBackdrop()
    val indicatorBackdrop = rememberCombinedBackdrop(backdrop, trackBackdrop)
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val trackColor = colors.segmentedControlBackground.let {
        if (appearance.reduceTransparency) it.compositeOver(colors.elevatedBackground) else it
    }
    val indicatorHeight = height - 4.dp
    // 唯一与原生不同：指示器色可覆盖
    val resolvedIndicatorColor = indicatorColor
        ?: if (isLight) Color.White else Color(0xFF636366)

    val dragCoordinateSpace = remember { mutableStateOf<LayoutCoordinates?>(null) }
    BoxWithConstraints(
        modifier
            .swipeBackExcluded(enabled)
            .height(height)
            .selectableGroup()
            .alpha(if (enabled) 1f else 0.45f)
            .onGloballyPositioned { dragCoordinateSpace.value = it },
    ) {
        val density = LocalDensity.current
        val contentWidthPx = constraints.maxWidth.coerceAtLeast(items.size).toFloat()
        val tabWidthPx = contentWidthPx / items.size
        val indicatorWidthPx = (tabWidthPx - with(density) { 4.dp.toPx() }).coerceAtLeast(1f)
        val currentTabWidthPx by rememberUpdatedState(tabWidthPx)
        val trackPaddingPx = with(density) { 2.dp.toPx() }
        val animation = remember(scope, items.size, isLtr) {
            DampedDragAnimation(
                animationScope = scope,
                initialValue = selectedIndex.coerceAtLeast(0).toFloat(),
                valueRange = 0f..items.lastIndex.coerceAtLeast(1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 39f / 28f,
                dragCoordinateSpace = { dragCoordinateSpace.value },
                consumeGestures = true,
                horizontalDragOnly = true,
                onDragStarted = {},
                onDragStopped = {
                    val target = targetValue.roundToInt().coerceIn(0, currentItems.lastIndex)
                    if (currentEnabled) currentOnSelected(currentItems[target].first)
                    val restingIndex = if (currentEnabled) target else currentSelectedIndex
                    if (restingIndex >= 0) animateToValue(restingIndex.toFloat())
                },
                onDragCancelled = {
                    if (currentSelectedIndex >= 0) {
                        animateToValue(currentSelectedIndex.toFloat(), animatePress = false)
                    }
                },
                onDrag = { _, dragAmount ->
                    if (!currentEnabled) return@DampedDragAnimation
                    updateValue(
                        (targetValue + dragAmount.x / currentTabWidthPx * if (isLtr) 1f else -1f)
                            .coerceIn(0f, currentItems.lastIndex.toFloat()),
                    )
                },
                lensStyle = NativeControlLensStyle.SegmentedIndicator,
            )
        }
        androidx.compose.runtime.LaunchedEffect(selectedIndex, enabled, animation) {
            if (selectedIndex >= 0) animation.animateToValue(selectedIndex.toFloat(), animatePress = false)
        }
        val onUserSelected: (T) -> Unit = remember(animation) {
            { value ->
                if (currentEnabled) {
                    animation.press()
                    currentOnSelected(value)
                    animation.release()
                }
            }
        }
        val isLifted by remember(animation) { derivedStateOf { animation.pressProgress > 0.0001f } }
        val indicatorGlassModifier = remember(
            indicatorBackdrop,
            tabsBackdrop,
            animation,
            appearance,
            isLight,
            resolvedIndicatorColor,
        ) {
            if (!appearance.usesRefraction) Modifier else Modifier.drawPlainBackdrop(
                backdrop = indicatorBackdrop,
                shape = { Capsule() },
                effects = {
                    nativeControlLens(
                        style = NativeControlLensStyle.SegmentedIndicator,
                        liftProgress = animation.pressProgress,
                        isDark = !isLight,
                        liftedContent = tabsBackdrop,
                        restingColor = resolvedIndicatorColor,
                    )
                },
                layerBlock = {
                    val velocity = animation.velocity / 10f
                    scaleX = 1f / (1f - (velocity * .75f).coerceIn(-.18f, .18f))
                    scaleY = 1f - (velocity * .25f).coerceIn(-.14f, .14f)
                },
            )
        }

        // 1. 轨道实底
        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (appearance.usesRefraction && isLifted) {
                        Modifier.layerBackdrop(trackBackdrop, reuseContent = true)
                    } else {
                        Modifier
                    },
                )
                .clip(Capsule())
                .background(trackColor),
        )
        // 静止指示器：与标签平面共用同一实底胶囊，不采页面背板
        if (selectedIndex >= 0 && (!appearance.usesRefraction || !isLifted)) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        val visualIndex = if (isLtr) animation.value else items.lastIndex - animation.value
                        translationX = trackPaddingPx + visualIndex * tabWidthPx
                        translationY = trackPaddingPx
                        val velocity = animation.velocity / 10f
                        scaleX = 1f / (1f - (velocity * .75f).coerceIn(-.18f, .18f))
                        scaleY = 1f - (velocity * .25f).coerceIn(-.14f, .14f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                    }
                    .height(indicatorHeight)
                    .layout { measurable, constraints ->
                        val width = indicatorWidthPx.roundToInt()
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = width, maxWidth = width),
                        )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    }
                    .background(resolvedIndicatorColor, Capsule()),
            )
        }
        Row(
            Modifier
                .fillMaxSize()
                .clip(Capsule())
                .padding(vertical = 2.dp),
        ) {
            ThemedSegmentedTabContent(
                items = items,
                selectedIndex = selectedIndex,
                onSelected = onUserSelected,
                enabled = enabled,
            )
        }

        // 2. 抬起时才录制的原始标签平面（供指示器折射采样）
        if (appearance.usesRefraction && isLifted) {
            Row(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(height)
                    .clearAndSetSemantics { }
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .padding(vertical = 2.dp),
            ) {
                ThemedSegmentedTabContent(
                    items = items,
                    selectedIndex = selectedIndex,
                    onSelected = onUserSelected,
                    enabled = false,
                    interactive = false,
                )
            }
        }

        // 3. 唯一拖拽面：压在选中格上，抬起时采第 2 层并放大
        if (selectedIndex >= 0) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .graphicsLayer {
                        val visualIndex = if (isLtr) animation.value else items.lastIndex - animation.value
                        translationX = 2.dp.toPx() + visualIndex * tabWidthPx
                        translationY = 2.dp.toPx()
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center
                    }
                    .then(if (enabled) animation.modifier else Modifier)
                    .height(indicatorHeight)
                    .clearAndSetSemantics { }
                    .layout { measurable, constraints ->
                        val width = indicatorWidthPx.roundToInt()
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = width, maxWidth = width),
                        )
                        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .segmentedIndicatorLensGeometry(
                            horizontalProgress = {
                                if (appearance.usesRefraction) animation.pressProgress else 0f
                            },
                        )
                        .then(
                            if (appearance.usesRefraction && isLifted) indicatorGlassModifier else Modifier,
                        ),
                )
            }
        }
    }
}

@Composable
private fun <T> RowScope.ThemedSegmentedTabContent(
    items: List<Pair<T, String>>,
    selectedIndex: Int,
    onSelected: (T) -> Unit,
    enabled: Boolean,
    interactive: Boolean = true,
) {
    val colors = LocalGlassColors.current
    items.forEachIndexed { index, (key, label) ->
        val isSelected = index == selectedIndex
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(Capsule())
                .then(
                    if (interactive) {
                        Modifier.selectable(
                            selected = isSelected,
                            enabled = enabled,
                            interactionSource = null,
                            indication = null,
                            role = Role.Tab,
                            onClick = { if (enabled) onSelected(key) },
                        )
                    } else {
                        Modifier
                    },
                )
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = IosTypography.caption.copy(fontSize = 13.sp, lineHeight = 15.513672.sp),
                color = colors.content,
                fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

/**
 * 按压时放大透镜几何（移植自 Glasmio `nativeControlLensGeometry` 的 SegmentedIndicator 分支）。
 *
 * Glasmio 那个是 `internal`（在 glasmio-ui 模块），App 侧无法调用，故在此按同一组数值复刻：
 * 宽高各 `+24.dp / +16.dp` 按抬起进度线性放大，保持静止布局与输入边界不变。
 */
private fun Modifier.segmentedIndicatorLensGeometry(
    horizontalProgress: () -> Float,
): Modifier = layout { measurable, constraints ->
    val restingWidth = constraints.maxWidth
    val restingHeight = constraints.maxHeight
    val progress = horizontalProgress()
    val width = (restingWidth + 24.dp.toPx() * progress).roundToInt().coerceAtLeast(1)
    val height = (restingHeight + 16.dp.toPx() * progress).roundToInt().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(restingWidth, restingHeight) {
        placeable.place((restingWidth - width) / 2, (restingHeight - height) / 2)
    }
}
