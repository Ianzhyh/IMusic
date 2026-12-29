package com.ianmusica.android.ui.listen

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.R
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.HomeDensity
import com.ianmusica.android.domain.HomeFeedCard
import com.ianmusica.android.domain.HomeLayout
import com.ianmusica.android.domain.HomeLayoutDefaults
import com.ianmusica.android.domain.HomeModuleConfig
import com.ianmusica.android.domain.HomeModuleId
import kotlin.math.ceil
import com.ianmusica.android.domain.HomePreset
import com.ianmusica.android.domain.PlaylistCard as DomainPlaylistCard
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.ToplistPreview
import com.ianmusica.android.network.QqCoverUrlUtils
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanSmallArtworkLoadingSize
import com.ianmusica.android.ui.components.AddToPlaylistDialog
import com.ianmusica.android.ui.components.DragReorderHandle
import com.ianmusica.android.ui.components.IanHomeCardSpacing
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanHomeSongCoverCornerRadius
import com.ianmusica.android.ui.components.IanHomeSongCoverSize
import com.ianmusica.android.ui.components.IanHomeSongRowSpacing
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanSettingsSectionTitle
import com.ianmusica.android.ui.components.LiquidDropletTopBarCluster
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.PortraitRecommendCard
import com.ianmusica.android.ui.components.SkeletonBox
import com.ianmusica.android.ui.components.SkeletonSquareCard
import com.ianmusica.android.ui.components.SongMoreMenuButton
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.TabletCompactEditMaxWidthDp
import com.ianmusica.android.ui.components.ToplistCard
import com.ianmusica.android.ui.components.TopBarPillIconSlot
import com.ianmusica.android.ui.components.TopBarPillMoreMenuSlot
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.blockParentScrollWhileDragging
import com.ianmusica.android.ui.components.dragReorderItem
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.liquidPressFeedback
import com.ianmusica.android.ui.components.rememberLazyColumnDragReorderState
import com.ianmusica.android.ui.components.rememberSettledContentWidthDp
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.rememberTopBarActionsCollapsedState
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shimmerEffect
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.ianmusica.android.ui.components.skeletonPlaceholderColor
import com.ianmusica.android.ui.components.songListDividerColor
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioGroupedTableFooter
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.glasmioGroupedListRowBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/** 首页卡片圆角，由用户在外观设置里调节（默认 12dp）。 */
val LocalHomeCardRadius = compositionLocalOf { 12.dp }

private val LocalListenRowHorizontalPadding = compositionLocalOf { IanHomeRowHorizontalPadding }
private val LocalHomeContentWidthDp = compositionLocalOf { 412.dp }

