package com.ianmusica.android.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ianmusica.android.R
import com.ianmusica.android.domain.CloudAlbum
import com.ianmusica.android.domain.CloudArtist
import com.ianmusica.android.domain.CloudPlaylist
import com.ianmusica.android.domain.PlaylistCard
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.UnifiedPlaylistMerger
import com.ianmusica.android.domain.Song
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.ExpandableTopSearchOverlay
import com.ianmusica.android.ui.components.expandableSearchSource
import com.ianmusica.android.ui.components.rememberExpandableSearchAnchor
import com.ianmusica.android.ui.components.IanHomeCardSpacing
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IosPushAnimatedContent
import com.ianmusica.android.ui.components.LiquidDropletTopBarCluster
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.LocalTopBarMenuTracker
import com.ianmusica.android.ui.components.LocalTopBarRightMenuTargetBounds
import com.ianmusica.android.ui.components.SkeletonAvatarCard
import com.ianmusica.android.ui.components.SkeletonBox
import com.ianmusica.android.ui.components.SkeletonSquareCard
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.TopBarPillIconSlot
import com.ianmusica.android.ui.components.TopBarPillMoreMenuSlot
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.liquidPressFeedback
import com.ianmusica.android.ui.components.rememberSelectionState
import com.ianmusica.android.ui.components.rememberSettledContentWidthDp
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.rememberTopBarActionsCollapsedState
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.songListDividerColor
import com.ianmusica.android.ui.components.tabletGridColumns
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import kotlin.math.abs

enum class LibrarySection {
    FAVORITES,
    PLAYLISTS,
    ALBUMS,
    ARTISTS,
    RECENT,
    LOCAL,
}

@Immutable
private sealed interface GalleryTile {
    val stableKey: String
    val title: String
    val subtitle: String
    val coverUrl: String
    val isCloud: Boolean

    data class LocalPlaylist(val card: PlaylistCard) : GalleryTile {
        override val stableKey: String = "local_pl_${card.id}"
        override val title: String = card.name
        override val subtitle: String = "${card.songCount} 首歌曲"
        override val coverUrl: String = card.coverUrl
        override val isCloud: Boolean = false
    }

    data class CloudPl(val playlist: CloudPlaylist) : GalleryTile {
        override val stableKey: String = "cloud_pl_${playlist.dissId}_${playlist.isOwned}"
        override val title: String = playlist.title
        override val subtitle: String = buildString {
            if (playlist.songCount > 0) append("${playlist.songCount} 首")
            if (playlist.creatorName.isNotBlank() && !playlist.isOwned) {
                if (isNotEmpty()) append(" · ")
                append(playlist.creatorName)
            } else if (isEmpty()) {
                append(if (playlist.isOwned) "自建歌单" else "收藏歌单")
            }
        }
        override val coverUrl: String = playlist.coverUrl
        override val isCloud: Boolean = true
    }

    data class Album(val album: CloudAlbum) : GalleryTile {
        override val stableKey: String = "cloud_alb_${album.albumMid}"
        override val title: String = album.name
        override val subtitle: String = album.artist.ifBlank { "收藏专辑" }
        override val coverUrl: String = album.coverUrl
        override val isCloud: Boolean = true
    }
}

/**
 * 层次化资料库页（Apple Music + MeiloX 审美升级版）：
 * - 一级页：纯净画布 + 苹果音乐风格清晰类目层级（我喜欢的音乐 / 歌单 / 专辑 / 歌手 / 最近播放 / 本地音乐 / 已下载，
 *   含强调色 SF 符号、实时计数与右向箭头）+ 下方「最近添加 / 我的歌单」双列艺术封面画廊；
 * - 二级页：点击任意类目以 iOS 原生水平推入视差动画进入，支持左边缘右滑返回与页内实时搜索过滤；
 * - 云端同步：下拉刷新即可触发 QQ 音乐云端曲库同步，无缝融合云端自建/收藏歌单与本地自建歌单。
 */
