package com.ianmusica.android.ui.components

import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onLayoutRectChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ianmusica.android.R
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle
import io.github.neoruaa.glasmio.glass.createAnimatedBlurComposeRenderEffect
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderCollapseDefaults
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedPage
import io.github.neoruaa.glasmio.scaffold.GlasmioPullToRefreshBox
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarExpanded
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderCollapseState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioToolbarDefaults

/** 顶栏玻璃工具条高度（不含状态栏）。 */
val IanToolbarHeight: Dp = GlasmioToolbarDefaults.Height

/** 大标题折叠断点。 */
val IanHeaderCollapseDefaults = GlasmioHeaderCollapseDefaults

/** 页面内容左右内边距（16dp）。 */
val IanPageHorizontalPadding: Dp = IosPageHorizontalPadding

/**
 * 页面内容顶内边距 = 状态栏 + 62dp 工具条 + 10dp。
 */
@Composable
fun ianPageContentPadding(
    bottomPadding: Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
): PaddingValues {
    val headerTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    return remember(headerTop, bottomPadding) {
        PaddingValues(
            start = IanPageHorizontalPadding,
            top = headerTop + IanToolbarHeight + 10.dp,
            end = IanPageHorizontalPadding,
            bottom = bottomPadding + 24.dp,
        )
    }
}

private val SpinnerHeadEasing = CubicBezierEasing(0.18f, 0.85f, 0.25f, 1.0f)
private val SpinnerTailEasing = CubicBezierEasing(0.65f, 0.0f, 0.35f, 1.0f)

/**
 * 灵动呼吸单弧圆形加载指示器（先快后慢非匀速加减速 + 30°–260° 呼吸伸缩，纯 Canvas 零重组绘制）。
 */
@Composable
fun IanProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = LocalGlassColors.current.content,
    size: Dp = 26.dp,
) {
    val transition = rememberInfiniteTransition(label = "IanDynamicSpinner")
    val baseRotation = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "SpinnerBaseRotation",
    )
    val arcCycle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "SpinnerArcCycle",
    )

    Canvas(modifier = modifier.size(size)) {
        val strokeWidth = (this.size.minDimension * 0.115f).coerceIn(1.8.dp.toPx(), 4.dp.toPx())
        val trackColor = color.copy(alpha = 0.14f)
        drawCircle(
            color = trackColor,
            radius = (this.size.minDimension - strokeWidth) / 2f,
            style = Stroke(width = strokeWidth),
        )
        val t = arcCycle.value.coerceIn(0f, 1f)
        val headAdvance = 360f * SpinnerHeadEasing.transform(t)
        val tailAdvance = 360f * SpinnerTailEasing.transform(t)
        val startAngle = baseRotation.value + tailAdvance - 90f
        val sweepAngle = (30f + (headAdvance - tailAdvance).coerceAtLeast(0f)).coerceIn(30f, 260f)
        drawArc(
            color = color,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
    }
}

/**
 * 详情页（歌单/专辑/歌手）标题滚入顶栏位置追踪器（移植自 MeiloX `MeiloXDetailTitlePosition`）。
 */
class IanDetailTitlePosition {
    var pageTop by mutableStateOf<Int?>(null)
        private set
    var titleTop by mutableStateOf<Int?>(null)
        private set

    val pageModifier = Modifier.onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) {
        pageTop = it.positionInRoot.y
    }
    val titleModifier = Modifier.onLayoutRectChanged(throttleMillis = 0, debounceMillis = 0) {
        titleTop = it.positionInRoot.y
    }
}

@Composable
fun rememberIanDetailTitleProgress(
    position: IanDetailTitlePosition,
    titleItemPassed: () -> Boolean,
): State<Float> {
    val insets = WindowInsets.statusBars.union(WindowInsets.captionBar)
    val density = LocalDensity.current
    val currentTitleItemPassed = rememberUpdatedState(titleItemPassed)
    val reachedToolbar by remember(position, insets, density) {
        derivedStateOf {
            val pageTop = position.pageTop
            val titleTop = position.titleTop
            currentTitleItemPassed.value() ||
                (pageTop != null && titleTop != null &&
                    titleTop - pageTop <= insets.getTop(density) +
                    with(density) { GlasmioToolbarDefaults.Height.roundToPx() })
        }
    }
    return animateFloatAsState(
        targetValue = if (reachedToolbar) 1f else 0f,
        animationSpec = GlasmioHeaderCollapseDefaults.Spring,
        label = "DetailToolbarTitle",
    )
}

