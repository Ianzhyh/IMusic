package com.ianmusica.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionHost
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import io.github.neoruaa.glasmio.ui.GlasmioSearchToolbar
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/**
 * 与 Glasmio `GlasmioSearchTransition` 完全一致的临界阻尼弹簧（0.45s 响应，零过冲）：
 * 展开时从顶栏搜索按钮胶囊自然向左延展并分出右侧取消球，收起时沿同一路径缩回按钮原位。
 */
private val SearchMorphSpring = spring<Float>(
    dampingRatio = 1f,
    stiffness = 195f,
    visibilityThreshold = 0.001f,
)

/**
 * 顶栏搜索按钮与浮层搜索条之间的形变锚点：
 * - 通过 [Modifier.expandableSearchSource] 记录顶栏搜索图标在窗口中的精确位置与尺寸；
 * - 暴露 [isMorphingOrActive]，让调用方在整个展开/回缩动画完成前保持顶栏干净无重影。
 */
@Stable
class ExpandableSearchAnchorState {
    internal var sourceBoundsInWindow by mutableStateOf<Rect?>(null)
    internal var morphProgress by mutableFloatStateOf(0f)

    /** 展开态或收起回缩过程中为 true。 */
    val isMorphingOrActive: Boolean get() = morphProgress > 0.015f
}

@Composable
fun rememberExpandableSearchAnchor(): ExpandableSearchAnchorState =
    remember { ExpandableSearchAnchorState() }

fun Modifier.expandableSearchSource(anchor: ExpandableSearchAnchorState): Modifier =
    onGloballyPositioned { coords ->
        if (coords.isAttached) {
            anchor.sourceBoundsInWindow = coords.boundsInWindow()
        }
    }

/**
 * 通用 MeiloX / Glasmio 风格点开式顶栏搜索浮层（胶囊展开/缩回形变 + 零图层自采样风险 + 安全焦点管理）：
 *
 * 1. **胶囊原位展开与回缩**：复用 `GlasmioSearchToolbar(morphProgress = ...)` 与 `SearchMorphSpring`，
 *    从顶栏 `🔍` 按钮的精确位置（[anchor]）平滑拉伸成全宽搜索条并分离右侧 `✕` 取消球；关闭时反向缩回按钮原位；
 * 2. **永不注入 `LocalBlurBackdrop`**：本组件作为页面内容内部覆盖层绘制，默认使用与页面底色一致的
 *    `CanvasBackdrop`（非自采样），也可显式传入安全的 `CanvasBackdrop`，彻底杜绝真机 HWUI 循环自采样闪退；
 * 3. **安全延迟聚焦**：待展开进度超过 82% 后在 `runCatching` 中请求焦点并弹起键盘，关闭时第一时间收起键盘；
 * 4. **统一返回键处理**：搜索展开时按系统返回键优先收起搜索并清空关键字。
 */
