package com.ianmusica.android.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlin.math.abs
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 全应用唯一的层级导航转场规格（所有 Push / Pop / Tab 切换都必须引用这里，勿再手写）。
 *
 * 历史问题：曾存在三套互不相同的转场 —— `MainScreen` 内联手写一套、
 * [IosPushAnimatedContent] 一套、设置页平板双栏完全没有转场（硬切），
 * 参数（fade 时长、起始 alpha、视差比例）各不相同，切页时表现为"跳来跳去"。
 * 现统一为本规格：
 * - 位移一律 [SpringPresets.pageParallax]（ζ 0.80 / k 340）；
 * - 底层页视差恒为 `-28%`，且 Push / Pop 对称；
 * - 底层页 alpha 恒为 [ParallaxUnderAlpha]，Push / Pop 对称；
 * - 淡入淡出时长见 [PUSH_FADE_IN_MS] / [PUSH_FADE_OUT_MS] 等常量。
 */
object IanRouteTransitionDefaults {
    /** 底层页的视差位移比例（占自身宽度）。 */
    const val PARALLAX_FRACTION = 0.28f

    /** 底层页被压暗到的 alpha（Push 时淡出到此值，Pop 时从此值淡入）。 */
    const val ParallaxUnderAlpha = 0.82f

    /** 顶层页推入时的淡入时长。 */
    const val PUSH_FADE_IN_MS = 150

    /** 底层页被压暗时的淡出时长。 */
    const val PUSH_FADE_OUT_MS = 160

    /** 底层页复位时的淡入时长。 */
    const val POP_FADE_IN_MS = 160

    /** 顶层页退出时的淡出时长。 */
    const val POP_FADE_OUT_MS = 140

    /** 主 Tab 之间互切的交叉淡化时长（不位移，避免与 Push 混淆）。 */
    const val TAB_FADE_IN_MS = 150
    const val TAB_FADE_OUT_MS = 110

    /** 主 Tab 互切时新页的起始缩放（极轻微，仅用于"换页"暗示）。 */
    const val TAB_SCALE = 0.99f

    /** 搜索页进出的交叉淡化时长。 */
    const val SEARCH_FADE_IN_MS = 135
    const val SEARCH_FADE_OUT_MS = 100
}

/** 层级转场类型：决定用哪一套 [ContentTransform]。 */
enum class IanRouteTransitionKind {
    /** 新页从右侧推入，底层页左移 28% 并压暗。 */
    PUSH,

    /** 顶页向右滑出，底层页从 -28% 复位并恢复不透明度。 */
    POP,

    /** 主 Tab 之间互切：纯交叉淡化 + 极轻微缩放，无位移。 */
    TAB,

    /** 搜索页进出：纯交叉淡化。 */
    SEARCH,
}

/**
 * 按 [kind] 生成层级转场。所有导航容器（`MainScreen` 路由、`IosPushAnimatedContent`）
 * 都必须走这里，保证全应用切页手感一致。
 */
fun ianRouteTransform(kind: IanRouteTransitionKind): ContentTransform {
    val slideSpec = SpringPresets.pageParallax<IntOffset>()
    val underOffset: (Int) -> Int = { fullWidth ->
        (-fullWidth * IanRouteTransitionDefaults.PARALLAX_FRACTION).roundToInt()
    }
    return when (kind) {
        IanRouteTransitionKind.PUSH -> {
            (slideInHorizontally(animationSpec = slideSpec) { it } +
                fadeIn(tween(IanRouteTransitionDefaults.PUSH_FADE_IN_MS, easing = FastOutSlowInEasing)))
                .togetherWith(
                    slideOutHorizontally(animationSpec = slideSpec, targetOffsetX = underOffset) +
                        fadeOut(
                            tween(IanRouteTransitionDefaults.PUSH_FADE_OUT_MS, easing = FastOutSlowInEasing),
                            targetAlpha = IanRouteTransitionDefaults.ParallaxUnderAlpha,
                        ),
                ).apply { targetContentZIndex = 1f }
        }

        IanRouteTransitionKind.POP -> {
            (slideInHorizontally(animationSpec = slideSpec, initialOffsetX = underOffset) +
                fadeIn(
                    tween(IanRouteTransitionDefaults.POP_FADE_IN_MS, easing = FastOutSlowInEasing),
                    initialAlpha = IanRouteTransitionDefaults.ParallaxUnderAlpha,
                ))
                .togetherWith(
                    slideOutHorizontally(animationSpec = slideSpec) { it } +
                        fadeOut(tween(IanRouteTransitionDefaults.POP_FADE_OUT_MS, easing = FastOutSlowInEasing)),
                ).apply { targetContentZIndex = 0f }
        }

        IanRouteTransitionKind.TAB -> {
            (fadeIn(tween(IanRouteTransitionDefaults.TAB_FADE_IN_MS, easing = FastOutSlowInEasing)) +
                scaleIn(
                    initialScale = IanRouteTransitionDefaults.TAB_SCALE,
                    animationSpec = tween(IanRouteTransitionDefaults.TAB_FADE_IN_MS, easing = FastOutSlowInEasing),
                ))
                .togetherWith(fadeOut(tween(IanRouteTransitionDefaults.TAB_FADE_OUT_MS, easing = FastOutLinearInEasing)))
        }

        IanRouteTransitionKind.SEARCH -> {
            fadeIn(tween(IanRouteTransitionDefaults.SEARCH_FADE_IN_MS, easing = LinearOutSlowInEasing))
                .togetherWith(fadeOut(tween(IanRouteTransitionDefaults.SEARCH_FADE_OUT_MS, easing = FastOutLinearInEasing)))
        }
    }
}

