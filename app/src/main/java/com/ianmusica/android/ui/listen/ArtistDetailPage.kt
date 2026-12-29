package com.ianmusica.android.ui.listen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistAlbumFilter
import com.ianmusica.android.domain.ArtistDetail
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.ArtistWikiFact
import com.ianmusica.android.domain.MvPreview
import com.ianmusica.android.domain.Song
import com.ianmusica.android.theme.color.ColorExtractionUtils
import com.ianmusica.android.theme.color.lighten
import com.ianmusica.android.theme.glasmioGlassColors
import com.ianmusica.android.ui.components.CoverBackground
import com.ianmusica.android.ui.components.IanDetailTitlePosition
import com.ianmusica.android.ui.components.IanHomeCardSpacing
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.LiquidDropletPresence
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.SkeletonBox
import com.ianmusica.android.ui.components.SkeletonMvCard
import com.ianmusica.android.ui.components.SkeletonSongRow
import com.ianmusica.android.ui.components.SkeletonSquareCard
import com.ianmusica.android.ui.components.SongMoreMenuButton
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.TabletReadableMaxWidthDp
import com.ianmusica.android.ui.components.ThemedSegmentedControl
import com.ianmusica.android.ui.components.computeStrokeArcInset
import com.ianmusica.android.ui.components.tabletGridColumns
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.rememberCoverBackground
import com.ianmusica.android.ui.components.rememberIanDetailTitleProgress
import com.ianmusica.android.ui.components.rememberSettledContentWidthDp
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.songListDividerColor
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioPinnedPage
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import java.util.Locale

/**
 * 歌手详情页（沉浸式写真主视觉 + 我们的 Glasmio 液态玻璃美学体系）：
 * - 顶部全幅沉浸式歌手写真渐变融入取色背景 + 大标题 + 真实粉丝数 + 双胶囊「播放全部 / 关注」；
 * - 三分栏导航：「歌曲（总数）」「专辑（总数）」「百科」；
 * - 歌曲分栏内置页内过滤搜索、基于真实听歌历史的「已听进度环」、热门/最新排序切换、VIP/SQ/HR 标签与自动分页加载。
 */
