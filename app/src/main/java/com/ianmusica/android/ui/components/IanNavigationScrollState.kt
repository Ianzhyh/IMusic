package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.ui.NavigationBarSurfaceHeight as GlasmioNavigationBarSurfaceHeight
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor

// ── MeiloX / iOS 27 共享几何标尺 ──────────────────────────────────────────────

val IanNavigationBarSurfaceHeight: Dp = GlasmioNavigationBarSurfaceHeight
val IanNavigationBarBottomMargin: Dp = 10.dp
val IanNavigationBarHeight: Dp = IanNavigationBarSurfaceHeight + IanNavigationBarBottomMargin * 2
val IanBottomBarHorizontalPadding: Dp = 20.dp
val IanMiniPlayerHeight: Dp = 44.dp
val IanMiniPlayerInlineHeight: Dp = CompactBottomControlSize
val IanMiniPlayerInlineHorizontalPadding: Dp = IanBottomBarHorizontalPadding +
    (IanNavigationBarSurfaceHeight + CompactBottomControlSize) / 2 + 14.dp
val IanMiniPlayerInlineVerticalTravel: Dp = IanNavigationBarSurfaceHeight / 2 +
    IanNavigationBarBottomMargin + IanMiniPlayerHeight - IanMiniPlayerInlineHeight / 2
val IanMiniPlayerArtworkCornerRadius: Dp = 5.dp
val IanHomeSectionSpacing: Dp = 24.dp
val IanHomeCardSpacing: Dp = 12.dp
val IanHomeRowHorizontalPadding: Dp = 16.dp
val IanHomeSongCoverSize: Dp = 48.dp
val IanHomeSongCoverCornerRadius: Dp = 6.dp
val IanHomeSongRowSpacing: Dp = 8.dp

/** 封面 0.5dp 发丝边框（对齐 MeiloX `homeArtworkBorder`）。 */
@Composable
fun Modifier.homeArtworkBorder(shape: Shape): Modifier = border(
    width = 0.5.dp,
    color = Color(0xFF8E8E93).copy(alpha = if (LocalGlassColors.current.isDark) 0.30f else 0.12f),
    shape = shape,
)

/** 歌曲列表 0.5dp 精致分割线色（对齐 MeiloX `songListDividerColor`）。 */
@Composable
fun songListDividerColor(): Color {
    val colors = LocalGlassColors.current
    return colors.content.copy(alpha = if (colors.isDark) 0.12f else 0.10f)
}

// ── 底部导航滚动收折驱动（移植自 MeiloX `MeiloXNavigationScrollState`）──────────

@Stable
interface BottomNavigationViewport {
    val rangePx: Float
    val distanceToStartPx: Float
    val atStart: Boolean
    val atEnd: Boolean
    val isScrolling: Boolean
}

@Stable
class IanNavigationViewportHost {
    var viewport by mutableStateOf<BottomNavigationViewport?>(null)
        internal set
}

val LocalIanNavigationViewportHost = staticCompositionLocalOf<IanNavigationViewportHost?> { null }

@Composable
fun registerIanNavigationViewport(listState: LazyListState) {
    val viewport = remember(listState) {
        object : BottomNavigationViewport {
            override val rangePx: Float
                get() {
                    val info = listState.layoutInfo
                    val totalItems = info.totalItemsCount
                    val visible = info.visibleItemsInfo
                    if (totalItems == 0 || visible.isEmpty()) return 0f
                    val avgItemSize = visible.sumOf { it.size }.toFloat() / visible.size
                    val estimatedContent = avgItemSize * totalItems +
                        info.beforeContentPadding + info.afterContentPadding
                    val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
                    return (estimatedContent - viewportHeight).coerceAtLeast(0f)
                }

            override val distanceToStartPx: Float
                get() = if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    Float.POSITIVE_INFINITY
                }

            override val atStart: Boolean get() = !listState.canScrollBackward
            override val atEnd: Boolean get() = !listState.canScrollForward
            override val isScrolling: Boolean get() = listState.isScrollInProgress
        }
    }
    RegisterViewportEffect(viewport)
}

