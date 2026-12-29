package com.ianmusica.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.ianmusica.android.R
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionHost
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 跨主 Tab 切换时共享上一页顶栏次级图标数量（如 资料库 2 ↔ 发现 1 ↔ 首页 2），
 * 使右上角次级胶囊在「多 ↔ 少」变化时自动呈现水滴吐出与缩回动画。
 */
val LocalPreviousTopBarSlotCount = compositionLocalOf<Int?> { null }

/**
 * 顶栏右侧菜单的目标对齐边界（与顶栏右缘 16dp 对齐），修正次级胶囊位于头像球左侧时菜单整体偏左的问题。
 */
val LocalTopBarRightMenuTargetBounds = compositionLocalOf<Rect?> { null }

/**
 * 顶栏菜单开关状态追踪器：
 * 只要次级融合胶囊内有任意 [GlasmioMenu] 处于打开或正在收回动画过程中，
 * 立即互斥锁定滚动缩球（保持次级胶囊绝对静止展开），彻底杜绝收回过程中锚点移动、闪跳或消失 bug。
 */
@Stable
class TopBarMenuOpenTracker {
    private var openSessions by mutableIntStateOf(0)
    val hasActiveMenu: Boolean get() = openSessions > 0

    fun acquireSession() {
        openSessions += 1
    }

    fun releaseSession() {
        openSessions = (openSessions - 1).coerceAtLeast(0)
    }
}

val LocalTopBarMenuTracker = compositionLocalOf<TopBarMenuOpenTracker?> { null }

/**
 * 统一的主 Tab 顶栏滚动折叠状态机（首页 / 发现 / 资料库共享一致交互逻辑）：
 * - 距顶 28px 以内：始终展开；
 * - 向下滑动超过阈值（index > 0 或 offset > 48px 且位移 > 16px）：水滴缩回进右侧头像球；
 * - 向上明显回滑（位移 > 28px）：水滴弹性吐出恢复功能胶囊（28px 滞回防指尖抬起微抖误展开）。
 */
@Composable
fun rememberTopBarActionsCollapsedState(
    listState: LazyListState,
    disabled: Boolean = false,
): androidx.compose.runtime.State<Boolean> {
    val collapsed = remember(listState) { mutableStateOf(false) }
    LaunchedEffect(listState, disabled) {
        if (disabled) {
            collapsed.value = false
            return@LaunchedEffect
        }
        var lastIndex = listState.firstVisibleItemIndex
        var lastOffset = listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) ->
                val nearTop = index == 0 && offset < 28
                if (nearTop) {
                    collapsed.value = false
                } else {
                    val movedDown = index > lastIndex || (index == lastIndex && offset - lastOffset > 16)
                    val movedUp = index < lastIndex || (index == lastIndex && lastOffset - offset > 28)
                    if (movedDown && (index > 0 || offset > 48)) {
                        collapsed.value = true
                    } else if (movedUp) {
                        collapsed.value = false
                    }
                }
                lastIndex = index
                lastOffset = offset
            }
    }
    return collapsed
}

@Composable
fun rememberTopBarActionsCollapsed(
    listState: LazyListState,
    disabled: Boolean = false,
): Boolean = rememberTopBarActionsCollapsedState(listState, disabled).value

/**
 * 主 Tab 原生液态玻璃顶栏操作簇（与 `PlaylistDetailTemplate` 歌单详情顶栏 100% 同构 + 保留下滑缩进头像球 Q 弹动效）：
 *
 * 1. **100% 原生 `GlasmioToolbarActionHost(Merged)` 次级胶囊**：内部直接放置标准 [GlasmioIconButton] 与 [GlasmioMenu]，
 *    每个菜单持有独立 `GlasmioMenuAnchorState` 并原生绑定该次级 `ToolbarActionGroup`——展开时由整个次级融合胶囊自然变形成菜单，
 *    收回时 100% 走 Glasmio 原生 `restoreMenuSource()` 精准回落原位，**彻底消除菜单收回闪跳、错位与多菜单锚点冲突**；
 * 2. **菜单与滚动收折严格互斥**：通过 [LocalTopBarMenuTracker] 追踪菜单展开至收回全周期，期间自动锁定展开态不缩球；
 * 3. **保留最右独立头像浮球 + 向下滚动 Q 弹缩球**：静止时与次级胶囊保持 `8.dp`（[SpringPresets.LiquidContactRestingGap]）清爽净距，
 *    下滑时次级胶囊平滑缩入头像球背后并伴随头像球守恒体积微压回弹，上滑弹性吐出恢复；
 * 4. **120fps 零重组**：外层宽度恒定防 `GlasmioTopBar` 重测，所有弹簧值只在 `Layout` 与 `graphicsLayer` 期读取。
 */
