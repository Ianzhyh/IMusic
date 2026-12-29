package com.ianmusica.android.ui.components

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanSmallArtworkLoadingSize
import com.ianmusica.android.R
import com.ianmusica.android.domain.Song
import com.ianmusica.android.theme.color.ColorExtractionUtils
import com.ianmusica.android.theme.glasmioGlassColors
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedPage
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSearchToolbar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 统一歌单 / 榜单 / 专辑 / 自建歌单详情页模板（对照 MeiloX `CommonSongListScreen` + `PlaylistHeader`）：
 * - 自建歌单与在线歌单/榜单/专辑共用完全一致的封面取色背景、方形连续圆角英雄封面与操作行；
 * - 顶栏右侧集成「歌单内搜索」按钮（点击变形为浮层 [GlasmioSearchToolbar]）与 `...` [GlasmioMenu]；
 * - 每首曲目右侧采用 MeiloX 同款 `...` [SongMoreMenuButton] 原地展开液态玻璃菜单；
 * - 支持可选的多选批量管理（自建歌单批量移除）。
 */
@Composable
fun PlaylistDetailTemplate(
    title: String,
    subtitle: String?,
    coverUrl: String?,
    songs: List<Song>,
    isLoading: Boolean,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onAddAllToPlaylist: (() -> Unit)? = null,
    isSaved: Boolean = false,
    onToggleSavePlaylist: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onSongClick: (Song) -> Unit,
    onAddToPlaylist: ((Song) -> Unit)? = null,
    /** 提供时歌曲行内的歌手名可点击（跳转歌手页）。 */
    onArtistClick: ((Song) -> Unit)? = null,
    /** 提供时支持多选批量管理（移除 / 加入歌单 / 下载 / 下一首播放）。 */
    enableSelectionMode: Boolean = false,
    shareUrl: String? = null,
    deepLinkUrl: String? = null,
    onRemoveSelected: ((List<String>) -> Unit)? = null,
    onBatchAddToPlaylist: ((List<Song>) -> Unit)? = null,
    onBatchDownload: ((List<Song>) -> Unit)? = null,
    onBatchPlayNext: ((List<Song>) -> Unit)? = null,
    /** 提供时单曲 `...` 菜单增加红色的「移除」项。 */
    onRemoveSong: ((Song) -> Unit)? = null,
    showTrackIndex: Boolean = true,
    emptyMessage: String? = null,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null,
    /** 可选动态封面浮层：叠加在 1:1 英雄封面卡内（如专辑详情页动态专辑封面）。 */
    coverOverlay: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
    /** 联动外观「全幅沉浸封面」设置：竖屏单栏时顶部全幅封面融入背景并支持下拉等比弹性拉伸。 */
    fullBleedImmersive: Boolean = false,
    /** 提供时在顶栏 `...` 菜单增加「查看评论」入口（支持专辑 BizType=2 / 歌单 BizType=3）。 */
    onOpenComments: (() -> Unit)? = null,
    /** 提供时在顶栏 `...` 菜单增加「调整排序」入口，用户调整后点击「完成」回传完整新序列表。 */
    onReorderTracks: ((List<Song>) -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(bottom = 0.dp),
    modifier: Modifier = Modifier,
) {
    val firstAlbumUrl = coverUrl?.takeIf { it.isNotBlank() } ?: songs.firstOrNull()?.albumUrl
    val coverBg = rememberCoverBackground(coverUrl = firstAlbumUrl, ownerKey = title)
    val parentColors = LocalGlassColors.current
    val playlistAccent = remember(coverBg.seedColor, coverBg.color, coverBg.endColor, parentColors.accent) {
        coverBg.seedColor?.let {
            ColorExtractionUtils.detailAccentColor(it, coverBg.color, coverBg.endColor)
        } ?: parentColors.accent
    }
    val detailColors = remember(parentColors.isDark, playlistAccent) {
        glasmioGlassColors(dark = parentColors.isDark, accent = playlistAccent)
    }
    val colors = detailColors
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isCompactLandscape = isCompactLandscape(configuration.screenWidthDp, configuration.screenHeightDp)
    val settledContentWidthDp = rememberSettledContentWidthDp()
    val useDualPane = shouldUsePlaylistDualPane(settledContentWidthDp, isCompactLandscape)
    val dualPaneMaxCoverWidth = playlistDualPaneMaxCoverDp(configuration.screenHeightDp, isCompactLandscape).dp
    val bottomPadding = contentPadding.calculateBottomPadding()
    val detailButtonBackdrop = rememberCanvasBackdrop { drawRect(coverBg.color) }
    val blurBackdrop = LocalBlurBackdrop.current

    var searchActive by remember(title) { mutableStateOf(false) }
    var searchQuery by remember(title) { mutableStateOf(TextFieldValue()) }
    val searchAnchor = rememberExpandableSearchAnchor()
    val searchShowing = searchActive || searchAnchor.isMorphingOrActive
    var detailMenuExpanded by remember(title) { mutableStateOf(false) }
    var viewerCoverUrl by remember(title) { mutableStateOf<String?>(null) }
    var reorderMode by remember(title) { mutableStateOf(false) }
    var reorderDraft by remember(title) { mutableStateOf<List<Song>>(emptyList()) }
    val selection = rememberSelectionState()
    val context = LocalContext.current
    val canSelect = enableSelectionMode && (
        onRemoveSelected != null ||
            onBatchAddToPlaylist != null ||
            onBatchDownload != null ||
            onBatchPlayNext != null
        )
    val canReorder = onReorderTracks != null && songs.size > 1

    val filteredSongs = remember(songs, searchQuery.text) {
        val q = searchQuery.text.trim().lowercase()
        if (q.isEmpty()) songs else {
            songs.filter {
                it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
            }
        }
    }
    val selectableIds = remember(filteredSongs) { filteredSongs.map { it.id } }

    val detailStateKey = when {
        isLoading -> 0
        errorMessage != null -> 1
        songs.isEmpty() -> 2
        else -> 3
    }

    val listState = rememberLazyListState()
    val reorderKeyPrefix = if (useDualPane) "reorder_wide_" else "reorder_"
    val stableReorderKeys = remember(reorderDraft, reorderKeyPrefix) {
        buildStableReorderKeys(reorderDraft, prefix = reorderKeyPrefix) { it.id }
    }
    val reorderKeyIndexMap = remember(stableReorderKeys) {
        stableReorderKeys.withIndex().associate { it.value to it.index }
    }
    val reorderDragState = rememberLazyColumnDragReorderState(
        listState = listState,
        indexOfKey = { key -> reorderKeyIndexMap[key] },
        onMove = { from, to ->
            reorderDraft = reorderDraft.moveElement(from, to)
        },
    )
    val isSearchingWithQuery = searchActive && searchQuery.text.isNotBlank()
    val useImmersiveHero = fullBleedImmersive && !useDualPane && (detailStateKey == 3 || detailStateKey == 0) && !isSearchingWithQuery && !reorderMode
    val stretchController = rememberDetailTopStretchController()
    LaunchedEffect(listState.isScrollInProgress, useImmersiveHero) {
        if (!listState.isScrollInProgress || !useImmersiveHero) {
            stretchController.settleIfNeeded()
        }
    }
    val headerTopInset = WindowInsets.statusBars.union(WindowInsets.captionBar).asPaddingValues().calculateTopPadding()
    val immersiveImageHeight = remember(settledContentWidthDp, headerTopInset) {
        settledContentWidthDp.dp.coerceIn(340.dp, 460.dp) + headerTopInset * 0.35f
    }
    val immersiveHeroHeight = remember(immersiveImageHeight) {
        immersiveImageHeight + 84.dp
    }
    val titlePosition = remember(title) { IanDetailTitlePosition() }
    val titleProgress = rememberIanDetailTitleProgress(
        position = titlePosition,
        titleItemPassed = { detailStateKey == 3 && listState.firstVisibleItemIndex > 0 },
    )
    val scrollEdge = rememberGlasmioHeaderScrollEdgeState(listState)
    val collapseProvider = remember(detailStateKey, titleProgress, searchShowing, useDualPane, reorderMode) {
        {
            when {
                searchShowing -> 0f
                reorderMode -> 1f
                detailStateKey == 0 && !useDualPane -> 0f
                detailStateKey == 3 && !useDualPane -> titleProgress.value
                else -> 1f
            }
        }
    }
    val edgeProvider = remember(detailStateKey, scrollEdge, searchShowing) {
        {
            if (detailStateKey == 3) {
                if (searchShowing) maxOf(scrollEdge.value, 0.85f) else scrollEdge.value
            } else 0f
        }
    }

    BackHandler(enabled = !searchShowing && (selection.active || reorderMode)) {
        if (reorderMode) reorderMode = false else selection.exit()
    }

    val searchPlaceholder = stringResource(R.string.playlist_search_placeholder)
    val cancelLabel = stringResource(R.string.action_cancel)
    val noMatchingSongsText = stringResource(R.string.lib_no_matching_songs)
    val manageBatchText = stringResource(R.string.playlist_manage_batch)
    val reorderTracksText = stringResource(R.string.playlist_reorder_tracks)
    val reorderHintText = stringResource(R.string.playlist_reorder_hint)
    val viewCommentsText = stringResource(R.string.detail_view_comments)
    val saveToLibraryText = stringResource(R.string.playlist_save_to_library)
    val collectPlaylistText = stringResource(R.string.playlist_collect)
    val uncollectPlaylistText = stringResource(R.string.playlist_uncollect)
    val saveCoverText = stringResource(R.string.playlist_save_cover)
    val refreshText = stringResource(R.string.action_refresh)
    val systemShareText = stringResource(R.string.playlist_share_system)
    val shuffleText = stringResource(R.string.action_shuffle)
    val doneText = stringResource(R.string.home_done)
    val moreDesc = stringResource(R.string.track_more_actions)
    val searchDesc = stringResource(R.string.nav_search)

    CompositionLocalProvider(LocalGlassColors provides detailColors) {
        Box(modifier = modifier.fillMaxSize()) {
        GlasmioPinnedPage(
            title = if (searchShowing) "" else title,
            scrollBarState = if (detailStateKey == 3) listState else null,
            bottomPadding = bottomPadding,
            modifier = Modifier
                .fillMaxSize()
                .then(titlePosition.pageModifier),
            onNavigateBack = if (searchShowing) null else {
                when {
                    reorderMode -> ({ reorderMode = false })
                    selection.active -> ({ selection.exit() })
                    else -> onBack
                }
            },
            navigateBackContentDescription = stringResource(R.string.action_back),
            collapseProgressProvider = collapseProvider,
            topBarBlurProgressProvider = edgeProvider,
            backgroundColor = coverBg.color,
            backgroundBrush = coverBg.brush,
            background = if (useImmersiveHero) {
                {
                    ImmersiveDetailHeroBackdrop(
                        coverUrl = firstAlbumUrl,
                        title = title,
                        heroImageHeight = immersiveImageHeight,
                        backgroundFadeColor = coverBg.color,
                        coverOverlay = coverOverlay,
                        pullPxProvider = { stretchController.visualPullPx },
                        scrollOffsetProvider = {
                            if (listState.firstVisibleItemIndex == 0) {
                                listState.firstVisibleItemScrollOffset.toFloat()
                            } else {
                                Float.MAX_VALUE
                            }
                        },
                        modifier = Modifier.windowInsetsPadding(LocalGlasmioSidebarInsets.current),
                    )
                }
            } else null,
            actions = {
                if (!searchShowing && detailStateKey == 3) {
                    val topBarActionMode = when {
                        reorderMode -> 2
                        selection.active -> 1
                        else -> 0
                    }
                    AnimatedContent(
                        targetState = topBarActionMode,
                        contentAlignment = Alignment.CenterEnd,
                        transitionSpec = {
                            ((androidx.compose.animation.scaleIn(
                                animationSpec = SpringPresets.liquidDroplet(),
                                initialScale = 0.72f,
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f),
                            ) + fadeIn(tween(130))).togetherWith(
                                androidx.compose.animation.scaleOut(
                                    animationSpec = SpringPresets.liquidDroplet(),
                                    targetScale = 0.72f,
                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f),
                                ) + fadeOut(tween(80)),
                            )).using(SizeTransform(clip = false))
                        },
                        label = "DetailTopBarSelectionMorph",
                    ) { actionMode ->
                        if (actionMode == 2) {
                            GlasmioButton(
                                onClick = {
                                    val ordered = reorderDraft
                                    reorderMode = false
                                    onReorderTracks?.invoke(ordered)
                                },
                                style = GlassSurfaceStyle.Navigation,
                            ) {
                                Text(
                                    text = doneText,
                                    style = IosTypography.subheadline,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.accent,
                                )
                            }
                        } else if (actionMode == 1) {
                            GlasmioButton(
                                onClick = { selection.exit() },
                                style = GlassSurfaceStyle.Navigation,
                            ) {
                                Text(
                                    text = doneText,
                                    style = IosTypography.subheadline,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.accent,
                                )
                            }
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlasmioIconButton(
                                    onClick = { searchActive = true },
                                    nativeNavigationFlex = true,
                                    modifier = Modifier.expandableSearchSource(searchAnchor),
                                ) {
                                    SfIcon(
                                        symbol = SfSymbol.Search,
                                        contentDescription = searchDesc,
                                    )
                                }
                                val hasMenuItems = canSelect ||
                                    canReorder ||
                                    onOpenComments != null ||
                                    onToggleSavePlaylist != null ||
                                    onAddAllToPlaylist != null ||
                                    onRefresh != null ||
                                    !firstAlbumUrl.isNullOrBlank() ||
                                    songs.isNotEmpty()
                                if (hasMenuItems) {
                                    val menuCount = 1 + // share
                                        (if (songs.isNotEmpty()) 1 else 0) +
                                        (if (canSelect) 1 else 0) +
                                        (if (canReorder) 1 else 0) +
                                        (if (onOpenComments != null) 1 else 0) +
                                        (if (onToggleSavePlaylist != null || onAddAllToPlaylist != null) 1 else 0) +
                                        (if (onRefresh != null) 1 else 0) +
                                        (if (!firstAlbumUrl.isNullOrBlank()) 1 else 0)
                                    GlasmioMenu(
                                        expanded = detailMenuExpanded,
                                        onExpandedChange = { detailMenuExpanded = it },
                                        itemCount = menuCount,
                                        backdrop = blurBackdrop,
                                        anchor = { onOpen ->
                                            GlasmioIconButton(
                                                onClick = onOpen,
                                                nativeNavigationFlex = true,
                                            ) {
                                                SfIcon(
                                                    symbol = SfSymbol.Ellipsis,
                                                    contentDescription = moreDesc,
                                                )
                                            }
                                        },
                                    ) { childBackdrop, close ->
                                        if (onOpenComments != null) {
                                            GlasmioMenuItem(
                                                title = viewCommentsText,
                                                systemName = "text.bubble",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    onOpenComments()
                                                },
                                            )
                                        }
                                        if (canReorder) {
                                            GlasmioMenuItem(
                                                title = reorderTracksText,
                                                systemName = "arrow.up.arrow.down",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    selection.exit()
                                                    searchActive = false
                                                    reorderDraft = songs
                                                    reorderMode = true
                                                },
                                            )
                                        }
                                        if (canSelect) {
                                            GlasmioMenuItem(
                                                title = manageBatchText,
                                                systemName = "checklist",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    selection.enter()
                                                },
                                            )
                                        }
                                        if (onToggleSavePlaylist != null) {
                                            GlasmioMenuItem(
                                                title = if (isSaved) uncollectPlaylistText else collectPlaylistText,
                                                systemName = if (isSaved) "checkmark" else "plus.rectangle.on.folder",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    onToggleSavePlaylist()
                                                },
                                            )
                                        } else if (onAddAllToPlaylist != null) {
                                            GlasmioMenuItem(
                                                title = saveToLibraryText,
                                                systemName = "plus.rectangle.on.folder",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    onAddAllToPlaylist()
                                                },
                                            )
                                        }
                                        if (onRefresh != null) {
                                            GlasmioMenuItem(
                                                title = refreshText,
                                                systemName = "arrow.clockwise",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    onRefresh()
                                                },
                                            )
                                        }
                                        if (!firstAlbumUrl.isNullOrBlank()) {
                                            GlasmioMenuItem(
                                                title = saveCoverText,
                                                systemName = "square.and.arrow.down",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    viewerCoverUrl = firstAlbumUrl
                                                },
                                            )
                                        }
                                        if (songs.isNotEmpty()) {
                                            GlasmioMenuItem(
                                                title = shuffleText,
                                                systemName = "shuffle",
                                                backdrop = childBackdrop,
                                                onClick = {
                                                    close()
                                                    onShuffleAll()
                                                },
                                            )
                                        }
                                        GlasmioMenuItem(
                                            title = systemShareText,
                                            systemName = "square.and.arrow.up",
                                            backdrop = childBackdrop,
                                            onClick = {
                                                close()
                                                val shareText = if (!shareUrl.isNullOrBlank() && !deepLinkUrl.isNullOrBlank()) {
                                                    context.getString(
                                                        R.string.share_playlist_dual_template,
                                                        title,
                                                        songs.size,
                                                        shareUrl,
                                                        deepLinkUrl,
                                                    )
                                                } else if (!shareUrl.isNullOrBlank()) {
                                                    context.getString(
                                                        R.string.playlist_share_text_template,
                                                        title,
                                                        songs.size,
                                                    ) + "\n" + shareUrl
                                                } else {
                                                    context.getString(
                                                        R.string.playlist_share_text_template,
                                                        title,
                                                        songs.size,
                                                    )
                                                }
                                                com.ianmusica.android.utils.ShareLinkClipboardGuard.markSelfShared(shareText)
                                                val intent = Intent(Intent.ACTION_SEND).apply {
                                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                                    type = "text/plain"
                                                }
                                                runCatching {
                                                    context.startActivity(
                                                        Intent.createChooser(intent, systemShareText),
                                                    )
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
        ) { pageContentPadding ->
            CompositionLocalProvider(
                LocalGlassBackdrop provides detailButtonBackdrop,
                GlasmioLocalGlassBackdrop provides detailButtonBackdrop,
            ) {
                AnimatedContent(
                    targetState = detailStateKey,
                    transitionSpec = {
                        fadeIn(tween(220)).togetherWith(fadeOut(tween(160)))
                    },
                    label = "PlaylistDetailTransition",
                    modifier = Modifier.fillMaxSize(),
                ) { stateKey ->
                    when (stateKey) {
                        0 -> {
                            val shimmerProgress = rememberShimmerProgress()
                            CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                                if (!useDualPane) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(
                                                top = if (useImmersiveHero) 0.dp else pageContentPadding.calculateTopPadding(),
                                                bottom = pageContentPadding.calculateBottomPadding(),
                                            ),
                                    ) {
                                        if (useImmersiveHero) {
                                            ImmersiveDetailHeroForeground(
                                                title = title,
                                                subtitle = subtitle,
                                                songCount = 0,
                                                heroHeight = immersiveHeroHeight,
                                                isSaved = isSaved,
                                                onPlayAll = {},
                                                onShuffleAll = {},
                                                onAddAllToPlaylist = onAddAllToPlaylist,
                                                onToggleSavePlaylist = onToggleSavePlaylist,
                                                onCoverLongClick = null,
                                                titleModifier = Modifier,
                                                isLoading = true,
                                            )
                                        } else {
                                            DetailHeroSection(
                                                title = title,
                                                subtitle = subtitle,
                                                songCount = 0,
                                                coverUrl = firstAlbumUrl,
                                                isSaved = isSaved,
                                                onPlayAll = {},
                                                onShuffleAll = {},
                                                onAddAllToPlaylist = onAddAllToPlaylist,
                                                onToggleSavePlaylist = onToggleSavePlaylist,
                                                onCoverLongClick = null,
                                                coverOverlay = null,
                                                titleModifier = Modifier,
                                                isLoading = true,
                                            )
                                        }
                                        repeat(8) { idx ->
                                            SkeletonSongRow(
                                                showIndex = showTrackIndex,
                                                showDivider = idx < 7,
                                                titleWidthFraction = if (idx % 2 == 0) 0.64f else 0.50f,
                                                subtitleWidthFraction = if (idx % 2 == 0) 0.36f else 0.44f,
                                            )
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(top = pageContentPadding.calculateTopPadding()),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(0.42f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState())
                                                .padding(
                                                    start = 16.dp,
                                                    end = 12.dp,
                                                    bottom = pageContentPadding.calculateBottomPadding(),
                                                ),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            DetailHeroSection(
                                                title = title,
                                                subtitle = subtitle,
                                                songCount = 0,
                                                coverUrl = firstAlbumUrl,
                                                isSaved = isSaved,
                                                onPlayAll = {},
                                                onShuffleAll = {},
                                                onAddAllToPlaylist = onAddAllToPlaylist,
                                                onToggleSavePlaylist = onToggleSavePlaylist,
                                                onCoverLongClick = null,
                                                coverOverlay = null,
                                                maxCoverWidth = 260.dp,
                                                isLoading = true,
                                            )
                                        }
                                        Column(
                                            modifier = Modifier
                                                .weight(0.58f)
                                                .fillMaxHeight()
                                                .verticalScroll(rememberScrollState())
                                                .padding(
                                                    top = 4.dp,
                                                    end = 8.dp,
                                                    bottom = pageContentPadding.calculateBottomPadding(),
                                                ),
                                        ) {
                                            repeat(10) { idx ->
                                                SkeletonSongRow(
                                                    showIndex = showTrackIndex,
                                                    showDivider = idx < 9,
                                                    titleWidthFraction = if (idx % 2 == 0) 0.62f else 0.48f,
                                                    subtitleWidthFraction = if (idx % 2 == 0) 0.34f else 0.42f,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        1 -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    top = pageContentPadding.calculateTopPadding(),
                                    bottom = pageContentPadding.calculateBottomPadding(),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.padding(horizontal = 32.dp),
                            ) {
                                Text(
                                    text = errorMessage.orEmpty(),
                                    style = IosTypography.subheadline,
                                    color = colors.secondaryContent,
                                    textAlign = TextAlign.Center,
                                )
                                if (onRetry != null) {
                                    GlasmioButton(
                                        onClick = onRetry,
                                        emphasis = GlassEmphasis.Prominent,
                                    ) {
                                        Text(stringResource(R.string.action_retry))
                                    }
                                }
                            }
                        }

                        2 -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    top = pageContentPadding.calculateTopPadding(),
                                    bottom = pageContentPadding.calculateBottomPadding(),
                                    start = 32.dp,
                                    end = 32.dp,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = emptyMessage ?: stringResource(R.string.playlist_no_songs),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                                textAlign = TextAlign.Center,
                            )
                        }

                        else -> {
                            if (!useDualPane) {
                                val listHostModifier = if (useImmersiveHero) {
                                    Modifier
                                        .fillMaxSize()
                                        .nestedScroll(stretchController.nestedScrollConnection)
                                } else {
                                    Modifier.fillMaxSize()
                                }
                                Box(modifier = listHostModifier) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(
                                            if (reorderMode) Modifier.blockParentScrollWhileDragging(reorderDragState)
                                            else Modifier,
                                        )
                                        .graphicsLayer {
                                            translationY = if (useImmersiveHero) stretchController.visualPullPx else 0f
                                        },
                                    contentPadding = PaddingValues(
                                        top = if (useImmersiveHero) 0.dp else pageContentPadding.calculateTopPadding(),
                                        bottom = pageContentPadding.calculateBottomPadding(),
                                    ),
                                ) {
                                    if (!isSearchingWithQuery && !reorderMode) {
                                        item(key = "detail-hero") {
                                            if (useImmersiveHero) {
                                                ImmersiveDetailHeroForeground(
                                                    title = title,
                                                    subtitle = subtitle,
                                                    songCount = songs.size,
                                                    heroHeight = immersiveHeroHeight,
                                                    isSaved = isSaved,
                                                    onPlayAll = onPlayAll,
                                                    onShuffleAll = onShuffleAll,
                                                    onAddAllToPlaylist = onAddAllToPlaylist,
                                                    onToggleSavePlaylist = onToggleSavePlaylist,
                                                    onCoverLongClick = firstAlbumUrl?.let { url -> { viewerCoverUrl = url } },
                                                    titleModifier = titlePosition.titleModifier,
                                                )
                                            } else {
                                                DetailHeroSection(
                                                    title = title,
                                                    subtitle = subtitle,
                                                    songCount = songs.size,
                                                    coverUrl = firstAlbumUrl,
                                                    isSaved = isSaved,
                                                    onPlayAll = onPlayAll,
                                                    onShuffleAll = onShuffleAll,
                                                    onAddAllToPlaylist = onAddAllToPlaylist,
                                                    onToggleSavePlaylist = onToggleSavePlaylist,
                                                    onCoverLongClick = firstAlbumUrl?.let { url -> { viewerCoverUrl = url } },
                                                    coverOverlay = coverOverlay,
                                                    titleModifier = titlePosition.titleModifier,
                                                )
                                            }
                                        }
                                    }
                                    if (reorderMode) {
                                        item(key = "detail-reorder-hint") {
                                            Text(
                                                text = reorderHintText,
                                                style = IosTypography.footnote,
                                                color = colors.secondaryContent,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                            )
                                        }
                                        itemsIndexed(
                                            items = reorderDraft,
                                            key = { idx, _ -> stableReorderKeys[idx] },
                                            contentType = { _, _ -> "reorder_song_row" },
                                        ) { index, song ->
                                            val rowKey = stableReorderKeys[index]
                                            ReorderableSongRow(
                                                song = song,
                                                index = index,
                                                itemKey = rowKey,
                                                dragState = reorderDragState,
                                                showDivider = index < reorderDraft.lastIndex && !reorderDragState.isItemActive(rowKey),
                                                modifier = Modifier
                                                    .animateItem(
                                                        placementSpec = if (reorderDragState.isItemActive(rowKey)) null else SpringPresets.liquidSheet(),
                                                    )
                                                    .dragReorderItem(reorderDragState, rowKey),
                                            )
                                        }
                                    } else {
                                    if (selection.active && canSelect) {
                                        item(key = "detail-selection") {
                                            val uniqueSelectableCount = remember(selectableIds) { selectableIds.distinct().size }
                                            SelectionBar(
                                                count = selection.count,
                                                total = filteredSongs.size,
                                                allSelected = uniqueSelectableCount > 0 && selection.count == uniqueSelectableCount,
                                                onToggleSelectAll = {
                                                    if (selection.count == uniqueSelectableCount) selection.clearSelection()
                                                    else selection.selectAll(selectableIds)
                                                },
                                                onExit = { selection.exit() },
                                                modifier = Modifier.padding(
                                                    horizontal = IanHomeRowHorizontalPadding,
                                                    vertical = 6.dp,
                                                ),
                                            ) {
                                                PlaylistBatchActionsRow(
                                                    hasSelection = selection.count > 0,
                                                    selectedSongsProvider = {
                                                        filteredSongs.filter { selection.isSelected(it.id) }
                                                    },
                                                    selectedIdsProvider = { selection.selectedIds.toList() },
                                                    onExitSelection = { selection.exit() },
                                                    onBatchPlayNext = onBatchPlayNext,
                                                    onBatchAddToPlaylist = onBatchAddToPlaylist,
                                                    onBatchDownload = onBatchDownload,
                                                    onRemoveSelected = onRemoveSelected,
                                                )
                                            }
                                        }
                                    }
                                    if (filteredSongs.isEmpty() && isSearchingWithQuery) {
                                        item(key = "detail-no-match") {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 48.dp, horizontal = 32.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = noMatchingSongsText,
                                                    style = IosTypography.subheadline,
                                                    color = colors.secondaryContent,
                                                    textAlign = TextAlign.Center,
                                                )
                                            }
                                        }
                                    } else {
                                        itemsIndexed(
                                            items = filteredSongs,
                                            key = { idx, song -> "${song.id}_$idx" },
                                            contentType = { _, _ -> if (selection.active) "selectable_song" else "song" },
                                        ) { index, song ->
                                            if (selection.active) {
                                                SelectableSongRow(
                                                    song = song,
                                                    selected = selection.isSelected(song.id),
                                                    onToggle = { selection.toggle(song.id) },
                                                    showDivider = index < filteredSongs.lastIndex,
                                                    modifier = Modifier.animateItem(),
                                                )
                                            } else {
                                                SongListItem(
                                                    modifier = Modifier.animateItem(),
                                                    song = song,
                                                    index = if (showTrackIndex && !isSearchingWithQuery) index else null,
                                                    onClick = { onSongClick(song) },
                                                    swipeEnabled = true,
                                                    onLongClick = if (canSelect) {
                                                        {
                                                            selection.enter()
                                                            selection.toggle(song.id)
                                                        }
                                                    } else null,
                                                    onAddToPlaylistClick = onAddToPlaylist?.let { cb -> { cb(song) } },
                                                    onArtistClick = onArtistClick?.let { cb -> { cb(song) } },
                                                    onRemoveClick = onRemoveSong?.let { cb -> { cb(song) } },
                                                    titleColor = colors.content,
                                                    subtitleColor = colors.secondaryContent,
                                                    indexColor = colors.secondaryContent,
                                                    trailingIconColor = colors.secondaryContent,
                                                    showDivider = index < filteredSongs.lastIndex,
                                                )
                                            }
                                        }
                                    }
                                    }
                                }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = pageContentPadding.calculateTopPadding()),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(0.42f)
                                            .fillMaxHeight()
                                            .verticalScroll(rememberScrollState())
                                            .padding(
                                                start = 16.dp,
                                                end = 12.dp,
                                                bottom = pageContentPadding.calculateBottomPadding(),
                                            ),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        DetailHeroSection(
                                            title = title,
                                            subtitle = subtitle,
                                            songCount = if (reorderMode) 0 else songs.size,
                                            coverUrl = firstAlbumUrl,
                                            isSaved = isSaved,
                                            onPlayAll = { if (!reorderMode) onPlayAll() },
                                            onShuffleAll = { if (!reorderMode) onShuffleAll() },
                                            onAddAllToPlaylist = if (reorderMode) null else onAddAllToPlaylist,
                                            onToggleSavePlaylist = if (reorderMode) null else onToggleSavePlaylist,
                                            onCoverLongClick = if (reorderMode) null else firstAlbumUrl?.let { url -> { viewerCoverUrl = url } },
                                            coverOverlay = coverOverlay,
                                            maxCoverWidth = dualPaneMaxCoverWidth,
                                            displaySongCount = songs.size,
                                            modifier = Modifier.graphicsLayer { alpha = if (reorderMode) 0.55f else 1f },
                                        )
                                        if (selection.active && canSelect) {
                                            val uniqueSelectableCount = remember(selectableIds) { selectableIds.distinct().size }
                                            SelectionBar(
                                                count = selection.count,
                                                total = filteredSongs.size,
                                                allSelected = uniqueSelectableCount > 0 && selection.count == uniqueSelectableCount,
                                                onToggleSelectAll = {
                                                    if (selection.count == uniqueSelectableCount) selection.clearSelection()
                                                    else selection.selectAll(selectableIds)
                                                },
                                                onExit = { selection.exit() },
                                                modifier = Modifier.padding(horizontal = 8.dp),
                                            ) {
                                                PlaylistBatchActionsRow(
                                                    hasSelection = selection.count > 0,
                                                    selectedSongsProvider = {
                                                        filteredSongs.filter { selection.isSelected(it.id) }
                                                    },
                                                    selectedIdsProvider = { selection.selectedIds.toList() },
                                                    onExitSelection = { selection.exit() },
                                                    onBatchPlayNext = onBatchPlayNext,
                                                    onBatchAddToPlaylist = onBatchAddToPlaylist,
                                                    onBatchDownload = onBatchDownload,
                                                    onRemoveSelected = onRemoveSelected,
                                                )
                                            }
                                        }
                                    }
                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier
                                            .weight(0.58f)
                                            .fillMaxHeight()
                                            .then(
                                                if (reorderMode) Modifier.blockParentScrollWhileDragging(reorderDragState)
                                                else Modifier,
                                            ),
                                        contentPadding = PaddingValues(
                                            top = 4.dp,
                                            end = 8.dp,
                                            bottom = pageContentPadding.calculateBottomPadding(),
                                        ),
                                    ) {
                                        if (reorderMode) {
                                            item(key = "detail-reorder-hint-wide") {
                                                Text(
                                                    text = reorderHintText,
                                                    style = IosTypography.footnote,
                                                    color = colors.secondaryContent,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                                )
                                            }
                                            itemsIndexed(
                                                items = reorderDraft,
                                                key = { idx, _ -> stableReorderKeys[idx] },
                                                contentType = { _, _ -> "reorder_song_row_wide" },
                                            ) { index, song ->
                                                val rowKey = stableReorderKeys[index]
                                                ReorderableSongRow(
                                                    song = song,
                                                    index = index,
                                                    itemKey = rowKey,
                                                    dragState = reorderDragState,
                                                    showDivider = index < reorderDraft.lastIndex && !reorderDragState.isItemActive(rowKey),
                                                    modifier = Modifier
                                                        .animateItem(
                                                            placementSpec = if (reorderDragState.isItemActive(rowKey)) null else SpringPresets.liquidSheet(),
                                                        )
                                                        .dragReorderItem(reorderDragState, rowKey),
                                                )
                                            }
                                        } else if (filteredSongs.isEmpty() && isSearchingWithQuery) {
                                            item(key = "detail-no-match-wide") {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 48.dp, horizontal = 32.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = noMatchingSongsText,
                                                        style = IosTypography.subheadline,
                                                        color = colors.secondaryContent,
                                                        textAlign = TextAlign.Center,
                                                    )
                                                }
                                            }
                                        } else {
                                            itemsIndexed(
                                                items = filteredSongs,
                                                key = { idx, song -> "${song.id}_wide_$idx" },
                                                contentType = { _, _ -> if (selection.active) "selectable_song_wide" else "song_wide" },
                                            ) { index, song ->
                                                if (selection.active) {
                                                    SelectableSongRow(
                                                        song = song,
                                                        selected = selection.isSelected(song.id),
                                                        onToggle = { selection.toggle(song.id) },
                                                        showDivider = index < filteredSongs.lastIndex,
                                                        modifier = Modifier.animateItem(),
                                                    )
                                                } else {
                                                    SongListItem(
                                                        modifier = Modifier.animateItem(),
                                                        song = song,
                                                        index = if (showTrackIndex && !isSearchingWithQuery) index else null,
                                                        onClick = { onSongClick(song) },
                                                    swipeEnabled = true,
                                                        onLongClick = if (canSelect) {
                                                            {
                                                                selection.enter()
                                                                selection.toggle(song.id)
                                                            }
                                                        } else null,
                                                        onAddToPlaylistClick = onAddToPlaylist?.let { cb -> { cb(song) } },
                                                        onArtistClick = onArtistClick?.let { cb -> { cb(song) } },
                                                        onRemoveClick = onRemoveSong?.let { cb -> { cb(song) } },
                                                        titleColor = colors.content,
                                                        subtitleColor = colors.secondaryContent,
                                                        indexColor = colors.secondaryContent,
                                                        trailingIconColor = colors.secondaryContent,
                                                        showDivider = index < filteredSongs.lastIndex,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── MeiloX 风格浮层歌单内搜索条（原位胶囊形变展开/缩回 + 安全非自采样 CanvasBackdrop）──
        ExpandableTopSearchOverlay(
            visible = searchActive,
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            onDismiss = {
                searchActive = false
                searchQuery = TextFieldValue()
            },
            placeholder = searchPlaceholder,
            cancelLabel = cancelLabel,
            safeBackdrop = detailButtonBackdrop,
            anchor = searchAnchor,
        )

        viewerCoverUrl?.let { url ->
            FullscreenMediaViewerDialog(
                imageUrl = url,
                title = title,
                onDismiss = { viewerCoverUrl = null },
            )
        }
        }
    }
}

@Composable
private fun PlaylistBatchActionsRow(
    hasSelection: Boolean,
    selectedSongsProvider: () -> List<Song>,
    selectedIdsProvider: () -> List<String>,
    onExitSelection: () -> Unit,
    onBatchPlayNext: ((List<Song>) -> Unit)?,
    onBatchAddToPlaylist: ((List<Song>) -> Unit)?,
    onBatchDownload: ((List<Song>) -> Unit)?,
    onRemoveSelected: ((List<String>) -> Unit)?,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        onBatchPlayNext?.let { playNext ->
            SelectionBarButton(
                text = stringResource(R.string.playlist_batch_play_next),
                icon = null,
                sfSymbol = "text.line.first.and.arrowtriangle.forward",
                enabled = hasSelection,
                onClick = {
                    val picked = selectedSongsProvider()
                    if (picked.isNotEmpty()) playNext(picked)
                    onExitSelection()
                },
            )
        }
        onBatchAddToPlaylist?.let { batchAdd ->
            SelectionBarButton(
                text = stringResource(R.string.playlist_batch_add),
                icon = null,
                sfSymbol = "plus.circle",
                enabled = hasSelection,
                onClick = {
                    val picked = selectedSongsProvider()
                    if (picked.isNotEmpty()) batchAdd(picked)
                    onExitSelection()
                },
            )
        }
        onBatchDownload?.let { batchDownload ->
            SelectionBarButton(
                text = stringResource(R.string.playlist_batch_download),
                icon = null,
                sfSymbol = "arrow.down.circle",
                enabled = hasSelection,
                onClick = {
                    val picked = selectedSongsProvider()
                    if (picked.isNotEmpty()) batchDownload(picked)
                    onExitSelection()
                },
            )
        }
        onRemoveSelected?.let { removeSelected ->
            SelectionBarButton(
                text = stringResource(R.string.selection_remove),
                icon = null,
                sfSymbol = "trash",
                danger = true,
                enabled = hasSelection,
                onClick = {
                    removeSelected(selectedIdsProvider())
                    onExitSelection()
                },
            )
        }
    }
}

@Composable
private fun SelectableSongRow(
    song: Song,
    selected: Boolean,
    onToggle: () -> Unit,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val artworkShape = remember { ContinuousRoundedRectangle(6.dp) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SfIcon(
                systemName = if (selected) "checkmark.circle.fill" else "circle",
                contentDescription = null,
                tint = if (selected) colors.accent else colors.tertiaryContent,
                size = 22.dp,
            )
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(artworkShape)
                    .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                    .homeArtworkBorder(artworkShape),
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
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 104.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DetailHeroSection(
    title: String,
    subtitle: String?,
    songCount: Int,
    coverUrl: String?,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onAddAllToPlaylist: (() -> Unit)? = null,
    isSaved: Boolean = false,
    onToggleSavePlaylist: (() -> Unit)? = null,
    onCoverLongClick: (() -> Unit)? = null,
    coverOverlay: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = null,
    titleModifier: Modifier = Modifier,
    maxCoverWidth: Dp = 296.dp,
    isLoading: Boolean = false,
    displaySongCount: Int = songCount,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val coverShape = remember { ContinuousRoundedRectangle(16.dp) }
    val playLabel = stringResource(R.string.player_play)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 22.dp, start = 20.dp, end = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .widthIn(max = maxCoverWidth)
                .aspectRatio(1f)
                .dropShadow(
                    shape = coverShape,
                    shadow = Shadow(
                        radius = 20.dp,
                        color = Color.Black.copy(alpha = 0.22f),
                        offset = DpOffset(0.dp, 6.dp),
                    ),
                )
                .clip(coverShape)
                .background(
                    if (isLoading && coverUrl.isNullOrBlank()) skeletonPlaceholderColor(colors.isDark)
                    else colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f),
                )
                .then(if (isLoading && coverUrl.isNullOrBlank()) Modifier.shimmerEffect() else Modifier)
                .homeArtworkBorder(coverShape)
                .then(
                    if (onCoverLongClick != null) {
                        Modifier.combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onCoverLongClick()
                            },
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!isLoading || !coverUrl.isNullOrBlank()) {
                SfIcon(
                    symbol = SfSymbol.MusicNote,
                    contentDescription = null,
                    tint = colors.secondaryContent.copy(alpha = 0.45f),
                    size = 44.dp,
                )
            }
            if (!coverUrl.isNullOrBlank()) {
                IanAsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            coverOverlay?.invoke(this)
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = title,
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .then(titleModifier),
        )

        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = IosTypography.subheadline,
                color = colors.content.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }

        Spacer(Modifier.height(4.dp))
        if (isLoading) {
            SkeletonBox(
                modifier = Modifier
                    .padding(vertical = 3.dp)
                    .width(56.dp)
                    .height(12.dp),
            )
        } else {
            Text(
                text = stringResource(R.string.playlist_song_count_short_format, displaySongCount),
                style = IosTypography.footnote,
                fontWeight = FontWeight.Medium,
                color = colors.secondaryContent,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(18.dp))

        DetailHeroActionCapsules(
            songCount = songCount,
            isSaved = isSaved,
            onPlayAll = onPlayAll,
            onShuffleAll = onShuffleAll,
            onAddAllToPlaylist = onAddAllToPlaylist,
            onToggleSavePlaylist = onToggleSavePlaylist,
        )
    }
}

@Composable
private fun DetailHeroActionCapsules(
    songCount: Int,
    isSaved: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onAddAllToPlaylist: (() -> Unit)?,
    onToggleSavePlaylist: (() -> Unit)?,
) {
    val colors = LocalGlassColors.current
    val playLabel = stringResource(R.string.player_play)
    val heroBackdrop = GlasmioLocalGlassBackdrop.current
    val rightButtonClick = onToggleSavePlaylist ?: onAddAllToPlaylist

    // 原生 2~3 枚真折射彩色液态玻璃粘连（透明随机 ↔ 高饱和播放 ↔ 可选透明收藏）：静止 8dp 净距，按压触发统一折射液桥
    CompositionLocalProvider(
        LocalIosToolbarActionGroup provides null,
        LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
    ) {
        BottomNavigationContact(
            backdrop = heroBackdrop,
            fillMaxWidth = false,
        ) {
            GlassSurface(
                onClick = onShuffleAll,
                enabled = songCount > 0,
                emphasis = GlassEmphasis.Regular,
                style = GlassSurfaceStyle.Navigation,
                shape = Capsule(),
                backdrop = heroBackdrop,
                nativeNavigationFlex = true,
                modifier = Modifier.size(46.dp),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SfIcon(
                        systemName = "shuffle",
                        contentDescription = stringResource(R.string.action_shuffle),
                        tint = colors.content,
                        size = 19.dp,
                        weight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

            GlassSurface(
                onClick = onPlayAll,
                enabled = songCount > 0,
                emphasis = GlassEmphasis.Prominent,
                style = GlassSurfaceStyle.Navigation,
                shape = Capsule(),
                navigationSurfaceColor = colors.accent,
                backdrop = heroBackdrop,
                nativeNavigationFlex = true,
                modifier = Modifier
                    .height(46.dp)
                    .widthIn(min = 148.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    SfIcon(
                        systemName = "play.fill",
                        contentDescription = null,
                        tint = Color.White,
                        size = 16.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = playLabel,
                        style = IosTypography.headline,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            if (rightButtonClick != null) {
                Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                GlassSurface(
                    onClick = rightButtonClick,
                    enabled = songCount > 0,
                    emphasis = GlassEmphasis.Regular,
                    style = GlassSurfaceStyle.Navigation,
                    shape = Capsule(),
                    backdrop = heroBackdrop,
                    nativeNavigationFlex = true,
                    modifier = Modifier.size(46.dp),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = isSaved,
                            contentAlignment = Alignment.Center,
                            transitionSpec = {
                                ((scaleIn(SpringPresets.liquidPress(), initialScale = 0.55f) + fadeIn(tween(130)))
                                    .togetherWith(scaleOut(SpringPresets.liquidPress(), targetScale = 0.55f) + fadeOut(tween(90))))
                                    .using(SizeTransform(clip = false))
                            },
                            label = "DetailHeroSavedIconMorph",
                        ) { saved ->
                            SfIcon(
                                systemName = if (saved) "checkmark" else "plus",
                                contentDescription = stringResource(
                                    if (saved) R.string.playlist_uncollect else R.string.player_add_to_playlist,
                                ),
                                tint = if (saved) colors.accent else colors.content,
                                size = 19.dp,
                                weight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val DetailHeroRubberBand = 0.55f
private const val DetailHeroUpwardParallax = 0.60f

private fun computeDetailHeroPullPx(rawPullPx: Float, maxVisualPx: Float): Float {
    if (rawPullPx <= 0f || maxVisualPx <= 0f) return 0f
    val cRaw = DetailHeroRubberBand * rawPullPx
    return (cRaw * maxVisualPx) / (maxVisualPx + cRaw)
}

private fun invertDetailHeroPullPx(visualPx: Float, maxVisualPx: Float): Float {
    if (visualPx <= 0f || maxVisualPx <= 0f) return 0f
    val clamped = visualPx.coerceAtMost(maxVisualPx * 0.98f)
    return (clamped * maxVisualPx) / (DetailHeroRubberBand * (maxVisualPx - clamped))
}

private fun computeDetailHeroScale(baseHeightPx: Float, visualPullPx: Float): Float {
    if (baseHeightPx <= 0f || visualPullPx <= 0f) return 1f
    return ((baseHeightPx + visualPullPx) / baseHeightPx).coerceIn(1f, 2.2f)
}

private class DetailTopStretchController(
    private val scope: CoroutineScope,
    private val maxVisualPullPx: Float,
) {
    var visualPullPx by mutableFloatStateOf(0f)
        private set

    private var rawPullPx: Float = 0f
    private var settleJob: Job? = null

    private fun cancelSettle() {
        settleJob?.cancel()
        settleJob = null
    }

    private fun syncRawPull() {
        if (settleJob != null) {
            cancelSettle()
            rawPullPx = invertDetailHeroPullPx(visualPullPx, maxVisualPullPx)
        }
    }

    private fun launchSpringToZero(initialVelocityY: Float = 0f) {
        val startVisual = visualPullPx
        rawPullPx = 0f
        if (startVisual <= 0.5f) {
            cancelSettle()
            visualPullPx = 0f
            return
        }
        cancelSettle()
        val anim = Animatable(startVisual)
        settleJob = scope.launch {
            try {
                anim.animateTo(
                    targetValue = 0f,
                    initialVelocity = (initialVelocityY * 0.10f).coerceIn(-600f, 600f),
                    animationSpec = SpringPresets.liquidSheet(),
                ) {
                    visualPullPx = value.coerceAtLeast(0f)
                }
            } finally {
                if (visualPullPx < 0.5f) visualPullPx = 0f
                settleJob = null
            }
        }
    }

    fun settleIfNeeded() {
        if (settleJob == null && (rawPullPx > 0f || visualPullPx > 0.5f)) {
            launchSpringToZero()
        }
    }

    private fun triggerTopFlingBounce(leftoverVelocityY: Float) {
        if (leftoverVelocityY <= 250f || rawPullPx > 0f) return
        val bouncePeak = ((leftoverVelocityY - 250f) * 0.020f).coerceIn(0f, maxVisualPullPx * 0.24f)
        if (bouncePeak <= 1f) return
        cancelSettle()
        val anim = Animatable(visualPullPx)
        settleJob = scope.launch {
            try {
                anim.animateTo(
                    targetValue = bouncePeak,
                    animationSpec = spring(dampingRatio = 1f, stiffness = 560f),
                ) { visualPullPx = value.coerceAtLeast(0f) }
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = SpringPresets.liquidSheet(),
                ) { visualPullPx = value.coerceAtLeast(0f) }
            } finally {
                if (visualPullPx < 0.5f) visualPullPx = 0f
                settleJob = null
            }
        }
    }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput) syncRawPull()
            if (rawPullPx > 0f && available.y < 0f && source == NestedScrollSource.UserInput) {
                val absorb = minOf(rawPullPx, -available.y)
                rawPullPx = (rawPullPx - absorb).coerceAtLeast(0f)
                visualPullPx = computeDetailHeroPullPx(rawPullPx, maxVisualPullPx)
                return Offset(0f, -absorb)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (available.y > 0f) {
                if (source == NestedScrollSource.UserInput) {
                    syncRawPull()
                    rawPullPx += available.y
                    visualPullPx = computeDetailHeroPullPx(rawPullPx, maxVisualPullPx)
                }
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (rawPullPx > 0f || visualPullPx > 0.5f) {
                launchSpringToZero(available.y)
                return available
            }
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (available.y > 0f) {
                triggerTopFlingBounce(available.y)
                return Velocity(0f, available.y)
            }
            return Velocity.Zero
        }
    }
}

@Composable
private fun rememberDetailTopStretchController(
    maxVisualPull: Dp = 220.dp,
): DetailTopStretchController {
    val scope = rememberCoroutineScope()
    val maxPullPx = with(LocalDensity.current) { maxVisualPull.toPx() }
    return remember(scope, maxPullPx) {
        DetailTopStretchController(scope = scope, maxVisualPullPx = maxPullPx)
    }
}

/**
 * 专辑 / 歌单 / 榜单全幅沉浸封面背板（钉死顶边 y=0，下拉等比放大，上滑 0.6× 视差并在底缘 1:1 裁切融色）。
 */
@Composable
private fun ImmersiveDetailHeroBackdrop(
    coverUrl: String?,
    title: String,
    heroImageHeight: Dp,
    backgroundFadeColor: Color,
    coverOverlay: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)?,
    pullPxProvider: () -> Float,
    scrollOffsetProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .drawWithContent {
                val pull = pullPxProvider().coerceAtLeast(0f)
                val scroll = scrollOffsetProvider().coerceAtLeast(0f)
                val baseH = (heroImageHeight + 1.dp).toPx()
                val visibleBottom = if (pull > 0f) {
                    (baseH + pull).coerceAtMost(size.height)
                } else {
                    (baseH - scroll).coerceIn(0f, size.height)
                }
                if (visibleBottom > 0.5f) {
                    clipRect(left = 0f, top = 0f, right = size.width, bottom = visibleBottom) {
                        this@drawWithContent.drawContent()
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroImageHeight + 1.dp)
                .graphicsLayer {
                    val pull = pullPxProvider().coerceAtLeast(0f)
                    val scroll = scrollOffsetProvider().coerceAtLeast(0f)
                    val baseH = size.height.coerceAtLeast(1f)
                    if (scroll >= baseH && pull <= 0f) {
                        alpha = 0f
                    } else {
                        alpha = 1f
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        val scale = computeDetailHeroScale(baseH, pull)
                        scaleX = scale
                        scaleY = scale
                        translationY = if (pull > 0f || scroll <= 0f) 0f else -scroll * DetailHeroUpwardParallax
                    }
                },
        ) {
            if (!coverUrl.isNullOrBlank()) {
                IanAsyncImage(
                    model = coverUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(backgroundFadeColor),
                )
            }
            coverOverlay?.invoke(this)
        }

        // 顶部柔和暗角（护航顶栏液态玻璃按钮可读性）+ 底部丝滑融入专辑取色背景
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroImageHeight + 1.dp)
                .graphicsLayer {
                    val pull = pullPxProvider().coerceAtLeast(0f)
                    val scroll = scrollOffsetProvider().coerceAtLeast(0f)
                    val baseH = size.height.coerceAtLeast(1f)
                    if (scroll >= baseH && pull <= 0f) {
                        alpha = 0f
                    } else {
                        alpha = 1f
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleY = computeDetailHeroScale(baseH, pull)
                        translationY = if (pull > 0f) 0f else -scroll
                    }
                }
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.26f),
                        0.24f to Color.Transparent,
                        0.58f to Color.Transparent,
                        0.82f to backgroundFadeColor.copy(alpha = 0.78f),
                        1.0f to backgroundFadeColor,
                    ),
                ),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImmersiveDetailHeroForeground(
    title: String,
    subtitle: String?,
    songCount: Int,
    heroHeight: Dp,
    isSaved: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onAddAllToPlaylist: (() -> Unit)?,
    onToggleSavePlaylist: (() -> Unit)?,
    onCoverLongClick: (() -> Unit)?,
    titleModifier: Modifier,
    isLoading: Boolean = false,
) {
    val colors = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .then(
                if (onCoverLongClick != null) {
                    Modifier.combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onCoverLongClick()
                        },
                    )
                } else Modifier,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = IosTypography.title2,
                fontWeight = FontWeight.Bold,
                color = colors.content,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .then(titleModifier),
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = IosTypography.subheadline,
                    color = colors.content.copy(alpha = 0.84f),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            if (isLoading) {
                SkeletonBox(
                    modifier = Modifier
                        .padding(vertical = 3.dp)
                        .width(56.dp)
                        .height(12.dp),
                )
            } else {
                Text(
                    text = stringResource(R.string.playlist_song_count_short_format, songCount),
                    style = IosTypography.footnote,
                    fontWeight = FontWeight.Medium,
                    color = colors.secondaryContent,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            DetailHeroActionCapsules(
                songCount = songCount,
                isSaved = isSaved,
                onPlayAll = onPlayAll,
                onShuffleAll = onShuffleAll,
                onAddAllToPlaylist = onAddAllToPlaylist,
                onToggleSavePlaylist = onToggleSavePlaylist,
            )
        }
    }
}

@Composable
private fun ReorderableSongRow(
    song: Song,
    index: Int,
    itemKey: Any,
    dragState: LazyColumnDragReorderState,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val artworkShape = remember { ContinuousRoundedRectangle(6.dp) }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${index + 1}",
                style = IosTypography.footnote,
                fontWeight = FontWeight.Medium,
                color = colors.secondaryContent,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(24.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(artworkShape)
                    .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                    .homeArtworkBorder(artworkShape),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    symbol = SfSymbol.MusicNote,
                    contentDescription = null,
                    tint = colors.secondaryContent.copy(alpha = 0.45f),
                    size = 18.dp,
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
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DragReorderHandle(
                state = dragState,
                itemKey = itemKey,
                tint = colors.secondaryContent,
            )
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 104.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}