@Composable
fun ListenNowPage(
    uiState: HomeUiState,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (Song, Long) -> Unit,
    onCreatePlaylistAndAdd: (Song, String) -> Unit = { _, _ -> },
    customPlaylists: List<DomainPlaylistCard>,
    /**
     * 云端自建歌单（QQ 音乐里建的）。
     *
     * 旧实现没这个参数，从首页加歌时 `AddToPlaylistDialog` 收不到云端歌单、也拿不到
     * `onCloudPlaylistSelected`，于是 `isLoggedIn && onCloudPlaylistSelected != null` 恒为
     * false —— 表现为「在 QQ 音乐里建的歌单加不进去，只有 IMusic 本地歌单能加」。
     */
    cloudPlaylists: List<CloudPlaylist> = emptyList(),
    isLoggedIn: Boolean = false,
    onAddToCloudPlaylist: (CloudPlaylist, Song) -> Unit = { _, _ -> },
    onRetry: () -> Unit,
    layout: HomeLayout = HomeLayout(),
    editMode: Boolean = false,
    onCustomizeClick: () -> Unit = {},
    onDoneCustomize: () -> Unit = {},
    onMoveModuleUp: (HomeModuleId) -> Unit = {},
    onMoveModuleDown: (HomeModuleId) -> Unit = {},
    onMoveVisibleModule: (Int, Int) -> Unit = { _, _ -> },
    onToggleModuleVisible: (HomeModuleId) -> Unit = {},
    onUpdateModuleConfig: (HomeModuleConfig) -> Unit = {},
    onApplyPreset: (HomePreset) -> Unit = {},
    onResetLayout: () -> Unit = {},
    onSetDensity: (HomeDensity) -> Unit = {},
    onSetRadius: (Int) -> Unit = {},
    onSectionMoreClick: (HomeModuleId) -> Unit = {},
    onPlaylistClick: (String, String, String) -> Unit = { _, _, _ -> },
    onToplistClick: (Int, String, String) -> Unit = { _, _, _ -> },
    onPlayPlaylistNow: (PlaylistPreview) -> Unit = {},
    onPlayToplistNow: (ToplistPreview) -> Unit = {},
    onAlbumClick: (AlbumPreview) -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onSearchClick: () -> Unit = {},
    userAvatarUrl: String? = null,
    onNavigateToAccount: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onSleepTimerClick: () -> Unit = {},
    onClearCache: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onOpenDrawer: () -> Unit = {},
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    var showAddToPlaylistDialog by remember { mutableStateOf<Song?>(null) }
    var settingsModule by remember { mutableStateOf<HomeModuleConfig?>(null) }
    var showHiddenTray by remember { mutableStateOf(false) }

    val hasLocalOverlay = showAddToPlaylistDialog != null || settingsModule != null || showHiddenTray
    BackHandler(enabled = hasLocalOverlay || editMode) {
        when {
            settingsModule != null -> settingsModule = null
            showHiddenTray -> showHiddenTray = false
            showAddToPlaylistDialog != null -> showAddToPlaylistDialog = null
            editMode -> onDoneCustomize()
        }
    }

    val listenCurated = stringResource(R.string.listen_curated)
    val retryText = stringResource(R.string.action_retry)
    val colors = LocalGlassColors.current

    val sectionSpacing = when (layout.appearance.density) {
        HomeDensity.COMPACT -> 16.dp
        HomeDensity.STANDARD -> 24.dp
        HomeDensity.RELAXED -> 32.dp
    }
    val sourceOffsets = remember(layout.modules) { homeSourceOffsets(layout.modules) }
    val shimmerProgress = if (uiState is HomeUiState.Loading) rememberShimmerProgress() else null
    val pageListState = rememberLazyListState()
    val visibleModuleIds = remember(layout.modules) { layout.visibleModules.map { it.id.name } }
    val moduleKeyIndexMap = remember(visibleModuleIds) {
        visibleModuleIds.withIndex().associate { it.value to it.index }
    }
    val homeDragState = rememberLazyColumnDragReorderState(
        listState = pageListState,
        indexOfKey = { key -> moduleKeyIndexMap[key] },
        onMove = { from, to -> onMoveVisibleModule(from, to) },
    )
    val widthSizeClass = rememberWindowWidthSizeClass()
    val settledContentWidthDp = rememberSettledContentWidthDp()
    val horizontalPadding = maxOf(IanHomeRowHorizontalPadding, adaptiveHorizontalPaddingDp(widthSizeClass).dp)

    // 向下滚动主页时将顶栏右侧功能胶囊以 Q 弹水滴融合收折进右侧头像球，上滑或回顶弹性吐出恢复（State 延后至顶栏簇内读取，滚动零整页重组）
    val collapseTopActionsState = rememberTopBarActionsCollapsedState(pageListState, disabled = editMode)

    Box(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalHomeCardRadius provides layout.appearance.radiusDp.dp,
            LocalShimmerProgress provides shimmerProgress,
            LocalListenRowHorizontalPadding provides horizontalPadding,
            LocalHomeContentWidthDp provides settledContentWidthDp.dp,
        ) {
            IanPinnedListPage(
                title = listenCurated,
                listState = pageListState,
                bottomPadding = bottomPadding,
                horizontalContentPadding = 0.dp,
                largeTitleHorizontalPadding = horizontalPadding,
                verticalArrangement = Arrangement.spacedBy(if (editMode) 0.dp else sectionSpacing),
                backgroundColor = if (editMode || colors.isDark) colors.groupedBackground else Color.White,
                isRefreshing = isRefreshing && !editMode,
                onRefresh = if (editMode) null else onRefresh,
                actionsStyle = GlasmioToolbarActionStyle.Separated,
                modifier = if (editMode) Modifier.blockParentScrollWhileDragging(homeDragState) else Modifier,
                actions = {
                    AnimatedContent(
                        targetState = editMode,
                        contentAlignment = Alignment.CenterEnd,
                        transitionSpec = {
                            ((scaleIn(
                                animationSpec = SpringPresets.liquidDroplet(),
                                initialScale = 0.72f,
                                transformOrigin = TransformOrigin(1f, 0.5f),
                            ) + fadeIn(tween(130))).togetherWith(
                                scaleOut(
                                    animationSpec = SpringPresets.liquidDroplet(),
                                    targetScale = 0.72f,
                                    transformOrigin = TransformOrigin(1f, 0.5f),
                                ) + fadeOut(tween(80)),
                            )).using(SizeTransform(clip = false))
                        },
                        label = "HomeTopBarEditModeMorph",
                    ) { isEditing ->
                        if (isEditing) {
                            CompositionLocalProvider(LocalIosToolbarActionGroup provides null) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    GlasmioIconButton(
                                        onClick = onDoneCustomize,
                                        emphasis = GlassEmphasis.Prominent,
                                        nativeNavigationFlex = true,
                                    ) {
                                        SfIcon("checkmark", stringResource(R.string.home_done), size = 18.dp)
                                    }
                                    GlasmioIconButton(
                                        onClick = { showHiddenTray = true },
                                        nativeNavigationFlex = true,
                                    ) {
                                        SfIcon("slider.horizontal.3", stringResource(R.string.home_edit_appearance_desc), size = 18.dp)
                                    }
                                }
                            }
                        } else {
                            LiquidDropletTopBarCluster(
                                collapsedState = collapseTopActionsState,
                                avatarUrl = userAvatarUrl,
                                onAvatarClick = onNavigateToAccount,
                                secondarySlotCount = 2,
                            ) {
                                TopBarPillIconSlot(onClick = onCustomizeClick) {
                                    SfIcon("slider.horizontal.3", stringResource(R.string.home_customize), size = 18.dp)
                                }
                                TopBarPillMoreMenuSlot(
                                    onNavigateToAccount = onNavigateToAccount,
                                    onNavigateToSettings = onNavigateToSettings,
                                    onNavigateToDownloads = onNavigateToDownloads,
                                    onSleepTimerClick = onSleepTimerClick,
                                    onClearCache = onClearCache,
                                )
                            }
                        }
                    }
                },
            ) {
                when (uiState) {
                    is HomeUiState.Loading -> {
                        val skeletonCount = if (settledContentWidthDp >= 600) 5 else 4
                        val skeletonModules = layout.visibleModules.take(skeletonCount)
                        skeletonModules.forEachIndexed { idx, module ->
                            item(key = "shimmer_${module.id.name}", contentType = "shimmer_${module.id.name}") {
                                val resolvedTitle = if (module.id == HomeModuleId.BANNER && idx == 0 && module.customTitle == null) {
                                    homeGreetingText()
                                } else {
                                    module.customTitle ?: defaultTitleFor(module.id)
                                }
                                ModuleSkeleton(
                                    module = module,
                                    title = resolvedTitle,
                                    showChevron = hasMoreDestination(module.id),
                                )
                            }
                        }
                        if (skeletonModules.isEmpty()) {
                            item(key = "shimmer_fallback", contentType = "shimmer_fallback") {
                                ModuleSkeleton(
                                    module = HomeModuleConfig(HomeModuleId.RECOMMEND_PLAYLIST),
                                    title = stringResource(R.string.listen_section_recommend_playlist),
                                    showChevron = true,
                                )
                            }
                        }
                    }

                    is HomeUiState.Success -> {
                        val visible = layout.visibleModules
                        val hidden = layout.modules.filter { !it.visible }
                        if (!editMode && visible.isEmpty()) {
                            item(key = "all_hidden", contentType = "all_hidden") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 32.dp, vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.home_all_hidden),
                                        style = IosTypography.subheadline,
                                        color = colors.secondaryContent,
                                        textAlign = TextAlign.Center,
                                    )
                                    GlasmioButton(
                                        onClick = onCustomizeClick,
                                        emphasis = GlassEmphasis.Prominent,
                                    ) {
                                        Text(stringResource(R.string.home_customize))
                                    }
                                }
                            }
                        }
                        if (editMode && visible.isNotEmpty()) {
                            item(key = "home_edit_visible_header", contentType = "home_edit_header") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = TabletCompactEditMaxWidthDp.dp)
                                            .fillMaxWidth()
                                            .padding(
                                                start = horizontalPadding,
                                                end = horizontalPadding,
                                                bottom = 8.dp,
                                            ),
                                    ) {
                                        IanSettingsSectionTitle(stringResource(R.string.home_edit_section_visible))
                                    }
                                }
                            }
                        }
                        visible.forEachIndexed { index, module ->
                            item(key = module.id.name, contentType = if (editMode) "home_edit_row" else module.id.name) {
                                if (editMode) {
                                    val rowKey = module.id.name
                                    val isActive = homeDragState.isItemActive(rowKey)
                                    val prevIsActive = index > 0 && homeDragState.isItemActive(visible[index - 1].id.name)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .animateItem(
                                                placementSpec = if (isActive) null else SpringPresets.liquidSheet(),
                                            ),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        HomeModuleEditRow(
                                            module = module,
                                            defaultTitle = defaultTitleFor(module.id),
                                            itemKey = rowKey,
                                            dragState = homeDragState,
                                            isFirst = index == 0,
                                            isLast = index == visible.lastIndex,
                                            showTopSeparator = index > 0 && !isActive && !prevIsActive,
                                            onHide = { onToggleModuleVisible(module.id) },
                                            onSettings = { settingsModule = module },
                                            modifier = Modifier
                                                .widthIn(max = TabletCompactEditMaxWidthDp.dp)
                                                .fillMaxWidth()
                                                .padding(horizontal = horizontalPadding)
                                                .dragReorderItem(
                                                    state = homeDragState,
                                                    key = rowKey,
                                                    liftShape = HomeEditLiftShape,
                                                    liftedContainerColor = Color.Transparent,
                                                ),
                                        )
                                    }
                                } else {
                                    Box(modifier = Modifier.animateItem(placementSpec = SpringPresets.liquidSheet())) {
                                        HomeModuleSection(
                                            module = module,
                                            defaultTitle = defaultTitleFor(module.id),
                                            state = uiState,
                                            sourceOffset = sourceOffsets[module.id] ?: 0,
                                            editMode = false,
                                            isFirst = index == 0,
                                            isLast = index == visible.lastIndex,
                                            onMoveUp = { onMoveModuleUp(module.id) },
                                            onMoveDown = { onMoveModuleDown(module.id) },
                                            onHide = { onToggleModuleVisible(module.id) },
                                            onSettings = { settingsModule = module },
                                            onMoreClick = { onSectionMoreClick(module.id) },
                                            onSongClick = onSongClick,
                                            onPlayAll = onPlayAll,
                                            onAddToPlaylistClick = { song -> showAddToPlaylistDialog = song },
                                            onPlaylistClick = onPlaylistClick,
                                            onToplistClick = onToplistClick,
                                            onPlayPlaylistNow = onPlayPlaylistNow,
                                            onPlayToplistNow = onPlayToplistNow,
                                            onAlbumClick = onAlbumClick,
                                        )
                                    }
                                }
                            }
                        }
                        if (editMode && visible.isNotEmpty()) {
                            item(key = "home_drag_hint", contentType = "home_edit_footer") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = TabletCompactEditMaxWidthDp.dp)
                                            .fillMaxWidth()
                                            .padding(
                                                start = horizontalPadding,
                                                end = horizontalPadding,
                                                top = 4.dp,
                                            ),
                                    ) {
                                        GlasmioGroupedTableFooter(stringResource(R.string.home_drag_reorder_hint))
                                    }
                                }
                            }
                        }
                        if (editMode && hidden.isNotEmpty()) {
                            item(key = "home_edit_hidden_header", contentType = "home_edit_header") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .widthIn(max = TabletCompactEditMaxWidthDp.dp)
                                            .fillMaxWidth()
                                            .padding(
                                                start = horizontalPadding,
                                                end = horizontalPadding,
                                                top = 12.dp,
                                                bottom = 8.dp,
                                            ),
                                    ) {
                                        IanSettingsSectionTitle(stringResource(R.string.home_edit_section_hidden))
                                    }
                                }
                            }
                            item(key = "home_edit_hidden_group", contentType = "home_edit_hidden_group") {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    GlasmioGroupedList(
                                        modifier = Modifier
                                            .widthIn(max = TabletCompactEditMaxWidthDp.dp)
                                            .fillMaxWidth()
                                            .padding(horizontal = horizontalPadding),
                                    ) {
                                        hidden.forEachIndexed { idx, mod ->
                                            HomeModuleHiddenRow(
                                                module = mod,
                                                defaultTitle = defaultTitleFor(mod.id),
                                                showTopSeparator = idx > 0,
                                                onRestore = { onToggleModuleVisible(mod.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is HomeUiState.Error -> {
                        item(key = "error", contentType = "error") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(360.dp)
                                    .padding(horizontal = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    SfIcon(
                                        symbol = SfSymbol.Warning,
                                        contentDescription = null,
                                        size = 40.dp,
                                        tint = colors.tertiaryContent,
                                    )
                                    Text(
                                        text = uiState.message,
                                        style = IosTypography.subheadline,
                                        color = colors.secondaryContent,
                                        textAlign = TextAlign.Center,
                                    )
                                    GlasmioButton(
                                        onClick = onRetry,
                                        emphasis = GlassEmphasis.Prominent,
                                    ) {
                                        SfIcon("arrow.clockwise", null, size = 16.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(retryText)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        showAddToPlaylistDialog?.let { song ->
            AddToPlaylistDialog(
                playlists = customPlaylists,
                cloudPlaylists = cloudPlaylists,
                isLoggedIn = isLoggedIn,
                onDismiss = { showAddToPlaylistDialog = null },
                onPlaylistSelected = { playlistId ->
                    onAddToPlaylist(song, playlistId)
                    showAddToPlaylistDialog = null
                },
                onCloudPlaylistSelected = { cloud ->
                    onAddToCloudPlaylist(cloud, song)
                    showAddToPlaylistDialog = null
                },
                onCreatePlaylist = { name ->
                    onCreatePlaylistAndAdd(song, name)
                    showAddToPlaylistDialog = null
                },
            )
        }

        settingsModule?.let { module ->
            HomeModuleSettingsSheet(
                module = module,
                defaultTitle = defaultTitleFor(module.id),
                onDismiss = { settingsModule = null },
                onConfirm = { updated ->
                    onUpdateModuleConfig(updated)
                    settingsModule = null
                },
            )
        }

        if (showHiddenTray) {
            HomeHiddenTraySheet(
                layout = layout,
                defaultTitleOf = { defaultTitleFor(it) },
                onDismiss = { showHiddenTray = false },
                onShow = { id -> onToggleModuleVisible(id) },
                onApplyPreset = {
                    onApplyPreset(it)
                    showHiddenTray = false
                },
                onReset = {
                    onResetLayout()
                    showHiddenTray = false
                },
                onDensityChange = onSetDensity,
                onRadiusChange = onSetRadius,
            )
        }
    }
}

private fun hasMoreDestination(id: HomeModuleId): Boolean = when (id) {
    HomeModuleId.RECOMMEND_PLAYLIST,
    HomeModuleId.EDITOR_PICKS,
    HomeModuleId.TOPLIST,
    -> true
    else -> false
}

@Composable
private fun defaultTitleFor(id: HomeModuleId): String = stringResource(
    when (id) {
        HomeModuleId.BANNER -> R.string.listen_today_curated
        HomeModuleId.RECOMMEND_PLAYLIST -> R.string.listen_section_recommend_playlist
        HomeModuleId.PLAYLIST_BASED -> R.string.listen_section_playlist_based
        HomeModuleId.TOPLIST -> R.string.listen_section_toplist
        HomeModuleId.KNOWS_YOU -> R.string.listen_section_knows_you
        HomeModuleId.EDITOR_PICKS -> R.string.listen_section_editor_picks
        HomeModuleId.RADAR -> R.string.listen_section_radar
        HomeModuleId.NEW_RELEASES -> R.string.listen_section_new_releases
        HomeModuleId.FREQUENT -> R.string.listen_section_frequent
    },
)

@Composable
private fun HomeModuleSection(
    module: HomeModuleConfig,
    defaultTitle: String,
    state: HomeUiState.Success,
    sourceOffset: Int,
    editMode: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onHide: () -> Unit,
    onSettings: () -> Unit,
    onMoreClick: () -> Unit,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onAddToPlaylistClick: (Song) -> Unit,
    onPlaylistClick: (String, String, String) -> Unit,
    onToplistClick: (Int, String, String) -> Unit,
    onPlayPlaylistNow: (PlaylistPreview) -> Unit,
    onPlayToplistNow: (ToplistPreview) -> Unit,
    onAlbumClick: (AlbumPreview) -> Unit,
) {
    val hasContent = when (module.id) {
        HomeModuleId.BANNER -> state.forYouSongs.isNotEmpty() || state.hotSongs.isNotEmpty() ||
            state.risingSongs.isNotEmpty() || state.newSongsCn.isNotEmpty() ||
                state.heroFeedCards.isNotEmpty() || state.westernNewSongs.isNotEmpty()
        HomeModuleId.PLAYLIST_BASED -> state.forYouSongs.isNotEmpty()
        HomeModuleId.RECOMMEND_PLAYLIST -> state.playlists.isNotEmpty()
        HomeModuleId.EDITOR_PICKS -> state.editorPicks.isNotEmpty() || state.playlists.isNotEmpty()
        HomeModuleId.TOPLIST -> state.toplists.isNotEmpty()
        HomeModuleId.KNOWS_YOU -> state.personalizedNewSongs.isNotEmpty() || state.newSongsCn.isNotEmpty()
        HomeModuleId.RADAR -> state.risingSongs.isNotEmpty()
        HomeModuleId.NEW_RELEASES -> state.newAlbums.isNotEmpty()
        HomeModuleId.FREQUENT -> state.frequentSongs.isNotEmpty()
    }

    val greetingTitle = homeGreetingText()
    val isTablet = shouldUseTabletLayout(rememberWindowWidthSizeClass())
    val effectiveItemCount = if (isTablet) maxOf(module.itemCount, 12) else module.itemCount

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (editMode) {
            ModuleEditChrome(
                title = module.customTitle ?: defaultTitle,
                isFirst = isFirst,
                isLast = isLast,
                onMoveUp = onMoveUp,
                onMoveDown = onMoveDown,
                onHide = onHide,
                onSettings = onSettings,
            )
        } else if (module.id == HomeModuleId.BANNER) {
            SectionHeader(
                title = module.customTitle ?: if (isFirst) greetingTitle else defaultTitle,
                onMoreClick = null,
            )
        } else {
            SectionHeader(
                title = module.customTitle ?: defaultTitle,
                onMoreClick = if (hasMoreDestination(module.id)) onMoreClick else null,
            )
        }

        if (!hasContent) {
            Text(
                text = stringResource(R.string.home_module_empty),
                style = IosTypography.footnote,
                color = LocalGlassColors.current.tertiaryContent,
                modifier = Modifier.padding(horizontal = LocalListenRowHorizontalPadding.current),
            )
            return@Column
        }

        when (module.id) {
            HomeModuleId.BANNER -> {
                EditorialHeroCarousel(
                    state = state,
                    maxCards = module.itemCount,
                    onPlayTracks = onPlayAll,
                    onOpenPlaylist = onPlaylistClick,
                    onPlayPlaylistNow = onPlayPlaylistNow,
                )
            }

            HomeModuleId.RECOMMEND_PLAYLIST -> {
                val items = state.playlists.windowFrom(sourceOffset, effectiveItemCount)
                if (items.isNotEmpty()) {
                    PlaylistRow(
                        items = items,
                        columns = module.columns,
                        onPlaylistClick = onPlaylistClick,
                        onPlayClick = onPlayPlaylistNow,
                    )
                }
            }

            HomeModuleId.PLAYLIST_BASED -> {
                val pool = state.forYouSongs
                val items = remember(pool, sourceOffset, effectiveItemCount) {
                    pool.windowFrom(sourceOffset, effectiveItemCount)
                }
                val poolIdxMap = remember(pool) {
                    HashMap<String, Int>(pool.size).apply {
                        pool.forEachIndexed { idx, s -> putIfAbsent(s.id, idx) }
                    }
                }
                if (items.isNotEmpty()) {
                    CompactSongsRow(
                        songs = items,
                        songsPerColumn = module.columns,
                        onSongClick = { song ->
                            onPlayAll(pool, poolIdxMap[song.id] ?: 0)
                        },
                        onAddToPlaylistClick = onAddToPlaylistClick,
                    )
                }
            }

            HomeModuleId.TOPLIST -> {
                val items = remember(state.toplists, sourceOffset, effectiveItemCount) {
                    state.toplists.windowFrom(sourceOffset, effectiveItemCount)
                }
                if (items.isNotEmpty()) {
                    ToplistRow(
                        items = items,
                        columns = module.columns,
                        onToplistClick = onToplistClick,
                        onPlayClick = onPlayToplistNow,
                    )
                }
            }

            HomeModuleId.KNOWS_YOU -> {
                val pool = state.personalizedNewSongs.ifEmpty { state.newSongsCn }
                val items = remember(pool, sourceOffset, effectiveItemCount) {
                    pool.windowFrom(sourceOffset, effectiveItemCount)
                }
                val poolIdxMap = remember(pool) {
                    HashMap<String, Int>(pool.size).apply {
                        pool.forEachIndexed { idx, s -> putIfAbsent(s.id, idx) }
                    }
                }
                if (items.isNotEmpty()) {
                    NewSongsRow(
                        songs = items,
                        columns = module.columns,
                        onSongClick = { song ->
                            onPlayAll(pool, poolIdxMap[song.id] ?: 0)
                        },
                        onAddToPlaylistClick = onAddToPlaylistClick,
                    )
                }
            }

            HomeModuleId.EDITOR_PICKS -> {
                val pool = remember(state.editorPicks, state.playlists) {
                    state.editorPicks.ifEmpty { state.playlists.drop(12).ifEmpty { state.playlists } }
                }
                val items = remember(pool, sourceOffset, effectiveItemCount) {
                    pool.windowFrom(sourceOffset, effectiveItemCount)
                }
                if (items.isNotEmpty()) {
                    PlaylistRow(
                        items = items,
                        columns = module.columns,
                        onPlaylistClick = onPlaylistClick,
                        onPlayClick = onPlayPlaylistNow,
                    )
                }
            }

            HomeModuleId.RADAR -> {
                val pool = state.risingSongs
                val items = remember(pool, sourceOffset, effectiveItemCount) {
                    pool.windowFrom(sourceOffset, effectiveItemCount)
                }
                val poolIdxMap = remember(pool) {
                    HashMap<String, Int>(pool.size).apply {
                        pool.forEachIndexed { idx, s -> putIfAbsent(s.id, idx) }
                    }
                }
                if (items.isNotEmpty()) {
                    CompactSongsRow(
                        songs = items,
                        songsPerColumn = module.columns,
                        onSongClick = { song ->
                            onPlayAll(pool, poolIdxMap[song.id] ?: 0)
                        },
                        onAddToPlaylistClick = onAddToPlaylistClick,
                    )
                }
            }

            HomeModuleId.FREQUENT -> {
                val pool = state.frequentSongs
                val items = remember(pool, sourceOffset, effectiveItemCount) {
                    pool.windowFrom(sourceOffset, effectiveItemCount)
                }
                val poolIdxMap = remember(pool) {
                    HashMap<String, Int>(pool.size).apply {
                        pool.forEachIndexed { idx, s -> putIfAbsent(s.id, idx) }
                    }
                }
                if (items.isNotEmpty()) {
                    val formatTemplate = stringResource(
                        if (state.frequentFromCloud) R.string.listen_frequent_cloud_times
                        else R.string.listen_frequent_local_times,
                    )
                    val listenSuffixes = remember(state.frequentListenCounts, formatTemplate) {
                        state.frequentListenCounts.mapValues { (_, count) ->
                            if (count <= 0) "" else java.lang.String.format(formatTemplate, count)
                        }
                    }
                    CompactSongsRow(
                        songs = items,
                        songsPerColumn = module.columns,
                        onSongClick = { song ->
                            onPlayAll(pool, poolIdxMap[song.id] ?: 0)
                        },
                        onAddToPlaylistClick = onAddToPlaylistClick,
                        subtitleSuffixes = listenSuffixes,
                    )
                }
            }

            HomeModuleId.NEW_RELEASES -> {
                val items = state.newAlbums.windowFrom(sourceOffset, effectiveItemCount)
                if (items.isNotEmpty()) {
                    AlbumRow(
                        albums = items,
                        columns = module.columns,
                        onAlbumClick = onAlbumClick,
                    )
                }
            }
        }
    }
}

private fun sharedSourceKeyOf(id: HomeModuleId): HomeModuleId? = null
private fun homeSourceOffsets(modules: List<HomeModuleConfig>): Map<HomeModuleId, Int> {
    val used = mutableMapOf<HomeModuleId, Int>()
    val offsets = mutableMapOf<HomeModuleId, Int>()
    modules.filter { it.visible }.forEach { module ->
        val source = sharedSourceKeyOf(module.id) ?: return@forEach
        val start = used[source] ?: 0
        offsets[module.id] = start
        used[source] = start + module.itemCount
    }
    return offsets
}

private fun <T> List<T>.windowFrom(start: Int, count: Int): List<T> {
    if (isEmpty() || count <= 0) return emptyList()
    val from = start % size
    val rotated = if (from == 0) this else drop(from) + take(from)
    return rotated.take(count)
}

private fun moduleIconFor(id: HomeModuleId): String = when (id) {
    HomeModuleId.BANNER -> "sparkles"
    HomeModuleId.RECOMMEND_PLAYLIST -> "music.note.list"
    HomeModuleId.PLAYLIST_BASED -> "heart.text.square"
    HomeModuleId.TOPLIST -> "chart.bar.fill"
    HomeModuleId.KNOWS_YOU -> "wand.and.stars"
    HomeModuleId.EDITOR_PICKS -> "star.square.on.square"
    HomeModuleId.RADAR -> "dot.radiowaves.left.and.right"
    HomeModuleId.NEW_RELEASES -> "opticaldisc"
    HomeModuleId.FREQUENT -> "clock.arrow.circlepath"
}

private fun moduleIconTintFor(id: HomeModuleId, accent: Color): Color = when (id) {
    HomeModuleId.BANNER -> accent
    HomeModuleId.RECOMMEND_PLAYLIST -> Color(0xFFFF2D55)
    HomeModuleId.PLAYLIST_BASED -> Color(0xFFFF375F)
    HomeModuleId.TOPLIST -> Color(0xFFFF9500)
    HomeModuleId.KNOWS_YOU -> Color(0xFFAF52DE)
    HomeModuleId.EDITOR_PICKS -> Color(0xFF5856D6)
    HomeModuleId.RADAR -> Color(0xFF007AFF)
    HomeModuleId.NEW_RELEASES -> Color(0xFF34C759)
    HomeModuleId.FREQUENT -> Color(0xFF32ADE6)
}

private val HomeEditBadgeShape = ContinuousRoundedRectangle(8.dp)
private val HomeEditLiftShape = ContinuousRoundedRectangle(18.dp)

/**
 * 纯正 iOS 26 分组列表编辑行（对标 Apple Music 编辑资料库 / iOS 控制中心自定义）：
 * - 整组通过 Glasmio 原生 [glasmioGroupedListRowBackground] 融为一块 26dp 连续圆角分组卡片，
 *   拖起与落位回弹期间保持完整圆角底色绝不闪烁透明；
 * - 左侧经典 iOS 红色 ⊖ 隐藏、中段 iOS 设置风格图标徽章 + 点击行直达模块设置、右侧极简 48dp ≡ 拖把。
 */
@Composable
private fun HomeModuleEditRow(
    module: HomeModuleConfig,
    defaultTitle: String,
    itemKey: Any,
    dragState: com.ianmusica.android.ui.components.LazyColumnDragReorderState,
    isFirst: Boolean,
    isLast: Boolean,
    showTopSeparator: Boolean,
    onHide: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val isActive = dragState.isItemActive(itemKey)
    val title = module.customTitle ?: defaultTitle
    val badgeColor = moduleIconTintFor(module.id, colors.accent)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isActive) Modifier.clip(HomeEditLiftShape).background(colors.elevatedBackground)
                else Modifier.glasmioGroupedListRowBackground(first = isFirst, last = isLast),
            ),
    ) {
        if (showTopSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = colors.separator,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(
                    enabled = !dragState.isDragging,
                    role = Role.Button,
                    onClick = onSettings,
                )
                .padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onHide()
                    },
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "minus.circle.fill",
                    contentDescription = stringResource(R.string.home_hide_module),
                    tint = colors.destructive,
                    size = 21.dp,
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(HomeEditBadgeShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = moduleIconFor(module.id),
                    contentDescription = null,
                    tint = Color.White,
                    size = 15.dp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = IosTypography.body,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.home_module_count_summary, module.itemCount, module.columns),
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SfIcon(
                systemName = "chevron.right",
                contentDescription = stringResource(R.string.home_module_settings),
                tint = colors.tertiaryContent.copy(alpha = 0.7f),
                size = 12.dp,
                weight = FontWeight.SemiBold,
                modifier = Modifier.padding(end = 2.dp),
            )
            DragReorderHandle(
                state = dragState,
                itemKey = itemKey,
                tint = colors.tertiaryContent,
            )
        }
    }
}

@Composable
private fun HomeModuleHiddenRow(
    module: HomeModuleConfig,
    defaultTitle: String,
    showTopSeparator: Boolean,
    onRestore: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val title = module.customTitle ?: defaultTitle
    val badgeColor = moduleIconTintFor(module.id, colors.accent)

    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopSeparator) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                thickness = 0.5.dp,
                color = colors.separator,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(role = Role.Button) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onRestore()
                }
                .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "plus.circle.fill",
                    contentDescription = stringResource(R.string.home_edit_restore_module),
                    tint = Color(0xFF34C759),
                    size = 21.dp,
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(HomeEditBadgeShape)
                    .background(badgeColor.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = moduleIconFor(module.id),
                    contentDescription = null,
                    tint = Color.White,
                    size = 15.dp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = title,
                style = IosTypography.body,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModuleEditChrome(
    title: String,
    isFirst: Boolean,
    isLast: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onHide: () -> Unit,
    onSettings: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LocalListenRowHorizontalPadding.current),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ModuleChromeButton(
            systemName = "arrow.up",
            contentDescription = stringResource(R.string.home_move_up),
            enabled = !isFirst,
            onClick = onMoveUp,
        )
        ModuleChromeButton(
            systemName = "arrow.down",
            contentDescription = stringResource(R.string.home_move_down),
            enabled = !isLast,
            onClick = onMoveDown,
        )
        ModuleChromeButton(
            systemName = "slider.horizontal.3",
            contentDescription = stringResource(R.string.home_module_settings),
            enabled = true,
            onClick = onSettings,
        )
        ModuleChromeButton(
            systemName = "eye.slash",
            contentDescription = stringResource(R.string.home_hide_module),
            enabled = true,
            onClick = onHide,
        )
    }
}

@Composable
private fun ModuleChromeButton(
    systemName: String,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = contentDescription,
            tint = if (enabled) colors.secondaryContent else colors.tertiaryContent.copy(alpha = 0.4f),
            size = 18.dp,
        )
    }
}