@Composable
fun ArtistDetailPage(
    singermid: String,
    artistName: String,
    initialCoverUrl: String = "",
    viewModel: AlbumArtistViewModel,
    isFollowed: Boolean = false,
    onToggleFollow: (Boolean) -> Unit = {},
    listenedSongmids: Set<String> = emptySet(),
    onBack: () -> Unit,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onOpenAlbum: (AlbumPreview) -> Unit,
    onOpenArtist: (ArtistPreview) -> Unit = {},
    onOpenMv: (MvPreview) -> Unit = {},
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(singermid) { viewModel.loadArtist(singermid, artistName) }
    val state by viewModel.artistState.collectAsStateWithLifecycle()
    val similarArtists by viewModel.similarArtists.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable(singermid) { mutableIntStateOf(0) } // 0=歌曲 1=专辑 2=MV 3=百科
    var songFilterQuery by rememberSaveable(singermid) { mutableStateOf("") }

    val successState = state as? ArtistUiState.Success
    val coverUrl = successState?.detail?.coverUrl?.ifBlank { initialCoverUrl }
        ?: initialCoverUrl.takeIf { it.isNotBlank() }
    val resolvedName = successState?.detail?.name?.ifBlank { artistName } ?: artistName
    val coverBg = rememberCoverBackground(coverUrl = coverUrl, ownerKey = singermid)
    val detailButtonBackdrop = rememberCanvasBackdrop { drawRect(coverBg.color) }
    val parentColors = LocalGlassColors.current
    val artistAccent = remember(coverBg.seedColor, coverBg.color, coverBg.endColor, parentColors.accent) {
        coverBg.seedColor?.let {
            ColorExtractionUtils.detailAccentColor(it, coverBg.color, coverBg.endColor)
        } ?: parentColors.accent
    }
    val detailColors = remember(parentColors.isDark, artistAccent) {
        glasmioGlassColors(dark = parentColors.isDark, accent = artistAccent)
    }
    val colors = detailColors
    val heroTitleColor = remember(colors.accent, colors.isDark) {
        artistHeroTitleColor(colors.accent, colors.isDark)
    }
    val configuration = LocalConfiguration.current
    val compactLandscape = com.ianmusica.android.ui.components.isCompactLandscape(
        configuration.screenWidthDp,
        configuration.screenHeightDp,
    )
    // 内容稳态可用宽度（零侧边栏动画逐帧重组）：常规平板 >= 840dp，手机紧凑横屏 >= 640dp 启用优雅双栏
    val contentWidthDp = rememberSettledContentWidthDp()
    val useDualPane = com.ianmusica.android.ui.components.shouldUseArtistDualPane(contentWidthDp, compactLandscape)
    // 双栏时按右栏实际宽度算列数；单栏时按整块内容宽度算。
    val columns = tabletGridColumns(
        if (useDualPane) (contentWidthDp * 0.62f).toInt() else contentWidthDp,
    )
    val mvColumns = if (columns >= 4) 3 else 2

    val listState = rememberLazyListState()
    val singlePaneStretch = rememberArtistTopStretchController()
    // 兜底：若系统弹窗等中断拖动导致 onPreFling 未触发，滚动静止时立即弹性归零
    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) {
            singlePaneStretch.settleIfNeeded()
        }
    }
    // 紧凑横屏（< 480dp）压缩写真高度，确保左栏写真 + 标题 + 播放/关注同屏可见不挤出视口
    val baseHeroPortraitDp = remember(configuration.screenHeightDp, compactLandscape) {
        if (compactLandscape) {
            (configuration.screenHeightDp * 0.42f).coerceIn(136f, 184f).dp
        } else if (configuration.screenHeightDp < 480) {
            (configuration.screenHeightDp * 0.48f).coerceIn(180f, 240f).dp
        } else {
            320.dp
        }
    }
    // 计算与 GlasmioPinnedPage.contentPadding.calculateTopPadding() 等价的头部安全高，
    // 让单栏写真放在 GlasmioPinnedPage.background（GlasmioOverscrollHost 之外）也能严丝合缝对齐
    val headerTopInset = WindowInsets.statusBars.union(WindowInsets.captionBar).asPaddingValues().calculateTopPadding()
    val singlePaneHeroHeight = baseHeroPortraitDp + headerTopInset + 72.dp
    val titlePosition = remember(singermid) { IanDetailTitlePosition() }
    val titleProgress = rememberIanDetailTitleProgress(
        position = titlePosition,
        titleItemPassed = { successState != null && listState.firstVisibleItemIndex > 0 },
    )
    val scrollEdge = rememberGlasmioHeaderScrollEdgeState(listState)
    val isLoadingArtist = state is ArtistUiState.Loading
    val collapseProvider = remember(successState != null, isLoadingArtist, titleProgress, useDualPane) {
        {
            when {
                useDualPane -> 1f
                isLoadingArtist -> 0f
                successState != null -> titleProgress.value
                else -> 1f
            }
        }
    }
    val edgeProvider = remember(successState != null, scrollEdge) {
        { if (successState != null) scrollEdge.value else 0f }
    }

    // 歌曲分页触底哨兵
    val songsCount = successState?.songs?.size ?: 0
    val shouldLoadMore by remember(selectedTab, songsCount, songFilterQuery) {
        derivedStateOf {
            if (selectedTab != 0 || songsCount == 0 || songFilterQuery.isNotBlank()) return@derivedStateOf false
            val totalItems = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= (totalItems - 4).coerceAtLeast(0)
        }
    }
    LaunchedEffect(
        shouldLoadMore,
        songsCount,
        successState?.songsExhausted,
        successState?.songsLoading,
        successState?.sortOrder,
    ) {
        val s = successState ?: return@LaunchedEffect
        if (shouldLoadMore && !s.songsExhausted && !s.songsLoading) {
            viewModel.loadArtistSongsPage(singermid, s.detail.name, nextPage = true, order = s.sortOrder)
        }
    }

    // 歌手 MV 分页触底哨兵（基于真实 totalItemsCount，平板 3 列与手机 2 列均精准触发）
    val mvsCount = successState?.mvs?.size ?: 0
    val shouldLoadMoreMvs by remember(selectedTab, mvsCount) {
        derivedStateOf {
            if (selectedTab != 2 || mvsCount == 0) return@derivedStateOf false
            val totalItems = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= (totalItems - 2).coerceAtLeast(0)
        }
    }
    LaunchedEffect(
        selectedTab,
        shouldLoadMoreMvs,
        mvsCount,
        successState?.mvsExhausted,
        successState?.mvsLoading,
    ) {
        val s = successState ?: return@LaunchedEffect
        if (selectedTab == 2 && s.mvs.isEmpty() && !s.mvsExhausted && !s.mvsLoading) {
            viewModel.loadArtistMvsPage(singermid, s.detail.name, nextPage = false)
        } else if (shouldLoadMoreMvs && !s.mvsExhausted && !s.mvsLoading) {
            viewModel.loadArtistMvsPage(singermid, s.detail.name, nextPage = true)
        }
    }

    CompositionLocalProvider(LocalGlassColors provides detailColors) {
        GlasmioPinnedPage(
            title = resolvedName,
            scrollBarState = if (successState != null) listState else null,
            bottomPadding = bottomPadding,
            modifier = modifier.then(titlePosition.pageModifier),
            onNavigateBack = onBack,
            navigateBackContentDescription = stringResource(R.string.action_back),
            collapseProgressProvider = collapseProvider,
            topBarBlurProgressProvider = edgeProvider,
            backgroundColor = coverBg.color,
            backgroundBrush = coverBg.brush,
            titleColor = heroTitleColor,
            background = if (!useDualPane && (successState != null || (isLoadingArtist && !coverUrl.isNullOrBlank()))) {
                {
                    // 单栏写真直接托管在 GlasmioPinnedPage.background（位于 GlasmioOverscrollHost 之外）：
                    // 1. 严格钉死屏幕顶边 y = 0，下拉时等比拉大绝不留顶空；
                    // 2. 正常上滑时以 0.6× 慢速视差滚出，底缘随列表 1:1 裁切与渐隐，绝不漏到歌曲背后；
                    // 3. 位于 pageBackdrop 录制层内，顶部返回玻璃球与渐进模糊仍真实折射写真。
                    ArtistStretchyHeroBackdrop(
                        coverUrl = coverUrl.orEmpty(),
                        artistName = resolvedName,
                        heroHeight = singlePaneHeroHeight,
                        backgroundFadeColor = coverBg.color,
                        pullPxProvider = { if (successState != null) singlePaneStretch.visualPullPx else 0f },
                        scrollOffsetProvider = {
                            if (successState == null) 0f
                            else if (listState.firstVisibleItemIndex == 0) {
                                listState.firstVisibleItemScrollOffset.toFloat()
                            } else {
                                Float.MAX_VALUE
                            }
                        },
                        modifier = Modifier.windowInsetsPadding(LocalGlasmioSidebarInsets.current),
                    )
                }
            } else null,
        ) { pageContentPadding ->
        CompositionLocalProvider(
            LocalGlassBackdrop provides detailButtonBackdrop,
            GlasmioLocalGlassBackdrop provides detailButtonBackdrop,
        ) {
            val artistStateKey = when (state) {
                is ArtistUiState.Loading -> 0
                is ArtistUiState.Error -> 1
                is ArtistUiState.Success -> 2
            }
            AnimatedContent(
                targetState = artistStateKey,
                transitionSpec = { fadeIn(tween(240)).togetherWith(fadeOut(tween(150))) },
                label = "ArtistDetailStateCrossfade",
            ) { statePhase ->
                when (statePhase) {
                    0 -> {
                        val shimmerProgress = rememberShimmerProgress()
                        val loadingHeroHeight = baseHeroPortraitDp + pageContentPadding.calculateTopPadding()
                        CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                            if (useDualPane) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(0.38f)
                                            .fillMaxHeight()
                                            .clipToBounds(),
                                    ) {
                                        if (!coverUrl.isNullOrBlank()) {
                                            ArtistStretchyHeroBackdrop(
                                                coverUrl = coverUrl,
                                                artistName = resolvedName,
                                                heroHeight = loadingHeroHeight,
                                                backgroundFadeColor = coverBg.color,
                                                pullPxProvider = { 0f },
                                                scrollOffsetProvider = { 0f },
                                            )
                                        }
                                        ArtistLoadingHeroPlaceholder(
                                            artistName = resolvedName,
                                            heroHeight = loadingHeroHeight,
                                            heroTitleColor = heroTitleColor,
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(0.62f)
                                            .fillMaxHeight()
                                            .verticalScroll(rememberScrollState())
                                            .padding(
                                                top = pageContentPadding.calculateTopPadding() + 8.dp,
                                                bottom = pageContentPadding.calculateBottomPadding() + 16.dp,
                                            ),
                                    ) {
                                        SkeletonBox(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 10.dp)
                                                .height(36.dp),
                                            shape = Capsule(),
                                        )
                                        repeat(9) { idx ->
                                            SkeletonSongRow(
                                                showIndex = true,
                                                artworkSize = 46.dp,
                                                artworkCornerRadius = 7.dp,
                                                showDivider = idx < 8,
                                                titleWidthFraction = if (idx % 2 == 0) 0.58f else 0.44f,
                                                subtitleWidthFraction = if (idx % 2 == 0) 0.34f else 0.42f,
                                            )
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(bottom = pageContentPadding.calculateBottomPadding() + 16.dp),
                                ) {
                                    ArtistLoadingHeroPlaceholder(
                                        artistName = resolvedName,
                                        heroHeight = loadingHeroHeight,
                                        heroTitleColor = heroTitleColor,
                                    )
                                    SkeletonBox(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 10.dp)
                                            .height(36.dp),
                                        shape = Capsule(),
                                    )
                                    repeat(7) { idx ->
                                        SkeletonSongRow(
                                            showIndex = true,
                                            artworkSize = 46.dp,
                                            artworkCornerRadius = 7.dp,
                                            showDivider = idx < 6,
                                            titleWidthFraction = if (idx % 2 == 0) 0.62f else 0.48f,
                                            subtitleWidthFraction = if (idx % 2 == 0) 0.36f else 0.44f,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        val errMsg = (state as? ArtistUiState.Error)?.message.orEmpty()
                        Box(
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
                                    text = errMsg.ifEmpty { stringResource(R.string.artist_load_failed) },
                                    style = IosTypography.subheadline,
                                    color = colors.secondaryContent,
                                    textAlign = TextAlign.Center,
                                )
                                GlasmioButton(
                                    onClick = { viewModel.loadArtist(singermid, artistName) },
                                    emphasis = GlassEmphasis.Prominent,
                                ) {
                                    Text(stringResource(R.string.action_retry))
                                }
                            }
                        }
                    }

                    else -> {
                        val s = state as? ArtistUiState.Success ?: return@AnimatedContent
                    val detail: ArtistDetail = s.detail
                    val allSongs: List<Song> = s.songs
                    val filteredSongs = remember(allSongs, songFilterQuery) {
                        val q = songFilterQuery.trim().lowercase()
                        if (q.isEmpty()) allSongs
                        else allSongs.filter {
                            it.title.lowercase().contains(q) || it.albumName.lowercase().contains(q)
                        }
                    }
                    val albums: List<AlbumPreview> = detail.albums
                    val listenedCount = remember(allSongs, listenedSongmids) {
                        if (allSongs.isEmpty() || listenedSongmids.isEmpty()) 0
                        else allSongs.count { it.id in listenedSongmids }
                    }
                    val listenedRatio = if (allSongs.isNotEmpty()) {
                        (listenedCount.toFloat() / allSongs.size.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    val songsTabLabel = buildString {
                        append(stringResource(R.string.search_tab_songs))
                        val cnt = maxOf(detail.totalSongs, allSongs.size)
                        if (cnt > 0) append(" $cnt")
                    }
                    val albumsTabLabel = buildString {
                        append(stringResource(R.string.album_label))
                        val cnt = maxOf(detail.totalAlbums, albums.size)
                        if (cnt > 0) append(" $cnt")
                    }
                    val mvsTabLabel = buildString {
                        append("MV")
                        val cnt = maxOf(s.mvsTotal, s.mvs.size)
                        if (cnt > 0) append(" $cnt")
                    }
                    val wikiTabLabel = stringResource(R.string.artist_tab_wiki)
                    val renderArtistTabItems: LazyListScope.() -> Unit = {
                        artistDetailTabItems(
                            selectedTab = selectedTab,
                            detail = detail,
                            songsState = s,
                            filteredSongs = filteredSongs,
                            allSongs = allSongs,
                            albums = albums,
                            columns = columns,
                            listenedRatio = listenedRatio,
                            listenedSongmids = listenedSongmids,
                            songFilterQuery = songFilterQuery,
                            onSongFilterChange = { songFilterQuery = it },
                            onToggleSortOrder = {
                                val nextOrder = if (s.sortOrder == AlbumArtistViewModel.SORT_HOT) {
                                    AlbumArtistViewModel.SORT_LATEST
                                } else {
                                    AlbumArtistViewModel.SORT_HOT
                                }
                                viewModel.setArtistSortOrder(singermid, detail.name, nextOrder)
                            },
                            onShuffleFiltered = {
                                if (filteredSongs.isNotEmpty()) {
                                    onPlayAll(filteredSongs.shuffled(), 0)
                                }
                            },
                            onPlaySong = { idx -> onPlayAll(filteredSongs, idx) },
                            onAddToPlaylist = onAddToPlaylist,
                            onSelectAlbumFilter = { filterType ->
                                viewModel.setArtistAlbumFilter(singermid, detail.name, filterType)
                            },
                            onOpenAlbum = onOpenAlbum,
                            onOpenMv = onOpenMv,
                            similarArtists = similarArtists,
                            onOpenArtist = onOpenArtist,
                            coverBg = coverBg,
                            colors = colors,
                        )
                    }

                    val heroHeight = baseHeroPortraitDp + pageContentPadding.calculateTopPadding()
                    if (useDualPane) {
                        val leftScrollState = rememberScrollState()
                        val leftStretch = rememberArtistTopStretchController()
                        LaunchedEffect(leftScrollState.isScrollInProgress) {
                            if (!leftScrollState.isScrollInProgress) {
                                leftStretch.settleIfNeeded()
                            }
                        }
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(0.38f)
                                    .fillMaxHeight()
                                    .clipToBounds()
                                    .nestedScroll(leftStretch.nestedScrollConnection),
                            ) {
                                ArtistStretchyHeroBackdrop(
                                    coverUrl = detail.coverUrl,
                                    artistName = detail.name,
                                    heroHeight = heroHeight,
                                    backgroundFadeColor = coverBg.color,
                                    pullPxProvider = { leftStretch.visualPullPx },
                                    scrollOffsetProvider = { leftScrollState.value.toFloat() },
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(leftScrollState)
                                        .graphicsLayer {
                                            translationY = leftStretch.visualPullPx
                                        }
                                        .padding(bottom = pageContentPadding.calculateBottomPadding() + 16.dp),
                                ) {
                                    ArtistHeroForeground(
                                        detail = detail,
                                        heroHeight = heroHeight,
                                        heroTitleColor = heroTitleColor,
                                        backgroundFadeColor = coverBg.color,
                                        isFollowed = isFollowed,
                                        hasSongs = allSongs.isNotEmpty(),
                                        titleModifier = Modifier,
                                        onPlayAll = { if (allSongs.isNotEmpty()) onPlayAll(allSongs, 0) },
                                        onToggleFollow = { onToggleFollow(!isFollowed) },
                                    )
                                }
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .weight(0.62f)
                                    .fillMaxHeight(),
                                contentPadding = PaddingValues(
                                    top = pageContentPadding.calculateTopPadding() + 8.dp,
                                    bottom = pageContentPadding.calculateBottomPadding() + 16.dp,
                                ),
                            ) {
                                item(key = "artist-tabs-wide", contentType = "artist_tabs") {
                                    ArtistThemeSegmentedTabs(
                                        items = listOf(
                                            0 to songsTabLabel,
                                            1 to albumsTabLabel,
                                            2 to mvsTabLabel,
                                            3 to wikiTabLabel,
                                        ),
                                        selected = selectedTab,
                                        onSelected = { selectedTab = it },
                                        backdrop = detailButtonBackdrop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 10.dp),
                                    )
                                }
                                renderArtistTabItems()
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(singlePaneStretch.nestedScrollConnection),
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        translationY = singlePaneStretch.visualPullPx
                                    },
                                contentPadding = PaddingValues(bottom = pageContentPadding.calculateBottomPadding() + 16.dp),
                            ) {
                                // ── 1. 歌手名称 / 粉丝信息 / 双胶囊操作前景（随下拉与放大后的写真底缘严丝合缝下移）──
                                item(key = "artist-immersive-hero", contentType = "artist_hero") {
                                    ArtistHeroForeground(
                                        detail = detail,
                                        heroHeight = heroHeight,
                                        heroTitleColor = heroTitleColor,
                                        backgroundFadeColor = coverBg.color,
                                        isFollowed = isFollowed,
                                        hasSongs = allSongs.isNotEmpty(),
                                        titleModifier = titlePosition.titleModifier,
                                        onPlayAll = { if (allSongs.isNotEmpty()) onPlayAll(allSongs, 0) },
                                        onToggleFollow = { onToggleFollow(!isFollowed) },
                                    )
                                }

                                // ── 2. 歌曲 / 专辑 / 百科 三分栏（使用歌手封面主题色，拒绝默认冷灰） ──
                                item(key = "artist-tabs", contentType = "artist_tabs") {
                                    ArtistThemeSegmentedTabs(
                                        items = listOf(
                                            0 to songsTabLabel,
                                            1 to albumsTabLabel,
                                            2 to mvsTabLabel,
                                            3 to wikiTabLabel,
                                        ),
                                        selected = selectedTab,
                                        onSelected = { selectedTab = it },
                                        backdrop = detailButtonBackdrop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 10.dp),
                                    )
                                }

                                renderArtistTabItems()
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

private fun LazyListScope.artistDetailTabItems(
    selectedTab: Int,
    detail: ArtistDetail,
    songsState: ArtistUiState.Success,
    filteredSongs: List<Song>,
    allSongs: List<Song>,
    albums: List<AlbumPreview>,
    columns: Int,
    listenedRatio: Float,
    listenedSongmids: Set<String>,
    songFilterQuery: String,
    onSongFilterChange: (String) -> Unit,
    onToggleSortOrder: () -> Unit,
    onShuffleFiltered: () -> Unit,
    onPlaySong: (Int) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onSelectAlbumFilter: (Int) -> Unit = {},
    onOpenAlbum: (AlbumPreview) -> Unit,
    onOpenMv: (MvPreview) -> Unit = {},
    similarArtists: List<ArtistPreview> = emptyList(),
    onOpenArtist: (ArtistPreview) -> Unit = {},
    coverBg: CoverBackground,
    colors: io.github.neoruaa.glasmio.core.GlassColors,
) {
    when (selectedTab) {
        // ── Tab 0: 歌曲列表（页内搜索 + 已听进度环 + 热门/最新排序）──
        0 -> {
            item(key = "artist-song-controls", contentType = "song_controls") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // 歌手页内快捷搜歌胶囊
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(Capsule())
                            .background(colors.content.copy(alpha = if (colors.isDark) 0.10f else 0.07f))
                            .border(0.5.dp, colors.content.copy(alpha = 0.10f), Capsule())
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SfIcon(
                            symbol = SfSymbol.Search,
                            contentDescription = null,
                            tint = colors.secondaryContent,
                            size = 15.dp,
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            BasicTextField(
                                value = songFilterQuery,
                                onValueChange = onSongFilterChange,
                                singleLine = true,
                                textStyle = IosTypography.subheadline.copy(color = colors.content),
                                cursorBrush = SolidColor(colors.accent),
                                decorationBox = { inner ->
                                    if (songFilterQuery.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.artist_search_songs_placeholder),
                                            style = IosTypography.subheadline,
                                            color = colors.secondaryContent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    inner()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        LiquidDropletPresence(visible = songFilterQuery.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { onSongFilterChange("") },
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon("xmark.circle.fill", null, tint = colors.tertiaryContent, size = 16.dp)
                            }
                        }
                    }

                    // 已听进度环 + 热门/最新排序 + 随机播放
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 左组按内容宽度排，不设 weight —— 之前给左组加 weight(1f) 会把它压成竖排
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ListenedProgressRing(
                                progress = listenedRatio,
                                color = colors.accent,
                                trackColor = colors.content.copy(alpha = 0.14f),
                            )
                            val progressLabel = if (allSongs.isNotEmpty()) {
                                val pct = String.format(Locale.US, "%.1f%%", listenedRatio * 100f)
                                stringResource(R.string.artist_listened_progress, pct)
                            } else {
                                stringResource(R.string.artist_listened_progress, "0%")
                            }
                            Text(
                                text = progressLabel,
                                style = IosTypography.footnote,
                                fontWeight = FontWeight.Medium,
                                color = colors.content,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }

                        // 弹性空白把右侧胶囊组推到屏幕右边
                        Spacer(Modifier.weight(1f))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // 「热门/最新」胶囊 ↔ 随机播放球：必须走 BottomNavigationContact + GlassSurface，
                            // 才是真正的液态玻璃（折射 + 长按水滴粘连）。
                            // 之前用 GlasmioButton / GlasmioIconButton —— 那是普通按钮，没有折射、
                            // 不参与粘连，看起来就像「叠了一层」且不会浮起换色。
                            val sortBackdrop = rememberCanvasBackdrop { drawRect(coverBg.color) }
                            val density = LocalDensity.current
                            // 胶囊组宽度：文字胶囊 + 8dp 水滴间距 + 36dp 球。
                            // 用固定值而非 wrap —— BottomNavigationContact 会占满约束宽度，
                            // 不给它上限就会把 Spacer(weight(1f)) 挤没，胶囊组始终贴左。
                            val sortLabelStyle = IosTypography.footnote.copy(fontWeight = FontWeight.SemiBold)
                            val textMeasurer = rememberTextMeasurer()
                            val hotSortLabel = stringResource(R.string.artist_sort_hot)
                            val latestSortLabel = stringResource(R.string.artist_sort_latest)
                            val sortCapsuleWidth = remember(textMeasurer, density.density, density.fontScale, hotSortLabel, latestSortLabel) {
                                val hotWidth = textMeasurer.measure(
                                    AnnotatedString(hotSortLabel),
                                    style = sortLabelStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                ).size.width
                                val latestWidth = textMeasurer.measure(
                                    AnnotatedString(latestSortLabel),
                                    style = sortLabelStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                ).size.width
                                with(density) {
                                    maxOf(hotWidth, latestWidth).toDp() + 12.dp * 2 + 3.dp + 11.dp + 8.dp + 36.dp
                                }
                            }
                            CompositionLocalProvider(
                                LocalIosToolbarActionGroup provides null,
                                LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
                            ) {
                                // 必须显式限定宽度：BottomNavigationContact 内部用 Box + layout
                                // 返回 constraints.maxWidth，会占满整行剩余空间，把上面的
                                // Spacer(weight(1f)) 挤没 —— 表现为胶囊组始终贴左。
                                // 文字胶囊（12dp 边距 + 2 字 + 图标）+ 8dp 间距 + 36dp 球
                                BottomNavigationContact(
                                    backdrop = sortBackdrop,
                                    modifier = Modifier.width(sortCapsuleWidth),
                                ) {
                                    GlassSurface(
                                        onClick = onToggleSortOrder,
                                        emphasis = GlassEmphasis.Regular,
                                        style = GlassSurfaceStyle.Navigation,
                                        shape = Capsule(),
                                        backdrop = sortBackdrop,
                                        nativeNavigationFlex = true,
                                        modifier = Modifier.height(36.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(
                                                text = if (songsState.sortOrder == AlbumArtistViewModel.SORT_HOT) {
                                                    stringResource(R.string.artist_sort_hot)
                                                } else {
                                                    stringResource(R.string.artist_sort_latest)
                                                },
                                                style = IosTypography.footnote.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                ),
                                                color = colors.content,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                            SfIcon(
                                                systemName = "arrow.up.arrow.down",
                                                contentDescription = null,
                                                tint = colors.secondaryContent,
                                                size = 11.dp,
                                            )
                                        }
                                    }

                                    Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                                    GlassSurface(
                                        onClick = onShuffleFiltered,
                                        emphasis = GlassEmphasis.Regular,
                                        style = GlassSurfaceStyle.Navigation,
                                        shape = Capsule(),
                                        backdrop = sortBackdrop,
                                        nativeNavigationFlex = true,
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            SfIcon(
                                                systemName = "shuffle",
                                                contentDescription = stringResource(R.string.action_shuffle),
                                                tint = colors.content,
                                                size = 16.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (filteredSongs.isEmpty() && songsState.songsLoading) {
                item(key = "songs-loading", contentType = "loading") {
                    val shimmerProgress = rememberShimmerProgress()
                    CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            repeat(7) { idx ->
                                SkeletonSongRow(
                                    showIndex = true,
                                    artworkSize = 46.dp,
                                    artworkCornerRadius = 7.dp,
                                    showDivider = idx < 6,
                                    titleWidthFraction = if (idx % 2 == 0) 0.60f else 0.46f,
                                    subtitleWidthFraction = if (idx % 2 == 0) 0.36f else 0.44f,
                                )
                            }
                        }
                    }
                }
            } else if (filteredSongs.isEmpty()) {
                item(key = "songs-empty", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (songFilterQuery.isNotBlank()) stringResource(R.string.lib_no_matching_songs)
                            else stringResource(R.string.artist_songs_empty),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = filteredSongs,
                    key = { idx, song -> "asong_${song.id}_$idx" },
                    contentType = { _, _ -> "artist_song_row" },
                ) { index, song ->
                    ArtistSongRow(
                        song = song,
                        index = index + 1,
                        isListened = song.id in listenedSongmids,
                        showDivider = index < filteredSongs.lastIndex,
                        onClick = { onPlaySong(index) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                    )
                }
                if (songsState.songsLoading) {
                    item(key = "songs-loading-more", contentType = "loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            IanProgressIndicator(color = colors.secondaryContent, size = 20.dp)
                        }
                    }
                }
            }
        }

        // ── Tab 1: 专辑网格（支持按 全部 / 录音室 / 现场 / EP 筛选）──
        1 -> {
            val activeFilter = songsState.albumFilterType
            val displayedAlbums = if (activeFilter == ArtistAlbumFilter.ALL) {
                albums
            } else {
                songsState.filteredAlbums ?: emptyList()
            }
            item(key = "artist-album-filter", contentType = "album_filter") {
                val filterChips = listOf(
                    ArtistAlbumFilter.ALL to R.string.artist_album_filter_all,
                    ArtistAlbumFilter.STUDIO to R.string.artist_album_filter_studio,
                    ArtistAlbumFilter.LIVE to R.string.artist_album_filter_live,
                    ArtistAlbumFilter.EP to R.string.artist_album_filter_ep,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    filterChips.forEach { (filterId, labelRes) ->
                        val selected = activeFilter == filterId
                        val bgColor = if (selected) {
                            colors.accent
                        } else {
                            colors.content.copy(alpha = if (colors.isDark) 0.10f else 0.07f)
                        }
                        val textColor = if (selected) Color.White else colors.content
                        Box(
                            modifier = Modifier
                                .clip(Capsule())
                                .background(bgColor)
                                .clickable(role = Role.Tab) { onSelectAlbumFilter(filterId) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = IosTypography.footnote,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = textColor,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
            if (songsState.albumsLoading) {
                item(key = "albums-loading", contentType = "loading") {
                    val shimmerProgress = rememberShimmerProgress()
                    CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            repeat(2) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                                ) {
                                    repeat(columns) {
                                        SkeletonSquareCard(
                                            cornerRadius = 10.dp,
                                            titleLines = 1,
                                            showSubtitle = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (displayedAlbums.isEmpty()) {
                item(key = "albums-empty", contentType = "empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.artist_albums_empty),
                            style = IosTypography.subheadline,
                            color = colors.secondaryContent,
                        )
                    }
                }
            } else {
                val albumRows = displayedAlbums.chunked(columns)
                itemsIndexed(
                    items = albumRows,
                    key = { rowIdx, row -> "alb_row_${activeFilter}_${row.first().id}_$rowIdx" },
                    contentType = { _, _ -> "album_row" },
                ) { _, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = IanHomeRowHorizontalPadding,
                                vertical = 8.dp,
                            ),
                        horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                    ) {
                        row.forEach { album ->
                            ArtistAlbumGridCard(
                                album = album,
                                onClick = { onOpenAlbum(album) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size < columns) {
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        // ── Tab 2: 歌手 MV 网格（直连 MvService.MvInfoProServer.GetSingerMvList）──
        2 -> {
            val mvs = songsState.mvs
            val mvColumns = if (columns >= 4) 3 else 2
            when {
                mvs.isEmpty() && songsState.mvsLoading -> {
                    item(key = "mvs-loading", contentType = "loading") {
                        val shimmerProgress = rememberShimmerProgress()
                        CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                repeat(2) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        repeat(mvColumns) {
                                            SkeletonMvCard(
                                                modifier = Modifier.weight(1f),
                                                aspectRatio = 16f / 9f,
                                                cornerRadius = 12.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                mvs.isEmpty() -> {
                    item(key = "mvs-empty", contentType = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SfIcon("film", null, tint = colors.tertiaryContent, size = 36.dp)
                            Text(
                                text = stringResource(R.string.artist_mvs_empty),
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                            )
                        }
                    }
                }
                else -> {
                    val mvRows = mvs.chunked(mvColumns)
                    itemsIndexed(
                        items = mvRows,
                        key = { rowIdx, row -> "amv_row_${row.first().vid}_$rowIdx" },
                        contentType = { _, _ -> "artist_mv_row" },
                    ) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = IanHomeRowHorizontalPadding,
                                    vertical = 7.dp,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { mv ->
                                ArtistMvGridCard(
                                    mv = mv,
                                    onClick = { onOpenMv(mv) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(mvColumns - row.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (songsState.mvsLoading) {
                        item(key = "mvs-loading-more", contentType = "loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                IanProgressIndicator(color = colors.secondaryContent, size = 20.dp)
                            }
                        }
                    }
                }
            }
        }

        // ── Tab 3: 百科资料 ──
        else -> {
            item(key = "artist-wiki-content", contentType = "artist_wiki") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    ArtistWikiSection(
                        detail = detail,
                        coverBg = coverBg,
                        modifier = Modifier
                            .widthIn(max = TabletReadableMaxWidthDp.dp)
                            .fillMaxWidth()
                            .padding(
                                horizontal = IanHomeRowHorizontalPadding,
                                vertical = 6.dp,
                            ),
                    )
                }
            }
            if (similarArtists.isNotEmpty()) {
                item(key = "artist-similar-artists", contentType = "artist_similar") {
                    ArtistSimilarRow(
                        artists = similarArtists,
                        onArtistClick = onOpenArtist,
                        modifier = Modifier
                            .animateItem()
                            .padding(top = 18.dp),
                    )
                }
            }
        }
    }
}

private const val HeroRubberBandCoefficient = 0.55f
internal const val HeroUpwardParallaxFactor = 0.60f

/**
 * 苹果 UIScrollView 橡皮筋阻尼公式：把原始顶边下拉距离映射为自然递减的视觉放大位移。
 */
internal fun computeHeroPullVisualPx(rawPullPx: Float, maxVisualPx: Float): Float {
    if (rawPullPx <= 0f || maxVisualPx <= 0f) return 0f
    val cRaw = HeroRubberBandCoefficient * rawPullPx
    return (cRaw * maxVisualPx) / (maxVisualPx + cRaw)
}

/**
 * [computeHeroPullVisualPx] 的逆函数：松手回弹中途再次接手拖动时还原等效原始位移，零跳变。
 */
internal fun invertHeroPullVisualPx(visualPx: Float, maxVisualPx: Float): Float {
    if (visualPx <= 0f || maxVisualPx <= 0f) return 0f
    val clamped = visualPx.coerceAtMost(maxVisualPx * 0.98f)
    return (clamped * maxVisualPx) / (HeroRubberBandCoefficient * (maxVisualPx - clamped))
}

/**
 * 根据基础高度与当前视觉下拉量计算写真等比放大倍率：
 * 以 `TransformOrigin(0.5f, 0f)` 锁定顶边 `y = 0`，放大后底边恰好落在 `baseHeightPx + visualPullPx`。
 */
internal fun computeHeroBackdropScale(baseHeightPx: Float, visualPullPx: Float): Float {
    if (baseHeightPx <= 0f || visualPullPx <= 0f) return 1f
    return ((baseHeightPx + visualPullPx) / baseHeightPx).coerceIn(1f, 2.2f)
}

/**
 * 正常上滑时写真的 0.6× 慢速视差偏移（<= 0f），下拉态为 0f。
 */
internal fun computeHeroParallaxOffsetPx(scrollOffsetPx: Float, pullPx: Float): Float {
    if (pullPx > 0f || scrollOffsetPx <= 0f) return 0f
    return -scrollOffsetPx * HeroUpwardParallaxFactor
}

/**
 * 快速回顶甩动时的轻微写真弹性放大缓冲，避免甩到顶边时突然生硬截停或露空。
 */
internal fun computeTopFlingStretchPx(leftoverVelocityY: Float, maxBouncePx: Float): Float {
    if (leftoverVelocityY <= 250f || maxBouncePx <= 0f) return 0f
    return ((leftoverVelocityY - 250f) * 0.020f).coerceIn(0f, maxBouncePx)
}

/**
 * 歌手详情页主标题主题色：基于封面提取的强调色按亮度自适应提亮/加深，
 * 深色模式下在写真与暗角渐变上呈现温润高对比的发光主题色（类似 QQ 音乐歌手页），浅色模式保持浓郁主题色。
 */
internal fun artistHeroTitleColor(accent: Color, isDark: Boolean): Color {
    val opaque = accent.copy(alpha = 1f)
    return if (isDark) {
        val liftFraction = (0.38f - opaque.luminance() * 0.30f).coerceIn(0.16f, 0.36f)
        lerp(opaque, Color.White, liftFraction)
    } else {
        lerp(opaque, Color.Black, 0.10f)
    }
}

/**
 * 歌手页纯 `NestedScrollConnection` 顶边拉伸控制器：
 * - 位于 `LazyColumn` 与外层 `GlasmioOverscrollHost` 之间，在嵌套滚动分发链**最前端**消费顶边下拉（`available.y > 0`），
 *   使 `GlasmioOverscrollHost` 与 `MiuixOverscrollEffect` 对顶边越界均收到 `0f`，彻底杜绝整页下移露空与卡住 bug；
 * - 保留 `LazyColumn` 自身默认的 Glasmio 原生 `OverscrollEffect`，底边上拉（`available.y < 0`）100% 原样保留橡皮筋回弹；
 * - 松手回弹与快速甩回顶边缓冲均通过 `visualPullPx` 驱动，仅在 `graphicsLayer` 阶段读取（120fps 零重组）。
 */
private class ArtistTopStretchController(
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

    private fun syncRawPullFromActiveSettle() {
        if (settleJob != null) {
            cancelSettle()
            rawPullPx = invertHeroPullVisualPx(visualPullPx, maxVisualPullPx)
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
        val bouncePeak = computeTopFlingStretchPx(leftoverVelocityY, maxVisualPullPx * 0.24f)
        if (bouncePeak <= 1f || rawPullPx > 0f) return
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
            if (source == NestedScrollSource.UserInput) {
                syncRawPullFromActiveSettle()
            }
            // 下拉放大状态下向上回拖：先平滑收回放大，再交回列表正常向上滚动
            if (rawPullPx > 0f && available.y < 0f && source == NestedScrollSource.UserInput) {
                val absorb = minOf(rawPullPx, -available.y)
                rawPullPx = (rawPullPx - absorb).coerceAtLeast(0f)
                visualPullPx = computeHeroPullVisualPx(rawPullPx, maxVisualPullPx)
                return Offset(0f, -absorb)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            // 仅截流顶边下拉越界（available.y > 0），底边越界（available.y < 0）原样交给原生橡皮筋回弹
            if (available.y > 0f) {
                if (source == NestedScrollSource.UserInput) {
                    syncRawPullFromActiveSettle()
                    rawPullPx += available.y
                    visualPullPx = computeHeroPullVisualPx(rawPullPx, maxVisualPullPx)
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
private fun rememberArtistTopStretchController(
    maxVisualPull: Dp = 220.dp,
): ArtistTopStretchController {
    val scope = rememberCoroutineScope()
    val maxPullPx = with(LocalDensity.current) { maxVisualPull.toPx() }
    return remember(scope, maxPullPx) {
        ArtistTopStretchController(
            scope = scope,
            maxVisualPullPx = maxPullPx,
        )
    }
}

/**
 * 底层沉浸式歌手写真背板（严格钉死 `y = 0`，120fps 仅在绘制/图层阶段读取滚动与下拉量）：
 * - 下拉越界时以顶部居中（`TransformOrigin(0.5f, 0f)`）等比拉大，底部渐变同步延伸至 `heroHeight + pull`，顶部零留空；
 * - 正常上滑时底层写真以 0.6× 慢速视差滚出，外层可视区域按 `1.0×` 实时裁切、底部融入渐变按 `1.0×` 跟随前景，
 *   确保写真优雅退隐到升起的分栏与歌单之后，既具 Apple Music 层次感又绝不硬切或透出到歌曲背后。
 */
@Composable
private fun ArtistStretchyHeroBackdrop(
    coverUrl: String,
    artistName: String,
    heroHeight: Dp,
    backgroundFadeColor: Color,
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
                val baseH = (heroHeight + 1.dp).toPx()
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
        // 1. 歌手写真：下拉等比拉大；上滑 0.6× 慢速视差
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight + 1.dp)
                .graphicsLayer {
                    val pull = pullPxProvider().coerceAtLeast(0f)
                    val scroll = scrollOffsetProvider().coerceAtLeast(0f)
                    val baseH = size.height.coerceAtLeast(1f)
                    if (scroll >= baseH && pull <= 0f) {
                        alpha = 0f
                    } else {
                        alpha = 1f
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        val scale = computeHeroBackdropScale(baseH, pull)
                        scaleX = scale
                        scaleY = scale
                        translationY = computeHeroParallaxOffsetPx(scroll, pull)
                    }
                },
        ) {
            if (coverUrl.isNotBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = artistName,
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
        }

        // 2. 顶部暗角 + 底部融入背景的多段渐变：下拉随写真等比拉长，上滑 1:1 锁定在分栏上方无缝融色
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight + 1.dp)
                .graphicsLayer {
                    val pull = pullPxProvider().coerceAtLeast(0f)
                    val scroll = scrollOffsetProvider().coerceAtLeast(0f)
                    val baseH = size.height.coerceAtLeast(1f)
                    if (scroll >= baseH && pull <= 0f) {
                        alpha = 0f
                    } else {
                        alpha = 1f
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleY = computeHeroBackdropScale(baseH, pull)
                        translationY = if (pull > 0f) 0f else -scroll
                    }
                }
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.28f),
                        0.38f to Color.Transparent,
                        0.68f to backgroundFadeColor.copy(alpha = 0.72f),
                        1.0f to backgroundFadeColor,
                    ),
                ),
        )
    }
}

@Composable
private fun ArtistLoadingHeroPlaceholder(
    artistName: String,
    heroHeight: Dp,
    heroTitleColor: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (artistName.isNotBlank()) {
                Text(
                    text = artistName,
                    fontSize = 32.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = heroTitleColor,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                SkeletonBox(modifier = Modifier.width(160.dp).height(32.dp))
            }
            SkeletonBox(modifier = Modifier.width(120.dp).height(12.dp))
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.width(236.dp),
                horizontalArrangement = Arrangement.spacedBy(SpringPresets.LiquidContactRestingGap),
            ) {
                SkeletonBox(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    shape = Capsule(),
                )
                SkeletonBox(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    shape = Capsule(),
                )
            }
        }
    }
}

@Composable
private fun ArtistHeroForeground(
    detail: ArtistDetail,
    heroHeight: Dp,
    heroTitleColor: Color,
    backgroundFadeColor: Color,
    isFollowed: Boolean,
    hasSongs: Boolean,
    titleModifier: Modifier,
    onPlayAll: () -> Unit,
    onToggleFollow: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val formattedFans = remember(detail.fanCount) { formatFansCount(detail.fanCount) }
    // 使用轻量级取色背板替代 LazyColumn 内部整幅离屏 layerBackdrop，杜绝滚动与点击卡顿
    val heroBackdrop = rememberCanvasBackdrop { drawRect(backgroundFadeColor) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight),
    ) {
        // 底部居中：大号主题色歌手名 + 粉丝数 + 双胶囊操作按钮（播放全部 / 关注）
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = detail.name,
                fontSize = 32.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight.ExtraBold,
                color = heroTitleColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = titleModifier,
            )

            val metaParts = buildList {
                if (formattedFans != null) add(stringResource(R.string.artist_fans_count, formattedFans))
                val cleanCountry = detail.country.trim().takeIf { it.isNotEmpty() && !it.all(Char::isDigit) }
                if (cleanCountry != null) add(cleanCountry)
                val cleanForeign = detail.foreignName.trim()
                    .takeIf { it.isNotEmpty() && !it.all(Char::isDigit) && !it.equals(detail.name, ignoreCase = true) }
                if (cleanForeign != null) add(cleanForeign)
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = IosTypography.footnote,
                    fontWeight = FontWeight.Medium,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.height(6.dp))

            // 原生真折射彩色液态玻璃粘连（有色「播放」↔ 透明「关注」）：静止 8dp 净距，按压触发 Oklab 折射液桥
            val playAllLabel = stringResource(R.string.browse_play_all)
            val followLabel = stringResource(if (isFollowed) R.string.artist_followed else R.string.artist_follow)
            CompositionLocalProvider(
                LocalIosToolbarActionGroup provides null,
                LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
            ) {
                BottomNavigationContact(
                    backdrop = heroBackdrop,
                    modifier = Modifier
                        .width(236.dp)
                        .height(46.dp),
                ) {
                    GlassSurface(
                        onClick = onPlayAll,
                        enabled = hasSongs,
                        emphasis = GlassEmphasis.Prominent,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        navigationSurfaceColor = colors.accent,
                        backdrop = heroBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        SfIcon(
                            systemName = "play.fill",
                            contentDescription = playAllLabel,
                            tint = Color.White,
                            size = 18.dp,
                        )
                    }

                    Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                    GlassSurface(
                        onClick = onToggleFollow,
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        backdrop = heroBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        AnimatedContent(
                            targetState = isFollowed,
                            contentAlignment = Alignment.Center,
                            transitionSpec = {
                                ((scaleIn(SpringPresets.liquidPress(), initialScale = 0.55f) + fadeIn())
                                    .togetherWith(scaleOut(SpringPresets.liquidPress(), targetScale = 0.55f) + fadeOut()))
                                    .using(SizeTransform(clip = false))
                            },
                            label = "ArtistFollowIconMorph",
                        ) { followed ->
                            SfIcon(
                                systemName = if (followed) "checkmark" else "plus",
                                contentDescription = followLabel,
                                tint = if (followed) colors.accent else colors.content,
                                size = 19.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListenedProgressRing(
    progress: Float,
    color: Color,
    trackColor: Color,
) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val strokeWidth = 2.4.dp.toPx()
        val (arcInset, arcDiameter) = computeStrokeArcInset(
            canvasMinDimensionPx = size.minDimension,
            strokeWidthPx = strokeWidth,
        )
        drawCircle(
            color = trackColor,
            radius = arcDiameter / 2f,
            style = Stroke(width = strokeWidth),
        )
        val sweep = (progress.coerceIn(0f, 1f) * 360f).coerceAtLeast(if (progress > 0f) 12f else 0f)
        if (sweep > 0f) {
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = Offset(arcInset, arcInset),
                size = Size(arcDiameter, arcDiameter),
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun ArtistSongRow(
    song: Song,
    index: Int,
    isListened: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(7.dp) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 62.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = index.toString(),
                style = IosTypography.footnote,
                fontWeight = FontWeight.Medium,
                color = if (isListened) colors.accent else colors.accent.copy(alpha = 0.45f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.widthIn(min = 32.dp),
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(coverShape)
                    .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                    .homeArtworkBorder(coverShape),
                contentAlignment = Alignment.Center,
            ) {
                if (song.albumUrl.isNotBlank()) {
                    AsyncImage(
                        model = song.albumUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SfIcon(SfSymbol.MusicNote, null, tint = colors.tertiaryContent, size = 18.dp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (song.isVip) {
                        SongTagChip(text = "VIP", color = Color(0xFF1ECF82))
                    }
                    if (song.qualityBadge.isNotEmpty()) {
                        SongTagChip(text = song.qualityBadge, color = Color(0xFFE6A117))
                    }
                    val subtitle = buildString {
                        append(song.artist)
                        if (song.albumName.isNotBlank()) {
                            append(" · ")
                            append(song.albumName)
                        }
                    }
                    Text(
                        text = subtitle,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            SongMoreMenuButton(
                song = song,
                onPlayNow = onClick,
                onAddToPlaylistClick = onAddToPlaylist,
            )
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = IanHomeRowHorizontalPadding + 88.dp, end = IanHomeRowHorizontalPadding),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

@Composable
private fun SongTagChip(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 9.sp,
        lineHeight = 11.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .clip(ContinuousRoundedRectangle(4.dp))
            .border(0.7.dp, color.copy(alpha = 0.65f), ContinuousRoundedRectangle(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@Composable
private fun ArtistAlbumGridCard(
    album: AlbumPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(12.dp) }
    Column(
        modifier = modifier.clickable(
            interactionSource = null,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .dropShadow(
                    shape = shape,
                    shadow = Shadow(
                        radius = 12.dp,
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.30f else 0.12f),
                        offset = DpOffset(0.dp, 4.dp),
                    ),
                )
                .clip(shape)
                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                .homeArtworkBorder(shape),
            contentAlignment = Alignment.Center,
        ) {
            if (album.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = album.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                SfIcon(SfSymbol.MusicNote, null, tint = colors.tertiaryContent, size = 32.dp)
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = album.name,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = buildString {
            if (album.date.isNotBlank()) append(album.date)
            if (album.songCount > 0) {
                if (isNotEmpty()) append(" · ")
                append("${album.songCount} 首")
            }
        }
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = IosTypography.caption1,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArtistWikiSection(
    detail: ArtistDetail,
    coverBg: CoverBackground,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val wikiAccent = remember(coverBg.seedColor, coverBg.color, coverBg.endColor, colors.accent) {
        coverBg.seedColor?.let {
            ColorExtractionUtils.detailAccentColor(it, coverBg.color, coverBg.endColor)
        } ?: colors.accent
    }
    val cardSurfaceColor = remember(coverBg.color, colors.isDark) {
        if (colors.isDark) {
            coverBg.color.lighten(0.14f).copy(alpha = 0.72f)
        } else {
            coverBg.color.lighten(0.46f).copy(alpha = 0.78f)
        }
    }
    val cardBorderColor = remember(coverBg.seedColor, wikiAccent, colors.isDark) {
        (coverBg.seedColor ?: wikiAccent).copy(alpha = if (colors.isDark) 0.22f else 0.15f)
    }
    val cardShape = remember { ContinuousRoundedRectangle(20.dp) }

    val bio = detail.wikiSummary.ifBlank { detail.desc }.trim()
    val facts = remember(detail.wikiFacts, detail.foreignName, detail.country, detail.birthday, detail.name) {
        if (detail.wikiFacts.isNotEmpty()) {
            detail.wikiFacts
        } else {
            buildList {
                if (detail.foreignName.isNotBlank() && !detail.foreignName.equals(detail.name, ignoreCase = true)) {
                    add(ArtistWikiFact("外文名", detail.foreignName))
                }
                if (detail.country.isNotBlank() && !detail.country.all(Char::isDigit)) {
                    add(ArtistWikiFact("国籍/地区", detail.country))
                }
                if (detail.birthday.isNotBlank() && !detail.birthday.all(Char::isDigit)) {
                    add(ArtistWikiFact("出生日期", detail.birthday))
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ── 1. 编辑风双列艺人档案卡片（底色自动融合歌手页面提取色调，杜绝白/灰割裂）──
        if (facts.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(cardSurfaceColor)
                    .border(0.5.dp, cardBorderColor, cardShape),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    WikiCardHeader(
                        title = stringResource(R.string.artist_wiki_profile),
                        accent = wikiAccent,
                    )
                    val rows = facts.take(10).chunked(2)
                    rows.forEachIndexed { rowIdx, pair ->
                        if (rowIdx > 0) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = cardBorderColor,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            pair.forEach { fact ->
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = fact.label,
                                        style = IosTypography.caption1,
                                        color = colors.tertiaryContent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = fact.value,
                                        style = IosTypography.subheadline,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.content,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // ── 2. 艺人简介主视觉卡片（带展开/收起流畅高度动画）──
        if (bio.isNotBlank() || (facts.isEmpty() && detail.wikiSections.isEmpty())) {
            ExpandableWikiArticleCard(
                title = stringResource(R.string.artist_wiki_bio),
                body = bio.ifBlank { stringResource(R.string.artist_wiki_empty) },
                collapsedMaxLines = 7,
                accent = wikiAccent,
                cardSurfaceColor = cardSurfaceColor,
                cardBorderColor = cardBorderColor,
            )
        }

        // ── 3. 结构化长段落章节（从艺历程、荣誉记录等）──
        detail.wikiSections.forEach { section ->
            ExpandableWikiArticleCard(
                title = section.title,
                body = section.content,
                collapsedMaxLines = 6,
                accent = wikiAccent,
                cardSurfaceColor = cardSurfaceColor,
                cardBorderColor = cardBorderColor,
            )
        }
    }
}

@Composable
private fun WikiCardHeader(
    title: String,
    accent: Color,
) {
    val colors = LocalGlassColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.5.dp)
                .height(16.dp)
                .clip(Capsule())
                .background(accent),
        )
        Text(
            text = title,
            style = IosTypography.headline,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ExpandableWikiArticleCard(
    title: String,
    body: String,
    collapsedMaxLines: Int,
    accent: Color,
    cardSurfaceColor: Color,
    cardBorderColor: Color,
) {
    val colors = LocalGlassColors.current
    var expanded by remember(title, body) { mutableStateOf(false) }
    var hasOverflow by remember(title, body) { mutableStateOf(false) }
    val cardShape = remember { ContinuousRoundedRectangle(20.dp) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardSurfaceColor)
            .border(0.5.dp, cardBorderColor, cardShape),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WikiCardHeader(title = title, accent = accent)
            Text(
                text = body,
                fontSize = 14.5.sp,
                lineHeight = 23.sp,
                color = colors.secondaryContent,
                maxLines = if (expanded) Int.MAX_VALUE else collapsedMaxLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded && result.hasVisualOverflow) {
                        hasOverflow = true
                    }
                },
            )
            if (hasOverflow) {
                Row(
                    modifier = Modifier
                        .clip(Capsule())
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(if (expanded) R.string.artist_wiki_collapse else R.string.artist_wiki_expand),
                        style = IosTypography.footnote,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                    )
                    SfIcon(
                        systemName = if (expanded) "chevron.up" else "chevron.down",
                        contentDescription = null,
                        tint = accent,
                        size = 11.dp,
                    )
                }
            }
        }
    }
}

internal fun formatFansCount(fans: Long): String? {
    if (fans <= 0L) return null
    return when {
        fans >= 100_000_000L -> String.format(Locale.US, "%.1f亿", fans / 100_000_000.0)
        fans >= 10_000L -> String.format(Locale.US, "%.1f万", fans / 10_000.0)
        else -> fans.toString()
    }
}

/**
 * 歌手页三分栏分段控件：主题色指示器的液态玻璃分段控件。
 *
 * Glasmio 原生 [io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl] 把指示器色写死成
 * 「浅色纯白 / 深色系统灰」，没有参数可传；歌手页要跟随封面提取色，所以用 App 侧移植版
 * [ThemedSegmentedControl]（结构与原生同源，仅指示器色可指定）。
 *
 * @param backdrop 页面背板，用于玻璃折射采样
 */
@Composable
private fun <T> ArtistThemeSegmentedTabs(
    items: List<Pair<T, String>>,
    selected: T,
    onSelected: (T) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    ThemedSegmentedControl(
        items = items,
        selected = selected,
        onSelected = onSelected,
        backdrop = backdrop,
        height = 34.dp,
        // 指示器直接用歌手主题色（保持饱和度）。
        // 之前叠了 compositeOver(groupedBackground) 会把颜色压暗发灰，看着「很深」；
        // Glasmio 原生是浅色纯白 / 深色系统灰，这里用主题色替换它。
        indicatorColor = colors.accent,
        modifier = modifier,
    )
}

/**
 * 相似歌手横滑画廊（百科分栏底部）：头像圆形 + 名字，点击进入该歌手页。
 * 数据来自 `music.SimilarSingerSvr.GetSimilarSingerList`。
 */
@Composable
private fun ArtistSimilarRow(
    artists: List<ArtistPreview>,
    onArtistClick: (ArtistPreview) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.artist_similar),
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            modifier = Modifier.padding(horizontal = IanHomeRowHorizontalPadding),
        )
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = IanHomeRowHorizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(artists, key = { it.id }) { artist ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(76.dp)
                        .clickable(role = Role.Button) { onArtistClick(artist) },
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(colors.content.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (artist.coverUrl.isNotBlank()) {
                            AsyncImage(
                                model = artist.coverUrl,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            SfIcon(
                                systemName = "person.fill",
                                contentDescription = null,
                                tint = colors.secondaryContent,
                                size = 26.dp,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = artist.name,
                        style = IosTypography.caption1,
                        color = colors.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistMvGridCard(
    mv: MvPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(14.dp) }
    val badgeShape = remember { Capsule() }
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.962f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "ArtistMvScale",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(shape)
                .background(colors.content.copy(alpha = 0.08f))
                .homeArtworkBorder(shape),
        ) {
            if (mv.coverUrl.isNotBlank()) {
                AsyncImage(
                    model = mv.coverUrl,
                    contentDescription = mv.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (mv.durationSeconds > 0) {
                val dur = "${mv.durationSeconds / 60}:${(mv.durationSeconds % 60).toString().padStart(2, '0')}"
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(7.dp)
                        .clip(badgeShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = dur,
                        style = IosTypography.caption2,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                    )
                }
            }
        }
        Text(
            text = mv.title,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = buildString {
            if (mv.playCount > 0L) {
                append(
                    when {
                        mv.playCount >= 100_000_000L -> String.format(Locale.US, "%.1f亿次播放", mv.playCount / 100_000_000.0)
                        mv.playCount >= 10_000L -> String.format(Locale.US, "%.1f万次播放", mv.playCount / 10_000.0)
                        else -> "${mv.playCount}次播放"
                    },
                )
            }
            if (mv.publishDate.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(mv.publishDate)
            }
        }
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = IosTypography.caption1,
                color = colors.secondaryContent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
