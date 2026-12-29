package com.ianmusica.android.ui.downloads

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.R
import com.ianmusica.android.domain.DownloadedSong
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.formatBytes
import com.ianmusica.android.ui.components.ExpandableTopSearchOverlay
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanHomeRowHorizontalPadding
import com.ianmusica.android.ui.components.IanPinnedListPage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.IanSmallArtworkLoadingSize
import com.ianmusica.android.ui.components.LiquidDropletPresence
import com.ianmusica.android.ui.components.LocalShimmerProgress
import com.ianmusica.android.ui.components.SkeletonSongRow
import com.ianmusica.android.ui.components.SongMoreMenuButton
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.adaptiveHorizontalPaddingDp
import com.ianmusica.android.ui.components.expandableSearchSource
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.ianmusica.android.ui.components.iosSwipeBack
import com.ianmusica.android.ui.components.rememberExpandableSearchAnchor
import com.ianmusica.android.ui.components.rememberShimmerProgress
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.songListDividerColor
import com.ianmusica.android.ui.library.LocalMusicViewModel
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
import io.github.neoruaa.glasmio.glass.glasmioMenuAnchor
import io.github.neoruaa.glasmio.glass.rememberGlasmioMenuAnchorState
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSectionTitle
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl

/** 「本地与下载」统一离线曲库分页。 */
enum class OfflineTab {
    ALL,
    DOWNLOADED,
    LOCAL,
}

/** 离线曲库统一条目（融合应用内已下载与设备本地扫描音频）。 */
sealed interface OfflineTrackEntry {
    val stableKey: String
    val songmid: String
    val title: String
    val artist: String
    val albumUrl: String

    data class Downloaded(val item: DownloadedSong) : OfflineTrackEntry {
        override val stableKey: String = "dl_${item.songmid}"
        override val songmid: String = item.songmid
        override val title: String = item.title
        override val artist: String = item.artist
        override val albumUrl: String = item.albumUrl
    }

    data class Local(val song: Song) : OfflineTrackEntry {
        override val stableKey: String = "loc_${song.id}"
        override val songmid: String = song.id
        override val title: String = song.title
        override val artist: String = song.artist
        override val albumUrl: String = song.albumUrl
    }
}

/**
 * 合并「已下载」与「本地扫描」曲目并去重：
 * - 已下载条目始终优先保留（带高清封面、精确文件体积与单曲删除能力）；
 * - 若设备 MediaStore 扫描到同一首已下载文件（同标题+同歌手或同 songId），自动跳过避免重复展示。
 */
internal fun mergeOfflineTracks(
    downloads: List<DownloadedSong>,
    localSongs: List<Song>,
): List<OfflineTrackEntry> {
    if (downloads.isEmpty()) return localSongs.map(OfflineTrackEntry::Local)
    if (localSongs.isEmpty()) return downloads.map(OfflineTrackEntry::Downloaded)

    val downloadedIds = HashSet<String>(downloads.size)
    val downloadedTitleArtist = HashSet<String>(downloads.size)
    val result = ArrayList<OfflineTrackEntry>(downloads.size + localSongs.size)

    downloads.forEach { dl ->
        result.add(OfflineTrackEntry.Downloaded(dl))
        if (dl.songmid.isNotBlank()) downloadedIds.add(dl.songmid)
        val normTitle = dl.title.trim().lowercase()
        val normArtist = dl.artist.trim().lowercase()
        if (normTitle.isNotEmpty()) {
            downloadedTitleArtist.add("$normTitle\u0000$normArtist")
        }
    }

    localSongs.forEach { local ->
        if (local.id.isNotBlank() && local.id in downloadedIds) return@forEach
        val normTitle = local.title.trim().lowercase()
        val normArtist = local.artist.trim().lowercase()
        if (normTitle.isNotEmpty() && "$normTitle\u0000$normArtist" in downloadedTitleArtist) {
            return@forEach
        }
        result.add(OfflineTrackEntry.Local(local))
    }
    return result
}

internal fun filterOfflineTracks(
    tracks: List<OfflineTrackEntry>,
    query: String,
): List<OfflineTrackEntry> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return tracks
    return tracks.filter {
        it.title.lowercase().contains(q) || it.artist.lowercase().contains(q)
    }
}