@Composable
private fun columnCardScale(columns: Int): Float =
    HomeLayoutDefaults.DEFAULT_COLUMNS.toFloat() /
        columns.coerceIn(HomeLayoutDefaults.MIN_COLUMNS, HomeLayoutDefaults.MAX_COLUMNS)

private fun tabletAdaptiveCardWidth(
    maxWidth: Dp,
    horizontalPadding: Dp,
    spacing: Dp,
    phoneWidth: Dp,
    tabletVisibleMedium: Float,
    tabletVisibleWide: Float,
    tabletVisibleUltraWide: Float,
    minTabletWidth: Dp,
    maxTabletWidth: Dp,
): Dp {
    val available = (maxWidth - horizontalPadding * 2).coerceAtLeast(80.dp)
    if (maxWidth < 560.dp) return phoneWidth.coerceIn(84.dp, available)
    val targetCount = when {
        maxWidth >= 1040.dp -> tabletVisibleUltraWide
        maxWidth >= 780.dp -> tabletVisibleWide
        else -> tabletVisibleMedium
    }
    val gapTotal = spacing * (targetCount - 1f).coerceAtLeast(0f)
    return ((available - gapTotal) / targetCount).coerceIn(minTabletWidth, maxTabletWidth)
}

@Composable
private fun PlaylistRow(
    items: List<PlaylistPreview>,
    columns: Int,
    onPlaylistClick: (String, String, String) -> Unit,
    onPlayClick: (PlaylistPreview) -> Unit,
) {
    val rowState = rememberLazyListState()
    val scale = columnCardScale(columns)
    val horizontalPad = LocalListenRowHorizontalPadding.current
    val windowWidth = LocalHomeContentWidthDp.current
    val cardWidth = tabletAdaptiveCardWidth(
        maxWidth = windowWidth,
        horizontalPadding = horizontalPad,
        spacing = IanHomeCardSpacing,
        phoneWidth = 146.dp * scale,
        tabletVisibleMedium = 3.2f,
        tabletVisibleWide = 4.2f,
        tabletVisibleUltraWide = 5.2f,
        minTabletWidth = 156.dp,
        maxTabletWidth = 220.dp,
    )
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .glasmioHorizontalEdgeToEdge()
            .swipeBackExcluded(),
        flingBehavior = rememberSnapFlingBehavior(
            lazyListState = rowState,
            snapPosition = SnapPosition.Start,
        ),
        horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
    ) {
        itemsIndexed(
            items = items,
            key = { _, pl -> pl.id },
            contentType = { _, _ -> "playlist_card" },
        ) { _, playlist ->
            PlaylistCard(
                playlist = playlist,
                width = cardWidth,
                onClick = { onPlaylistClick(playlist.id, playlist.title, playlist.coverUrl) },
                onPlayClick = { onPlayClick(playlist) },
            )
        }
    }
}

