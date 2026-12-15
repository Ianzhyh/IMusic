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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarExpanded
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderCollapseState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioToolbarDefaults
import kotlin.math.roundToInt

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
 *
 * 全应用唯一的加载图标：图片加载态（[IanAsyncImage]）、列表加载态、按钮忙碌态一律用它，
 * **不要**再出现 Coil `AsyncImage` 的默认放射条 loading（那是因为没传 `loading` 回调）。
 */
/**
 * 计算描边圆弧在 [Canvas] 内的安全内缩（`inset`）与绘制直径（`diameter`），
 * 使 `drawArc` 与 `drawCircle` 严格同心且外缘（含抗锯齿柔边）绝不溢出画布产生矩形裁边。
 */
internal fun computeStrokeArcInset(
    canvasMinDimensionPx: Float,
    strokeWidthPx: Float,
    aaMarginPx: Float = 0.5f,
): Pair<Float, Float> {
    val safeCanvas = canvasMinDimensionPx.coerceAtLeast(0f)
    if (safeCanvas <= 0f) return 0f to 0f
    val safeStroke = strokeWidthPx.coerceIn(0f, safeCanvas)
    val maxMargin = ((safeCanvas - safeStroke) / 2f).coerceAtLeast(0f)
    val margin = aaMarginPx.coerceIn(0f, maxMargin)
    val inset = safeStroke / 2f + margin
    val diameter = (safeCanvas - inset * 2f).coerceAtLeast(0f)
    return inset to diameter
}

@Composable
fun IanProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = LocalGlassColors.current.content,
    size: Dp = 26.dp,
    /**
     * 外部驱动弧线长度（0f = 空，1f = 满圈），用于下拉刷新「拉多少画多少、拉到底正好满圈」；
     * null 时走默认的灵动呼吸自转（图片 / 列表 / 按钮加载态）。
     */
    sweepFraction: Float? = null,
) {
    // 仅在真正需要自转（sweepFraction == null）时才创建无限动画，
    // 避免下拉刷新静止态把 Choreographer 永久锁在 120Hz 空转。
    val baseRotationState: androidx.compose.runtime.State<Float>?
    val arcCycleState: androidx.compose.runtime.State<Float>?
    if (sweepFraction == null) {
        val transition = rememberInfiniteTransition(label = "IanDynamicSpinner")
        baseRotationState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "SpinnerBaseRotation",
        )
        arcCycleState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "SpinnerArcCycle",
        )
    } else {
        baseRotationState = null
        arcCycleState = null
    }

    Canvas(modifier = modifier.size(size)) {
        val strokeWidth = (this.size.minDimension * 0.115f).coerceIn(1.8.dp.toPx(), 4.dp.toPx())
        val (arcInset, arcDiameter) = computeStrokeArcInset(
            canvasMinDimensionPx = this.size.minDimension,
            strokeWidthPx = strokeWidth,
        )
        val arcTopLeft = Offset(arcInset, arcInset)
        val arcSize = Size(arcDiameter, arcDiameter)
        val trackColor = color.copy(alpha = 0.14f)
        drawCircle(
            color = trackColor,
            radius = arcDiameter / 2f,
            style = Stroke(width = strokeWidth),
        )
        val external = sweepFraction
        if (external != null) {
            // 下拉刷新：从 12 点方向起画，弧长 = 拉动进度，拉满即完整一圈
            val sweep = (360f * external.coerceIn(0f, 1f)).coerceAtLeast(0.01f)
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            return@Canvas
        }
        val t = (arcCycleState?.value ?: 0f).coerceIn(0f, 1f)
        val headAdvance = 360f * SpinnerHeadEasing.transform(t)
        val tailAdvance = 360f * SpinnerTailEasing.transform(t)
        val startAngle = (baseRotationState?.value ?: 0f) + tailAdvance - 90f
        val sweepAngle = (30f + (headAdvance - tailAdvance).coerceAtLeast(0f)).coerceIn(30f, 260f)
        drawArc(
            color = color,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
    }
}

/**
 * 图片加载专用占位：统一使用 [IanProgressIndicator] 圆形弧线，
 * 取代 Coil `AsyncImage` 的默认放射条 loading。
 *
 * 挂在 `AsyncImage` / `SubcomposeAsyncImage` 的 `loading` 槽里，尺寸随图片容器自适应：
 * 小封面（44dp 行缩略图）自动收敛成细弧，大封面/写真用标准尺寸。
 */