/**
 * 应用统一的「iOS 大标题可折叠列表页」—— 对照 MeiloX 的 `MeiloXPinnedListPage`。
 *
 * 自动提供：
 * - 固定 62dp 玻璃工具条（标题只在折叠态出现，支持自定义 [collapseProgressProvider] 用于详情页）；
 * - 顶栏下方实时渐进模糊带（[topBarBlurProgressProvider] 随滚动偏移连续渐入）；
 * - 自动向底部导航滚动驱动注册列表视口（[registerIanNavigationViewport]）；
 * - 可选 Glasmio 原生下拉刷新（[onRefresh] + [isRefreshing]）；
 * - 大标题 56dp 断点弹簧折叠（alpha/scale/6dp 模糊 + 上移 10dp）。
 */
@Composable
fun IanPinnedListPage(
    title: String,
    bottomPadding: Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    horizontalContentPadding: Dp = IosPageHorizontalPadding,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    listState: LazyListState = rememberLazyListState(),
    showsLargeTitle: Boolean = true,
    largeTitleHorizontalPadding: Dp = 4.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    onNavigateBack: (() -> Unit)? = null,
    navigateBackContentDescription: String = stringResource(R.string.action_back),
    actionsStyle: GlasmioToolbarActionStyle = GlasmioToolbarActionStyle.Merged,
    actionsSeparationProgress: Float? = null,
    actions: @Composable RowScope.() -> Unit = {},
    collapseProgressProvider: (() -> Float)? = null,
    backgroundColor: Color? = null,
    backgroundBrush: Brush? = null,
    background: (@Composable BoxScope.() -> Unit)? = null,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    registerBottomBarViewport: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    if (registerBottomBarViewport) {
        registerIanNavigationViewport(listState)
    }
    val isTopTabsRoot = LocalGlasmioNavigationLayout.current == GlasmioNavigationLayout.TopTabs &&
        onNavigateBack == null
    val sidebarExpanded = LocalGlasmioSidebarExpanded.current
    val effectiveShowsLargeTitle = showsLargeTitle && (!isTopTabsRoot || sidebarExpanded)
    val collapseState = rememberGlasmioHeaderCollapseState(listState)
    val scrollEdgeState = rememberGlasmioHeaderScrollEdgeState(listState)
    val resolvedCollapseProvider = collapseProgressProvider ?: remember(effectiveShowsLargeTitle, collapseState) {
        if (effectiveShowsLargeTitle) ({ collapseState.value }) else ({ 1f })
    }
    val edgeProvider = remember(scrollEdgeState) { { scrollEdgeState.value } }

    GlasmioPinnedPage(
        title = if (isTopTabsRoot && !sidebarExpanded) "" else title,
        scrollBarState = listState,
        subtitle = subtitle,
        bottomPadding = bottomPadding,
        modifier = modifier,
        onNavigateBack = onNavigateBack,
        navigateBackContentDescription = navigateBackContentDescription,
        actions = actions,
        actionsStyle = actionsStyle,
        actionsSeparationProgress = actionsSeparationProgress,
        collapseProgressProvider = resolvedCollapseProvider,
        topBarBlurProgressProvider = edgeProvider,
        backgroundColor = backgroundColor,
        backgroundBrush = backgroundBrush,
        background = background,
        bottomPaddingValues = null,
        reverseScrolling = false,
    ) { contentPadding ->
        val listPadding = remember(contentPadding, horizontalContentPadding) {
            object : PaddingValues by contentPadding {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) = horizontalContentPadding
                override fun calculateRightPadding(layoutDirection: LayoutDirection) = horizontalContentPadding
            }
        }
        val listContent: @Composable (Boolean) -> Unit = { parentProvidesEdgeToEdge ->
            key(listState) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (parentProvidesEdgeToEdge) Modifier
                            else Modifier.glasmioHorizontalEdgeToEdge(),
                        ),
                    contentPadding = glasmioHorizontalContentPadding(listPadding),
                    verticalArrangement = verticalArrangement,
                ) {
                    if (effectiveShowsLargeTitle) {
                        item(key = "ian-large-title:$title") {
                            IanLargeTitle(
                                title = title,
                                subtitle = subtitle,
                                collapse = collapseState,
                                horizontalPadding = largeTitleHorizontalPadding,
                            )
                        }
                    }
                    content()
                }
            }
        }
        if (onRefresh != null) {
            GlasmioPullToRefreshBox(
                modifier = Modifier
                    .fillMaxSize()
                    .glasmioHorizontalEdgeToEdge(),
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                indicatorPadding = glasmioHorizontalContentPadding(
                    PaddingValues(top = contentPadding.calculateTopPadding()),
                ),
            ) {
                listContent(true)
            }
        } else {
            listContent(false)
        }
    }
}