@Composable
private fun ToplistRow(
    items: List<ToplistPreview>,
    columns: Int,
    onToplistClick: (Int, String, String) -> Unit,
    onPlayClick: (ToplistPreview) -> Unit,
) {
    val rowState = rememberLazyListState()
    val scale = columnCardScale(columns)
    val horizontalPad = LocalListenRowHorizontalPadding.current
    val windowWidth = LocalHomeContentWidthDp.current
    val cardSize = tabletAdaptiveCardWidth(
        maxWidth = windowWidth,
        horizontalPadding = horizontalPad,
        spacing = IanHomeCardSpacing,
        phoneWidth = 164.dp * scale,
        tabletVisibleMedium = 2.8f,
        tabletVisibleWide = 3.5f,
        tabletVisibleUltraWide = 4.5f,
        minTabletWidth = 168.dp,
        maxTabletWidth = 230.dp,
    )
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .glasmioHorizontalEdgeToEdge()
            .swipeBackExcluded(),
        flingBehavior = rememberSnapFlingBehavior(
            lazyListState = rowState,
            snapPosition = SnapPosition.Start,
        ),
        horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
    ) {
        itemsIndexed(
            items = items,
            key = { idx, tl -> "tl_${tl.id}_$idx" },
            contentType = { _, _ -> "toplist_card" },
        ) { idx, toplist ->
            ToplistCard(
                toplist = toplist,
                staggerIndex = idx,
                size = cardSize,
                onClick = { onToplistClick(toplist.id, toplist.title, toplist.coverUrl) },
                onPlayClick = { onPlayClick(toplist) },
            )
        }
    }
}

