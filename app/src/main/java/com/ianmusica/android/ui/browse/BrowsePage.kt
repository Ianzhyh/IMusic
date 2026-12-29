package com.ianmusica.android.ui.browse

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.AlbumPreview
import com.ianmusica.android.domain.ArtistPreview
import com.ianmusica.android.domain.DiscoverCategory
import com.ianmusica.android.domain.PlaylistPreview
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.ToplistPreview
import com.ianmusica.android.network.QqCoverUrlUtils
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeCardSpacing
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.LiquidDropletTopBarCluster
import com.ianmusica.android.ui.components.SongListItem
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.ToplistCard
import com.ianmusica.android.ui.components.TopBarPillMoreMenuSlot
import com.ianmusica.android.ui.components.adaptiveGridColumns
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.rememberTopBarActionsCollapsedState
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.ianmusica.android.ui.listen.CategorySearchState
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.segmentedControlBackground
import io.github.neoruaa.glasmio.core.swipeBackExcluded
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalContentPadding
import io.github.neoruaa.glasmio.scaffold.glasmioHorizontalEdgeToEdge
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import java.util.Locale

/** MeiloX 平板发现页密度：封面卡目标宽度，列数按可用宽度增长。 */
private const val BROWSE_TABLET_CARD_TARGET_DP = 155

/** 平板封面卡宽度上限，避免超宽窗口把卡片继续拉大。 */
private const val BROWSE_TABLET_CARD_MAX_DP = 190

private val BrowseCategories = listOf(
    DiscoverCategory(165, "华语"),
    DiscoverCategory(167, "欧美"),
    DiscoverCategory(169, "日语"),
    DiscoverCategory(168, "韩语"),
    DiscoverCategory(166, "粤语"),
    DiscoverCategory(6, "流行"),
    DiscoverCategory(11, "摇滚"),
    DiscoverCategory(28, "民谣"),
    DiscoverCategory(24, "电子"),
    DiscoverCategory(18, "说唱"),
    DiscoverCategory(8, "R&B"),
    DiscoverCategory(27, "古典"),
    DiscoverCategory(13, "爵士"),
    DiscoverCategory(15, "轻音乐"),
    DiscoverCategory(145, "古风"),
    DiscoverCategory(70, "夜晚"),
    DiscoverCategory(101, "学习"),
    DiscoverCategory(99, "运动"),
    DiscoverCategory(116, "治愈"),
    DiscoverCategory(122, "放松"),
    DiscoverCategory(123, "浪漫"),
    DiscoverCategory(85, "驾车"),
)

/**
 * 发现页（对照 MeiloX `SourceFeedScreen(FeedKind.DISCOVER)` + 真实 QQ 音乐分类歌单广场）：
 * - 纯白 / OLED 深黑画布；
 * - 顶部单行可横向滚动的分类胶囊条（直连 `PlayListPlazaServer.get_playlist_by_category`）；
 * - 「全部」态首屏呈现大画幅编辑精选主视觉卡 + 排行榜横向画廊 + 双列歌单网格；
 * - 选中分类后展示真实分类歌单双列网格 + 对应热门单曲列表。
 */