@Composable
fun registerIanNavigationViewport(gridState: LazyGridState) {
    val viewport = remember(gridState) {
        object : BottomNavigationViewport {
            override val rangePx: Float
                get() {
                    val info = gridState.layoutInfo
                    val visible = info.visibleItemsInfo
                    if (info.totalItemsCount == 0 || visible.isEmpty()) return 0f
                    val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
                    return if (gridState.canScrollForward || gridState.canScrollBackward) {
                        maxOf(viewportHeight, 400f)
                    } else 0f
                }

            override val distanceToStartPx: Float
                get() = if (gridState.firstVisibleItemIndex == 0) {
                    gridState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    Float.POSITIVE_INFINITY
                }

            override val atStart: Boolean get() = !gridState.canScrollBackward
            override val atEnd: Boolean get() = !gridState.canScrollForward
            override val isScrolling: Boolean get() = gridState.isScrollInProgress
        }
    }
    RegisterViewportEffect(viewport)
}

@Composable
private fun RegisterViewportEffect(viewport: BottomNavigationViewport) {
    val host = LocalIanNavigationViewportHost.current
    DisposableEffect(host, viewport) {
        host?.viewport = viewport
        onDispose {
            if (host != null && host.viewport === viewport) {
                host.viewport = null
            }
        }
    }
}

/**
 * 单一稳定的底部导航滚动压缩驱动 —— 修复 `compactProgress` 实例切换导致 4 图标叠在一起的 bug。
 *
 * - 向下滚动超过 64dp 时平滑收折为紧凑态（左侧当前 Tab 球 + 中间内联迷你播放器 + 右侧搜索球）；
 * - 向上回滑超过 64dp 或回到顶部/触底回弹时自动展开回完整 Tab 胶囊；
 * - 随时点击左侧紧凑球立即调用 [expand] 展开导航栏切换 Tab。
 */
@Stable
class IanNavigationScrollState internal constructor(initialCompact: Boolean) {
    var compactTarget by mutableStateOf(initialCompact)
        private set

    private val compactAnim = Animatable(if (initialCompact) 1f else 0f)
    val compactProgress: State<Float> = compactAnim.asState()

    private val scrollHintAnim = Animatable(0f)
    val scrollHintProgress: State<Float> = scrollHintAnim.asState()

    internal suspend fun animateCompactTo(compact: Boolean) {
        compactAnim.animateTo(
            targetValue = if (compact) 1f else 0f,
            animationSpec = nativeNavigationSpring(response = .3f),
        )
    }

    internal suspend fun animateScrollHintTo(progressValue: Float, tracking: Boolean) {
        val interior = progressValue > 0f && progressValue < 1f
        scrollHintAnim.animateTo(
            targetValue = if (interior) progressValue else 0f,
            animationSpec = nativeNavigationSpring(
                response = if (!interior) .3f else if (tracking) .1f else .5f,
            ),
        )
    }