@Composable
private fun NewSongsRow(
    songs: List<Song>,
    columns: Int,
    onSongClick: (Song) -> Unit,
    onAddToPlaylistClick: (Song) -> Unit,
) {
    val rowState = rememberLazyListState()
    val scale = columnCardScale(columns)
    val horizontalPad = LocalListenRowHorizontalPadding.current
    val windowWidth = LocalHomeContentWidthDp.current
    val cardWidth = tabletAdaptiveCardWidth(
        maxWidth = windowWidth,
        horizontalPadding = horizontalPad,
        spacing = IanHomeCardSpacing,
        phoneWidth = 128.dp * scale,
        tabletVisibleMedium = 3.3f,
        tabletVisibleWide = 4.4f,
        tabletVisibleUltraWide = 5.5f,
        minTabletWidth = 144.dp,
        maxTabletWidth = 204.dp,
    )
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .glasmioHorizontalEdgeToEdge()
            .swipeBackExcluded(),
        flingBehavior = rememberSnapFlingBehavior(
            lazyListState = rowState,
            snapPosition = SnapPosition.Start,
        ),
        horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
    ) {
        itemsIndexed(
            items = songs,
            key = { _, song -> song.id },
            contentType = { _, _ -> "new_song_card" },
        ) { _, song ->
            NewSongCard(
                track = song,
                width = cardWidth,
                onClick = { onSongClick(song) },
                onLongClick = { onAddToPlaylistClick(song) },
            )
        }
    }
}

@Composable
private fun AlbumRow(
    albums: List<AlbumPreview>,
    columns: Int,
    onAlbumClick: (AlbumPreview) -> Unit,
) {
    val rowState = rememberLazyListState()
    val scale = columnCardScale(columns)
    val horizontalPad = LocalListenRowHorizontalPadding.current
    val windowWidth = LocalHomeContentWidthDp.current
    val cardWidth = tabletAdaptiveCardWidth(
        maxWidth = windowWidth,
        horizontalPadding = horizontalPad,
        spacing = IanHomeCardSpacing,
        phoneWidth = 128.dp * scale,
        tabletVisibleMedium = 3.3f,
        tabletVisibleWide = 4.4f,
        tabletVisibleUltraWide = 5.5f,
        minTabletWidth = 144.dp,
        maxTabletWidth = 204.dp,
    )
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .glasmioHorizontalEdgeToEdge()
            .swipeBackExcluded(),
        flingBehavior = rememberSnapFlingBehavior(
            lazyListState = rowState,
            snapPosition = SnapPosition.Start,
        ),
        horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
    ) {
        itemsIndexed(
            items = albums,
            key = { _, album -> album.id },
            contentType = { _, _ -> "album_card" },
        ) { _, album ->
            AlbumCard(
                album = album,
                width = cardWidth,
                onClick = { onAlbumClick(album) },
            )
        }
    }
}