@Composable
fun BrowsePage(
    @Suppress("UNUSED_PARAMETER") onSearchClick: () -> Unit,
    onPlaylistClick: (String, String, String) -> Unit,
    onToplistClick: (Int, String, String) -> Unit,
    onSongClick: (Song) -> Unit,
    onPlayAll: (List<Song>, Int) -> Unit,
    playlists: List<PlaylistPreview>,
    toplists: List<ToplistPreview>,
    newAlbums: List<AlbumPreview> = emptyList(),
    hotSingers: List<ArtistPreview> = emptyList(),
    isLoading: Boolean = false,
    isLoadingSingers: Boolean = false,
    onArtistClick: (ArtistPreview) -> Unit = {},
    onAlbumClick: (AlbumPreview) -> Unit = {},
    onOpenSingerPlaza: () -> Unit = {},
    onOpenAllToplists: (() -> Unit)? = null,
    onOpenNewReleases: (() -> Unit)? = null,
    onCategorySearch: (String, Int?) -> Unit,
    onClearCategorySearch: () -> Unit,
    categorySearchState: CategorySearchState,
    userAvatarUrl: String? = null,
    onNavigateToAccount: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onSleepTimerClick: () -> Unit = {},
    onClearCache: () -> Unit = {},
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val widthSizeClass = rememberWindowWidthSizeClass()
    val settledWindowWidthDp = com.ianmusica.android.ui.components.rememberSettledContentWidthDp()
    val useTabletLayout = shouldUseTabletLayout(widthSizeClass)
    val isCompactLandscape = com.ianmusica.android.ui.components.rememberIsCompactLandscape()
    val horizontalPadding = maxOf(IanHomeRowHorizontalPadding, adaptiveHorizontalPaddingDp(widthSizeClass).dp)
    // 使用稳态内容可用宽度（已扣除分栏侧边栏与左右边距），彻底杜绝侧边栏开关动画期间 120Hz 全页重组
    val contentWidthDp = (settledWindowWidthDp - horizontalPadding.value.toInt() * 2).coerceAtLeast(320)
    val effectiveHeroTablet = contentWidthDp >= 560
    val heroTargetCount = when {
        contentWidthDp >= 900 -> 3
        contentWidthDp >= 560 -> 2
        else -> 1
    }
    val gridSpacingDp = IanHomeCardSpacing.value.toInt()
    val gridColumns = if (effectiveHeroTablet) {
        ((contentWidthDp + gridSpacingDp) / (BROWSE_TABLET_CARD_TARGET_DP + gridSpacingDp))
            .coerceIn(2, 8)
    } else {
        2
    }
    val gridCardWidth = if (effectiveHeroTablet) {
        ((contentWidthDp - gridSpacingDp * (gridColumns - 1)) / gridColumns)
            .coerceAtMost(BROWSE_TABLET_CARD_MAX_DP)
            .dp
    } else {
        Dp.Unspecified
    }
    var selectedCategory by remember { mutableStateOf<DiscoverCategory?>(null) }
    val browseListState = rememberLazyListState()
    val collapseTopActionsState = rememberTopBarActionsCollapsedState(browseListState)
    val needsShimmer = (selectedCategory != null && categorySearchState is CategorySearchState.Loading) ||
        (selectedCategory == null && ((isLoading && playlists.isEmpty() && toplists.isEmpty()) || (isLoadingSingers && hotSingers.isEmpty())))
    val shimmerProgress = if (needsShimmer) com.ianmusica.android.ui.components.rememberShimmerProgress() else null

    val browseTitle = stringResource(R.string.nav_browse)
    val allCategoriesLabel = stringResource(R.string.browse_all_categories)
    val playAllText = stringResource(R.string.browse_play_all)
    val toplistsTitle = stringResource(R.string.browse_toplists_title)
    val curatedPlaylistsTitle = stringResource(R.string.browse_curated_playlists)
    val featuredLabel = stringResource(R.string.browse_featured_label)
    val colors = LocalGlassColors.current

    val categorySongs = when (categorySearchState) {
        is CategorySearchState.Success -> categorySearchState.songs
        else -> emptyList()
    }
    val categoryPlaylists = when (categorySearchState) {
        is CategorySearchState.Success -> categorySearchState.playlists
        else -> emptyList()
    }

    fun selectCategory(cat: DiscoverCategory?) {
        if (cat == null || selectedCategory?.id == cat.id) {
            selectedCategory = null
            onClearCategorySearch()
        } else {
            selectedCategory = cat
            onCategorySearch(cat.name, cat.id)
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        com.ianmusica.android.ui.components.LocalShimmerProgress provides shimmerProgress,
    ) {
    IanPinnedListPage(
        title = browseTitle,
        listState = browseListState,
        bottomPadding = bottomPadding,
        horizontalContentPadding = 0.dp,
        largeTitleHorizontalPadding = horizontalPadding,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        backgroundColor = if (colors.isDark) colors.groupedBackground else Color.White,
        modifier = modifier,
        actions = {
            LiquidDropletTopBarCluster(
                collapsedState = collapseTopActionsState,
                avatarUrl = userAvatarUrl,
                onAvatarClick = onNavigateToAccount,
                secondarySlotCount = 1,
            ) {
                TopBarPillMoreMenuSlot(
                    onNavigateToAccount = onNavigateToAccount,
                    onNavigateToSettings = onNavigateToSettings,
                    onNavigateToDownloads = onNavigateToDownloads,
                    onSleepTimerClick = onSleepTimerClick,
                    onClearCache = onClearCache,
                )
            }
        },
    ) {
        // ── MeiloX 单行横向分类胶囊栏 ──
        item(key = "browse-category-bar", contentType = "category_bar") {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .glasmioHorizontalEdgeToEdge()
                    .swipeBackExcluded(),
                contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "cat_all") {
                    CategoryPill(
                        text = allCategoriesLabel,
                        selected = selectedCategory == null,
                        onClick = { selectCategory(null) },
                    )
                }
                items(items = BrowseCategories, key = { "cat_${it.id}" }, contentType = { "browse_category" }) { cat ->
                    CategoryPill(
                        text = cat.name,
                        selected = selectedCategory?.id == cat.id,
                        onClick = { selectCategory(cat) },
                    )
                }
            }
        }

        val activeCategory = selectedCategory
        if (activeCategory != null) {
            when {
                categorySearchState is CategorySearchState.Loading -> {
                    item(key = "cat_loading_hero", contentType = "loading_hero") {
                        DiscoverHeroSkeleton(
                            heroCount = heroTargetCount,
                            useTabletLayout = effectiveHeroTablet,
                            compactLandscape = isCompactLandscape,
                            horizontalPadding = horizontalPadding,
                        )
                    }
                    item(key = "cat_loading_grid_hdr", contentType = "loading_hdr") {
                        com.ianmusica.android.ui.components.SkeletonBox(
                            modifier = Modifier
                                .padding(horizontal = horizontalPadding)
                                .width(116.dp)
                                .height(22.dp),
                        )
                    }
                    items(2, key = { "cat_loading_grid_$it" }, contentType = { "loading_grid_row" }) {
                        DiscoverGridSkeletonRow(
                            columns = gridColumns,
                            cardWidth = gridCardWidth,
                            horizontalPadding = horizontalPadding,
                        )
                    }
                    items(5, key = { "cat_loading_song_$it" }, contentType = { "loading_song_row" }) { idx ->
                        com.ianmusica.android.ui.components.SkeletonSongRow(
                            horizontalPadding = horizontalPadding,
                            showDivider = idx < 4,
                        )
                    }
                }

                categorySearchState is CategorySearchState.Error -> {
                    item(key = "cat_error", contentType = "error") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = categorySearchState.message,
                                style = IosTypography.subheadline,
                                color = colors.secondaryContent,
                            )
                            GlasmioButton(
                                onClick = { onCategorySearch(activeCategory.name, activeCategory.id) },
                                size = GlasmioButtonSize.Medium,
                                emphasis = GlassEmphasis.Prominent,
                            ) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }

                categoryPlaylists.isEmpty() && categorySongs.isEmpty() -> {
                    item(key = "cat_empty", contentType = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.browse_no_results),
                                style = IosTypography.subheadline,
                                color = colors.tertiaryContent,
                            )
                        }
                    }
                }

                else -> {
                    if (categoryPlaylists.isNotEmpty()) {
                        val catHeroCount = minOf(heroTargetCount, categoryPlaylists.size)
                        val catHeroes = categoryPlaylists.take(catHeroCount)
                        val featuredEyebrow = "${activeCategory.name} · $featuredLabel"
                        item(key = "cat_featured_hero_${activeCategory.id}", contentType = "featured_hero") {
                            DiscoverHeroSection(
                                heroPlaylists = catHeroes,
                                eyebrowLabel = featuredEyebrow,
                                useTabletLayout = effectiveHeroTablet,
                                compactLandscape = isCompactLandscape,
                                horizontalPadding = horizontalPadding,
                                onPlaylistClick = onPlaylistClick,
                            )
                        }

                        val remainingPlaylists = categoryPlaylists.drop(catHeroCount)
                        if (remainingPlaylists.isNotEmpty()) {
                            item(key = "cat_playlists_header", contentType = "section_header") {
                                Text(
                                    text = stringResource(R.string.browse_category_playlists, activeCategory.name),
                                    style = IosTypography.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.content,
                                    modifier = Modifier.padding(horizontal = horizontalPadding),
                                )
                            }
                            val chunkedPlaylists = remainingPlaylists.take(12).chunked(gridColumns)
                            itemsIndexed(
                                items = chunkedPlaylists,
                                key = { idx, row -> "cat_pl_row_${row.first().id}_$idx" },
                                contentType = { _, _ -> "playlist_row" },
                            ) { _, row ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalPadding),
                                    // 平板：卡片封顶后靠左，剩余空间留白而非拉伸
                                    horizontalArrangement = Arrangement.spacedBy(
                                        IanHomeCardSpacing,
                                        if (useTabletLayout) Alignment.Start else Alignment.CenterHorizontally,
                                    ),
                                ) {
                                    row.forEach { playlist ->
                                        DiscoverGridCard(
                                            playlist = playlist,
                                            onClick = { onPlaylistClick(playlist.id, playlist.title, playlist.coverUrl) },
                                            modifier = if (gridCardWidth.isSpecified) {
                                                Modifier.width(gridCardWidth)
                                            } else {
                                                Modifier.weight(1f)
                                            },
                                        )
                                    }
                                    if (!gridCardWidth.isSpecified && row.size < gridColumns) {
                                        repeat(gridColumns - row.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (categorySongs.isNotEmpty()) {
                        item(key = "cat_results_header", contentType = "section_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.browse_related_songs, activeCategory.name),
                                    style = IosTypography.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.content,
                                )
                                GlasmioButton(
                                    onClick = { onPlayAll(categorySongs, 0) },
                                    size = GlasmioButtonSize.Small,
                                    emphasis = GlassEmphasis.Prominent,
                                ) {
                                    SfIcon("play.fill", null, size = 12.dp)
                                    Spacer(Modifier.width(4.dp))
                                    Text(playAllText)
                                }
                            }
                        }
                        val displayed = categorySongs.take(20)
                        itemsIndexed(
                            items = displayed,
                            key = { idx, song -> "cat_${song.id.ifEmpty { song.mediaMid }}_$idx" },
                            contentType = { _, _ -> "song" },
                        ) { index, song ->
                            SongListItem(
                                song = song,
                                index = index,
                                showDivider = index < displayed.lastIndex,
                                swipeEnabled = true,
                                onClick = { onPlayAll(displayed, index) },
                            )
                        }
                    }
                }
            }
        } else if (isLoading && playlists.isEmpty() && toplists.isEmpty()) {
            // ── 全站发现首屏 1:1 骨架屏（杜绝冷启动大片空白与异步插入跳动）──
            item(key = "browse_all_skel_hero", contentType = "loading_hero") {
                DiscoverHeroSkeleton(
                    heroCount = heroTargetCount,
                    useTabletLayout = effectiveHeroTablet,
                    compactLandscape = isCompactLandscape,
                    horizontalPadding = horizontalPadding,
                )
            }
            item(key = "browse_all_skel_singers_hdr", contentType = "loading_hdr") {
                com.ianmusica.android.ui.components.SkeletonBox(
                    modifier = Modifier.padding(horizontal = horizontalPadding).width(96.dp).height(22.dp),
                )
            }
            item(key = "browse_all_skel_singers_row", contentType = "loading_singers") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().glasmioHorizontalEdgeToEdge().swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                ) {
                    items(if (effectiveHeroTablet) 9 else 5) {
                        com.ianmusica.android.ui.components.SkeletonAvatarCard(
                            modifier = Modifier.width(if (effectiveHeroTablet) 96.dp else 82.dp),
                        )
                    }
                }
            }
            item(key = "browse_all_skel_toplists_hdr", contentType = "loading_hdr") {
                com.ianmusica.android.ui.components.SkeletonBox(
                    modifier = Modifier.padding(horizontal = horizontalPadding).width(84.dp).height(22.dp),
                )
            }
            item(key = "browse_all_skel_toplists_row", contentType = "loading_toplists") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().glasmioHorizontalEdgeToEdge().swipeBackExcluded(),
                    userScrollEnabled = false,
                    horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                    contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                ) {
                    items(if (effectiveHeroTablet) 6 else 3) {
                        com.ianmusica.android.ui.components.SkeletonBox(
                            modifier = Modifier.size(if (effectiveHeroTablet) 168.dp else 148.dp),
                            shape = ContinuousRoundedRectangle(14.dp),
                        )
                    }
                }
            }
            item(key = "browse_all_skel_grid_hdr", contentType = "loading_hdr") {
                com.ianmusica.android.ui.components.SkeletonBox(
                    modifier = Modifier.padding(horizontal = horizontalPadding).width(108.dp).height(22.dp),
                )
            }
            items(2, key = { "browse_all_skel_grid_$it" }, contentType = { "loading_grid_row" }) {
                DiscoverGridSkeletonRow(
                    columns = gridColumns,
                    cardWidth = gridCardWidth,
                    horizontalPadding = horizontalPadding,
                )
            }
        } else {
            // ── 发现首屏：主视觉卡（手机 1 / 平板 2~3）+ 热门歌手 + 排行榜 + 新碟 + 精选歌单网格 ──
            val mainHeroCount = minOf(heroTargetCount, playlists.size)
            if (mainHeroCount > 0) {
                val mainHeroes = playlists.take(mainHeroCount)
                item(key = "discover_featured_hero", contentType = "featured_hero") {
                    DiscoverHeroSection(
                        heroPlaylists = mainHeroes,
                        eyebrowLabel = featuredLabel,
                        useTabletLayout = effectiveHeroTablet,
                        compactLandscape = isCompactLandscape,
                        horizontalPadding = horizontalPadding,
                        onPlaylistClick = onPlaylistClick,
                    )
                }
            }

            // ── 热门歌手横滑栏（加载期呈现等高圆形头像骨架，杜绝异步到达后整页下移 175dp 跳动）──
            if (hotSingers.isEmpty() && isLoadingSingers) {
                item(key = "hot_singers_skel_hdr", contentType = "loading_hdr") {
                    com.ianmusica.android.ui.components.SkeletonBox(
                        modifier = Modifier.padding(horizontal = horizontalPadding).width(96.dp).height(22.dp),
                    )
                }
                item(key = "hot_singers_skel_row", contentType = "loading_singers") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().glasmioHorizontalEdgeToEdge().swipeBackExcluded(),
                        userScrollEnabled = false,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                    ) {
                        items(if (effectiveHeroTablet) 9 else 5) {
                            com.ianmusica.android.ui.components.SkeletonAvatarCard(
                                modifier = Modifier.width(if (effectiveHeroTablet) 96.dp else 82.dp),
                            )
                        }
                    }
                }
            } else if (hotSingers.isNotEmpty()) {
                item(key = "hot_singers_header", contentType = "section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.singer_plaza_hot_title),
                            style = IosTypography.title2,
                            color = colors.content,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            modifier = Modifier
                                .clip(Capsule())
                                .clickable(role = Role.Button, onClick = onOpenSingerPlaza)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.singer_plaza_see_all),
                                style = IosTypography.subheadline,
                                color = colors.accent,
                                fontWeight = FontWeight.Medium,
                            )
                            SfIcon(
                                systemName = "chevron.right",
                                contentDescription = null,
                                tint = colors.accent,
                                size = 12.dp,
                            )
                        }
                    }
                }
                item(key = "hot_singers_row", contentType = "hot_singers_row") {
                    val singerRowState = rememberLazyListState()
                    LazyRow(
                        state = singerRowState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .glasmioHorizontalEdgeToEdge()
                            .swipeBackExcluded(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                    ) {
                        itemsIndexed(
                            items = hotSingers.take(16),
                            key = { idx, artist -> "bhs_${artist.id}_$idx" },
                            contentType = { _, _ -> "hot_singer_card" },
                        ) { _, artist ->
                            SingerPlazaAvatarCard(
                                artist = artist,
                                onClick = { onArtistClick(artist) },
                                modifier = Modifier.width(if (useTabletLayout) 96.dp else 82.dp),
                            )
                        }
                    }
                }
            }

            // ── 排行榜横向画廊（附「全部 >」打开 4 大分栏榜单抽屉）──
            if (toplists.isNotEmpty()) {
                item(key = "toplists_header", contentType = "section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = toplistsTitle,
                            style = IosTypography.title2,
                            color = colors.content,
                            fontWeight = FontWeight.Bold,
                        )
                        if (onOpenAllToplists != null) {
                            Row(
                                modifier = Modifier
                                    .clip(Capsule())
                                    .clickable(role = Role.Button, onClick = onOpenAllToplists)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.singer_plaza_see_all),
                                    style = IosTypography.subheadline,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Medium,
                                )
                                SfIcon(
                                    systemName = "chevron.right",
                                    contentDescription = null,
                                    tint = colors.accent,
                                    size = 12.dp,
                                )
                            }
                        }
                    }
                }
                item(key = "toplists_row", contentType = "toplist_row") {
                    val rowState = rememberLazyListState()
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
                        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                    ) {
                        itemsIndexed(
                            items = toplists.take(if (useTabletLayout) 12 else 8),
                            key = { idx, tl -> "btl_${tl.id}_$idx" },
                            contentType = { _, _ -> "toplist_card" },
                        ) { idx, toplist ->
                            ToplistCard(
                                toplist = toplist,
                                staggerIndex = idx,
                                size = if (effectiveHeroTablet) 168.dp else 148.dp,
                                onClick = { onToplistClick(toplist.id, toplist.title, toplist.coverUrl) },
                            )
                        }
                    }
                }
            }

            // ── 新碟与新歌横滑预览（附「全部 >」打开 5 地区分栏抽屉）──
            if (newAlbums.isNotEmpty()) {
                item(key = "discover_new_releases_header", contentType = "section_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.discover_new_releases_title),
                            style = IosTypography.title2,
                            color = colors.content,
                            fontWeight = FontWeight.Bold,
                        )
                        if (onOpenNewReleases != null) {
                            Row(
                                modifier = Modifier
                                    .clip(Capsule())
                                    .clickable(role = Role.Button, onClick = onOpenNewReleases)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.singer_plaza_see_all),
                                    style = IosTypography.subheadline,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Medium,
                                )
                                SfIcon(
                                    systemName = "chevron.right",
                                    contentDescription = null,
                                    tint = colors.accent,
                                    size = 12.dp,
                                )
                            }
                        }
                    }
                }
                item(key = "discover_new_releases_row", contentType = "new_releases_row") {
                    val albumRowState = rememberLazyListState()
                    val cardWidth = if (effectiveHeroTablet) 168.dp else 148.dp
                    LazyRow(
                        state = albumRowState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .glasmioHorizontalEdgeToEdge()
                            .swipeBackExcluded(),
                        horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        contentPadding = glasmioHorizontalContentPadding(PaddingValues(horizontal = horizontalPadding)),
                    ) {
                        itemsIndexed(
                            items = newAlbums.take(12),
                            key = { idx, alb -> "bna_${alb.id}_$idx" },
                            contentType = { _, _ -> "new_album_card" },
                        ) { _, album ->
                            NewReleaseAlbumCard(
                                album = album,
                                onClick = { onAlbumClick(album) },
                                modifier = Modifier.width(cardWidth),
                            )
                        }
                    }
                }
            }

            // ── 精选歌单编辑网格（跳过已做主视觉卡的歌单）──
            val gridPlaylists = if (mainHeroCount > 0) playlists.drop(mainHeroCount) else playlists
            if (gridPlaylists.isNotEmpty()) {
                item(key = "playlists_header", contentType = "section_header") {
                    Text(
                        text = curatedPlaylistsTitle,
                        style = IosTypography.title2,
                        color = colors.content,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = horizontalPadding),
                    )
                }
                val chunked = gridPlaylists.chunked(gridColumns)
                itemsIndexed(
                    items = chunked,
                    key = { idx, row -> "playlist_row_${row.first().id}_$idx" },
                    contentType = { _, _ -> "playlist_row" },
                ) { _, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding),
                        // 平板：卡片封顶后靠左，剩余空间留白而非拉伸
                        horizontalArrangement = Arrangement.spacedBy(
                            IanHomeCardSpacing,
                            if (useTabletLayout) Alignment.Start else Alignment.CenterHorizontally,
                        ),
                    ) {
                        row.forEach { playlist ->
                            DiscoverGridCard(
                                playlist = playlist,
                                onClick = { onPlaylistClick(playlist.id, playlist.title, playlist.coverUrl) },
                                modifier = if (gridCardWidth.isSpecified) {
                                    Modifier.width(gridCardWidth)
                                } else {
                                    Modifier.weight(1f)
                                },
                            )
                        }
                        if (!gridCardWidth.isSpecified && row.size < gridColumns) {
                            repeat(gridColumns - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun DiscoverHeroSkeleton(
    heroCount: Int,
    useTabletLayout: Boolean,
    compactLandscape: Boolean = false,
    horizontalPadding: Dp,
) {
    val shape = ContinuousRoundedRectangle(22.dp)
    val heroGap = if (compactLandscape) 12.dp else 16.dp
    if (useTabletLayout && heroCount >= 3) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(heroGap),
        ) {
            com.ianmusica.android.ui.components.SkeletonBox(
                modifier = Modifier
                    .weight(1.7f)
                    .heightIn(min = if (compactLandscape) 168.dp else 240.dp, max = if (compactLandscape) 204.dp else 300.dp)
                    .aspectRatio(if (compactLandscape) 1.85f else 1.35f),
                shape = shape,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(heroGap),
            ) {
                repeat(2) {
                    com.ianmusica.android.ui.components.SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (compactLandscape) 78.dp else 112.dp, max = if (compactLandscape) 96.dp else 142.dp)
                            .aspectRatio(2.1f),
                        shape = shape,
                    )
                }
            }
        }
    } else if (useTabletLayout && heroCount == 2) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(heroGap),
        ) {
            repeat(2) {
                com.ianmusica.android.ui.components.SkeletonBox(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (compactLandscape) 136.dp else 176.dp, max = if (compactLandscape) 186.dp else 260.dp)
                        .aspectRatio(if (compactLandscape) 1.95f else 1.65f),
                    shape = shape,
                )
            }
        }
    } else {
        com.ianmusica.android.ui.components.SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding)
                .then(
                    if (useTabletLayout) {
                        Modifier.heightIn(min = if (compactLandscape) 144.dp else 196.dp, max = if (compactLandscape) 190.dp else 280.dp)
                    } else {
                        Modifier
                    },
                )
                .aspectRatio(if (useTabletLayout) 1.85f else 1.12f),
            shape = shape,
        )
    }
}