    internal var progress by mutableFloatStateOf(if (initialCompact) 1f else 0f)
        private set
    internal var isTracking by mutableStateOf(false)
        private set
    private var phase = Inactive
    private var initialProgress = progress
    private var userSession = false
    private var decelerating = false
    private var crossesStart = false
    private var reverseDistancePx = 0f
    private var enabled = true
    private var activeDistancePx = 64f
    private var minimumRangePx = 96f
    private var scrollableRangePx: () -> Float = { 0f }
    private var distanceToStartPx: () -> Float = { Float.POSITIVE_INFINITY }
    private var atStart: () -> Boolean = { true }
    private var atEnd: () -> Boolean = { true }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (!enabled || available.y == 0f) return Offset.Zero
            if (source == NestedScrollSource.UserInput && !isTracking) beginDrag()
            if (!accepts(source)) return Offset.Zero
            val startDistance = distanceToStartPx()
            crossesStart = available.y > 0f && startDistance.isFinite() && available.y > startDistance
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (!enabled || !accepts(source)) return Offset.Zero
            if ((crossesStart || available.y > 0f) && atStart() && compactTarget) {
                setEndpoint(compact = false)
                phase = Inactive
            } else if (phase == AwaitingActivation && progress != 0f && atEnd() && available.y < 0f) {
                setEndpoint(compact = false)
                phase = Inactive
            } else {
                advance(-consumed.y)
            }
            crossesStart = false
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (userSession) {
                isTracking = false
                decelerating = available.y != 0f
                if (!decelerating) finishGesture()
            }
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            finishGesture()
            return Velocity.Zero
        }
    }

    fun expand() {
        setEndpoint(compact = false)
        phase = Inactive
    }

    internal fun bind(
        enabled: Boolean,
        activeDistancePx: Float,
        viewportProvider: () -> BottomNavigationViewport?,
    ) {
        this.enabled = enabled && viewportProvider() != null
        this.activeDistancePx = activeDistancePx
        minimumRangePx = activeDistancePx * 1.5f
        scrollableRangePx = { viewportProvider()?.rangePx ?: 0f }
        distanceToStartPx = { viewportProvider()?.distanceToStartPx ?: Float.POSITIVE_INFINITY }
        atStart = { viewportProvider()?.atStart ?: true }
        atEnd = { viewportProvider()?.atEnd ?: true }
        if (!this.enabled) finishGesture()
    }

    internal fun updateEnabled(enabled: Boolean, hasViewport: Boolean) {
        this.enabled = enabled && hasViewport
        if (!this.enabled) finishGesture()
    }

    private fun accepts(source: NestedScrollSource): Boolean = userSession &&
        (source == NestedScrollSource.UserInput || decelerating)

    private fun beginDrag() {
        userSession = true
        isTracking = true
        decelerating = false
        phase = AwaitingActivation
        initialProgress = progress
        crossesStart = false
        reverseDistancePx = 0f
    }

    internal fun finishGesture() {
        if (!userSession) return
        userSession = false
        isTracking = false
        decelerating = false
        phase = Inactive
        crossesStart = false
        setEndpoint(floor(progress) == 1f)
    }

    private fun setEndpoint(compact: Boolean) {
        progress = if (compact) 1f else 0f
        compactTarget = compact
        reverseDistancePx = 0f
    }

    private fun advance(signedDelta: Float) {
        if (signedDelta == 0f) return
        if (phase == AwaitingActivation && signedDelta > 0f && atEnd() && progress != 0f) {
            setEndpoint(compact = false)
            phase = Inactive
            return
        }
        if (compactTarget) {
            reverseDistancePx = (reverseDistancePx - signedDelta).coerceAtLeast(0f)
            if (reverseDistancePx >= activeDistancePx) {
                setEndpoint(compact = false)
                phase = Inactive
            }
            return
        }
        if (phase == Inactive) return
        if (phase == AwaitingActivation) {
            val range = scrollableRangePx()
            if (signedDelta < 0f || !range.isFinite() || range < minimumRangePx) return
            phase = Active
            initialProgress = progress
        }
        if (atStart() && signedDelta < 0f && initialProgress != 0f) {
            setEndpoint(compact = false)
            phase = Inactive
        } else if (progress != 1f) {
            progress = (progress + signedDelta / activeDistancePx).coerceIn(.01f, 1f)
            if (progress == 1f) {
                compactTarget = true
                phase = Inactive
            }
        }
    }

    internal companion object {
        private const val Inactive = 0
        private const val AwaitingActivation = 1
        private const val Active = 2
        val Saver = Saver<IanNavigationScrollState, Boolean>(
            save = { it.compactTarget },
            restore = { IanNavigationScrollState(it) },
        )
    }
}