@Composable
fun LiquidDropletTopBarCluster(
    collapsed: Boolean,
    avatarUrl: String?,
    onAvatarClick: () -> Unit,
    secondarySlotCount: Int,
    modifier: Modifier = Modifier,
    orbSize: Dp = 44.dp,
    secondaryContent: @Composable RowScope.() -> Unit,
) {
    val state = remember { mutableStateOf(collapsed) }
    state.value = collapsed
    LiquidDropletTopBarCluster(
        collapsedState = state,
        avatarUrl = avatarUrl,
        onAvatarClick = onAvatarClick,
        secondarySlotCount = secondarySlotCount,
        modifier = modifier,
        orbSize = orbSize,
        secondaryContent = secondaryContent,
    )
}

@Composable
fun LiquidDropletTopBarCluster(
    collapsedState: androidx.compose.runtime.State<Boolean>,
    avatarUrl: String?,
    onAvatarClick: () -> Unit,
    secondarySlotCount: Int,
    modifier: Modifier = Modifier,
    orbSize: Dp = 44.dp,
    secondaryContent: @Composable RowScope.() -> Unit,
) {
    val menuTracker = remember { TopBarMenuOpenTracker() }
    val effectiveCollapsed = collapsedState.value && !menuTracker.hasActiveMenu

    val previousTabSlots = LocalPreviousTopBarSlotCount.current
    val slotBounce = remember { Animatable(if (previousTabSlots != null && previousTabSlots != secondarySlotCount) 0f else 1f) }
    LaunchedEffect(secondarySlotCount) {
        if (slotBounce.value < 1f) {
            slotBounce.animateTo(1f, SpringPresets.liquidDroplet())
        }
    }
    var previousSlotCount by remember { mutableIntStateOf(secondarySlotCount) }
    val duangPulse = remember { Animatable(1f) }
    LaunchedEffect(secondarySlotCount) {
        if (secondarySlotCount != previousSlotCount) {
            previousSlotCount = secondarySlotCount
            duangPulse.snapTo(1.13f)
            duangPulse.animateTo(1f, SpringPresets.liquidDroplet())
        }
    }

    val rawProgressState = animateFloatAsState(
        targetValue = if (effectiveCollapsed) 1f else 0f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "TopBarDropletCollapse",
    )
    val secondaryVisibleState = remember(rawProgressState) {
        derivedStateOf { rawProgressState.value < 0.96f }
    }

    var clusterRightTargetBounds by remember { mutableStateOf<Rect?>(null) }

    val restingGap = SpringPresets.LiquidContactRestingGap
    // 固定外层最大宽（双原生 44dp 按钮 + 8dp 组内间距 + 8dp 静止净距 + 44dp 头像球），杜绝 GlasmioTopBar trailingWidth 抖动
    val fixedHostWidth = (orbSize * 2 + 8.dp) + restingGap + orbSize

    // 剥离外层 GlasmioTopBar 的共享组，让次级融合胶囊与右侧独立头像球各自拥有清晰独立的原生材质宿主
    CompositionLocalProvider(
        LocalIosToolbarActionGroup provides null,
        LocalTopBarRightMenuTargetBounds provides clusterRightTargetBounds,
        LocalTopBarMenuTracker provides menuTracker,
    ) {
        Box(
            modifier = modifier
                .width(fixedHostWidth)
                .height(orbSize)
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val b = coords.boundsInWindow()
                        if (!b.isEmpty) clusterRightTargetBounds = b
                    }
                },
        ) {
            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    // Slot 1：与歌单详情页完全同构的原生 GlasmioToolbarActionHost(Merged) 次级功能胶囊
                    Box(
                        modifier = Modifier
                            .zIndex(1f)
                            .graphicsLayer {
                                val raw = rawProgressState.value
                                val clamped = raw.coerceIn(0f, 1f)
                                val tabP = slotBounce.value
                                val duang = duangPulse.value
                                val tabScaleX = (0.86f + 0.14f * tabP).coerceIn(0.84f, 1.08f)
                                val tabScaleY = (1.06f - 0.06f * tabP).coerceIn(0.94f, 1.08f)
                                transformOrigin = TransformOrigin(1f, 0.5f)
                                val collapseScale = (1f - 0.52f * clamped).coerceIn(0.42f, 1.06f)
                                scaleX = collapseScale * tabScaleX * duang
                                scaleY = (1f - 0.36f * clamped).coerceIn(0.56f, 1.06f) * tabScaleY * duang
                                alpha = (1f - clamped * 1.35f).coerceIn(0f, 1f)
                            },
                    ) {
                        GlasmioToolbarActionHost(style = GlasmioToolbarActionStyle.Merged) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                content = secondaryContent,
                            )
                        }
                    }

                    // Slot 2：右侧独立主锚点 44dp 原生头像浮球（绝不被次级菜单牵连，下滑收折带守恒体积微压弹性）
                    Box(
                        modifier = Modifier
                            .zIndex(2f)
                            .graphicsLayer {
                                val raw = rawProgressState.value
                                val clamped = raw.coerceIn(0f, 1f)
                                val bounce = raw - clamped
                                val absorbWave = sin(clamped * PI).toFloat()
                                scaleX = (1f + 0.08f * absorbWave - 0.45f * bounce).coerceIn(0.88f, 1.13f)
                                scaleY = (1f - 0.06f * absorbWave + 0.40f * bounce).coerceIn(0.89f, 1.11f)
                            },
                    ) {
                        TopBarAvatarButton(
                            avatarUrl = avatarUrl,
                            onClick = onAvatarClick,
                            size = orbSize,
                        )
                    }
                },
            ) { measurables, constraints ->
                val width = constraints.maxWidth.coerceAtLeast(1)
                val height = constraints.maxHeight.coerceAtLeast(1)
                val orbPx = orbSize.roundToPx().coerceAtMost(width)
                val gapPx = restingGap.roundToPx()

                // 次级胶囊按原生 GlasmioToolbarActionHost 自然尺寸测量（单钮 44dp / 双钮 96dp），绝不强行挤压变形
                val secondaryPlaceable = measurables[0].measure(
                    Constraints(minWidth = 0, maxWidth = width, minHeight = 0, maxHeight = height),
                )
                val avatarPlaceable = measurables[1].measure(Constraints.fixed(orbPx, height))

                val raw = rawProgressState.value
                val clamped = raw.coerceIn(0f, 1f)
                val bounce = raw - clamped // < 0 展开吐出过冲

                val avatarX = (width - orbPx).coerceAtLeast(0)
                val expandedSecX = (avatarX - gapPx - secondaryPlaceable.width).coerceAtLeast(0)
                // 收折终点：次级胶囊右缘对齐头像球右缘（完全隐没于头像球之后）
                val collapsedSecX = (width - secondaryPlaceable.width).coerceAtLeast(0)
                val expandOvershootPx = ((-bounce).coerceAtLeast(0f) * 12.dp.toPx()).roundToInt()
                val secX = (expandedSecX + (collapsedSecX - expandedSecX) * clamped - expandOvershootPx)
                    .roundToInt()
                    .coerceIn(0, width)
                val secY = ((height - secondaryPlaceable.height) / 2).coerceAtLeast(0)

                layout(width, height) {
                    if (secondaryVisibleState.value) {
                        secondaryPlaceable.place(secX, secY)
                    }
                    avatarPlaceable.place(avatarX, 0)
                }
            }
        }
    }
}