@Composable
private fun DiscoverGridSkeletonRow(
    columns: Int,
    cardWidth: Dp,
    horizontalPadding: Dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(
            IanHomeCardSpacing,
            if (cardWidth.isSpecified) Alignment.Start else Alignment.CenterHorizontally,
        ),
    ) {
        repeat(columns) {
            com.ianmusica.android.ui.components.SkeletonSquareCard(
                cornerRadius = 16.dp,
                imageBottomGap = 7.dp,
                titleLines = 2,
                titleMinHeight = 38.dp,
                showSubtitle = false,
                modifier = if (cardWidth.isSpecified) Modifier.width(cardWidth) else Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CategoryPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Text(
        text = text,
        color = if (selected) Color.White else colors.content,
        style = IosTypography.subheadline,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clip(Capsule())
            .background(if (selected) colors.accent else colors.segmentedControlBackground)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 7.dp),
    )
}

/**
 * 发现页编辑精选主视觉区块。
 *
 * 手机：单张大卡。
 * 平板：主卡 + 竖排两张副卡（iPadOS「编辑精选」版式），主卡不再用 weight 拉满整宽，
 * 高度封顶后与下方网格保持同一套密度节奏，右侧留白而不是把卡片横向撑肥。
 */
@Composable
private fun DiscoverHeroSection(
    heroPlaylists: List<PlaylistPreview>,
    eyebrowLabel: String,
    useTabletLayout: Boolean,
    compactLandscape: Boolean = false,
    horizontalPadding: Dp,
    onPlaylistClick: (String, String, String) -> Unit,
) {
    val heroGap = if (compactLandscape) 12.dp else 16.dp
    if (useTabletLayout && heroPlaylists.size >= 3) {
        // 平板：左主卡（宽幅）+ 右侧两张竖卡
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(heroGap),
        ) {
            FeaturedDiscoverCard(
                playlist = heroPlaylists[0],
                eyebrowLabel = eyebrowLabel,
                aspectRatio = if (compactLandscape) 1.85f else 1.35f,
                onClick = { onPlaylistClick(heroPlaylists[0].id, heroPlaylists[0].title, heroPlaylists[0].coverUrl) },
                modifier = Modifier
                    .weight(1.7f)
                    .heightIn(max = if (compactLandscape) 204.dp else 300.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(heroGap),
            ) {
                heroPlaylists.drop(1).take(2).forEach { playlist ->
                    FeaturedDiscoverCard(
                        playlist = playlist,
                        eyebrowLabel = eyebrowLabel,
                        aspectRatio = 2.1f,
                        onClick = { onPlaylistClick(playlist.id, playlist.title, playlist.coverUrl) },
                        modifier = Modifier.heightIn(max = if (compactLandscape) 96.dp else 142.dp),
                    )
                }
            }
        }
    } else if (useTabletLayout && heroPlaylists.size == 2) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(heroGap),
        ) {
            heroPlaylists.take(2).forEach { playlist ->
                FeaturedDiscoverCard(
                    playlist = playlist,
                    eyebrowLabel = eyebrowLabel,
                    aspectRatio = if (compactLandscape) 1.95f else 1.65f,
                    onClick = { onPlaylistClick(playlist.id, playlist.title, playlist.coverUrl) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = if (compactLandscape) 136.dp else 176.dp, max = if (compactLandscape) 186.dp else 260.dp),
                )
            }
        }
    } else if (heroPlaylists.isNotEmpty()) {
        val playlist = heroPlaylists.first()
        FeaturedDiscoverCard(
            playlist = playlist,
            eyebrowLabel = eyebrowLabel,
            aspectRatio = if (useTabletLayout) 1.85f else 1.12f,
            onClick = { onPlaylistClick(playlist.id, playlist.title, playlist.coverUrl) },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (useTabletLayout) Modifier.heightIn(max = if (compactLandscape) 190.dp else 280.dp) else Modifier)
                .padding(horizontal = horizontalPadding),
        )
    }
}