/** 兼容旧签名：`IanPinnedPage` 等价于 [IanPinnedListPage]。 */
@Composable
fun IanPinnedPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    bottomPadding: Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    horizontalContentPadding: Dp = IosPageHorizontalPadding,
    listState: LazyListState = rememberLazyListState(),
    showsLargeTitle: Boolean = true,
    largeTitleHorizontalPadding: Dp = 4.dp,
    onNavigateBack: (() -> Unit)? = null,
    navigateBackContentDescription: String = stringResource(R.string.action_back),
    actionsStyle: GlasmioToolbarActionStyle = GlasmioToolbarActionStyle.Merged,
    actionsSeparationProgress: Float? = null,
    actions: @Composable RowScope.() -> Unit = {},
    collapseProgressProvider: (() -> Float)? = null,
    backgroundColor: Color? = null,
    backgroundBrush: Brush? = null,
    background: (@Composable BoxScope.() -> Unit)? = null,
    isRefreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    registerBottomBarViewport: Boolean = true,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    content: LazyListScope.() -> Unit,
) = IanPinnedListPage(
    title = title,
    modifier = modifier,
    subtitle = subtitle,
    bottomPadding = bottomPadding,
    horizontalContentPadding = horizontalContentPadding,
    listState = listState,
    showsLargeTitle = showsLargeTitle,
    largeTitleHorizontalPadding = largeTitleHorizontalPadding,
    onNavigateBack = onNavigateBack,
    navigateBackContentDescription = navigateBackContentDescription,
    actionsStyle = actionsStyle,
    actionsSeparationProgress = actionsSeparationProgress,
    actions = actions,
    collapseProgressProvider = collapseProgressProvider,
    backgroundColor = backgroundColor,
    backgroundBrush = backgroundBrush,
    background = background,
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    registerBottomBarViewport = registerBottomBarViewport,
    verticalArrangement = verticalArrangement,
    content = content,
)

/**
 * 可折叠大标题（对照 Glasmio / MeiloX `meiloxLargeTitleMotion`）。
 */
@Composable
fun IanLargeTitle(
    title: String,
    subtitle: String? = null,
    collapse: State<Float>,
    horizontalPadding: Dp = 4.dp,
) {
    val colors = LocalGlassColors.current
    val density = LocalDensity.current
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val progress = collapse.value.coerceIn(0f, 1f)
                alpha = 1f - progress
                val scale = 1f - 0.04f * progress
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val blurPx = with(density) { 6.dp.toPx() } * progress
                    clip = blurPx >= 0.5f
                    renderEffect = if (blurPx >= 0.5f) {
                        createAnimatedBlurComposeRenderEffect(
                            blurPx,
                            Shader.TileMode.CLAMP,
                            size,
                        )
                    } else null
                }
            }
            .offset(y = (-10).dp)
            .padding(horizontal = horizontalPadding, vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = IosTypography.largeTitle,
            fontWeight = FontWeight.Bold,
            color = colors.content,
        )
        subtitle?.let {
            Text(
                text = it,
                style = IosTypography.subheadline,
                color = colors.secondaryContent,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/**
 * 设置页分节标题 —— 对照 MeiloX 的 `SettingsSectionTitle`。
 */
@Composable
fun IanSettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = IosTypography.subheadline,
        color = LocalGlassColors.current.secondaryContent,
        modifier = Modifier.padding(top = 12.dp, start = 16.dp),
    )
}