/**
 * 嵌入 [LiquidDropletTopBarCluster] 的原生「更多」菜单按钮（与 `PlaylistDetailTemplate` 同构）：
 * - 使用自身独立的 `rememberGlasmioMenuAnchorState()` 挂载在 [GlasmioIconButton] 上，自动绑定次级 `ToolbarActionGroup`；
 * - 打开时由整个次级融合胶囊原生变形、右缘对齐顶栏右缘 16dp，关闭时由 Glasmio 原生 `restoreMenuSource()` 丝滑精准收回；
 * - 通过 [LocalTopBarMenuTracker] 自动与滚动缩球互斥，收回动画完成（`onClosed`）后才解锁滚动折叠。
 */
@Composable
fun TopBarPillMoreMenuSlot(
    backdrop: Backdrop = LocalBlurBackdrop.current,
    onNavigateToSettings: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onClearCache: () -> Unit,
    onNavigateToAccount: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var fastDismissClose by remember { mutableStateOf(false) }
    val menuAnchor = rememberGlasmioMenuAnchorState()
    val rightTargetBounds = LocalTopBarRightMenuTargetBounds.current
    val tracker = LocalTopBarMenuTracker.current
    var sessionAcquired by remember { mutableStateOf(false) }

    DisposableEffect(tracker) {
        onDispose {
            if (sessionAcquired) {
                sessionAcquired = false
                tracker?.releaseSession()
            }
        }
    }

    fun setMenuExpanded(next: Boolean) {
        if (next) {
            fastDismissClose = false
            if (!sessionAcquired) {
                sessionAcquired = true
                tracker?.acquireSession()
            }
        }
        expanded = next
    }

    GlasmioMenu(
        expanded = expanded,
        onExpandedChange = ::setMenuExpanded,
        onClosed = {
            fastDismissClose = false
            if (sessionAcquired) {
                sessionAcquired = false
                tracker?.releaseSession()
            }
        },
        itemCount = if (onNavigateToAccount != null) 5 else 4,
        modifier = modifier,
        backdrop = backdrop,
        menuAnchorState = menuAnchor,
        externalAnchorBounds = rightTargetBounds,
        dismissFastOnClose = fastDismissClose,
        anchor = { onOpen ->
            GlasmioIconButton(
                onClick = onOpen,
                nativeNavigationFlex = true,
                modifier = Modifier.glasmioMenuAnchor(menuAnchor, onOpenMenu = onOpen),
            ) {
                SfIcon(
                    symbol = SfSymbol.Ellipsis,
                    contentDescription = stringResource(R.string.side_menu_more),
                )
            }
        },
    ) { menuBackdrop, close ->
        onNavigateToAccount?.let { openAccount ->
            GlasmioMenuItem(
                title = stringResource(R.string.account_profile_title),
                onClick = { fastDismissClose = true; close(); openAccount() },
                systemName = "person.crop.circle",
                backdrop = menuBackdrop,
            )
        }
        GlasmioMenuItem(
            title = stringResource(R.string.settings_title),
            onClick = { fastDismissClose = true; close(); onNavigateToSettings() },
            systemName = "gearshape",
            backdrop = menuBackdrop,
        )
        GlasmioMenuItem(
            title = stringResource(R.string.offline_merged_title),
            onClick = { fastDismissClose = true; close(); onNavigateToDownloads() },
            systemName = "arrow.down.circle",
            backdrop = menuBackdrop,
        )
        GlasmioMenuItem(
            title = stringResource(R.string.player_sleep_timer),
            onClick = { close(); onSleepTimerClick() },
            systemName = "moon.zzz",
            backdrop = menuBackdrop,
        )
        GlasmioMenuItem(
            title = stringResource(R.string.side_menu_clear_cache),
            onClick = { close(); onClearCache() },
            systemName = "trash",
            destructive = true,
            backdrop = menuBackdrop,
        )
    }
}