@Composable
fun BoxScope.ExpandableTopSearchOverlay(
    visible: Boolean,
    query: TextFieldValue,
    onQueryChange: (TextFieldValue) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String,
    cancelLabel: String,
    onSearch: (String) -> Unit = {},
    autoFocus: Boolean = true,
    backdropColor: Color = LocalGlassColors.current.groupedBackground,
    safeBackdrop: Backdrop? = null,
    anchor: ExpandableSearchAnchorState? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val resolvedBackdrop = safeBackdrop ?: rememberCanvasBackdrop { drawRect(backdropColor) }

    val progressAnim = remember { Animatable(if (visible) 1f else 0f) }
    var originInWindow by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(visible) {
        if (visible) {
            // 首帧即通知锚点进入形变期，避免顶栏放大镜按钮在首帧闪现一帧后才隐去
            anchor?.morphProgress = maxOf(anchor?.morphProgress ?: 0f, 0.02f)
        } else {
            focusManager.clearFocus()
            keyboard?.hide()
        }
        progressAnim.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = SearchMorphSpring,
        )
        if (!visible) {
            anchor?.morphProgress = 0f
        }
    }

    LaunchedEffect(anchor, progressAnim) {
        if (anchor == null) return@LaunchedEffect
        snapshotFlow { progressAnim.value.coerceIn(0f, 1f) }.collect { p ->
            anchor.morphProgress = p
        }
    }

    val progress = progressAnim.value.coerceIn(0f, 1f)

    fun dismissCleanly() {
        focusManager.clearFocus()
        keyboard?.hide()
        onDismiss()
    }

    BackHandler(enabled = visible) {
        dismissCleanly()
    }

    LaunchedEffect(visible, autoFocus) {
        if (visible && autoFocus) {
            // 等胶囊基本展开到位再弹键盘，避免键盘动画抢占展开形变
            snapshotFlow { progressAnim.value }.first { it >= 0.82f }
            withFrameNanos { }
            runCatching {
                focusRequester.requestFocus()
                keyboard?.show()
            }
        }
    }

    // 未激活且已完全缩回按钮原位时退出渲染，仅保留轻量位置观测（若需要）
    if (!visible && progress <= 0.003f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) originInWindow = coords.positionInWindow()
                },
        )
        return
    }

    val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val sidebarInsets = LocalGlasmioSidebarInsets.current
    val layoutDirection = LocalLayoutDirection.current
    val cancelReveal = ((progress - 0.35f) / 0.45f).coerceIn(0f, 1f)

    Layout(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) originInWindow = coords.positionInWindow()
            },
        content = {
            CompositionLocalProvider(GlasmioLocalGlassBackdrop provides resolvedBackdrop) {
                GlasmioToolbarActionHost(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            outsets = LayerOutsets(48.dp, 48.dp, 48.dp, 48.dp)
                        },
                    style = GlasmioToolbarActionStyle.Separated,
                    separationProgress = cancelReveal,
                ) {
                    GlasmioSearchToolbar(
                        query = query,
                        onQueryChange = onQueryChange,
                        onSearch = { q ->
                            focusManager.clearFocus()
                            keyboard?.hide()
                            onSearch(q)
                        },
                        onCancel = ::dismissCleanly,
                        cancelLabel = cancelLabel,
                        placeholder = placeholder,
                        focusRequester = focusRequester,
                        autoFocus = false,
                        morphProgress = progress,
                        enabled = visible,
                        collapsedContent = {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(
                                    symbol = SfSymbol.Search,
                                    contentDescription = null,
                                    size = 20.dp,
                                    tint = colors.content,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val sidebarLeftPx = sidebarInsets.getLeft(this, layoutDirection).toFloat()
        val sidebarRightPx = sidebarInsets.getRight(this, layoutDirection).toFloat()
        val targetHorizontalPadding = IosPageHorizontalPadding.toPx()
        val targetLeft = sidebarLeftPx + targetHorizontalPadding
        val targetWidth = (constraints.maxWidth - sidebarLeftPx - sidebarRightPx - targetHorizontalPadding * 2f)
            .coerceAtLeast(1f)
        val targetHeight = 48.dp.toPx()
        val targetTop = statusBarTopPx + 7.dp.toPx()

        val sourceRect = anchor?.sourceBoundsInWindow
        val hostOrigin = originInWindow
        val localSource = if (sourceRect != null && hostOrigin != null) {
            sourceRect.translate(-hostOrigin)
        } else null

        val startWidth = (localSource?.width ?: targetHeight).coerceIn(44.dp.toPx(), targetWidth)
        val startHeight = (localSource?.height ?: targetHeight).coerceIn(44.dp.toPx(), targetHeight)
        val startLeft = localSource?.left ?: (constraints.maxWidth - targetHorizontalPadding - startWidth)
        val startTop = localSource?.top ?: targetTop

        val currentWidth = lerp(startWidth, targetWidth, progress)
            .roundToInt()
            .coerceIn(1, constraints.maxWidth.coerceAtLeast(1))
        val currentHeight = lerp(startHeight, targetHeight, progress)
            .roundToInt()
            .coerceIn(1, constraints.maxHeight.coerceAtLeast(1))
        val currentX = lerp(startLeft, targetLeft, progress).roundToInt()
        val currentY = lerp(startTop, targetTop, progress).roundToInt()

        val placeable = measurables.single().measure(Constraints.fixed(currentWidth, currentHeight))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(currentX, currentY)
        }
    }
}