@Composable
fun rememberIanNavigationScrollState(
    viewportProvider: () -> BottomNavigationViewport?,
    enabled: Boolean = true,
): IanNavigationScrollState {
    val state = rememberSaveable(saver = IanNavigationScrollState.Saver) {
        IanNavigationScrollState(initialCompact = false)
    }
    val activeDistancePx = with(LocalDensity.current) { 64.dp.toPx() }
    SideEffect { state.bind(enabled, activeDistancePx, viewportProvider) }
    LaunchedEffect(state, viewportProvider, enabled) {
        snapshotFlow { viewportProvider() }.collectLatest { viewport ->
            state.updateEnabled(enabled, viewport != null)
            state.finishGesture()
            if (viewport != null) {
                snapshotFlow { viewport.isScrolling }.collect { scrolling ->
                    if (!scrolling) state.finishGesture()
                }
            }
        }
    }
    // 严格在协程中监听 compactTarget / progress / isTracking 并驱动 Animatable：
    // 彻底杜绝 MainScreen 根节点在手指每滑 1px 时全量重组！
    LaunchedEffect(state) {
        snapshotFlow { state.compactTarget }
            .distinctUntilChanged()
            .collectLatest { compact ->
                state.animateCompactTo(compact)
            }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.progress to state.isTracking }
            .distinctUntilChanged()
            .collectLatest { (progressValue, tracking) ->
                state.animateScrollHintTo(progressValue, tracking)
            }
    }
    return state
}

private fun nativeNavigationSpring(response: Float) = spring<Float>(
    dampingRatio = .8f,
    stiffness = ((2.0 * PI / response) * (2.0 * PI / response)).toFloat(),
    visibilityThreshold = .0001f,
)

// ── MiniPlayer 两阶段弹簧路径（移植自 MeiloX `MiniPlayerChromeMotion`）──────────

internal data class MiniPlayerChromeSpring(
    val dampingRatio: Float,
    val response: Float,
) {
    fun animationSpec(): SpringSpec<Float> = spring(
        dampingRatio = dampingRatio,
        stiffness = (2.0 * PI / response).let { (it * it).toFloat() },
    )
}

internal data class MiniPlayerChromeFrame(
    val horizontalProgress: Float,
    val verticalProgress: Float,
)

internal data class MiniPlayerChromeTransition(
    val intermediate: MiniPlayerChromeFrame,
    val intermediateSpring: MiniPlayerChromeSpring,
    val finalSpring: MiniPlayerChromeSpring,
    val finalDelayMillis: Long,
)

internal fun miniPlayerChromeTransition(
    compact: Boolean,
    currentModelFrame: MiniPlayerChromeFrame,
    centerTravel: Dp,
): MiniPlayerChromeTransition {
    val target = if (compact) 1f else 0f
    if (abs(target - currentModelFrame.verticalProgress) * abs(centerTravel.value) <= 15f) {
        val spring = MiniPlayerChromeSpring(dampingRatio = 1f, response = 0.3f)
        return MiniPlayerChromeTransition(MiniPlayerChromeFrame(target, target), spring, spring, 0)
    }
    return if (compact) {
        MiniPlayerChromeTransition(
            intermediate = MiniPlayerChromeFrame(target, currentModelFrame.verticalProgress),
            intermediateSpring = MiniPlayerChromeSpring(dampingRatio = 0.72f, response = 0.36f),
            finalSpring = MiniPlayerChromeSpring(dampingRatio = 0.76f, response = 0.42f),
            finalDelayMillis = 50,
        )
    } else {
        MiniPlayerChromeTransition(
            intermediate = MiniPlayerChromeFrame(currentModelFrame.horizontalProgress, target),
            intermediateSpring = MiniPlayerChromeSpring(dampingRatio = 0.72f, response = 0.30f),
            finalSpring = MiniPlayerChromeSpring(dampingRatio = 0.72f, response = 0.36f),
            finalDelayMillis = 50,
        )
    }
}