@Composable
fun IanImageLoadingPlaceholder(
    modifier: Modifier = Modifier,
    color: Color = LocalGlassColors.current.secondaryContent,
    size: Dp = 26.dp,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        IanProgressIndicator(color = color, size = size)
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
 * 下拉刷新指示器露出高度（拉动到该距离触发刷新）。
 */
private val IanRefreshReveal = 56.dp

/** 下拉刷新圆形指示器尺寸，与全应用 [IanProgressIndicator] 加载弧线同尺寸。 */
private val IanRefreshRingSize = 26.dp

/**
 * 本仓统一的下拉刷新容器：手势与位移沿用 Material3 `pullToRefresh`，
 * 指示器是全应用唯一的 [IanProgressIndicator] 弧线（不再用 Glasmio 的 8 辐条 `progress.indicator`）。
 *
 * 进度表现与原生一致：**拉得越多弧线越长，拉到底（阈值）正好是完整一圈**，松手后转圈。
 * 弧线角度由 [IanProgressIndicator] 的 `sweepFraction` 参数驱动（0f = 空，1f = 满圈）。
 *
 * 性能：位移/透明度仍在 `graphicsLayer` 里读 `distanceFraction`（零重组）；
 * 只有弧线角度需要组合期读一次，用 `derivedStateOf` 收窄到 0..1 的整百分比档位，
 * 避免每帧整页重组。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IanPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberPullToRefreshState()
    val revealPx = with(LocalDensity.current) { IanRefreshReveal.roundToPx() }
    // 下拉阶段弧线随拉动距离增长（拉到底 = 1f 满圈）；进入刷新后交给 IanProgressIndicator 自己转圈。
    // 用 derivedStateOf 把连续值量化到 1/72 圈一档，既保证肉眼可见的进度过程，又不每帧重组。
    val pullSweep by remember(state) {
        derivedStateOf { (state.distanceFraction.coerceIn(0f, 1f) * 72f).roundToInt() / 72f }
    }
    Box(
        modifier
            .clipToBounds()
            .pullToRefresh(
                isRefreshing = isRefreshing,
                state = state,
                enabled = !isRefreshing,
                threshold = IanRefreshReveal,
                onRefresh = onRefresh,
            ),
    ) {
        Box(
            Modifier.graphicsLayer {
                translationY = state.distanceFraction.coerceAtLeast(0f) * revealPx
            },
            content = content,
        )
        Box(
            Modifier
                .matchParentSize()
                .padding(indicatorPadding)
                .clipToBounds(),
        ) {
            if (isRefreshing || pullSweep > 0.001f) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .size(IanRefreshRingSize + 4.dp)
                        .graphicsLayer {
                            val pulled = state.distanceFraction.coerceAtLeast(0f) * revealPx
                            // 刷新中恒定完整露出；下拉阶段随拉动距离渐显
                            val shown = if (isRefreshing) pulled.coerceAtLeast(size.height) else pulled
                            translationY = (shown - size.height) / 2f
                            alpha = (shown / size.height).coerceIn(0f, 1f)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    IanProgressIndicator(
                        color = LocalGlassColors.current.content,
                        size = IanRefreshRingSize,
                        // 刷新中：完整一圈自转；下拉中：弧线长度 = 拉动进度（拉到底 = 满圈）
                        sweepFraction = if (isRefreshing) null else pullSweep,
                    )
                }
            }
        }
    }
}

/**
 * 应用统一的「iOS 大标题可折叠列表页」—— 对照 MeiloX 的 `MeiloXPinnedListPage`。
 *
 * 自动提供：
 * - 固定 62dp 玻璃工具条（标题只在折叠态出现，支持自定义 [collapseProgressProvider] 用于详情页）；
 * - 顶栏下方实时渐进模糊带（[topBarBlurProgressProvider] 随滚动偏移连续渐入）；
 * - 自动向底部导航滚动驱动注册列表视口（[registerIanNavigationViewport]）；
 * - 可选下拉刷新（[onRefresh] + [isRefreshing]），指示器统一为 [IanProgressIndicator] 弧线；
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
    /**
     * 列表顶部内容内边距；null 时沿用 [GlasmioPinnedPage] 预留的「状态栏 + 62dp 工具条 + 10dp」。
     *
     * 没有顶栏按钮的页面（搜索页）用它把大标题拉回状态栏下方，避免顶部出现大片空白。
     */
    contentTopPadding: Dp? = null,
    /** 折叠后固定顶栏里显示的标题；null 时与大标题一致。顶部已被自定义胶囊占据时传空串。 */
    collapsedTitle: String? = null,
    /** 顶栏 Tab 根页默认不显示大标题（给 TabBar 让位）；需要强制显示时置 true。 */
    forceLargeTitle: Boolean = false,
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
    val effectiveShowsLargeTitle = forceLargeTitle ||
        (showsLargeTitle && (!isTopTabsRoot || sidebarExpanded))
    val collapseState = rememberGlasmioHeaderCollapseState(listState)
    val scrollEdgeState = rememberGlasmioHeaderScrollEdgeState(listState)
    val resolvedCollapseProvider = collapseProgressProvider ?: remember(effectiveShowsLargeTitle, collapseState) {
        if (effectiveShowsLargeTitle) ({ collapseState.value }) else ({ 1f })
    }
    val edgeProvider = remember(scrollEdgeState) { { scrollEdgeState.value } }
    val resolvedCollapsedTitle = collapsedTitle
        ?: if (isTopTabsRoot && !sidebarExpanded) "" else title

    GlasmioPinnedPage(
        title = resolvedCollapsedTitle,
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
        // contentTopPadding 只覆盖列表顶部；滚动条/下拉刷新仍沿用父级 header 高度。
        val listPadding = remember(contentPadding, horizontalContentPadding, contentTopPadding) {
            object : PaddingValues by contentPadding {
                override fun calculateLeftPadding(layoutDirection: LayoutDirection) = horizontalContentPadding
                override fun calculateRightPadding(layoutDirection: LayoutDirection) = horizontalContentPadding
                override fun calculateTopPadding() = contentTopPadding ?: contentPadding.calculateTopPadding()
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
            IanPullToRefreshBox(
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