/**
 * 嵌入 [LiquidDropletTopBarCluster] 的原生顶栏图标按钮槽：直接委派原生 [GlasmioIconButton]，
 * 自动与相邻按钮融合成标准 `GlasmioToolbarActionHost` 液态玻璃胶囊。
 */
@Composable
fun TopBarPillIconSlot(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") width: Dp = 44.dp,
    height: Dp = 44.dp,
    content: @Composable () -> Unit,
) {
    GlasmioIconButton(
        onClick = onClick,
        size = height,
        nativeNavigationFlex = true,
        modifier = modifier,
    ) {
        content()
    }
}

/**
 * 通用 120fps 零重组「水滴吐出 / 缩回」显隐容器：
 * 用于任意控件从「多 ↔ 少」变化（如搜索栏清除球 `×`、顶栏动态操作按钮、编辑态切换等），
 * 动画进度仅在 `Layout` 与 `graphicsLayer` 阶段读取，点击与输入全程 0 次组合期重组。
 */
@Composable
fun LiquidDropletPresence(
    visible: Boolean,
    modifier: Modifier = Modifier,
    expandFromEnd: Boolean = true,
    content: @Composable () -> Unit,
) {
    val progressState = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "LiquidDropletPresence",
    )
    val shouldPlaceState = remember(progressState) {
        derivedStateOf { progressState.value > 0.02f }
    }

    Layout(
        modifier = modifier,
        content = {
            Box(
                modifier = Modifier.graphicsLayer {
                    val raw = progressState.value
                    val clamped = raw.coerceIn(0f, 1f)
                    val bounce = raw - clamped
                    val popWave = sin(clamped * PI).toFloat()
                    transformOrigin = if (expandFromEnd) TransformOrigin(1f, 0.5f) else TransformOrigin(0f, 0.5f)
                    scaleX = (0.36f + 0.64f * clamped + 0.13f * popWave + 0.32f * bounce).coerceIn(0.32f, 1.16f)
                    scaleY = (0.54f + 0.46f * clamped + 0.08f * popWave - 0.18f * bounce).coerceIn(0.48f, 1.12f)
                    alpha = (clamped * 1.4f).coerceIn(0f, 1f)
                },
            ) {
                content()
            }
        },
    ) { measurables, constraints ->
        val raw = progressState.value
        val clamped = raw.coerceIn(0f, 1f)
        val placeable = measurables[0].measure(constraints.copy(minWidth = 0))
        val targetWidth = (placeable.width * clamped).roundToInt().coerceIn(0, placeable.width)
        val targetHeight = placeable.height
        layout(targetWidth, targetHeight) {
            if (shouldPlaceState.value) {
                val x = if (expandFromEnd) targetWidth - placeable.width else 0
                placeable.place(x, 0)
            }
        }
    }
}