/** MeiloX `ThreeRowSongList` 风格：三行一列横向分页 + 0.5dp 发丝分割线。 */
@Composable
private fun CompactSongsRow(
    songs: List<Song>,
    songsPerColumn: Int,
    onSongClick: (Song) -> Unit,
    onAddToPlaylistClick: (Song) -> Unit,
    /** 每条曲目右侧副标题后缀（songmid → 文案），用于「常听」显示真实收听次数。 */
    subtitleSuffixes: Map<String, String> = emptyMap(),
) {
    val perColumn = songsPerColumn.coerceAtLeast(1)
    val chunked = remember(songs, perColumn) { songs.chunked(perColumn) }
    val rowState = rememberLazyListState()
    val scale = columnCardScale(songsPerColumn)
    val horizontalPad = LocalListenRowHorizontalPadding.current
    val windowWidth = LocalHomeContentWidthDp.current
    val available = (windowWidth - horizontalPad * 2 - 20.dp).coerceAtLeast(180.dp)
    val columnWidth = if (windowWidth >= 600.dp) {
        if (chunked.size in 1..2) {
            val n = chunked.size.toFloat()
            ((windowWidth - horizontalPad * 2 - 16.dp * (n - 1f)) / n).coerceIn(280.dp, 420.dp)
        } else {
            val cols = if (windowWidth >= 960.dp) 3.15f else 2.25f
            ((windowWidth - horizontalPad * 2 - 16.dp * (cols - 1f)) / cols).coerceIn(280.dp, 400.dp)
        }
    } else {
        (available * scale.coerceAtMost(1f)).coerceIn(220.dp, 360.dp)
    }
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .glasmioHorizontalEdgeToEdge()
            .swipeBackExcluded(),
        flingBehavior = rememberSnapFlingBehavior(
            lazyListState = rowState,
            snapPosition = SnapPosition.Start,
        ),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
    ) {
        itemsIndexed(
            items = chunked,
            key = { idx, _ -> "chunk_$idx" },
            contentType = { _, _ -> "compact_song_column" },
        ) { _, chunk ->
            Column(modifier = Modifier.width(columnWidth)) {
                chunk.forEachIndexed { idx, song ->
                    CompactSongItem(
                        song = song,
                        onClick = { onSongClick(song) },
                        onLongClick = { onAddToPlaylistClick(song) },
                        onMoreClick = { onAddToPlaylistClick(song) },
                        subtitleSuffix = subtitleSuffixes[song.id].orEmpty(),
                    )
                    if (idx < chunk.lastIndex) {
                        Box(Modifier.fillMaxWidth().height(IanHomeSongRowSpacing)) {
                            HorizontalDivider(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(start = IanHomeSongCoverSize + 12.dp),
                                thickness = 0.5.dp,
                                color = songListDividerColor(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, onMoreClick: (() -> Unit)? = null) {
    val colors = LocalGlassColors.current
    val moreLabel = stringResource(R.string.listen_section_more)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LocalListenRowHorizontalPadding.current)
            .then(
                if (onMoreClick != null) {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Button,
                        onClick = onMoreClick,
                    )
                } else Modifier,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onMoreClick != null) {
            Spacer(Modifier.width(4.dp))
            SfIcon(
                systemName = "chevron.forward",
                contentDescription = moreLabel,
                tint = colors.tertiaryContent,
                size = 15.dp,
                weight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun homeGreetingText(): String {
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val resId = when (hour) {
        in 5..11 -> R.string.home_greeting_morning
        in 12..17 -> R.string.home_greeting_afternoon
        in 18..22 -> R.string.home_greeting_evening
        else -> R.string.home_greeting_night
    }
    return stringResource(resId)
}

@Immutable
private data class HomeEditorialHeroCardData(
    val id: String,
    val displayTitle: String,
    val subtitle: String,
    val coverUrl: String,
    val bottomCaption: String,
    val tracks: List<Song> = emptyList(),
    val playlist: PlaylistPreview? = null,
)

/**
 * 首页顶部全出血竖版编辑推荐画廊（8~10 张真实卡片）：
 * - 前 4 张全真核心个推频道：For You（30 首）/ Daily 30（30 首）/ Radar（30 首）/ 纯华语新歌（内地+港台 30 首）；
 * - 随后拼接欧美新歌（`type=2`）与 QQ 音乐 Android 通道真实 `RecommendFeed` 场景/精选歌单卡，
 *   手机与平板均提供多屏流畅横滑。
 */
@Composable
private fun EditorialHeroCarousel(
    state: HomeUiState.Success,
    maxCards: Int,
    onPlayTracks: (List<Song>, Int) -> Unit,
    onOpenPlaylist: (id: String, title: String, coverUrl: String) -> Unit,
    onPlayPlaylistNow: (PlaylistPreview) -> Unit,
) {
    val forYouTitle = stringResource(R.string.home_hero_for_you_title)
    val forYouSubtitle = stringResource(R.string.home_hero_for_you_subtitle)
    val dailyTitle = stringResource(R.string.home_hero_daily30_title)
    val dailySubtitle = stringResource(R.string.home_hero_daily30_subtitle)
    val radarTitle = stringResource(R.string.home_hero_radar_title)
    val radarSubtitle = stringResource(R.string.home_hero_radar_subtitle)
    val newTitle = stringResource(R.string.home_hero_new_title)
    val newSubtitle = stringResource(R.string.home_hero_new_subtitle)
    val westernTitle = stringResource(R.string.home_hero_western_title)
    val westernSubtitle = stringResource(R.string.home_hero_western_subtitle)
    val feedBadgeFallback = stringResource(R.string.home_hero_feed_badge)
    val feedSubtitleFallback = stringResource(R.string.home_hero_feed_default_subtitle)
    val targetLimit = maxCards.coerceIn(4, 14)

    val cards = remember(
        state.forYouSongs,
        state.hotSongs,
        state.risingSongs,
        state.newSongsCn,
        state.westernNewSongs,
        state.heroFeedCards,
        targetLimit,
        forYouTitle,
        forYouSubtitle,
        dailyTitle,
        dailySubtitle,
        radarTitle,
        radarSubtitle,
        newTitle,
        newSubtitle,
        westernTitle,
        westernSubtitle,
        feedBadgeFallback,
        feedSubtitleFallback,
    ) {
        val usedFirstIds = mutableSetOf<String>()
        val usedCovers = mutableSetOf<String>()
        fun distinctFirst(list: List<Song>): List<Song> {
            if (list.isEmpty()) return emptyList()
            val pickIdx = list.indexOfFirst { it.id.isNotBlank() && it.id !in usedFirstIds }
                .takeIf { it >= 0 } ?: 0
            val ordered = if (pickIdx == 0) list else list.drop(pickIdx) + list.take(pickIdx)
            ordered.firstOrNull()?.id?.takeIf { it.isNotBlank() }?.let { usedFirstIds.add(it) }
            return ordered
        }
        fun trackHeroCard(id: String, title: String, subtitle: String, tracks: List<Song>): HomeEditorialHeroCardData? {
            val first = tracks.firstOrNull() ?: return null
            val cover = QqCoverUrlUtils.upgradeCoverUrl(first.albumUrlLarge.ifBlank { first.albumUrl }, 800)
            usedCovers += cover
            val caption = if (first.artist.isNotBlank()) "${first.title} - ${first.artist}" else first.title
            return HomeEditorialHeroCardData(
                id = id,
                displayTitle = title,
                subtitle = subtitle,
                coverUrl = cover,
                bottomCaption = caption,
                tracks = tracks,
            )
        }
        buildList {
            trackHeroCard("for_you", forYouTitle, forYouSubtitle, distinctFirst(state.forYouSongs.ifEmpty { state.hotSongs }))?.let(::add)
            trackHeroCard("daily_30", dailyTitle, dailySubtitle, distinctFirst(state.hotSongs.ifEmpty { state.forYouSongs }))?.let(::add)
            trackHeroCard("radar", radarTitle, radarSubtitle, distinctFirst(state.risingSongs))?.let(::add)
            trackHeroCard("new_cn", newTitle, newSubtitle, distinctFirst(state.newSongsCn))?.let(::add)
            trackHeroCard("new_western", westernTitle, westernSubtitle, distinctFirst(state.westernNewSongs))?.let(::add)

            // 追加 QQ 音乐 Android 通道真实 RecommendFeed 下发的场景/主题精选歌单卡，扩充至 8~10+ 张
            for (feedCard in state.heroFeedCards) {
                if (size >= targetLimit) break
                if (feedCard.playlistId.isBlank() || feedCard.coverUrl.isBlank()) continue
                if (!usedCovers.add(feedCard.coverUrl)) continue
                val badgeTitle = feedCard.badge.ifBlank { feedBadgeFallback }
                val sub = feedCard.subtitle.ifBlank { feedSubtitleFallback }
                add(
                    HomeEditorialHeroCardData(
                        id = feedCard.id,
                        displayTitle = badgeTitle,
                        subtitle = sub,
                        coverUrl = feedCard.coverUrl,
                        bottomCaption = feedCard.title,
                        playlist = PlaylistPreview(
                            id = feedCard.playlistId,
                            title = feedCard.title,
                            coverUrl = feedCard.coverUrl,
                            playCount = feedCard.playCount,
                        ),
                    ),
                )
            }
        }.take(targetLimit)
    }
    if (cards.isEmpty()) return

    val rowState = rememberLazyListState()
    val horizontalPad = LocalListenRowHorizontalPadding.current
    val windowWidth = LocalHomeContentWidthDp.current
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val isCompactLandscape = com.ianmusica.android.ui.components.isCompactLandscape(
        config.screenWidthDp,
        config.screenHeightDp,
    )
    val cardWidth: Dp
    val cardHeight: Dp
    if (isCompactLandscape) {
        // 手机横屏纵高受限（320~479dp）：收紧英雄卡高并横向展示约 3.4 张，避免单卡高过整块可视视口
        cardHeight = (config.screenHeightDp * 0.50f).coerceIn(156f, 198f).dp
        cardWidth = (cardHeight * 0.96f).coerceIn(154.dp, 200.dp)
    } else if (windowWidth >= 600.dp) {
        // 平板端按 2.55~3.4 张/屏自适应，露出下一张边缘并保证 8~10 张卡可畅快横滑
        val visibleCount = if (windowWidth >= 960.dp) 3.4f else 2.55f
        cardWidth = ((windowWidth - horizontalPad * 2 - 12.dp * (visibleCount - 1f)) / visibleCount)
            .coerceIn(196.dp, 272.dp)
        cardHeight = (cardWidth * 1.24f).coerceAtMost(310.dp)
    } else {
        // 精致双卡并排 + 第三张轻露边缘的黄金比例（约 168×226dp）
        cardWidth = ((windowWidth - horizontalPad * 2 - 12.dp) / 2.08f)
            .coerceIn(156.dp, 192.dp)
        cardHeight = cardWidth * 1.34f
    }
    LazyRow(
        state = rowState,
        modifier = Modifier
            .fillMaxWidth()
            .glasmioHorizontalEdgeToEdge()
            .swipeBackExcluded(),
        flingBehavior = rememberSnapFlingBehavior(
            lazyListState = rowState,
            snapPosition = SnapPosition.Start,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
    ) {
        itemsIndexed(
            items = cards,
            key = { _, card -> "editorial_hero_${card.id}" },
            contentType = { _, _ -> "editorial_hero" },
        ) { _, card ->
            HomeEditorialHeroCard(
                card = card,
                cardWidth = cardWidth,
                cardHeight = cardHeight,
                onCardClick = {
                    val pl = card.playlist
                    if (pl != null) {
                        onOpenPlaylist(pl.id, pl.title, pl.coverUrl)
                    } else if (card.tracks.isNotEmpty()) {
                        onPlayTracks(card.tracks, 0)
                    }
                },
                onPlay = {
                    val pl = card.playlist
                    if (pl != null) {
                        onPlayPlaylistNow(pl)
                    } else if (card.tracks.isNotEmpty()) {
                        onPlayTracks(card.tracks, 0)
                    }
                },
            )
        }
    }
}

private class HeroBlurLayerCache {
    var painterState: Any? = null
    var size: IntSize = IntSize.Zero
    var density: Float = 0f
    var direction: LayoutDirection? = null
}

/**
 * 顶部 Hero 卡上下柔焦羽化覆盖层：
 * 以 `192×192` 轻量解码并在 `0.5f` 缩放离屏 `GraphicsLayer` 中仅烘焙一次模糊与上下羽化蒙版，
 * 滚动时直接 `drawLayer(cachedLayer)` 零实时模糊开销，保持与全分辨率 18dp 模糊一致的视觉通透感。
 */
@Composable
private fun HeroArtworkSoftBlurOverlay(
    coverUrl: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(coverUrl, context) {
        ImageRequest.Builder(context)
            .data(coverUrl)
            .size(192, 192)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }
    val painter = rememberAsyncImagePainter(model = request)
    val painterState = painter.state
    if (painterState !is AsyncImagePainter.State.Success) return

    val sourceLayer = rememberGraphicsLayer()
    val cachedLayer = rememberGraphicsLayer()
    val cache = remember { HeroBlurLayerCache() }

    Box(
        modifier = modifier.drawBehind {
            val layerSize = IntSize(
                ceil(size.width).toInt().coerceAtLeast(1),
                ceil(size.height).toInt().coerceAtLeast(1),
            )
            val blurSize = IntSize(
                ceil(size.width * 0.5f).toInt().coerceAtLeast(1),
                ceil(size.height * 0.5f).toInt().coerceAtLeast(1),
            )
            val needsRecord = cache.painterState !== painterState ||
                cache.size != layerSize ||
                cache.density != density ||
                cache.direction != layoutDirection
            if (needsRecord) {
                val blurRadiusPx = (18.dp.toPx() * 0.5f).coerceAtLeast(1f)
                sourceLayer.clip = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    sourceLayer.renderEffect = RenderEffect.createBlurEffect(
                        blurRadiusPx,
                        blurRadiusPx,
                        Shader.TileMode.CLAMP,
                    ).asComposeRenderEffect()
                }
                sourceLayer.record(this, layoutDirection, blurSize) {
                    val srcW = painter.intrinsicSize.width
                    val srcH = painter.intrinsicSize.height
                    if (srcW > 0f && srcH > 0f) {
                        val dstW = blurSize.width.toFloat()
                        val dstH = blurSize.height.toFloat()
                        val cropScale = maxOf(dstW / srcW, dstH / srcH)
                        val drawW = srcW * cropScale
                        val drawH = srcH * cropScale
                        val left = (dstW - drawW) / 2f
                        val top = (dstH - drawH) / 2f
                        with(painter) {
                            drawContext.transform.translate(left, top)
                            draw(androidx.compose.ui.geometry.Size(drawW, drawH))
                            drawContext.transform.translate(-left, -top)
                        }
                    } else {
                        with(painter) {
                            draw(androidx.compose.ui.geometry.Size(blurSize.width.toFloat(), blurSize.height.toFloat()))
                        }
                    }
                }
                val maskBrush = Brush.verticalGradient(
                    0.00f to Color.Black,
                    0.24f to Color.Black.copy(alpha = 0.88f),
                    0.44f to Color.Transparent,
                    0.68f to Color.Transparent,
                    0.86f to Color.Black.copy(alpha = 0.86f),
                    1.00f to Color.Black,
                    startY = 0f,
                    endY = blurSize.height.toFloat(),
                )
                cachedLayer.clip = true
                cachedLayer.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                cachedLayer.record(this, layoutDirection, blurSize) {
                    drawLayer(sourceLayer)
                    drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
                }
                cache.painterState = painterState
                cache.size = layerSize
                cache.density = density
                cache.direction = layoutDirection
            }
            scale(
                scaleX = size.width / blurSize.width.toFloat(),
                scaleY = size.height / blurSize.height.toFloat(),
                pivot = Offset.Zero,
            ) {
                drawLayer(cachedLayer)
            }
        },
    )
}

@Composable
private fun HomeEditorialHeroCard(
    card: HomeEditorialHeroCardData,
    cardWidth: Dp,
    cardHeight: Dp,
    onCardClick: () -> Unit,
    onPlay: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(22.dp) }
    val playDesc = stringResource(R.string.browse_play_all)
    val placeholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.962f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "HeroCardPress",
    )

    Box(
        modifier = Modifier
            .width(cardWidth)
            .height(cardHeight)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .dropShadow(
                shape = shape,
                shadow = Shadow(
                    radius = 14.dp,
                    color = Color.Black.copy(alpha = if (colors.isDark) 0.34f else 0.13f),
                    offset = DpOffset(0.dp, 5.dp),
                ),
            )
            .clip(shape)
            .background(placeholderBg)
            .homeArtworkBorder(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onCardClick,
            ),
    ) {
        // 底层：清晰全出血封面
        IanAsyncImage(
            model = card.coverUrl,
            contentDescription = card.displayTitle,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )

        // 上下渐进光学模糊蒙版（一次烘焙至半分辨率离屏层，滚动零模糊重算）
        HeroArtworkSoftBlurOverlay(
            coverUrl = card.coverUrl,
            modifier = Modifier.fillMaxSize(),
        )

        // 顶部柔和微暗纱，确保浅色封面上白色主标题同样清晰可读
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight * 0.44f)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.28f),
                        0.6f to Color.Black.copy(alpha = 0.12f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )

        // 底部柔和微暗纱，衬托曲目名与实心白圆形播放按钮
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight * 0.36f)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.5f to Color.Black.copy(alpha = 0.24f),
                        1.0f to Color.Black.copy(alpha = 0.56f),
                    ),
                ),
        )

        // 顶部双行主视觉标题
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(horizontal = 13.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = card.displayTitle,
                fontSize = 23.sp,
                lineHeight = 27.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = card.subtitle,
                fontSize = 13.5.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // 底部：左侧当前推荐曲目 + 右侧实心白圆形播放按钮
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 13.dp, end = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = card.bottomCaption,
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .dropShadow(
                        shape = CircleShape,
                        shadow = Shadow(
                            radius = 6.dp,
                            color = Color.Black.copy(alpha = 0.22f),
                            offset = DpOffset(0.dp, 2.dp),
                        ),
                    )
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(role = Role.Button, onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "play.fill",
                    contentDescription = playDesc,
                    tint = Color.Black,
                    size = 13.dp,
                    modifier = Modifier.offset(x = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun PlaylistCard(
    playlist: PlaylistPreview,
    width: Dp,
    onClick: () -> Unit,
    onPlayClick: (() -> Unit)? = null,
) {
    val wanFormat = stringResource(R.string.listen_play_count_wan_format)
    val cardRadius = LocalHomeCardRadius.current
    val shape = remember(cardRadius) { ContinuousRoundedRectangle(cardRadius) }
    val playLabel = stringResource(R.string.browse_play_all)
    val colors = LocalGlassColors.current
    val cardInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .width(width)
            .liquidPressFeedback(cardInteraction, pressedScale = 0.962f, pressedAlpha = 0.92f)
            .clickable(interactionSource = cardInteraction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        val placeholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
        Box(
            modifier = Modifier
                .size(width)
                .clip(shape)
                .background(placeholderBg)
                .homeArtworkBorder(shape),
        ) {
            IanAsyncImage(
                model = playlist.coverUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            if (playlist.playCount > 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(Capsule())
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    SfIcon(
                        systemName = "headphones",
                        contentDescription = null,
                        tint = Color.White,
                        size = 10.dp,
                    )
                    Text(
                        text = if (playlist.playCount >= 10000) {
                            String.format(wanFormat, playlist.playCount / 10000.0f)
                        } else {
                            playlist.playCount.toString()
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
            if (onPlayClick != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.90f))
                        .clickable(role = Role.Button, onClick = onPlayClick),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        systemName = "play.fill",
                        contentDescription = playLabel,
                        tint = Color.Black,
                        size = 12.dp,
                        modifier = Modifier.offset(x = 1.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = playlist.title,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = colors.content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 36.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewSongCard(
    track: Song,
    width: Dp,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val cardRadius = LocalHomeCardRadius.current
    val shape = remember(cardRadius) { ContinuousRoundedRectangle(cardRadius) }
    val colors = LocalGlassColors.current
    val cardInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(width)
            .liquidPressFeedback(cardInteraction, pressedScale = 0.962f, pressedAlpha = 0.92f)
            .combinedClickable(
                interactionSource = cardInteraction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        val placeholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
        Box(
            modifier = Modifier
                .size(width)
                .clip(shape)
                .background(placeholderBg)
                .homeArtworkBorder(shape),
        ) {
            IanAsyncImage(
                loadingSize = IanSmallArtworkLoadingSize,
                model = track.albumUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = track.title,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.artist,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AlbumCard(
    album: AlbumPreview,
    width: Dp,
    onClick: () -> Unit,
) {
    val cardRadius = LocalHomeCardRadius.current
    val shape = remember(cardRadius) { ContinuousRoundedRectangle(cardRadius) }
    val colors = LocalGlassColors.current
    val cardInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(width)
            .liquidPressFeedback(cardInteraction, pressedScale = 0.962f, pressedAlpha = 0.92f)
            .clickable(interactionSource = cardInteraction, indication = null, role = Role.Button, onClick = onClick),
    ) {
        val placeholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
        Box(
            modifier = Modifier
                .size(width)
                .clip(shape)
                .background(placeholderBg)
                .homeArtworkBorder(shape),
        ) {
            IanAsyncImage(
                model = album.coverUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = album.name,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = colors.content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 36.dp),
        )
        Text(
            text = album.artist,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShimmerCard() {
    val cardRadius = LocalHomeCardRadius.current
    val shape = remember(cardRadius) { ContinuousRoundedRectangle(cardRadius) }
    val colors = LocalGlassColors.current
    val placeholder = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
    Column(modifier = Modifier.width(146.dp)) {
        Box(
            modifier = Modifier
                .size(146.dp)
                .clip(shape)
                .background(placeholder)
                .shimmerEffect(),
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(14.dp)
                .clip(ContinuousRoundedRectangle(4.dp))
                .background(placeholder)
                .shimmerEffect(),
        )
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.50f)
                .height(12.dp)
                .clip(ContinuousRoundedRectangle(4.dp))
                .background(placeholder)
                .shimmerEffect(),
        )
    }
}

/**
 * 与 9 大首页模块真实几何 1:1 齐平的骨架屏（完整对齐手机 / 平板 / 侧边栏分栏可用宽度与模块列数）：
 * - `BANNER`：22dp 连续圆角竖幅编辑精选双卡/多卡 + 卡片内文案提示（底部无额外文字条）；
 * - `FREQUENT` / `PLAYLIST_BASED` / `RADAR`：横向多列 3 行紧凑歌曲骨架（48dp 6dp圆角封面 + 60dp 缩进发丝分割线）；
 * - `TOPLIST`：纯方形排行卡（无外部文字条）；
 * - `RECOMMEND_PLAYLIST` / `EDITOR_PICKS`、`KNOWS_YOU`、`NEW_RELEASES`：各自真实自适应卡宽 + 对应底部文案行高。
 */
@Composable
private fun ModuleSkeleton(
    module: HomeModuleConfig,
    title: String,
    showChevron: Boolean = false,
) {
    val contentWidth = LocalHomeContentWidthDp.current
    val horizontalPad = LocalListenRowHorizontalPadding.current
    val cardRadius = LocalHomeCardRadius.current
    val scale = columnCardScale(module.columns)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = title,
            onMoreClick = if (showChevron) ({}) else null,
        )
        when (module.id) {
            HomeModuleId.BANNER -> {
                val config = androidx.compose.ui.platform.LocalConfiguration.current
                val isCompactLandscape = com.ianmusica.android.ui.components.isCompactLandscape(
                    config.screenWidthDp,
                    config.screenHeightDp,
                )
                val cardWidth: Dp
                val cardHeight: Dp
                if (isCompactLandscape) {
                    cardHeight = (config.screenHeightDp * 0.50f).coerceIn(156f, 198f).dp
                    cardWidth = (cardHeight * 0.96f).coerceIn(154.dp, 200.dp)
                } else if (contentWidth >= 600.dp) {
                    val visibleCount = if (contentWidth >= 960.dp) 3.4f else 2.55f
                    cardWidth = ((contentWidth - horizontalPad * 2 - 12.dp * (visibleCount - 1f)) / visibleCount)
                        .coerceIn(196.dp, 272.dp)
                    cardHeight = (cardWidth * 1.24f).coerceAtMost(310.dp)
                } else {
                    cardWidth = ((contentWidth - horizontalPad * 2 - 12.dp) / 2.08f)
                        .coerceIn(156.dp, 192.dp)
                    cardHeight = cardWidth * 1.34f
                }
                val count = if (contentWidth >= 960.dp) 5 else if (contentWidth >= 600.dp) 4 else 3
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glasmioHorizontalEdgeToEdge()
                        .swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
                ) {
                    items(count, contentType = { "shimmer_hero" }) {
                        SkeletonBox(
                            modifier = Modifier.size(cardWidth, cardHeight),
                            shape = ContinuousRoundedRectangle(22.dp),
                        )
                    }
                }
            }

            HomeModuleId.FREQUENT,
            HomeModuleId.PLAYLIST_BASED,
            HomeModuleId.RADAR,
            -> {
                val perColumn = module.columns.coerceAtLeast(1)
                val available = (contentWidth - horizontalPad * 2 - 20.dp).coerceAtLeast(180.dp)
                val columnWidth = if (contentWidth >= 600.dp) {
                    val cols = if (contentWidth >= 960.dp) 3.15f else 2.25f
                    ((contentWidth - horizontalPad * 2 - 16.dp * (cols - 1f)) / cols).coerceIn(280.dp, 400.dp)
                } else {
                    (available * scale.coerceAtMost(1f)).coerceIn(220.dp, 360.dp)
                }
                val colCount = if (contentWidth >= 960.dp) 4 else if (contentWidth >= 600.dp) 3 else 2
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glasmioHorizontalEdgeToEdge()
                        .swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
                ) {
                    items(colCount, contentType = { "shimmer_compact_col" }) {
                        Column(modifier = Modifier.width(columnWidth)) {
                            repeat(perColumn) { rowIdx ->
                                ShimmerCompactSongRow(
                                    titleFraction = if (rowIdx % 2 == 0) 0.64f else 0.52f,
                                    subtitleFraction = if (rowIdx % 2 == 0) 0.40f else 0.32f,
                                )
                                if (rowIdx < perColumn - 1) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(
                                            start = IanHomeSongCoverSize + 12.dp,
                                            top = IanHomeSongRowSpacing / 2,
                                            bottom = IanHomeSongRowSpacing / 2,
                                        ),
                                        thickness = 0.5.dp,
                                        color = songListDividerColor(),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HomeModuleId.TOPLIST -> {
                val cardSize = tabletAdaptiveCardWidth(
                    maxWidth = contentWidth,
                    horizontalPadding = horizontalPad,
                    spacing = IanHomeCardSpacing,
                    phoneWidth = 164.dp * scale,
                    tabletVisibleMedium = 2.8f,
                    tabletVisibleWide = 3.5f,
                    tabletVisibleUltraWide = 4.5f,
                    minTabletWidth = 168.dp,
                    maxTabletWidth = 230.dp,
                )
                val count = ceil((contentWidth - horizontalPad * 2).value / (cardSize.value + 12f)).toInt().coerceIn(3, 6) + 1
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glasmioHorizontalEdgeToEdge()
                        .swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
                ) {
                    items(count, contentType = { "shimmer_toplist" }) {
                        SkeletonBox(
                            modifier = Modifier.size(cardSize),
                            shape = ContinuousRoundedRectangle(cardRadius),
                        )
                    }
                }
            }

            HomeModuleId.KNOWS_YOU -> {
                val cardWidth = tabletAdaptiveCardWidth(
                    maxWidth = contentWidth,
                    horizontalPadding = horizontalPad,
                    spacing = IanHomeCardSpacing,
                    phoneWidth = 128.dp * scale,
                    tabletVisibleMedium = 3.3f,
                    tabletVisibleWide = 4.4f,
                    tabletVisibleUltraWide = 5.5f,
                    minTabletWidth = 144.dp,
                    maxTabletWidth = 204.dp,
                )
                val count = ceil((contentWidth - horizontalPad * 2).value / (cardWidth.value + 12f)).toInt().coerceIn(3, 7) + 1
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glasmioHorizontalEdgeToEdge()
                        .swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
                ) {
                    items(count, contentType = { "shimmer_song_card" }) {
                        SkeletonSquareCard(
                            cornerRadius = cardRadius,
                            imageBottomGap = 7.dp,
                            titleLines = 1,
                            titleMinHeight = 18.dp,
                            showSubtitle = true,
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
            }

            HomeModuleId.NEW_RELEASES -> {
                val cardWidth = tabletAdaptiveCardWidth(
                    maxWidth = contentWidth,
                    horizontalPadding = horizontalPad,
                    spacing = IanHomeCardSpacing,
                    phoneWidth = 128.dp * scale,
                    tabletVisibleMedium = 3.3f,
                    tabletVisibleWide = 4.4f,
                    tabletVisibleUltraWide = 5.5f,
                    minTabletWidth = 144.dp,
                    maxTabletWidth = 204.dp,
                )
                val count = ceil((contentWidth - horizontalPad * 2).value / (cardWidth.value + 12f)).toInt().coerceIn(3, 7) + 1
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glasmioHorizontalEdgeToEdge()
                        .swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
                ) {
                    items(count, contentType = { "shimmer_album_card" }) {
                        SkeletonSquareCard(
                            cornerRadius = cardRadius,
                            imageBottomGap = 7.dp,
                            titleLines = 2,
                            titleMinHeight = 36.dp,
                            showSubtitle = true,
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
            }

            HomeModuleId.RECOMMEND_PLAYLIST,
            HomeModuleId.EDITOR_PICKS,
            -> {
                val cardWidth = tabletAdaptiveCardWidth(
                    maxWidth = contentWidth,
                    horizontalPadding = horizontalPad,
                    spacing = IanHomeCardSpacing,
                    phoneWidth = 146.dp * scale,
                    tabletVisibleMedium = 3.2f,
                    tabletVisibleWide = 4.2f,
                    tabletVisibleUltraWide = 5.2f,
                    minTabletWidth = 156.dp,
                    maxTabletWidth = 220.dp,
                )
                val count = ceil((contentWidth - horizontalPad * 2).value / (cardWidth.value + 12f)).toInt().coerceIn(3, 6) + 1
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glasmioHorizontalEdgeToEdge()
                        .swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPad)),
                ) {
                    items(count, contentType = { "shimmer_playlist_card" }) {
                        SkeletonSquareCard(
                            cornerRadius = cardRadius,
                            imageBottomGap = 8.dp,
                            titleLines = 2,
                            titleMinHeight = 36.dp,
                            showSubtitle = false,
                            modifier = Modifier.width(cardWidth),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShimmerCompactSongRow(
    titleFraction: Float = 0.62f,
    subtitleFraction: Float = 0.38f,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkeletonBox(
            modifier = Modifier.size(IanHomeSongCoverSize),
            shape = ContinuousRoundedRectangle(IanHomeSongCoverCornerRadius),
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SkeletonBox(modifier = Modifier.fillMaxWidth(titleFraction).height(13.dp))
            SkeletonBox(modifier = Modifier.fillMaxWidth(subtitleFraction).height(11.dp))
        }
        Spacer(Modifier.width(12.dp))
        SkeletonBox(modifier = Modifier.width(16.dp).height(5.dp), shape = Capsule())
        Spacer(Modifier.width(10.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactSongItem(
    song: Song,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    /** 副标题后缀（如「· 听过 128 次」）。空串表示不显示。 */
    subtitleSuffix: String = "",
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(IanHomeSongCoverCornerRadius) }
    val rowInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidPressFeedback(rowInteraction, pressedScale = 0.978f, pressedAlpha = 0.88f)
            .combinedClickable(
                interactionSource = rowInteraction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val placeholderBg = colors.secondaryContent.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
        Box(
            modifier = Modifier
                .size(IanHomeSongCoverSize)
                .clip(shape)
                .background(placeholderBg)
                .homeArtworkBorder(shape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                symbol = SfSymbol.MusicNote,
                contentDescription = null,
                tint = colors.secondaryContent.copy(alpha = 0.45f),
                size = 20.dp,
            )
            if (song.albumUrl.isNotBlank()) {
                IanAsyncImage(
                    loadingSize = IanSmallArtworkLoadingSize,
                    model = song.albumUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                fontSize = 14.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.Normal,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (subtitleSuffix.isBlank()) song.artist else "${song.artist} · $subtitleSuffix",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onMoreClick != null) {
            SongMoreMenuButton(
                song = song,
                buttonSize = 38.dp,
                iconSize = 16.dp,
                onPlayNow = onClick,
                onAddToPlaylistClick = onMoreClick,
            )
        }
    }
}