private class MiniPlayerChromeChannel(initialValue: Float) {
    val animation: Animatable<Float, AnimationVector1D> = Animatable(initialValue)
    private var carriedVelocity = 0f

    suspend fun animateTo(target: Float, spring: MiniPlayerChromeSpring) {
        animation.animateTo(target, spring.animationSpec(), initialVelocity = carriedVelocity) {
            carriedVelocity = velocity
        }
        carriedVelocity = 0f
    }

    suspend fun snapTo(target: Float) {
        carriedVelocity = 0f
        animation.snapTo(target)
    }
}

@Stable
class MiniPlayerChromeMotion(compact: Boolean) {
    private val initialProgress = if (compact) 1f else 0f
    private val horizontal = MiniPlayerChromeChannel(initialProgress)
    private val vertical = MiniPlayerChromeChannel(initialProgress)
    private val content = MiniPlayerChromeChannel(initialProgress)
    private var modelFrame = MiniPlayerChromeFrame(initialProgress, initialProgress)

    val horizontalProgress: State<Float> = horizontal.animation.asState()
    val verticalProgress: State<Float> = vertical.animation.asState()
    val contentProgress: State<Float> = content.animation.asState()

    suspend fun update(compact: Boolean, playerOpen: Boolean, centerTravel: Dp) {
        val target = if (compact) 1f else 0f
        if (playerOpen) {
            modelFrame = MiniPlayerChromeFrame(target, target)
            horizontal.snapTo(target)
            vertical.snapTo(target)
            content.snapTo(target)
            return
        }
        val transition = miniPlayerChromeTransition(compact, modelFrame, centerTravel)
        modelFrame = MiniPlayerChromeFrame(target, target)
        coroutineScope {
            launch { horizontal.animateTo(transition.intermediate.horizontalProgress, transition.intermediateSpring) }
            launch { vertical.animateTo(transition.intermediate.verticalProgress, transition.intermediateSpring) }
            launch { content.animateTo(target, transition.intermediateSpring) }
            if (transition.finalDelayMillis > 0) {
                delay(transition.finalDelayMillis)
                launch { horizontal.animateTo(target, transition.finalSpring) }
                launch { vertical.animateTo(target, transition.finalSpring) }
                launch { content.animateTo(target, transition.finalSpring) }
            }
        }
    }
}

@Composable
fun rememberMiniPlayerChromeMotion(
    compact: Boolean,
    playerOpen: Boolean,
    centerTravel: Dp = IanMiniPlayerInlineVerticalTravel,
): MiniPlayerChromeMotion {
    val motion = remember { MiniPlayerChromeMotion(compact) }
    LaunchedEffect(compact, playerOpen, centerTravel) {
        motion.update(compact, playerOpen, centerTravel)
    }
    return motion
}

/** 延迟在 snapshotFlow 监听压缩态，避免 `navigationScroll.compactTarget` 翻转时触发整棵 MainScreen 根重组。 */
@Composable
fun rememberMiniPlayerChromeMotion(
    compactProvider: () -> Boolean,
    playerOpen: Boolean,
    centerTravel: Dp = IanMiniPlayerInlineVerticalTravel,
): MiniPlayerChromeMotion {
    val motion = remember { MiniPlayerChromeMotion(compact = false) }
    val latestCompactProvider = androidx.compose.runtime.rememberUpdatedState(compactProvider)
    LaunchedEffect(motion, playerOpen, centerTravel) {
        snapshotFlow { latestCompactProvider.value() }
            .distinctUntilChanged()
            .collectLatest { compact ->
                motion.update(compact, playerOpen, centerTravel)
            }
    }
    return motion
}

data class MiniPlayerChromeHint(
    val progress: State<Float>,
    val pivotFromTop: () -> Dp,
)