/**
 * iOS 原生层级页面推入 / 返回转场容器：
 * - Push（前进）：新页从右侧 100% 滑入，旧页向左 28% 视差位移并轻柔压暗（alpha 0.82）；
 * - Pop（返回）：顶页向右 100% 滑出，底层旧页从左侧 -28% 视差复位并恢复不透明度；
 * - 通过 `targetContentZIndex` 确保 Push 时新页在上层、Pop 时退场页在上层，避免视觉穿插。
 *
 * 手感由 [ianRouteTransform] 统一提供，与 `MainScreen` 路由转场完全同源。
 */
@Composable
fun <T> IosPushAnimatedContent(
    targetState: T,
    isForward: (initial: T, target: T) -> Boolean,
    modifier: Modifier = Modifier,
    label: String = "IosPushAnimatedContent",
    /** 侧边栏等平级导航用交叉淡化，避免横向推入的“切页跳动”。 */
    fadeTransition: Boolean = false,
    content: @Composable (T) -> Unit,
) {
    val routeTransition = updateTransition(targetState = targetState, label = label)
    routeTransition.AnimatedContent(
        modifier = modifier,
        transitionSpec = {
            if (fadeTransition) {
                ianRouteTransform(IanRouteTransitionKind.TAB)
            } else {
                ianRouteTransform(
                    if (isForward(initialState, targetState)) {
                        IanRouteTransitionKind.PUSH
                    } else {
                        IanRouteTransitionKind.POP
                    },
                )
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
    val layoutDirection = LocalLayoutDirection.current
    val sidebarInsets = LocalGlasmioSidebarInsets.current
    val viewConfig = LocalViewConfiguration.current
    val edgePx = with(density) { edgeWidth.toPx() }
    val thresholdPx = with(density) { triggerThreshold.toPx() }
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentOnBack by rememberUpdatedState(onBack)

    this
        .pointerInput(enabled, edgePx, thresholdPx, sidebarInsets, layoutDirection) {
            val velocityTracker = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // 分栏侧边栏展开时，有效内容区左缘右移 sidebarLeftPx；从内容区左缘起手同样触发平滑返回
                val sidebarLeftPx = sidebarInsets.getLeft(this, layoutDirection).toFloat()
                if (down.position.x < sidebarLeftPx || down.position.x > sidebarLeftPx + edgePx) {
                    return@awaitEachGesture
                }
                velocityTracker.resetTracking()
                var locked = false
                var totalX = 0f
                var totalY = 0f
                var popped = false
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (locked) {
                                val velocityX = velocityTracker.calculateVelocity().x
                                val shouldPop = offsetX.value >= thresholdPx ||
                                    (offsetX.value > 24f && velocityX >= 750f)
                                if (shouldPop) {
                                    popped = true
                                    // 保持当前拖拽位置直接交由页面 Pop 动画继续向右滑出，绝不反向回弹 0f 造成闪跳
                                    currentOnBack()
                                }
                            }
                            break
                        }
                        val delta = change.positionChange()
                        totalX += delta.x
                        totalY += delta.y
                        if (!locked) {
                            val absX = abs(totalX)
                            val absY = abs(totalY)
                            if (absY > viewConfig.touchSlop && absY > absX) return@awaitEachGesture
                            if (totalX > viewConfig.touchSlop && absX > absY * 1.15f) {
                                locked = true
                            }
                        }
                        if (locked) {
                            change.consume()
                            velocityTracker.addPointerInputChange(change)
                            val next = (offsetX.value + delta.x).coerceAtLeast(0f)
                            scope.launch { offsetX.snapTo(next) }
                        }
                    }
                } finally {
                    if (!popped && (locked || offsetX.value > 0f)) {
                        scope.launch {
                            offsetX.animateTo(0f, SpringPresets.liquidDroplet())
                        }
                    }
                }
            }
        }
        .graphicsLayer {
            val dx = offsetX.value
            translationX = dx
            if (dx > 0.5f) {
                shadowElevation = 12.dp.toPx()
            }
        }
}