@Composable
fun LibraryPage(
    libraryViewModel: LibraryViewModel,
    onSongClick: (PlaylistItem) -> Unit,
    onPlayAll: (List<PlaylistItem>, Int) -> Unit = { items, index ->
        items.getOrNull(index)?.let(onSongClick)
    },
    @Suppress("UNUSED_PARAMETER") onOpenDrawer: () -> Unit = {},
    @Suppress("UNUSED_PARAMETER") onSearchClick: () -> Unit = {},
    onNavigateToPlaylist: (Long, String) -> Unit,
    onNavigateToOnlinePlaylist: (String, String, String) -> Unit = { _, _, _ -> },
    onNavigateToAlbum: (String, String, String) -> Unit = { _, _, _ -> },
    onNavigateToArtist: (String, String, String) -> Unit = { _, _, _ -> },
    onNavigateToAccount: () -> Unit = {},
    downloadedCount: Int = 0,
    localMusicViewModel: LocalMusicViewModel,
    onLocalSongClick: (Song) -> Unit,
    onLocalPlayAll: (List<Song>, Int) -> Unit,
    onNavigateToSettings: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onOpenMv: () -> Unit = {},
    onSleepTimerClick: () -> Unit = {},
    onClearCache: () -> Unit = {},
    /** 当前打开的资料库子页（null=资料库首页）。由外层持有，侧边栏据此高亮对应项。 */
    openedSection: LibrarySection? = null,
    onOpenedSectionChange: (LibrarySection?) -> Unit = {},
    /** 侧边栏直接切换子页时用交叉淡化，避免横向推入的切页动画。 */
    fadeSectionTransition: Boolean = false,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val recentSongs by libraryViewModel.recentSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteSongs by libraryViewModel.favoriteSongsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val customPlaylists by libraryViewModel.customPlaylists.collectAsStateWithLifecycle()
    val userProfile by libraryViewModel.userProfile.collectAsStateWithLifecycle()
    val cloudCreatedPlaylists by libraryViewModel.cloudCreatedPlaylists.collectAsStateWithLifecycle()
    val cloudCollectedPlaylists by libraryViewModel.cloudCollectedPlaylists.collectAsStateWithLifecycle()
    val cloudAlbums by libraryViewModel.cloudAlbums.collectAsStateWithLifecycle()
    val cloudArtists by libraryViewModel.cloudArtists.collectAsStateWithLifecycle()
    val isSyncingCloud by libraryViewModel.isSyncingCloud.collectAsStateWithLifecycle()

    val localSongs by localMusicViewModel.songs.collectAsStateWithLifecycle()
    val localLoading by localMusicViewModel.loading.collectAsStateWithLifecycle()
    val localPermissionGranted by localMusicViewModel.permissionGranted.collectAsStateWithLifecycle()

    var subSearchQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var subSearchActive by rememberSaveable { mutableStateOf(false) }
    var playlistFilterTab by rememberSaveable { mutableIntStateOf(0) } // 0=全部 1=自建 2=收藏
    var favoriteSortOrder by rememberSaveable { mutableStateOf(LibrarySongSortOrder.DEFAULT) }
    var recentSortOrder by rememberSaveable { mutableStateOf(LibrarySongSortOrder.DEFAULT) }
    var showSortMenu by remember { mutableStateOf(false) }

    var showCreateMenu by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }

    val recentSelection = rememberSelectionState()
    val favoriteSelection = rememberSelectionState()

    fun openSection(section: LibrarySection) {
        subSearchQuery = TextFieldValue()
        subSearchActive = false
        recentSelection.exit()
        favoriteSelection.exit()
        onOpenedSectionChange(section)
    }

    fun closeSection() {
        onOpenedSectionChange(null)
        subSearchQuery = TextFieldValue()
        subSearchActive = false
        recentSelection.exit()
        favoriteSelection.exit()
    }
    val rootListState = rememberLazyListState()
    val collapseTopActionsState = rememberTopBarActionsCollapsedState(rootListState)
    val focusManager = LocalFocusManager.current
    val colors = LocalGlassColors.current
    val blurBackdrop = LocalBlurBackdrop.current
    val widthSizeClass = rememberWindowWidthSizeClass()
    val contentWidthDp = rememberSettledContentWidthDp()
    val useTabletBento = contentWidthDp >= 720
    val gridColumns = tabletGridColumns(contentWidthDp)
    val horizontalPadding = maxOf(IanHomeRowHorizontalPadding, adaptiveHorizontalPaddingDp(widthSizeClass).dp)
    val surfaceBackground = if (colors.isDark) colors.groupedBackground else Color.White

    BackHandler(enabled = openedSection != null) {
        when {
            subSearchActive -> {
                subSearchActive = false
                subSearchQuery = TextFieldValue()
            }
            favoriteSelection.active -> favoriteSelection.exit()
            recentSelection.active -> recentSelection.exit()
            else -> closeSection()
        }
    }

    // 子页可能由侧边栏直接切换：每次切换都清掉子页搜索与多选，避免把上一页的状态带过来
    LaunchedEffect(openedSection) {
        subSearchQuery = TextFieldValue()
        subSearchActive = false
        recentSelection.exit()
        favoriteSelection.exit()
    }

    // 本地音乐权限状态监听
    val context = LocalContext.current
    val localPermission = remember {
        LocalMusicViewModel.requiredPermission(android.os.Build.VERSION.SDK_INT)
    }
    var localRequested by rememberSaveable { mutableStateOf(false) }
    val localLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        localMusicViewModel.onPermissionResult(isGranted)
        if (isGranted) localMusicViewModel.load()
    }
    LifecycleResumeEffect(localPermission) {
        val has = ContextCompat.checkSelfPermission(context, localPermission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        localMusicViewModel.onPermissionResult(has)
        if (has && localSongs.isEmpty()) localMusicViewModel.load()
        onPauseOrDispose {}
    }

    val deletedToast = stringResource(R.string.toast_playlist_deleted)
    val newPlaylistLabel = stringResource(R.string.lib_new_playlist)
    val importPlaylistLabel = stringResource(R.string.lib_import_qq_playlist)
    val searchPlaceholder = stringResource(R.string.lib_search_placeholder)
    val cancelLabel = stringResource(R.string.action_cancel)
    val backLabel = stringResource(R.string.action_back)

    val isLoggedIn = userProfile != null
    val unifiedPlaylists = remember(
        isLoggedIn,
        customPlaylists,
        cloudCreatedPlaylists,
        cloudCollectedPlaylists,
    ) {
        UnifiedPlaylistMerger.resolveVisiblePlaylists(
            isLoggedIn = isLoggedIn,
            localPlaylists = customPlaylists,
            cloudCreated = cloudCreatedPlaylists,
            cloudCollected = cloudCollectedPlaylists,
        )
    }
    val totalPlaylistsCount = unifiedPlaylists.totalCount

    IosPushAnimatedContent(
        targetState = openedSection,
        isForward = { initial, target -> initial == null && target != null },
        label = "LibraryHierarchyTransition",
        fadeTransition = fadeSectionTransition,
        modifier = modifier,
    ) { activeSection ->
        if (activeSection == null) {
            // ── Level 1: Apple Music 风格清晰类目层级 + 最近添加双列封面画廊 ──
            val galleryTiles = remember(
                unifiedPlaylists,
                cloudAlbums,
            ) {
                buildList<GalleryTile> {
                    unifiedPlaylists.createdCloud.forEach { add(GalleryTile.CloudPl(it)) }
                    unifiedPlaylists.unmergedLocal.forEach { add(GalleryTile.LocalPlaylist(it)) }
                    unifiedPlaylists.collectedCloud.forEach { add(GalleryTile.CloudPl(it)) }
                    if (size < 4) {
                        cloudAlbums.take(4).forEach { add(GalleryTile.Album(it)) }
                    }
                }
            }
            val categoryEntries = listOf(
                LibraryCategoryItem(
                    title = stringResource(R.string.lib_category_favorites),
                    systemName = "heart.fill",
                    count = favoriteSongs.size,
                    iconTint = Color(0xFFFF375F),
                    onClick = { openSection(LibrarySection.FAVORITES) },
                ),
                LibraryCategoryItem(
                    title = stringResource(R.string.lib_category_playlists),
                    systemName = "music.note.list",
                    count = totalPlaylistsCount,
                    iconTint = colors.accent,
                    onClick = { openSection(LibrarySection.PLAYLISTS) },
                ),
                LibraryCategoryItem(
                    title = stringResource(R.string.lib_category_albums),
                    systemName = "square.stack",
                    count = cloudAlbums.size,
                    iconTint = colors.accent,
                    onClick = { openSection(LibrarySection.ALBUMS) },
                ),
                LibraryCategoryItem(
                    title = stringResource(R.string.lib_category_artists),
                    systemName = "music.mic",
                    count = cloudArtists.size,
                    iconTint = colors.accent,
                    onClick = { openSection(LibrarySection.ARTISTS) },
                ),
                LibraryCategoryItem(
                    title = stringResource(R.string.lib_recent),
                    systemName = "clock",
                    count = recentSongs.size,
                    iconTint = colors.accent,
                    onClick = { openSection(LibrarySection.RECENT) },
                ),
                LibraryCategoryItem(
                    title = stringResource(R.string.offline_merged_title),
                    systemName = "arrow.down.circle",
                    count = downloadedCount + localSongs.size,
                    iconTint = colors.accent,
                    onClick = onNavigateToDownloads,
                ),
                LibraryCategoryItem(
                    title = stringResource(R.string.mv_subtitle),
                    systemName = "play.tv",
                    count = 0,
                    iconTint = colors.accent,
                    onClick = onOpenMv,
                ),
            )

            IanPinnedListPage(
                title = stringResource(R.string.nav_library),
                listState = rootListState,
                bottomPadding = bottomPadding,
                horizontalContentPadding = 0.dp,
                largeTitleHorizontalPadding = horizontalPadding,
                verticalArrangement = Arrangement.spacedBy(0.dp),
                backgroundColor = surfaceBackground,
                isRefreshing = isSyncingCloud,
                onRefresh = { libraryViewModel.syncCloudNow() },
                actions = {
                    LiquidDropletTopBarCluster(
                        collapsedState = collapseTopActionsState,
                        avatarUrl = userProfile?.avatarUrl,
                        onAvatarClick = onNavigateToAccount,
                        secondarySlotCount = 2,
                    ) {
                        val createMenuAnchor = rememberGlasmioMenuAnchorState()
                        val rightTargetBounds = LocalTopBarRightMenuTargetBounds.current
                        val menuTracker = LocalTopBarMenuTracker.current
                        var createSessionAcquired by remember { mutableStateOf(false) }
                        androidx.compose.runtime.DisposableEffect(menuTracker) {
                            onDispose {
                                if (createSessionAcquired) {
                                    createSessionAcquired = false
                                    menuTracker?.releaseSession()
                                }
                            }
                        }
                        GlasmioMenu(
                            expanded = showCreateMenu,
                            onExpandedChange = { next ->
                                if (next && !createSessionAcquired) {
                                    createSessionAcquired = true
                                    menuTracker?.acquireSession()
                                }
                                showCreateMenu = next
                            },
                            onClosed = {
                                if (createSessionAcquired) {
                                    createSessionAcquired = false
                                    menuTracker?.releaseSession()
                                }
                            },
                            itemCount = 2,
                            backdrop = blurBackdrop,
                            menuAnchorState = createMenuAnchor,
                            externalAnchorBounds = rightTargetBounds,
                            anchor = { onOpen ->
                                GlasmioIconButton(
                                    onClick = onOpen,
                                    nativeNavigationFlex = true,
                                    modifier = Modifier.glasmioMenuAnchor(createMenuAnchor, onOpenMenu = onOpen),
                                ) {
                                    SfIcon("plus", newPlaylistLabel, size = 19.dp)
                                }
                            },
                        ) { childBackdrop, close ->
                            GlasmioMenuItem(
                                title = newPlaylistLabel,
                                systemName = "plus.circle",
                                backdrop = childBackdrop,
                                onClick = {
                                    close()
                                    showCreatePlaylistDialog = true
                                },
                            )
                            GlasmioMenuItem(
                                title = importPlaylistLabel,
                                systemName = "square.and.arrow.down",
                                backdrop = childBackdrop,
                                onClick = {
                                    close()
                                    showImportDialog = true
                                },
                            )
                        }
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
                // ── 类目层级列表（平板 >= 720dp 自适应多列 Bento 卡片；手机保留原版垂直列表）──
                if (useTabletBento) {
                    val bentoCols = if (contentWidthDp >= 960) 3 else 2
                    val bentoRows = categoryEntries.chunked(bentoCols)
                    itemsIndexed(
                        items = bentoRows,
                        key = { idx, _ -> "lib_bento_row_$idx" },
                        contentType = { _, _ -> "lib_bento_row" },
                    ) { rowIdx, rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = horizontalPadding,
                                    end = horizontalPadding,
                                    bottom = if (rowIdx < bentoRows.lastIndex) 12.dp else 0.dp,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowItems.forEach { entry ->
                                LibraryBentoCategoryCard(
                                    item = entry,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (rowItems.size < bentoCols) {
                                repeat(bentoCols - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    item(key = "lib-categories") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            categoryEntries.forEachIndexed { index, entry ->
                                LibraryCategoryRow(
                                    title = entry.title,
                                    systemName = entry.systemName,
                                    count = entry.count,
                                    iconTint = entry.iconTint,
                                    showTopDivider = index == 0,
                                    horizontalPadding = horizontalPadding,
                                    onClick = entry.onClick,
                                )
                            }
                        }
                    }
                }

                // ── 最近添加 / 我的歌单双列画廊 ──
                item(key = "lib-gallery-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = horizontalPadding,
                                end = horizontalPadding,
                                top = 26.dp,
                                bottom = 12.dp,
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.lib_recently_added),
                            style = IosTypography.title2,
                            fontWeight = FontWeight.Bold,
                            color = colors.content,
                        )
                        GlasmioButton(
                            onClick = { showCreatePlaylistDialog = true },
                            size = GlasmioButtonSize.Small,
                        ) {
                            SfIcon("plus", null, size = 12.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(newPlaylistLabel)
                        }
                    }
                }

                if (galleryTiles.isEmpty() && isSyncingCloud && userProfile != null) {
                    item(key = "lib-gallery-loading", contentType = "lib_gallery_skeleton") {
                        val shimmerProgress = rememberShimmerProgress()
                        CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                repeat(2) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                                    ) {
                                        repeat(gridColumns) {
                                            SkeletonSquareCard(
                                                cornerRadius = 16.dp,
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
                } else if (galleryTiles.isEmpty()) {
                    item(key = "lib-gallery-starter") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            LibraryStarterCard(
                                title = stringResource(R.string.lib_category_favorites),
                                subtitle = stringResource(R.string.lib_song_count, favoriteSongs.size),
                                systemName = "heart.fill",
                                gradient = listOf(Color(0xFFFF375F), Color(0xFFFF6482)),
                                onClick = { openSection(LibrarySection.FAVORITES) },
                                modifier = Modifier.weight(1f),
                            )
                            LibraryStarterCard(
                                title = if (userProfile == null) {
                                    stringResource(R.string.account_login_sync_short)
                                } else {
                                    newPlaylistLabel
                                },
                                subtitle = if (userProfile == null) {
                                    stringResource(R.string.lib_sync_qq_hint)
                                } else {
                                    stringResource(R.string.lib_create_first_playlist)
                                },
                                systemName = if (userProfile == null) "icloud.and.arrow.down" else "plus",
                                gradient = listOf(Color(0xFF0A84FF), Color(0xFF5E5CE6)),
                                onClick = {
                                    if (userProfile == null) onNavigateToAccount()
                                    else showCreatePlaylistDialog = true
                                },
                                modifier = Modifier.weight(1f),
                            )
                            // 平板：按画廊列数补齐空槽，避免两张引导卡被拉成全屏巨幅方块
                            repeat((gridColumns - 2).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    val rows = galleryTiles.take(if (useTabletBento) 24 else 16).chunked(gridColumns)
                    itemsIndexed(
                        items = rows,
                        key = { idx, row -> "gallery_row_${row.first().stableKey}_$idx" },
                        contentType = { _, _ -> "lib_gallery_row" },
                    ) { _, row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = horizontalPadding,
                                    end = horizontalPadding,
                                    bottom = 16.dp,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            row.forEach { tile ->
                                LibraryArtworkTile(
                                    tile = tile,
                                    onClick = {
                                        when (tile) {
                                            is GalleryTile.LocalPlaylist ->
                                                onNavigateToPlaylist(tile.card.id, tile.card.name)
                                            is GalleryTile.CloudPl ->
                                                onNavigateToOnlinePlaylist(tile.playlist.dissId, tile.playlist.title, tile.playlist.coverUrl)
                                            is GalleryTile.Album ->
                                                onNavigateToAlbum(tile.album.albumMid, tile.album.name, tile.album.coverUrl)
                                        }
                                    },
                                    onDelete = when (tile) {
                                        is GalleryTile.LocalPlaylist -> {
                                            {
                                                libraryViewModel.deleteCustomPlaylist(tile.card.id)
                                                AppToastManager.show(deletedToast)
                                            }
                                        }
                                        is GalleryTile.CloudPl -> if (tile.playlist.isOwned && tile.playlist.dirId > 0) {
                                            { libraryViewModel.deleteCloudPlaylist(tile.playlist.dirId) }
                                        } else null
                                        is GalleryTile.Album -> null
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size < gridColumns) {
                                repeat(gridColumns - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // ── Level 2: 对应类目详情页（支持 iOS 左边缘右滑返回 + MeiloX 点开式顶栏搜索）──
            val subListState = rememberLazyListState()
            val subSearchAnchor = rememberExpandableSearchAnchor()
            val subSearchShowing = subSearchActive || subSearchAnchor.isMorphingOrActive
            val searchDesc = stringResource(R.string.nav_search)
            val sectionTitle = when (activeSection) {
                LibrarySection.FAVORITES -> stringResource(R.string.lib_category_favorites)
                LibrarySection.PLAYLISTS -> stringResource(R.string.lib_category_playlists)
                LibrarySection.ALBUMS -> stringResource(R.string.lib_category_albums)
                LibrarySection.ARTISTS -> stringResource(R.string.lib_category_artists)
                LibrarySection.RECENT -> stringResource(R.string.lib_recent)
                LibrarySection.LOCAL -> stringResource(R.string.lib_local)
            }

            Box(modifier = Modifier.fillMaxSize()) {
                val canSyncSection = activeSection != LibrarySection.LOCAL
                val trimmedQuery = subSearchQuery.text.trim()
                val displayedFavoriteSongs by produceState(
                    initialValue = if (activeSection == LibrarySection.FAVORITES &&
                        trimmedQuery.isEmpty() &&
                        favoriteSortOrder == LibrarySongSortOrder.DEFAULT
                    ) favoriteSongs else emptyList(),
                    activeSection,
                    favoriteSongs,
                    trimmedQuery,
                    favoriteSortOrder,
                ) {
                    value = if (activeSection != LibrarySection.FAVORITES) {
                        emptyList()
                    } else if (trimmedQuery.isEmpty() && favoriteSortOrder == LibrarySongSortOrder.DEFAULT) {
                        favoriteSongs
                    } else {
                        withContext(Dispatchers.Default) {
                            filterAndSortLibrarySongs(favoriteSongs, trimmedQuery, favoriteSortOrder)
                        }
                    }
                }
                val displayedFavoriteIds = remember(displayedFavoriteSongs) {
                    displayedFavoriteSongs.map { it.songmid }
                }
                val displayedRecentSongs by produceState(
                    initialValue = if (activeSection == LibrarySection.RECENT &&
                        trimmedQuery.isEmpty() &&
                        recentSortOrder == LibrarySongSortOrder.DEFAULT
                    ) recentSongs else emptyList(),
                    activeSection,
                    recentSongs,
                    trimmedQuery,
                    recentSortOrder,
                ) {
                    value = if (activeSection != LibrarySection.RECENT) {
                        emptyList()
                    } else if (trimmedQuery.isEmpty() && recentSortOrder == LibrarySongSortOrder.DEFAULT) {
                        recentSongs
                    } else {
                        withContext(Dispatchers.Default) {
                            filterAndSortLibrarySongs(recentSongs, trimmedQuery, recentSortOrder)
                        }
                    }
                }
                val displayedRecentIds = remember(displayedRecentSongs) {
                    displayedRecentSongs.map { it.songmid }
                }
                IanPinnedListPage(
                    title = if (subSearchShowing) "" else sectionTitle,
                    listState = subListState,
                    bottomPadding = bottomPadding,
                    horizontalContentPadding = 0.dp,
                    largeTitleHorizontalPadding = horizontalPadding,
                    onNavigateBack = if (subSearchShowing) null else ::closeSection,
                    navigateBackContentDescription = backLabel,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    backgroundColor = surfaceBackground,
                    isRefreshing = canSyncSection && isSyncingCloud,
                    onRefresh = if (canSyncSection) ({ libraryViewModel.syncCloudNow() }) else null,
                    modifier = Modifier.iosSwipeBack(
                        enabled = !subSearchShowing,
                        onBack = ::closeSection,
                    ),
                    actions = {
                        if (!subSearchShowing) {
                            val sortMenuAnchor = rememberGlasmioMenuAnchorState()
                            var toolbarRightEdgeBounds by remember { mutableStateOf<Rect?>(null) }
                            if (activeSection == LibrarySection.FAVORITES || activeSection == LibrarySection.RECENT) {
                                val currentSort = if (activeSection == LibrarySection.FAVORITES) {
                                    favoriteSortOrder
                                } else {
                                    recentSortOrder
                                }
                                val sortDesc = stringResource(R.string.lib_sort_title)
                                GlasmioMenu(
                                    expanded = showSortMenu,
                                    onExpandedChange = { showSortMenu = it },
                                    itemCount = LibrarySongSortOrder.entries.size,
                                    backdrop = blurBackdrop,
                                    menuAnchorState = sortMenuAnchor,
                                    externalAnchorBounds = toolbarRightEdgeBounds,
                                    anchor = { onOpen ->
                                        GlasmioIconButton(
                                            onClick = onOpen,
                                            nativeNavigationFlex = true,
                                            modifier = Modifier.glasmioMenuAnchor(sortMenuAnchor, onOpenMenu = onOpen),
                                        ) {
                                            SfIcon(
                                                systemName = "arrow.up.arrow.down",
                                                contentDescription = sortDesc,
                                                tint = if (currentSort != LibrarySongSortOrder.DEFAULT) colors.accent else colors.content,
                                                size = 18.dp,
                                            )
                                        }
                                    },
                                ) { childBackdrop, close ->
                                    val sortLabels = listOf(
                                        LibrarySongSortOrder.DEFAULT to stringResource(R.string.lib_sort_default),
                                        LibrarySongSortOrder.TITLE to stringResource(R.string.lib_sort_name),
                                        LibrarySongSortOrder.ARTIST to stringResource(R.string.lib_sort_artist),
                                        LibrarySongSortOrder.PLAY_COUNT to stringResource(R.string.lib_sort_play_count),
                                    )
                                    sortLabels.forEach { (order, label) ->
                                        GlasmioMenuItem(
                                            title = label,
                                            systemName = if (currentSort == order) "checkmark" else null,
                                            backdrop = childBackdrop,
                                            onClick = {
                                                close()
                                                if (activeSection == LibrarySection.FAVORITES) {
                                                    favoriteSortOrder = order
                                                } else {
                                                    recentSortOrder = order
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                            GlasmioIconButton(
                                onClick = { subSearchActive = true },
                                nativeNavigationFlex = true,
                                modifier = Modifier
                                    .expandableSearchSource(subSearchAnchor)
                                    .onGloballyPositioned { coords ->
                                        val b = coords.boundsInWindow()
                                        if (!b.isEmpty) toolbarRightEdgeBounds = b
                                    },
                            ) {
                                SfIcon(symbol = SfSymbol.Search, contentDescription = searchDesc)
                            }
                            if (activeSection == LibrarySection.PLAYLISTS) {
                                val createMenuAnchor = rememberGlasmioMenuAnchorState()
                                var createMenuBounds by remember { mutableStateOf<Rect?>(null) }
                                GlasmioMenu(
                                    expanded = showCreateMenu,
                                    onExpandedChange = { showCreateMenu = it },
                                    itemCount = 2,
                                    backdrop = blurBackdrop,
                                    menuAnchorState = createMenuAnchor,
                                    externalAnchorBounds = createMenuBounds,
                                    anchor = { onOpen ->
                                        GlasmioIconButton(
                                            onClick = onOpen,
                                            nativeNavigationFlex = true,
                                            modifier = Modifier
                                                .glasmioMenuAnchor(createMenuAnchor, onOpenMenu = onOpen)
                                                .onGloballyPositioned { coords ->
                                                    val b = coords.boundsInWindow()
                                                    if (!b.isEmpty) createMenuBounds = b
                                                },
                                        ) {
                                            SfIcon("plus", newPlaylistLabel, size = 19.dp)
                                        }
                                    },
                                ) { childBackdrop, close ->
                                    GlasmioMenuItem(
                                        title = newPlaylistLabel,
                                        systemName = "plus.circle",
                                        backdrop = childBackdrop,
                                        onClick = {
                                            close()
                                            showCreatePlaylistDialog = true
                                        },
                                    )
                                    GlasmioMenuItem(
                                        title = importPlaylistLabel,
                                        systemName = "square.and.arrow.down",
                                        backdrop = childBackdrop,
                                        onClick = {
                                            close()
                                            showImportDialog = true
                                        },
                                    )
                                }
                            }
                        }
                    },
                ) {
                    when (activeSection) {
                        LibrarySection.FAVORITES -> favoriteSongsItems(
                            filteredSongs = displayedFavoriteSongs,
                            allIds = displayedFavoriteIds,
                            hasAnySongs = favoriteSongs.isNotEmpty(),
                            sortOrder = favoriteSortOrder,
                            onSongClick = onSongClick,
                            onPlayAll = onPlayAll,
                            selection = favoriteSelection,
                            onRemoveSelected = { ids -> libraryViewModel.removeFavorites(ids) },
                        )

                        LibrarySection.PLAYLISTS -> unifiedPlaylistsItems(
                            customPlaylists = unifiedPlaylists.unmergedLocal,
                            cloudCreated = unifiedPlaylists.createdCloud,
                            cloudCollected = unifiedPlaylists.collectedCloud,
                            isSyncing = isSyncingCloud && userProfile != null,
                            filterTab = playlistFilterTab,
                            onFilterTabChange = { playlistFilterTab = it },
                            query = trimmedQuery,
                            columns = gridColumns,
                            horizontalPadding = horizontalPadding,
                            onCreateClick = { showCreatePlaylistDialog = true },
                            onImportClick = { showImportDialog = true },
                            onLocalPlaylistClick = { onNavigateToPlaylist(it.id, it.name) },
                            onCloudPlaylistClick = {
                                onNavigateToOnlinePlaylist(it.dissId, it.title, it.coverUrl)
                            },
                            onDeleteLocalPlaylist = { id ->
                                libraryViewModel.deleteCustomPlaylist(id)
                                AppToastManager.show(deletedToast)
                            },
                            onDeleteCloudPlaylist = { dirId ->
                                libraryViewModel.deleteCloudPlaylist(dirId)
                            },
                        )

                        LibrarySection.ALBUMS -> cloudAlbumsItems(
                            albums = cloudAlbums,
                            isLoggedIn = userProfile != null,
                            isSyncing = isSyncingCloud,
                            query = trimmedQuery,
                            columns = gridColumns,
                            horizontalPadding = horizontalPadding,
                            onAlbumClick = { onNavigateToAlbum(it.albumMid, it.name, it.coverUrl) },
                            onLoginClick = onNavigateToAccount,
                        )

                        LibrarySection.ARTISTS -> cloudArtistsItems(
                            artists = cloudArtists,
                            isLoggedIn = userProfile != null,
                            isSyncing = isSyncingCloud,
                            query = trimmedQuery,
                            columns = gridColumns,
                            horizontalPadding = horizontalPadding,
                            onArtistClick = { onNavigateToArtist(it.singerMid, it.name, it.avatarUrl) },
                            onLoginClick = onNavigateToAccount,
                        )

                        LibrarySection.RECENT -> recentSongsItems(
                            filteredSongs = displayedRecentSongs,
                            allIds = displayedRecentIds,
                            hasAnySongs = recentSongs.isNotEmpty(),
                            sortOrder = recentSortOrder,
                            onSongClick = onSongClick,
                            onPlayAll = onPlayAll,
                            selection = recentSelection,
                            onRemoveSelected = { ids -> libraryViewModel.removeRecentSongs(ids) },
                        )

                        LibrarySection.LOCAL -> localMusicItems(
                            songs = localSongs,
                            query = trimmedQuery,
                            loading = localLoading,
                            permissionGranted = localPermissionGranted,
                            deniedBefore = localRequested,
                            onGrantPermission = {
                                localRequested = true
                                localLauncher.launch(localPermission)
                            },
                            onSongClick = onLocalSongClick,
                            onPlayAll = onLocalPlayAll,
                        )
                    }
                }

                ExpandableTopSearchOverlay(
                    visible = subSearchActive,
                    query = subSearchQuery,
                    onQueryChange = { subSearchQuery = it },
                    onDismiss = {
                        subSearchActive = false
                        subSearchQuery = TextFieldValue()
                        focusManager.clearFocus()
                    },
                    placeholder = searchPlaceholder,
                    cancelLabel = cancelLabel,
                    backdropColor = surfaceBackground,
                    anchor = subSearchAnchor,
                )
            }
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                libraryViewModel.createCustomPlaylist(name)
                showCreatePlaylistDialog = false
            },
        )
    }

    if (showImportDialog) {
        ImportPlaylistDialog(
            isImporting = isImporting,
            importStatus = importStatus,
            onDismiss = {
                showImportDialog = false
                importStatus = ""
            },
            onImport = { url ->
                isImporting = true
                importStatus = ""
                libraryViewModel.importQQPlaylist(url) { name, count ->
                    isImporting = false
                    importStatus = if (name != null && count > 0) {
                        "导入成功：「$name」，共 $count 首歌曲"
                    } else {
                        "导入失败，请检查链接是否正确"
                    }
                }
            },
        )
    }
}

// ── Apple Music 风格层级类目行 & 平板 Bento 快捷卡片 ──

private data class LibraryCategoryItem(
    val title: String,
    val systemName: String,
    val count: Int,
    val iconTint: Color,
    val onClick: () -> Unit,
)

@Composable
private fun LibraryBentoCategoryCard(
    item: LibraryCategoryItem,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(16.dp) }
    val cardBg = colors.content.copy(alpha = if (colors.isDark) 0.08f else 0.045f)
    val borderColor = colors.content.copy(alpha = if (colors.isDark) 0.12f else 0.08f)
    Row(
        modifier = modifier
            .heightIn(min = 70.dp)
            .clip(shape)
            .background(cardBg)
            .border(0.5.dp, borderColor, shape)
            .clickable(role = Role.Button, onClick = item.onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(ContinuousRoundedRectangle(10.dp))
                .background(item.iconTint.copy(alpha = if (colors.isDark) 0.22f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = item.systemName,
                contentDescription = null,
                tint = item.iconTint,
                size = 20.dp,
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = IosTypography.headline,
                fontWeight = FontWeight.SemiBold,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.count > 0) {
                Text(
                    text = item.count.toString(),
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                )
            }
        }
        SfIcon(
            systemName = "chevron.right",
            contentDescription = null,
            tint = colors.tertiaryContent,
            size = 13.dp,
            weight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun LibraryCategoryRow(
    title: String,
    systemName: String,
    count: Int,
    onClick: () -> Unit,
    iconTint: Color = LocalGlassColors.current.accent,
    showTopDivider: Boolean = false,
    horizontalPadding: Dp = IanHomeRowHorizontalPadding,
) {
    val colors = LocalGlassColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showTopDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = horizontalPadding),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = horizontalPadding, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(30.dp),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = systemName,
                    contentDescription = null,
                    tint = iconTint,
                    size = 22.dp,
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = title,
                style = IosTypography.title3.copy(fontSize = 19.sp, fontWeight = FontWeight.Normal),
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count > 0) {
                Text(
                    text = count.toString(),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                )
                Spacer(Modifier.width(8.dp))
            }
            SfIcon(
                systemName = "chevron.right",
                contentDescription = null,
                tint = colors.tertiaryContent,
                size = 13.dp,
                weight = FontWeight.SemiBold,
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = horizontalPadding + 44.dp),
            thickness = 0.5.dp,
            color = songListDividerColor(),
        )
    }
}

@Composable
private fun LibraryStarterCard(
    title: String,
    subtitle: String,
    systemName: String,
    gradient: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val shape = remember { ContinuousRoundedRectangle(16.dp) }
    val tileInteraction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .liquidPressFeedback(tileInteraction, pressedScale = 0.962f, pressedAlpha = 0.92f)
            .clickable(
                interactionSource = tileInteraction,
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
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.30f else 0.10f),
                        offset = DpOffset(0.dp, 4.dp),
                    ),
                )
                .clip(shape)
                .background(Brush.linearGradient(gradient))
                .homeArtworkBorder(shape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = systemName,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.92f),
                size = 44.dp,
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = title,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = IosTypography.caption,
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val TileFallbackGradients: List<List<Color>> = listOf(
    listOf(Color(0xFF3E4C6E), Color(0xFF1F273B)),
    listOf(Color(0xFF6B3F5E), Color(0xFF2D1B2E)),
    listOf(Color(0xFF2D5A5B), Color(0xFF162C30)),
    listOf(Color(0xFF6B4F3B), Color(0xFF2E2118)),
    listOf(Color(0xFF454074), Color(0xFF1D1B38)),
)

@Composable
private fun LibraryArtworkTile(
    tile: GalleryTile,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val backdrop = LocalBlurBackdrop.current
    val shape = remember { ContinuousRoundedRectangle(16.dp) }
    var menuExpanded by remember(tile.stableKey) { mutableStateOf(false) }
    val gradient = remember(tile.stableKey) {
        TileFallbackGradients[(tile.stableKey.hashCode() and Int.MAX_VALUE) % TileFallbackGradients.size]
    }
    val tileInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .liquidPressFeedback(tileInteraction, pressedScale = 0.962f, pressedAlpha = 0.92f)
            .clickable(
                interactionSource = tileInteraction,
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
                        color = Color.Black.copy(alpha = if (colors.isDark) 0.30f else 0.10f),
                        offset = DpOffset(0.dp, 4.dp),
                    ),
                )
                .clip(shape)
                .background(Brush.linearGradient(gradient))
                .homeArtworkBorder(shape),
        ) {
            if (tile.coverUrl.isNotBlank()) {
                IanAsyncImage(
                    model = tile.coverUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                SfIcon(
                    symbol = SfSymbol.MusicNoteList,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    size = 40.dp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            if (onDelete != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                ) {
                    GlasmioMenu(
                        expanded = menuExpanded,
                        onExpandedChange = { menuExpanded = it },
                        itemCount = 1,
                        backdrop = backdrop,
                        anchor = { onOpen ->
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.42f))
                                    .clickable(role = Role.Button, onClick = onOpen),
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(
                                    symbol = SfSymbol.Ellipsis,
                                    contentDescription = stringResource(R.string.track_more_actions),
                                    tint = Color.White,
                                    size = 14.dp,
                                )
                            }
                        },
                    ) { childBackdrop, close ->
                        GlasmioMenuItem(
                            title = stringResource(R.string.lib_delete_playlist),
                            systemName = "trash",
                            destructive = true,
                            backdrop = childBackdrop,
                            onClick = {
                                close()
                                onDelete()
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(7.dp))
        Text(
            text = tile.title,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = tile.subtitle,
            style = IosTypography.caption,
            color = colors.secondaryContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 16.dp),
        )
    }
}

// ── Level 2: 统一歌单（云端自建 + 本地自建 + 云端收藏）──

private fun LazyListScope.unifiedPlaylistsItems(
    customPlaylists: List<PlaylistCard>,
    cloudCreated: List<CloudPlaylist>,
    cloudCollected: List<CloudPlaylist>,
    isSyncing: Boolean,
    filterTab: Int,
    onFilterTabChange: (Int) -> Unit,
    query: String,
    columns: Int,
    horizontalPadding: Dp,
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit,
    onLocalPlaylistClick: (PlaylistCard) -> Unit,
    onCloudPlaylistClick: (CloudPlaylist) -> Unit,
    onDeleteLocalPlaylist: (Long) -> Unit,
    onDeleteCloudPlaylist: (Int) -> Unit,
) {
    item(key = "pl-filter-seg") {
        val segItems = listOf(
            0 to stringResource(R.string.browse_all_categories),
            1 to stringResource(R.string.lib_playlists_created),
            2 to stringResource(R.string.lib_playlists_collected),
        )
        GlasmioSegmentedControl(
            items = segItems,
            selected = filterTab,
            onSelected = onFilterTabChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 4.dp),
        )
    }

    val allTiles = buildList<GalleryTile> {
        if (filterTab == 0 || filterTab == 1) {
            cloudCreated.forEach { add(GalleryTile.CloudPl(it)) }
            customPlaylists.forEach { add(GalleryTile.LocalPlaylist(it)) }
        }
        if (filterTab == 0 || filterTab == 2) {
            cloudCollected.forEach { add(GalleryTile.CloudPl(it)) }
        }
    }
    val filtered = if (query.isBlank()) allTiles else {
        val q = query.lowercase()
        allTiles.filter { it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q) }
    }

    if (filtered.isEmpty() && isSyncing && query.isBlank()) {
        item(key = "pl-loading", contentType = "pl_skeleton") {
            val shimmerProgress = rememberShimmerProgress()
            CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    repeat(2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            repeat(columns) {
                                SkeletonSquareCard(
                                    cornerRadius = 16.dp,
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
        return
    }

    if (filtered.isEmpty()) {
        item(key = "pl-empty") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val colors = LocalGlassColors.current
                SfIcon(
                    symbol = SfSymbol.MusicNoteList,
                    contentDescription = null,
                    tint = colors.tertiaryContent,
                    size = 42.dp,
                )
                Text(
                    text = if (query.isNotBlank()) stringResource(R.string.lib_no_matching_songs)
                    else stringResource(R.string.lib_playlists_empty),
                    style = IosTypography.subheadline,
                    color = colors.secondaryContent,
                    textAlign = TextAlign.Center,
                )
                val emptyCanvas = if (colors.isDark) colors.groupedBackground else Color.White
                val emptyBackdrop = rememberCanvasBackdrop { drawRect(emptyCanvas) }
                CompositionLocalProvider(
                    LocalIosToolbarActionGroup provides null,
                    LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
                ) {
                    BottomNavigationContact(
                        backdrop = emptyBackdrop,
                        fillMaxWidth = false,
                        modifier = Modifier.height(40.dp),
                    ) {
                        GlassSurface(
                            onClick = onCreateClick,
                            emphasis = GlassEmphasis.Prominent,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            navigationSurfaceColor = colors.accent,
                            backdrop = emptyBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier.height(40.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.lib_new_playlist),
                                style = IosTypography.footnote,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            )
                        }
                        Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))
                        GlassSurface(
                            onClick = onImportClick,
                            emphasis = GlassEmphasis.Regular,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            backdrop = emptyBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier.height(40.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.lib_import_qq_playlist),
                                style = IosTypography.footnote,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.content,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val rows = filtered.chunked(columns)
    itemsIndexed(
        items = rows,
        key = { idx, row -> "pl_grid_${row.first().stableKey}_$idx" },
        contentType = { _, _ -> "pl_grid_row" },
    ) { _, row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 6.dp,
                    bottom = 10.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
        ) {
            row.forEach { tile ->
                LibraryArtworkTile(
                    tile = tile,
                    onClick = {
                        when (tile) {
                            is GalleryTile.LocalPlaylist -> onLocalPlaylistClick(tile.card)
                            is GalleryTile.CloudPl -> onCloudPlaylistClick(tile.playlist)
                            is GalleryTile.Album -> Unit
                        }
                    },
                    onDelete = when (tile) {
                        is GalleryTile.LocalPlaylist -> { { onDeleteLocalPlaylist(tile.card.id) } }
                        is GalleryTile.CloudPl -> if (tile.playlist.isOwned && tile.playlist.dirId > 0) {
                            { onDeleteCloudPlaylist(tile.playlist.dirId) }
                        } else null
                        is GalleryTile.Album -> null
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (row.size < columns) {
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ── Level 2: 收藏专辑 ──

private fun LazyListScope.cloudAlbumsItems(
    albums: List<CloudAlbum>,
    isLoggedIn: Boolean,
    isSyncing: Boolean,
    query: String,
    columns: Int,
    horizontalPadding: Dp,
    onAlbumClick: (CloudAlbum) -> Unit,
    onLoginClick: () -> Unit,
) {
    val filtered = if (query.isBlank()) albums else {
        val q = query.lowercase()
        albums.filter { it.name.lowercase().contains(q) || it.artist.lowercase().contains(q) }
    }
    if (filtered.isEmpty() && isSyncing && isLoggedIn && query.isBlank()) {
        item(key = "albums-loading", contentType = "albums_skeleton") {
            val shimmerProgress = rememberShimmerProgress()
            CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPadding, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    repeat(2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
                        ) {
                            repeat(columns) {
                                SkeletonSquareCard(
                                    cornerRadius = 16.dp,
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
        return
    }
    if (filtered.isEmpty()) {
        item(key = "albums-empty") {
            CloudSyncEmptyState(
                symbol = "square.stack",
                message = when {
                    query.isNotBlank() -> stringResource(R.string.lib_no_matching_songs)
                    !isLoggedIn -> stringResource(R.string.lib_login_to_sync_albums)
                    else -> stringResource(R.string.lib_no_collected_albums)
                },
                showLoginButton = !isLoggedIn && query.isBlank(),
                onLoginClick = onLoginClick,
            )
        }
        return
    }
    val rows = filtered.map { GalleryTile.Album(it) }.chunked(columns)
    itemsIndexed(
        items = rows,
        key = { idx, row -> "alb_grid_${row.first().stableKey}_$idx" },
        contentType = { _, _ -> "alb_grid_row" },
    ) { _, row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = horizontalPadding,
                    end = horizontalPadding,
                    top = 6.dp,
                    bottom = 10.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(IanHomeCardSpacing),
        ) {
            row.forEach { tile ->
                LibraryArtworkTile(
                    tile = tile,
                    onClick = { onAlbumClick(tile.album) },
                    modifier = Modifier.weight(1f),
                )
            }
            if (row.size < columns) {
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// ── Level 2: 关注歌手（手机端清晰列表，平板端响应圆形画廊网格）──

private fun LazyListScope.cloudArtistsItems(
    artists: List<CloudArtist>,
    isLoggedIn: Boolean,
    isSyncing: Boolean,
    query: String,
    columns: Int,
    horizontalPadding: Dp,
    onArtistClick: (CloudArtist) -> Unit,
    onLoginClick: () -> Unit,
) {
    val filtered = if (query.isBlank()) artists else {
        val q = query.lowercase()
        artists.filter { it.name.lowercase().contains(q) }
    }
    val useGrid = columns >= 3
    val artistColumns = if (columns >= 5) 5 else columns.coerceAtLeast(3)

    if (filtered.isEmpty() && isSyncing && isLoggedIn && query.isBlank()) {
        item(key = "artists-loading", contentType = "artists_skeleton") {
            val shimmerProgress = rememberShimmerProgress()
            CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                if (useGrid) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadding, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        repeat(2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                repeat(artistColumns) {
                                    SkeletonAvatarCard(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        repeat(7) { idx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadding, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SkeletonBox(modifier = Modifier.size(54.dp), shape = CircleShape)
                                Spacer(Modifier.width(14.dp))
                                SkeletonBox(
                                    modifier = Modifier
                                        .fillMaxWidth(if (idx % 2 == 0) 0.44f else 0.58f)
                                        .height(15.dp),
                                )
                            }
                            if (idx < 6) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = horizontalPadding + 68.dp),
                                    thickness = 0.5.dp,
                                    color = songListDividerColor(),
                                )
                            }
                        }
                    }
                }
            }
        }
        return
    }

    if (filtered.isEmpty()) {
        item(key = "artists-empty") {
            CloudSyncEmptyState(
                symbol = "music.mic",
                message = when {
                    query.isNotBlank() -> stringResource(R.string.lib_no_matching_songs)
                    !isLoggedIn -> stringResource(R.string.lib_login_to_sync_artists)
                    else -> stringResource(R.string.lib_no_followed_artists)
                },
                showLoginButton = !isLoggedIn && query.isBlank(),
                onLoginClick = onLoginClick,
            )
        }
        return
    }
    if (useGrid) {
        val rows = filtered.chunked(artistColumns)
        itemsIndexed(
            items = rows,
            key = { idx, row -> "artist_grid_${row.first().singerMid}_$idx" },
            contentType = { _, _ -> "artist_grid_row" },
        ) { _, row ->
            val colors = LocalGlassColors.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                row.forEach { artist ->
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .liquidPressFeedback(interaction, pressedScale = 0.95f)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Button,
                            ) { onArtistClick(artist) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                                .homeArtworkBorder(CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (artist.avatarUrl.isNotBlank()) {
                                IanAsyncImage(
                                    model = artist.avatarUrl,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                SfIcon("music.mic", null, tint = colors.tertiaryContent, size = 28.dp)
                            }
                        }
                        Text(
                            text = artist.name,
                            style = IosTypography.subheadline,
                            fontWeight = FontWeight.Medium,
                            color = colors.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                repeat(artistColumns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        return
    }
    itemsIndexed(
        items = filtered,
        key = { idx, artist -> "artist_${artist.singerMid}_$idx" },
        contentType = { _, _ -> "artist_list_row" },
    ) { index, artist ->
        val colors = LocalGlassColors.current
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onArtistClick(artist) }
                    .padding(horizontal = horizontalPadding, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .homeArtworkBorder(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artist.avatarUrl.isNotBlank()) {
                        IanAsyncImage(
                            model = artist.avatarUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        SfIcon("music.mic", null, tint = colors.tertiaryContent, size = 22.dp)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = artist.name,
                    style = IosTypography.headline,
                    fontWeight = FontWeight.Medium,
                    color = colors.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SfIcon(
                    systemName = "chevron.right",
                    contentDescription = null,
                    tint = colors.tertiaryContent,
                    size = 13.dp,
                )
            }
            if (index < filtered.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = horizontalPadding + 68.dp),
                    thickness = 0.5.dp,
                    color = songListDividerColor(),
                )
            }
        }
    }
}

@Composable
private fun CloudSyncEmptyState(
    symbol: String,
    message: String,
    showLoginButton: Boolean,
    onLoginClick: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SfIcon(
            systemName = symbol,
            contentDescription = null,
            tint = colors.tertiaryContent,
            size = 42.dp,
        )
        Text(
            text = message,
            style = IosTypography.subheadline,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
        )
        if (showLoginButton) {
            GlasmioButton(
                onClick = onLoginClick,
                emphasis = GlassEmphasis.Prominent,
                size = GlasmioButtonSize.Medium,
            ) {
                Text(stringResource(R.string.account_login_primary_cta))
            }
        }
    }
}