/** MeiloX `SourceDiscoverCard(featured = true)` 同款大画幅主视觉卡。 */
@Composable
private fun FeaturedDiscoverCard(
    playlist: PlaylistPreview,
    onClick: () -> Unit,
    eyebrowLabel: String = stringResource(R.string.browse_featured_label),
    aspectRatio: Float = 1.12f,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(22.dp) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.968f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "FeaturedDiscoverPress",
    )

    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .dropShadow(
                shape = shape,
                shadow = Shadow(
                    radius = 18.dp,
                    color = Color.Black.copy(alpha = if (colors.isDark) 0.36f else 0.14f),
                    offset = DpOffset(0.dp, 6.dp),
                ),
            )
            .clip(shape)
            .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
            .homeArtworkBorder(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        val hdCover = remember(playlist.coverUrl) {
            QqCoverUrlUtils.upgradeCoverUrl(playlist.coverUrl, 600)
        }
        IanAsyncImage(
            model = hdCover,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.08f),
                        0.42f to Color.Transparent,
                        0.72f to Color.Black.copy(alpha = 0.45f),
                        1.0f to Color.Black.copy(alpha = 0.78f),
                    ),
                ),
        )
        SfIcon(
            systemName = "music.note",
            contentDescription = null,
            tint = Color.White,
            size = 34.dp,
            weight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(18.dp),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(18.dp),
        ) {
            Text(
                text = eyebrowLabel,
                style = IosTypography.caption,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.84f),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = playlist.title,
                style = IosTypography.title2,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (playlist.playCount > 0) {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    SfIcon("play.fill", null, tint = Color.White.copy(alpha = 0.85f), size = 11.dp)
                    Text(
                        text = formatBrowsePlayCount(playlist.playCount),
                        style = IosTypography.subheadline,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

/** MeiloX `SourceDiscoverCard(featured = false)` 同款 16dp 连续圆角歌单网格卡。 */
@Composable
private fun DiscoverGridCard(
    playlist: PlaylistPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = remember { ContinuousRoundedRectangle(16.dp) }
    val colors = LocalGlassColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.962f else 1f,
        animationSpec = SpringPresets.liquidDroplet(),
        label = "DiscoverGridPress",
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                val s = pressScaleState.value
                scaleX = s
                scaleY = s
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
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
                        .padding(7.dp)
                        .clip(Capsule())
                        .background(Color.Black.copy(alpha = 0.44f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    SfIcon(
                        systemName = "play.fill",
                        contentDescription = null,
                        tint = Color.White,
                        size = 10.dp,
                    )
                    Text(
                        text = formatBrowsePlayCount(playlist.playCount),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = playlist.title,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.Medium,
            color = colors.content,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 38.dp),
        )
    }
}

private fun formatBrowsePlayCount(count: Long): String = when {
    count >= 100_000_000L -> String.format(Locale.getDefault(), "%.1f亿", count / 100_000_000.0)
    count >= 10_000L -> String.format(Locale.getDefault(), "%.1f万", count / 10_000.0)
    else -> count.toString()
}