/**
 * 统一「本地与下载」离线曲库管理页（融合原离线下载页与设备本地音乐）：
 * - 纯净白/深黑画布 + [IanPinnedListPage] 可折叠大标题 + 左边缘右滑返回 [iosSwipeBack]；
 * - 顶部 [GlasmioSegmentedControl] 在「全部 / 已下载 / 本地歌曲」间无缝切换，自动去重融合连播；
 * - 保留进行中下载队列、[BottomNavigationContact] 播放/随机液态双胶囊与点开展开搜索；
 * - 空态采用纯正 iOS 26 分组信息卡 + 无圆底 ContentUnavailableView，零 Material3 残留。
 */
@Composable
fun DownloadsPage(
    viewModel: DownloadsViewModel,
    localMusicViewModel: LocalMusicViewModel,
    onBack: () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
    currentSongmid: String = "",
    isPlaying: Boolean = false,
    initialTab: OfflineTab = OfflineTab.ALL,
    /** 平板处于顶级 TabBar/侧边栏切换形态时隐藏返回按钮，避免与左上侧边栏/顶栏冲突。 */
    showBackButton: Boolean = true,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val totalSize by viewModel.totalSize.collectAsStateWithLifecycle()
    val localSongs by localMusicViewModel.songs.collectAsStateWithLifecycle()
    val localLoading by localMusicViewModel.loading.collectAsStateWithLifecycle()
    val localPermissionGranted by localMusicViewModel.permissionGranted.collectAsStateWithLifecycle()

    val colors = LocalGlassColors.current
    val context = LocalContext.current
    val localPermission = remember { LocalMusicViewModel.requiredPermission(Build.VERSION.SDK_INT) }
    var localRequested by rememberSaveable { mutableStateOf(false) }
    val localLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        localMusicViewModel.onPermissionResult(isGranted)
        if (isGranted) localMusicViewModel.load()
    }

    LifecycleResumeEffect(localPermission) {
        val has = ContextCompat.checkSelfPermission(context, localPermission) ==
            PackageManager.PERMISSION_GRANTED
        localMusicViewModel.onPermissionResult(has)
        if (has) localMusicViewModel.load()
        onPauseOrDispose {}
    }

    var selectedTabOrdinal by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.ordinal) }
    val selectedTab = OfflineTab.entries.getOrElse(selectedTabOrdinal) { OfflineTab.ALL }
    var showClearDialog by remember { mutableStateOf(false) }
    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf(TextFieldValue()) }
    val searchAnchor = rememberExpandableSearchAnchor()
    val searchShowing = searchActive || searchAnchor.isMorphingOrActive

    val mergedAllTracks = remember(downloads, localSongs) {
        mergeOfflineTracks(downloads, localSongs)
    }
    val downloadedTracks = remember(downloads) {
        downloads.map(OfflineTrackEntry::Downloaded)
    }
    val localTracks = remember(localSongs) {
        localSongs.map(OfflineTrackEntry::Local)
    }

    val tabTracks = when (selectedTab) {
        OfflineTab.ALL -> mergedAllTracks
        OfflineTab.DOWNLOADED -> downloadedTracks
        OfflineTab.LOCAL -> localTracks
    }
    val filteredTracks = remember(tabTracks, searchQuery.text) {
        filterOfflineTracks(tabTracks, searchQuery.text)
    }

    fun OfflineTrackEntry.toPlayableSong(): Song = when (this) {
        is OfflineTrackEntry.Downloaded -> viewModel.toPlayableSong(item)
        is OfflineTrackEntry.Local -> song
    }

    fun playEntries(entries: List<OfflineTrackEntry>, startIndex: Int) {
        if (entries.isEmpty()) return
        onPlaySongs(entries.map { it.toPlayableSong() }, startIndex.coerceIn(0, entries.lastIndex))
    }

    BackHandler(enabled = searchActive) {
        searchActive = false
        searchQuery = TextFieldValue()
    }

    val pageTitle = stringResource(R.string.offline_merged_title)
    val searchDesc = stringResource(R.string.nav_search)
    val searchPlaceholder = stringResource(R.string.playlist_search_placeholder)
    val cancelLabel = stringResource(R.string.action_cancel)
    val noMatchingSongs = stringResource(R.string.lib_no_matching_songs)
    val summary = when (selectedTab) {
        OfflineTab.ALL -> when {
            downloads.isNotEmpty() -> stringResource(
                R.string.offline_summary_all,
                mergedAllTracks.size,
                formatBytes(totalSize),
            )
            localSongs.isNotEmpty() -> stringResource(
                R.string.offline_summary_count_only,
                localSongs.size,
            )
            else -> null
        }

        OfflineTab.DOWNLOADED -> if (downloads.isNotEmpty()) {
            stringResource(R.string.downloads_summary, downloads.size, formatBytes(totalSize))
        } else null

        OfflineTab.LOCAL -> if (localSongs.isNotEmpty()) {
            stringResource(R.string.local_music_count, localSongs.size)
        } else null
    }

    val canSearch = tabTracks.isNotEmpty()
    val canRescanLocal = localPermissionGranted && selectedTab != OfflineTab.DOWNLOADED
    val canRematchLocal = localSongs.isNotEmpty() && selectedTab != OfflineTab.DOWNLOADED
    val canClearDownloads = downloads.isNotEmpty() && selectedTab != OfflineTab.LOCAL
    val moreMenuCount = (if (canRematchLocal) 1 else 0) +
        (if (canRescanLocal) 1 else 0) +
        (if (canClearDownloads) 1 else 0)
    val hasAnyTopAction = canSearch || moreMenuCount > 0
    var moreMenuExpanded by remember { mutableStateOf(false) }
    val moreMenuAnchor = rememberGlasmioMenuAnchorState()
    var moreMenuBounds by remember { mutableStateOf<Rect?>(null) }
    val blurBackdrop = LocalBlurBackdrop.current
    val horizontalPadding = maxOf(
        IanHomeRowHorizontalPadding,
        adaptiveHorizontalPaddingDp(rememberWindowWidthSizeClass()).dp,
    )

    val pageCanvas = if (colors.isDark) colors.groupedBackground else Color.White
    val actionBackdrop = rememberCanvasBackdrop { drawRect(pageCanvas) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .iosSwipeBack(enabled = showBackButton && !searchShowing, onBack = onBack),
    ) {
        IanPinnedListPage(
            title = if (searchShowing) "" else pageTitle,
            subtitle = if (searchShowing) null else summary,
            bottomPadding = bottomPadding,
            horizontalContentPadding = 0.dp,
            largeTitleHorizontalPadding = horizontalPadding,
            verticalArrangement = Arrangement.spacedBy(0.dp),
            backgroundColor = pageCanvas,
            onNavigateBack = if (searchShowing || !showBackButton) null else onBack,
            isRefreshing = localLoading && selectedTab != OfflineTab.DOWNLOADED,
            onRefresh = if (localPermissionGranted && selectedTab != OfflineTab.DOWNLOADED) {
                { localMusicViewModel.load() }
            } else null,
            registerBottomBarViewport = false,
            actions = {
                LiquidDropletPresence(
                    visible = !searchShowing && hasAnyTopAction,
                    expandFromEnd = true,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (canSearch) {
                            GlasmioIconButton(
                                onClick = { searchActive = true },
                                nativeNavigationFlex = true,
                                modifier = Modifier.expandableSearchSource(searchAnchor),
                            ) {
                                SfIcon(symbol = SfSymbol.Search, contentDescription = searchDesc)
                            }
                        }
                        if (moreMenuCount > 0) {
                            GlasmioMenu(
                                expanded = moreMenuExpanded,
                                onExpandedChange = { moreMenuExpanded = it },
                                itemCount = moreMenuCount,
                                backdrop = blurBackdrop,
                                menuAnchorState = moreMenuAnchor,
                                externalAnchorBounds = moreMenuBounds,
                                anchor = { onOpen ->
                                    GlasmioIconButton(
                                        onClick = onOpen,
                                        nativeNavigationFlex = true,
                                        modifier = Modifier
                                            .glasmioMenuAnchor(moreMenuAnchor, onOpenMenu = onOpen)
                                            .onGloballyPositioned { coords ->
                                                val b = coords.boundsInWindow()
                                                if (!b.isEmpty) moreMenuBounds = b
                                            },
                                    ) {
                                        if (localLoading && !moreMenuExpanded) {
                                            IanProgressIndicator(color = colors.content, size = 16.dp)
                                        } else {
                                            SfIcon(
                                                symbol = SfSymbol.Ellipsis,
                                                contentDescription = stringResource(R.string.track_more_actions),
                                                tint = colors.content,
                                                size = 18.dp,
                                            )
                                        }
                                    }
                                },
                            ) { childBackdrop, close ->
                                if (canRematchLocal) {
                                    GlasmioMenuItem(
                                        title = stringResource(R.string.local_rematch_metadata),
                                        systemName = "sparkles",
                                        backdrop = childBackdrop,
                                        onClick = {
                                            close()
                                            localMusicViewModel.rematchAllMetadata()
                                        },
                                    )
                                }
                                if (canRescanLocal) {
                                    GlasmioMenuItem(
                                        title = stringResource(R.string.offline_rescan_local),
                                        systemName = "arrow.clockwise",
                                        backdrop = childBackdrop,
                                        onClick = {
                                            close()
                                            if (!localLoading) localMusicViewModel.load()
                                        },
                                    )
                                }
                                if (canClearDownloads) {
                                    GlasmioMenuItem(
                                        title = stringResource(R.string.downloads_clear_all),
                                        systemName = "trash",
                                        destructive = true,
                                        backdrop = childBackdrop,
                                        onClick = {
                                            close()
                                            showClearDialog = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            // ── 统一三分段切换（全部 / 已下载 / 本地歌曲）──
            item(key = "offline-segment-control") {
                GlasmioSegmentedControl(
                    items = listOf(
                        OfflineTab.ALL.ordinal to stringResource(R.string.offline_tab_all),
                        OfflineTab.DOWNLOADED.ordinal to stringResource(R.string.offline_tab_downloaded),
                        OfflineTab.LOCAL.ordinal to stringResource(R.string.offline_tab_local),
                    ),
                    selected = selectedTabOrdinal,
                    onSelected = { selectedTabOrdinal = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = IanHomeRowHorizontalPadding,
                            end = IanHomeRowHorizontalPadding,
                            top = 4.dp,
                            bottom = 10.dp,
                        ),
                )
            }

            // ── 进行中的下载任务（全部 / 已下载分页可见）──
            if (active.isNotEmpty() && selectedTab != OfflineTab.LOCAL) {
                item(key = "downloads-active-title") {
                    GlasmioSectionTitle(
                        title = stringResource(R.string.downloads_active_count, active.size),
                        modifier = Modifier.padding(
                            start = IanHomeRowHorizontalPadding + 4.dp,
                            end = IanHomeRowHorizontalPadding,
                            top = 4.dp,
                            bottom = 6.dp,
                        ),
                    )
                }
                item(key = "downloads-active-group") {
                    val activeTasks = active.values.toList()
                    GlasmioGroupedList(
                        modifier = Modifier.padding(horizontal = IanHomeRowHorizontalPadding),
                    ) {
                        activeTasks.forEachIndexed { idx, task ->
                            ActiveDownloadRow(
                                task = task,
                                onCancel = { viewModel.cancel(task.songmid) },
                            )
                            if (idx < activeTasks.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    thickness = 0.5.dp,
                                    color = colors.separator,
                                )
                            }
                        }
                    }
                }
                item(key = "downloads-active-spacer") {
                    Spacer(Modifier.height(14.dp))
                }
            }

            // ── 「全部」页未授权本地音频时的轻巧内联引导行（不阻挡已下载列表）──
            if (selectedTab == OfflineTab.ALL && !localPermissionGranted && downloads.isNotEmpty()) {
                item(key = "offline-inline-local-permission") {
                    GlasmioGroupedList(
                        modifier = Modifier.padding(
                            start = IanHomeRowHorizontalPadding,
                            end = IanHomeRowHorizontalPadding,
                            bottom = 10.dp,
                        ),
                    ) {
                        GlasmioListRow(
                            title = stringResource(R.string.offline_local_permission_inline_title),
                            subtitle = stringResource(R.string.offline_local_permission_inline_desc),
                            showTopSeparator = false,
                            showDisclosure = false,
                            leading = {
                                SfIcon(
                                    systemName = "iphone.gen3",
                                    contentDescription = null,
                                    tint = colors.accent,
                                    size = 20.dp,
                                )
                            },
                            trailing = {
                                GlasmioButton(
                                    onClick = {
                                        localRequested = true
                                        localLauncher.launch(localPermission)
                                    },
                                    emphasis = GlassEmphasis.Prominent,
                                    size = GlasmioButtonSize.Small,
                                ) {
                                    Text(
                                        text = stringResource(R.string.local_music_grant),
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            },
                        )
                    }
                }
            }

            // ── 分页主体内容 ──
            when {
                selectedTab == OfflineTab.LOCAL && !localPermissionGranted && localSongs.isEmpty() -> {
                    item(key = "local-permission-empty") {
                        OfflineLocalPermissionView(
                            deniedBefore = localRequested,
                            onGrant = {
                                localRequested = true
                                localLauncher.launch(localPermission)
                            },
                        )
                    }
                }

                selectedTab == OfflineTab.LOCAL && localLoading && localSongs.isEmpty() -> {
                    item(key = "local-scanning", contentType = "local_skeleton") {
                        val shimmerProgress = rememberShimmerProgress()
                        CompositionLocalProvider(LocalShimmerProgress provides shimmerProgress) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                repeat(8) { idx ->
                                    SkeletonSongRow(
                                        showDivider = idx < 7,
                                        titleWidthFraction = if (idx % 2 == 0) 0.62f else 0.48f,
                                        subtitleWidthFraction = if (idx % 2 == 0) 0.36f else 0.44f,
                                    )
                                }
                            }
                        }
                    }
                }

                tabTracks.isEmpty() && (selectedTab == OfflineTab.LOCAL || active.isEmpty()) -> {
                    item(key = "offline-empty-summary") {
                        if (selectedTab != OfflineTab.LOCAL) {
                            GlasmioGroupedList(
                                modifier = Modifier.padding(
                                    horizontal = IanHomeRowHorizontalPadding,
                                    vertical = 4.dp,
                                ),
                            ) {
                                GlasmioListRow(
                                    title = stringResource(R.string.downloads_storage_title),
                                    detail = stringResource(R.string.downloads_storage_empty_value),
                                    showTopSeparator = false,
                                    leading = {
                                        SfIcon(
                                            systemName = "internaldrive",
                                            contentDescription = null,
                                            tint = colors.accent,
                                            size = 20.dp,
                                        )
                                    },
                                )
                                GlasmioListRow(
                                    title = stringResource(R.string.downloads_tip_title),
                                    subtitle = stringResource(R.string.downloads_tip_subtitle),
                                    showTopSeparator = true,
                                    leading = {
                                        SfIcon(
                                            systemName = "arrow.down.circle",
                                            contentDescription = null,
                                            tint = colors.secondaryContent,
                                            size = 20.dp,
                                        )
                                    },
                                )
                                if (selectedTab == OfflineTab.ALL && !localPermissionGranted) {
                                    GlasmioListRow(
                                        title = stringResource(R.string.offline_local_permission_inline_title),
                                        subtitle = stringResource(R.string.offline_local_permission_inline_desc),
                                        showTopSeparator = true,
                                        showDisclosure = false,
                                        leading = {
                                            SfIcon(
                                                systemName = "iphone.gen3",
                                                contentDescription = null,
                                                tint = colors.accent,
                                                size = 20.dp,
                                            )
                                        },
                                        trailing = {
                                            GlasmioButton(
                                                onClick = {
                                                    localRequested = true
                                                    localLauncher.launch(localPermission)
                                                },
                                                emphasis = GlassEmphasis.Prominent,
                                                size = GlasmioButtonSize.Small,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.local_music_grant),
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    item(key = "offline-empty-view") {
                        OfflineEmptyContentUnavailable(tab = selectedTab)
                    }
                }

                tabTracks.isNotEmpty() -> {
                    item(key = "offline-actions") {
                        // 原生真折射彩色液态玻璃粘连（有色「播放全部」↔ 透明「随机播放」）：静止 8dp 净距，按压触发 Oklab 折射液桥
                        CompositionLocalProvider(
                            LocalIosToolbarActionGroup provides null,
                            LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
                        ) {
                            BottomNavigationContact(
                                backdrop = actionBackdrop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 6.dp)
                                    .height(46.dp),
                            ) {
                                GlassSurface(
                                    onClick = { playEntries(filteredTracks.ifEmpty { tabTracks }, 0) },
                                    emphasis = GlassEmphasis.Prominent,
                                    style = GlassSurfaceStyle.Navigation,
                                    shape = Capsule(),
                                    navigationSurfaceColor = colors.accent,
                                    backdrop = actionBackdrop,
                                    nativeNavigationFlex = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SfIcon(
                                            systemName = "play.fill",
                                            contentDescription = null,
                                            tint = Color.White,
                                            size = 16.dp,
                                        )
                                        Text(
                                            text = stringResource(R.string.browse_play_all),
                                            style = IosTypography.subheadline,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }

                                Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                                GlassSurface(
                                    onClick = { playEntries(filteredTracks.ifEmpty { tabTracks }.shuffled(), 0) },
                                    emphasis = GlassEmphasis.Regular,
                                    style = GlassSurfaceStyle.Navigation,
                                    shape = Capsule(),
                                    backdrop = actionBackdrop,
                                    nativeNavigationFlex = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp),
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SfIcon(
                                            systemName = "shuffle",
                                            contentDescription = null,
                                            tint = colors.content,
                                            size = 16.dp,
                                        )
                                        Text(
                                            text = stringResource(R.string.action_shuffle),
                                            style = IosTypography.subheadline,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.content,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (filteredTracks.isEmpty() && searchQuery.text.isNotBlank()) {
                        item(key = "offline-no-match") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = noMatchingSongs,
                                    style = IosTypography.subheadline,
                                    color = colors.secondaryContent,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredTracks,
                            key = { idx, item -> "${item.stableKey}_$idx" },
                        ) { index, entry ->
                            when (entry) {
                                is OfflineTrackEntry.Downloaded -> DownloadedRow(
                                    download = entry.item,
                                    isCurrentSong = entry.songmid == currentSongmid,
                                    isPlaying = isPlaying,
                                    showDivider = index < filteredTracks.lastIndex,
                                    onPlay = { playEntries(filteredTracks, index) },
                                    onDelete = { viewModel.delete(entry.item.songmid) },
                                    modifier = Modifier.animateItem(),
                                )

                                is OfflineTrackEntry.Local -> LocalAudioRow(
                                    song = entry.song,
                                    isCurrentSong = entry.songmid == currentSongmid,
                                    isPlaying = isPlaying,
                                    showDivider = index < filteredTracks.lastIndex,
                                    onPlay = { playEntries(filteredTracks, index) },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }
        }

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
            backdropColor = pageCanvas,
            anchor = searchAnchor,
        )

        if (showClearDialog) {
            GlasmioAlertDialog(
                title = stringResource(R.string.downloads_clear_all),
                message = stringResource(R.string.downloads_clear_dialog_message, downloads.size),
                buttons = listOf(
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.action_cancel),
                        role = GlasmioAlertButtonRole.Cancel,
                        onClick = { showClearDialog = false },
                    ),
                    GlasmioAlertButtonSpec(
                        label = stringResource(R.string.downloads_clear_all),
                        role = GlasmioAlertButtonRole.Destructive,
                        onClick = {
                            showClearDialog = false
                            viewModel.clearAll()
                        },
                    ),
                ),
                onDismissRequest = { showClearDialog = false },
            )
        }
    }
}

@Composable
private fun OfflineEmptyContentUnavailable(tab: OfflineTab) {
    val colors = LocalGlassColors.current
    val (icon, titleRes, hintRes) = when (tab) {
        OfflineTab.ALL -> Triple(
            "arrow.down.circle",
            R.string.offline_empty_all_title,
            R.string.offline_empty_all_hint,
        )
        OfflineTab.DOWNLOADED -> Triple(
            "arrow.down.circle",
            R.string.downloads_empty_title,
            R.string.downloads_empty_hint,
        )
        OfflineTab.LOCAL -> Triple(
            "iphone.gen3",
            R.string.local_music_empty,
            R.string.offline_local_permission_inline_desc,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 60.dp, bottom = 32.dp, start = 36.dp, end = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SfIcon(
            systemName = icon,
            contentDescription = null,
            tint = colors.tertiaryContent,
            size = 46.dp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(titleRes),
            style = IosTypography.title3,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(hintRes),
            style = IosTypography.subheadline,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun OfflineLocalPermissionView(
    deniedBefore: Boolean,
    onGrant: () -> Unit,
) {
    val colors = LocalGlassColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 60.dp, bottom = 32.dp, start = 36.dp, end = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SfIcon(
            systemName = "iphone.gen3",
            contentDescription = null,
            tint = colors.tertiaryContent,
            size = 46.dp,
        )
        Text(
            text = stringResource(R.string.local_music_permission_title),
            style = IosTypography.title3,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(
                if (deniedBefore) R.string.local_music_permission_denied
                else R.string.local_music_permission_desc,
            ),
            style = IosTypography.subheadline,
            color = colors.secondaryContent,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        GlasmioButton(
            onClick = onGrant,
            emphasis = GlassEmphasis.Prominent,
        ) {
            Text(
                text = stringResource(R.string.local_music_grant),
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun LocalAudioRow(
    song: Song,
    isCurrentSong: Boolean = false,
    isPlaying: Boolean = false,
    showDivider: Boolean = true,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }
    val titleColor by animateColorAsState(
        targetValue = if (isCurrentSong) colors.accent else colors.content,
        animationSpec = tween(220),
        label = "localAudioRowTitleColor",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(role = Role.Button, onClick = onPlay)
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(coverShape)
                    .background(colors.content.copy(alpha = 0.06f))
                    .homeArtworkBorder(coverShape),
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
                if (isCurrentSong) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MiniEqualizerBars(isPlaying = isPlaying, tint = Color.White)
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (isCurrentSong) FontWeight.SemiBold else FontWeight.Normal,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SfIcon(
                        systemName = "iphone.gen3",
                        contentDescription = null,
                        tint = colors.secondaryContent,
                        size = 11.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = buildString {
                            append(song.artist.ifBlank { "—" })
                            append(" · ")
                            append(stringResource(R.string.offline_source_local))
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            SongMoreMenuButton(
                song = song,
                onPlayNow = onPlay,
            )
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = IanHomeRowHorizontalPadding + 48.dp + 12.dp,
                    end = IanHomeRowHorizontalPadding,
                ),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

@Composable
private fun ActiveDownloadRow(
    task: SongDownloadManagerActive,
    onCancel: () -> Unit,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }
    val trackShape = remember { Capsule() }
    val progressState = animateFloatAsState(
        targetValue = task.fraction.coerceIn(0f, 1f),
        animationSpec = SpringPresets.standard(),
        label = "activeDownloadProgress",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(coverShape)
                .background(colors.content.copy(alpha = 0.06f))
                .homeArtworkBorder(coverShape),
            contentAlignment = Alignment.Center,
        ) {
            if (task.albumUrl.isNotBlank()) {
                IanAsyncImage(
                    loadingSize = IanSmallArtworkLoadingSize,
                    model = task.albumUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                SfIcon(
                    systemName = "arrow.down.circle",
                    contentDescription = null,
                    tint = colors.accent,
                    size = 20.dp,
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = IosTypography.body,
                color = colors.content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))

            if (task.totalBytes > 0L) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(trackShape)
                        .background(colors.content.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                scaleX = progressState.value.coerceIn(0f, 1f)
                            }
                            .clip(trackShape)
                            .background(colors.accent),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = buildString {
                        if (task.artist.isNotBlank()) {
                            append(task.artist)
                            append(" · ")
                        }
                        append(formatBytes(task.bytesRead))
                        append(" / ")
                        append(formatBytes(task.totalBytes))
                    },
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                IndeterminateDownloadBar()
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.downloads_downloading, formatBytes(task.bytesRead)),
                    style = IosTypography.caption1,
                    color = colors.secondaryContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = "xmark.circle.fill",
                contentDescription = stringResource(R.string.action_cancel),
                tint = colors.secondaryContent,
                size = 20.dp,
            )
        }
    }
}

@Composable
private fun IndeterminateDownloadBar() {
    val infiniteTransition = rememberInfiniteTransition(label = "indeterminateDownload")
    val shiftState = infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shift",
    )
    val colors = LocalGlassColors.current
    val trackShape = remember { Capsule() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(trackShape)
            .background(colors.content.copy(alpha = 0.12f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.35f)
                .fillMaxHeight()
                .graphicsLayer {
                    // 仅在绘制期读取 shiftState，避免无限动画触发组合期重组
                    translationX = size.width / 0.35f * shiftState.value
                }
                .clip(trackShape)
                .background(colors.accent),
        )
    }
}

@Composable
private fun MiniEqualizerBars(
    isPlaying: Boolean,
    tint: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val barShape = remember { Capsule() }
    val pausedFractions = remember { floatArrayOf(0.28f, 0.55f, 0.36f) }

    if (!isPlaying) {
        Row(
            modifier = modifier.height(16.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            pausedFractions.forEach { pausedFraction ->
                Box(
                    Modifier
                        .width(2.5.dp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            scaleY = pausedFraction
                        }
                        .clip(barShape)
                        .background(tint),
                )
            }
        }
        return
    }

    val infiniteTransition = rememberInfiniteTransition(label = "downloadEqualizer")
    val h1State = infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.90f,
        animationSpec = infiniteRepeatable(tween(450, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "h1",
    )
    val h2State = infiniteTransition.animateFloat(
        initialValue = 0.80f,
        targetValue = 0.20f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "h2",
    )
    val h3State = infiniteTransition.animateFloat(
        initialValue = 0.38f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "h3",
    )

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(h1State, h2State, h3State).forEach { animState ->
            Box(
                Modifier
                    .width(2.5.dp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        scaleY = animState.value
                    }
                    .clip(barShape)
                    .background(tint),
            )
        }
    }
}

@Composable
private fun DownloadedRow(
    download: DownloadedSong,
    isCurrentSong: Boolean = false,
    isPlaying: Boolean = false,
    showDivider: Boolean = true,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalGlassColors.current
    val coverShape = remember { ContinuousRoundedRectangle(10.dp) }
    val titleColor by animateColorAsState(
        targetValue = if (isCurrentSong) colors.accent else colors.content,
        animationSpec = tween(220),
        label = "downloadedRowTitleColor",
    )
    val deleteSource = remember { MutableInteractionSource() }
    val deletePressed by deleteSource.collectIsPressedAsState()
    val deleteScaleState = animateFloatAsState(
        targetValue = if (deletePressed) 0.84f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "deleteBtnScale",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(role = Role.Button, onClick = onPlay)
                .padding(horizontal = IanHomeRowHorizontalPadding, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(coverShape)
                    .background(colors.content.copy(alpha = 0.06f))
                    .homeArtworkBorder(coverShape),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    symbol = SfSymbol.MusicNote,
                    contentDescription = null,
                    tint = colors.secondaryContent.copy(alpha = 0.45f),
                    size = 20.dp,
                )
                if (download.albumUrl.isNotBlank()) {
                    IanAsyncImage(
                        loadingSize = IanSmallArtworkLoadingSize,
                        model = download.albumUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                if (isCurrentSong) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MiniEqualizerBars(isPlaying = isPlaying, tint = Color.White)
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = download.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (isCurrentSong) FontWeight.SemiBold else FontWeight.Normal,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SfIcon(
                        systemName = "checkmark.circle.fill",
                        contentDescription = null,
                        tint = colors.accent,
                        size = 12.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = buildString {
                            append(download.artist.ifBlank { "—" })
                            append(" · ")
                            append(formatBytes(download.sizeBytes))
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = colors.secondaryContent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .graphicsLayer {
                        val s = deleteScaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clickable(
                        interactionSource = deleteSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onDelete,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "trash",
                    contentDescription = stringResource(R.string.selection_remove),
                    tint = colors.secondaryContent,
                    size = 18.dp,
                )
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    start = IanHomeRowHorizontalPadding + 48.dp + 12.dp,
                    end = IanHomeRowHorizontalPadding,
                ),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

/** 类型别名：保持对底层 ActiveDownload 类型的显式依赖。 */
typealias SongDownloadManagerActive = com.ianmusica.android.playback.SongDownloadManager.ActiveDownload