@Composable
fun TopBarAvatarButton(
    avatarUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    GlasmioIconButton(
        onClick = onClick,
        size = size,
        nativeNavigationFlex = true,
        modifier = modifier,
    ) {
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = stringResource(R.string.account_profile_title),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size - 8.dp)
                    .clip(CircleShape),
            )
        } else {
            SfIcon(
                systemName = "person.crop.circle",
                contentDescription = stringResource(R.string.account_profile_title),
                size = 20.dp,
            )
        }
    }
}

/**
 * 顶栏「更多」液态玻璃菜单按钮（Glasmio 原生 `GlasmioIconButton` + `GlasmioMenu`）。
 */
@Composable
fun TopBarMoreButton(
    backdrop: Backdrop = LocalBlurBackdrop.current,
    onNavigateToSettings: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier,
    avatarUrl: String? = null,
    onNavigateToAccount: (() -> Unit)? = null,
    size: Dp = 44.dp,
) {
    var expanded by remember { mutableStateOf(false) }
    var fastDismissClose by remember { mutableStateOf(false) }

    GlasmioMenu(
        expanded = expanded,
        onExpandedChange = { next ->
            if (next) fastDismissClose = false
            expanded = next
        },
        onClosed = { fastDismissClose = false },
        itemCount = if (onNavigateToAccount != null) 5 else 4,
        modifier = modifier,
        backdrop = backdrop,
        dismissFastOnClose = fastDismissClose,
        anchor = { onOpen ->
            GlasmioIconButton(
                onClick = onOpen,
                size = size,
                nativeNavigationFlex = true,
            ) {
                if (!avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = stringResource(R.string.side_menu_more),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(size - 8.dp)
                            .clip(CircleShape),
                    )
                } else {
                    SfIcon(
                        symbol = SfSymbol.Ellipsis,
                        contentDescription = stringResource(R.string.side_menu_more),
                    )
                }
            }
        },
    ) { menuBackdrop, close ->
        onNavigateToAccount?.let { openAccount ->
            GlasmioMenuItem(
                title = stringResource(R.string.account_profile_title),
                onClick = { fastDismissClose = true; close(); openAccount() },
                systemName = "person.crop.circle",
                backdrop = menuBackdrop,
            )
        }
        GlasmioMenuItem(
            title = stringResource(R.string.settings_title),
            onClick = { fastDismissClose = true; close(); onNavigateToSettings() },
            systemName = "gearshape",
            backdrop = menuBackdrop,
        )
        GlasmioMenuItem(
            title = stringResource(R.string.offline_merged_title),
            onClick = { fastDismissClose = true; close(); onNavigateToDownloads() },
            systemName = "arrow.down.circle",
            backdrop = menuBackdrop,
        )
        GlasmioMenuItem(
            title = stringResource(R.string.player_sleep_timer),
            onClick = { close(); onSleepTimerClick() },
            systemName = "moon.zzz",
            backdrop = menuBackdrop,
        )
        GlasmioMenuItem(
            title = stringResource(R.string.side_menu_clear_cache),
            onClick = { close(); onClearCache() },
            systemName = "trash",
            destructive = true,
            backdrop = menuBackdrop,
        )
    }
}
