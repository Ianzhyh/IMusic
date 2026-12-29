package com.ianmusica.android.ui.main

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.kyant.capsule.ContinuousRoundedRectangle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.LocalStatusBarDarkSetter
import com.ianmusica.android.R
import com.ianmusica.android.domain.PlaylistItem
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.toPlaylistItem
import com.ianmusica.android.navigation.Screen
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.ui.browse.BrowsePage
import com.ianmusica.android.ui.components.AddToPlaylistDialog
import com.ianmusica.android.ui.components.AppToastHost
import com.ianmusica.android.ui.components.ChristmasSurpriseOverlay
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.BottomNavItems
import com.ianmusica.android.ui.components.CommentSheet
import com.ianmusica.android.ui.components.IanBottomBarHorizontalPadding
import com.ianmusica.android.ui.components.IanMiniPlayerArtworkCornerRadius
import com.ianmusica.android.ui.components.IanMiniPlayerHeight
import com.ianmusica.android.ui.components.IanMiniPlayerInlineVerticalTravel
import com.ianmusica.android.ui.components.IanNavigationBarBottomMargin
import com.ianmusica.android.ui.components.IanNavigationBarHeight
import com.ianmusica.android.ui.components.IanNavigationBarSurfaceHeight
import com.ianmusica.android.ui.components.IanNavigationViewportHost
import com.ianmusica.android.ui.components.IanRouteTransitionKind
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.ianmusica.android.ui.components.LocalPreviousTopBarSlotCount
import com.ianmusica.android.ui.components.LocalIanNavigationViewportHost
import com.ianmusica.android.ui.components.LocalSongActions
import com.ianmusica.android.ui.components.MiniPlayerChromeHint
import com.ianmusica.android.ui.components.PlayerOptionsBottomSheet
import com.ianmusica.android.ui.components.QueueBottomSheet
import com.ianmusica.android.ui.components.SleepTimerDialog
import com.ianmusica.android.ui.components.SongActionsHost
import com.ianmusica.android.ui.components.SongInfoBottomSheet
import com.ianmusica.android.ui.components.SongRelationsBottomSheet
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.prewarmMeshAlbum
import com.ianmusica.android.ui.components.rememberIanNavigationScrollState
import com.ianmusica.android.ui.components.rememberIsCompactLandscape
import com.ianmusica.android.ui.components.rememberMiniPlayerChromeMotion
import com.ianmusica.android.ui.components.rememberWindowWidthSizeClass
import com.ianmusica.android.ui.components.shouldUseTabletLayout
import com.ianmusica.android.ui.components.ianRouteTransform
import com.ianmusica.android.ui.downloads.DownloadsPage
import com.ianmusica.android.ui.downloads.DownloadsViewModel
import com.ianmusica.android.ui.library.LibraryPage
import com.ianmusica.android.ui.library.LibrarySection
import com.ianmusica.android.ui.library.LibraryViewModel
import com.ianmusica.android.ui.library.LocalMusicViewModel
import com.ianmusica.android.ui.library.PlaylistDetailPage
import com.ianmusica.android.ui.listen.AlbumArtistViewModel
import com.ianmusica.android.ui.listen.AlbumDetailPage
import com.ianmusica.android.ui.lyrics.LyricPosterLine
import com.ianmusica.android.ui.lyrics.LyricPosterSheet
import com.ianmusica.android.ui.mv.MvPage
import com.ianmusica.android.ui.sheet.SheetMusicDetailPage
import com.ianmusica.android.ui.sheet.SheetMusicPage
import com.ianmusica.android.ui.listen.ArtistDetailPage
import com.ianmusica.android.ui.listen.HomeUiState
import com.ianmusica.android.ui.listen.HomeViewModel
import com.ianmusica.android.ui.listen.ListenNowPage
import com.ianmusica.android.ui.listen.OnlinePlaylistDetailPage
import com.ianmusica.android.ui.search.PhoneFloatingSearchBarOverlay
import com.ianmusica.android.ui.search.PhoneSearchBarExpandedHeight
import com.ianmusica.android.ui.search.PhoneSearchBarImeGap
import com.ianmusica.android.ui.search.SearchPage
import com.ianmusica.android.ui.search.SearchViewModel
import com.ianmusica.android.ui.search.computeSearchImeLiftPx
import com.ianmusica.android.ui.settings.AccountProfilePage
import com.ianmusica.android.ui.settings.SettingsPage
import com.ianmusica.android.ui.settings.SettingsViewModel
import com.ianmusica.android.update.AppUpdateDialog
import com.ianmusica.android.update.AppUpdateViewModel
import com.ianmusica.android.update.UpdateUiState
import com.ianmusica.android.utils.ShareLinkParser
import com.ianmusica.android.utils.ShareTarget
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop as GlasmioLocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveNavigationScaffold
import io.github.neoruaa.glasmio.scaffold.GlasmioAdaptiveTabBarHost
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBarWithTrailingItem
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationLayout
import io.github.neoruaa.glasmio.scaffold.GlasmioSidebarTransition
import io.github.neoruaa.glasmio.scaffold.LocalGlasmioSidebarInsets
import io.github.neoruaa.glasmio.scaffold.glasmioNavigationScrollHint
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioAdaptiveNavigationState
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioSidebarRow
import io.github.neoruaa.glasmio.ui.GlasmioSidebarSearchField
import io.github.neoruaa.glasmio.ui.GlasmioSidebarSectionHeader
import io.github.neoruaa.glasmio.ui.GlasmioSidebarToggleIcon
import io.github.neoruaa.glasmio.ui.GlasmioSidebarToolbar
import io.github.neoruaa.glasmio.ui.GlasmioTabBar
import io.github.neoruaa.glasmio.ui.GlasmioTabBarDefaults
import io.github.neoruaa.glasmio.ui.GlasmioTabItem
import io.github.neoruaa.glasmio.ui.LocalGlasmioRealtimeSheetGlass
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 解析平板顶部 [GlasmioTabBar] 的选中项键：
 * - 处于 [Screen.Search] 时必须返回 [Screen.Search]，保证仅放大镜高亮，彻底杜绝「首页」与放大镜同时高亮；
 * - 其余路由若为主 Tab 则返回自身，非主 Tab（如离线下载）回退到最近停留的主 Tab。
 */
internal fun resolveTabletTopTabSelectedKey(
    currentRoute: Screen,
    visibleMainTabRoutes: List<Screen>,
    lastMainTab: Screen,
): Screen = when {
    currentRoute is Screen.Search -> Screen.Search
    currentRoute in visibleMainTabRoutes -> currentRoute
    else -> lastMainTab
}

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    pendingShareText: String? = null,
    onShareTextConsumed: () -> Unit = {},
    pendingClipboardShareText: String? = null,
    onClipboardShareConsumed: () -> Unit = {},
) {
    var currentRoute by rememberSaveable { mutableStateOf<Screen>(Screen.Listen) }
    var navBackStack by rememberSaveable { mutableStateOf(listOf<Screen>(Screen.Listen)) }
    var isFullScreenPlayerOpen by rememberSaveable { mutableStateOf(false) }

    // 曲谱详情页当前选中的曲谱。放在这里而不是导航参数里：
    // 一份曲谱可能几十页图片，塞进路由会撑爆状态且难序列化。
    var selectedSheet by remember { mutableStateOf<com.ianmusica.android.domain.SheetMusic?>(null) }
    var showQueueBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showOptionsBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showCommentSheet by rememberSaveable { mutableStateOf(false) }
    var showSongInfoSheet by rememberSaveable { mutableStateOf(false) }
    var showRelationsSheet by rememberSaveable { mutableStateOf(false) }
    var showAiDictSheet by rememberSaveable { mutableStateOf(false) }
    var showSingerPlazaSheet by rememberSaveable { mutableStateOf(false) }
    var showAllToplistsSheet by rememberSaveable { mutableStateOf(false) }
    var showNewReleasesSheet by rememberSaveable { mutableStateOf(false) }
    var detailCommentTarget by remember {
        mutableStateOf<Triple<String, String, com.ianmusica.android.domain.CommentBizType>?>(null)
    }
    var artistPickerState by remember {
        mutableStateOf<Pair<String, List<com.ianmusica.android.domain.ArtistRef>>?>(null)
    }
    var activeSongMv by remember { mutableStateOf<com.ianmusica.android.domain.MvPreview?>(null) }
    var wasPlayingBeforeMv by remember { mutableStateOf(false) }
    var pausedTitleBeforeMv by remember { mutableStateOf("") }
    val mvResumeLabel = stringResource(R.string.mv_resume_action)
    val mvResumeFormat = stringResource(R.string.mv_resume_message)
    var showAddToPlaylistDialog by remember { mutableStateOf<Song?>(null) }
    var pendingDownloadSongs by remember { mutableStateOf<List<Song>?>(null) }
    val batchDownloadStartedText = stringResource(R.string.playlist_batch_download_started)
    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }
    var lyricPosterLines by remember { mutableStateOf<List<LyricPosterLine>?>(null) }

    // ── 应用内更新：启动时静默查一次（只有发现新版才弹窗），全局只挂一个实例 ──
    // 弹窗本体在 bottomControlsBackdrop 之后渲染（见下方「应用内更新弹窗」），
    // 因为它需要那个三层光学背板才能做出真玻璃折射。
    val updateViewModel: AppUpdateViewModel = hiltViewModel()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { updateViewModel.check(silent = true) }

    // 响应式布局分级（>= 600dp 平板/折叠屏切换 TopTabs + 可折叠侧边栏 + 宽版迷你播放器）
    val widthSizeClass = rememberWindowWidthSizeClass()
    val useTabletLayout = shouldUseTabletLayout(widthSizeClass)
    val isCompactLandscape = rememberIsCompactLandscape()
    val configuration = LocalConfiguration.current
    val adaptiveNavigation = rememberGlasmioAdaptiveNavigationState(
        initiallyExpanded = false,
    )
    val estimatedSidebarWidthDp = (configuration.screenWidthDp * 0.3125f).coerceIn(
        280f,
        if (configuration.screenWidthDp < configuration.screenHeightDp) 320f else 400f,
    )
    val isSplitSidebar = useTabletLayout && (configuration.screenWidthDp - estimatedSidebarWidthDp) >= 320f
    val keyboardController = LocalSoftwareKeyboardController.current
    var pendingTabletPlayerPanel by rememberSaveable { mutableStateOf(PlayerTabletRightPanel.LYRICS) }
    var tabletPlayerPanelNonce by rememberSaveable { mutableIntStateOf(0) }
    var librarySection by rememberSaveable { mutableStateOf<LibrarySection?>(null) }
    // 记录最近停留的主 Tab：离线下载等非主 Tab 页面仍显示顶部导航条时，用它保持正确的选中项。
    var lastMainTab by rememberSaveable { mutableStateOf<Screen>(Screen.Listen) }
    // 侧边栏导航用交叉淡化：标记本次页面/子页切换是否由侧边栏发起
    var sidebarNavigation by remember { mutableStateOf(false) }
    var sidebarLibraryTransition by remember { mutableStateOf(false) }

    // 侧边栏淡化是一次性的：动画结束后复位，后续返回/卡片跳转仍走正常 Push/Pop
    LaunchedEffect(currentRoute, sidebarNavigation) {
        if (sidebarNavigation) {
            delay(350)
            sidebarNavigation = false
        }
    }
    LaunchedEffect(librarySection, sidebarLibraryTransition) {
        if (sidebarLibraryTransition) {
            delay(350)
            sidebarLibraryTransition = false
        }
    }
    // 离线下载 / 本地音乐保留顶部导航条：不再自动收起侧边栏，
    // 侧边栏是否展开完全交给用户，形变会自己把顶部 bar 收进侧边栏。
    var searchRefocusNonce by remember { mutableIntStateOf(0) }
    var sidebarLibraryExpanded by rememberSaveable { mutableStateOf(true) }
    var sidebarPlaylistsExpanded by rememberSaveable { mutableStateOf(true) }

    // 全屏播放页打开时强制浅色状态栏文字（深色背景）
    val setStatusBarDark = LocalStatusBarDarkSetter.current
    DisposableEffect(isFullScreenPlayerOpen) {
        setStatusBarDark(if (isFullScreenPlayerOpen) true else null)
        onDispose { setStatusBarDark(null) }
    }

    // ── 手机端搜索框 ↔ 搜索球 + 底栏侧推共用单一弹簧时钟（0f = 主底栏，1f = 展开搜索栏）──
    val isSearchRoute = currentRoute is Screen.Search
    val phoneSearchActive = isSearchRoute && !useTabletLayout
    val searchMorphAnim = remember { Animatable(if (phoneSearchActive) 1f else 0f) }
    val searchMorphState = remember(searchMorphAnim) { searchMorphAnim.asState() }
    var searchEnteredFromMainTab by rememberSaveable { mutableStateOf(true) }
    val isPhoneSearchMorphing by remember {
        derivedStateOf {
            !useTabletLayout && (
                (phoneSearchActive && searchMorphAnim.value < 0.992f) ||
                    (!phoneSearchActive && searchMorphAnim.value > 0.008f)
                )
        }
    }
    val showPhoneSearchOverlay by remember {
        derivedStateOf { !useTabletLayout && (phoneSearchActive || searchMorphAnim.value > 0.008f) }
    }
    LaunchedEffect(phoneSearchActive, useTabletLayout) {
        if (useTabletLayout) {
            searchMorphAnim.snapTo(0f)
        } else {
            searchMorphAnim.animateTo(
                targetValue = if (phoneSearchActive) 1f else 0f,
                animationSpec = SpringPresets.searchMorph(),
            )
        }
    }

    // 搜索页（含退出收球与键盘滑落过渡期）由 Compose 独占消费 WindowInsets.ime：
    // 1. 原始 softInputMode 仅在拿到 window 时记录一次，防止重启 effect 把 ADJUST_NOTHING 误记为原始值；
    // 2. 退场动画期间维持 ADJUST_NOTHING，避免键盘尚未收完就切回 adjustResize 引发二次叠加或瞬移。
    val hostContext = LocalContext.current
    val activityWindow = remember(hostContext) { hostContext.findActivity()?.window }
    val originalSoftInputMode = remember(activityWindow) {
        activityWindow?.attributes?.softInputMode
            ?: WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
    }
    val keepSearchAdjustNothing = isSearchRoute || isPhoneSearchMorphing
    DisposableEffect(activityWindow, keepSearchAdjustNothing, originalSoftInputMode) {
        val window = activityWindow
        if (window != null && keepSearchAdjustNothing) {
            window.setSoftInputMode(
                (originalSoftInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING,
            )
        }
        onDispose {
            if (window != null && keepSearchAdjustNothing) {
                window.setSoftInputMode(originalSoftInputMode)
            }
        }
    }

    // 根层仅保留冷启动必需的 4 个核心 ViewModel，其余按路由/弹层按需初始化，避免首帧创建 9 个 ViewModel 与千曲流订阅拖慢冷启动
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val keepBottomBarExpanded by settingsViewModel.floatingOrbEnabled.collectAsStateWithLifecycle(initialValue = false)
    val showSettingsTab by settingsViewModel.showSettingsTab.collectAsStateWithLifecycle(initialValue = true)

    val homeViewModel: HomeViewModel = hiltViewModel()
    val musicPlayerViewModel: MusicPlayerViewModel = hiltViewModel()
    val downloadQualityPref by musicPlayerViewModel.downloadQualityFlow.collectAsStateWithLifecycle(
        initialValue = com.ianmusica.android.data.AppPreferences.DOWNLOAD_QUALITY_ASK,
    )
    val triggerSongDownload: (List<Song>) -> Unit = { rawSongs ->
        val onlineSongs = rawSongs.filter {
            it.id.isNotBlank() && !com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(it.id)
        }
        if (onlineSongs.isNotEmpty()) {
            when (
                val decision = com.ianmusica.android.ui.components.resolveDirectDownloadPreference(
                    prefKey = downloadQualityPref,
                    deviceOutputChannels = musicPlayerViewModel.currentOutputChannels(),
                )
            ) {
                com.ianmusica.android.ui.components.DirectDownloadDecision.Ask -> {
                    pendingDownloadSongs = onlineSongs
                }
                com.ianmusica.android.ui.components.DirectDownloadDecision.FollowPlayback -> {
                    onlineSongs.forEach { musicPlayerViewModel.downloadSong(it, preferredQuality = null) }
                    if (onlineSongs.size > 1) AppToastManager.show(batchDownloadStartedText)
                }
                is com.ianmusica.android.ui.components.DirectDownloadDecision.Fixed -> {
                    onlineSongs.forEach { musicPlayerViewModel.downloadSong(it, preferredQuality = decision.quality) }
                    if (onlineSongs.size > 1) AppToastManager.show(batchDownloadStartedText)
                }
            }
        }
    }
    fun offerResumeAfterMv() {
        if (!wasPlayingBeforeMv) return
        val title = pausedTitleBeforeMv
        wasPlayingBeforeMv = false
        pausedTitleBeforeMv = ""
        if (!musicPlayerViewModel.uiState.value.isPlaying && title.isNotBlank()) {
            AppToastManager.showAction(
                msg = String.format(mvResumeFormat, title),
                actionLabel = mvResumeLabel,
            ) {
                if (!musicPlayerViewModel.uiState.value.isPlaying) {
                    musicPlayerViewModel.playOrPause()
                }
            }
        }
    }
    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val searchViewModel: SearchViewModel = hiltViewModel()
    val shareLinkViewModel: ShareLinkViewModel = hiltViewModel()
    val shareOpeningText = stringResource(R.string.share_link_opening)
    val shareResolveFailedText = stringResource(R.string.share_link_resolve_failed)
    val shareUnsupportedText = stringResource(R.string.share_link_unsupported)
    val sharePlaylistFallback = stringResource(R.string.share_link_playlist_fallback)
    val shareAlbumFallback = stringResource(R.string.share_link_album_fallback)
    val shareArtistFallback = stringResource(R.string.share_link_artist_fallback)
    val clipBannerOpenAction = stringResource(R.string.share_clipboard_open_action)
    val clipBannerSong = stringResource(R.string.share_clipboard_detected_song)
    val clipBannerPlaylist = stringResource(R.string.share_clipboard_detected_playlist)
    val clipBannerAlbum = stringResource(R.string.share_clipboard_detected_album)
    val clipBannerArtist = stringResource(R.string.share_clipboard_detected_artist)
    val clipBannerGeneric = stringResource(R.string.share_clipboard_detected_generic)

    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val homeIsRefreshing by homeViewModel.isRefreshing.collectAsStateWithLifecycle()
    val homeLayout by homeViewModel.homeLayout.collectAsStateWithLifecycle()
    val homeEditMode by homeViewModel.editMode.collectAsStateWithLifecycle()
    val playbackState by musicPlayerViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(playbackState.currentAlbumUrl, playbackState.currentSongmid) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && playbackState.currentAlbumUrl.isNotBlank()) {
            prewarmMeshAlbum(
                context = hostContext,
                coverUrl = playbackState.currentAlbumUrl,
                songKey = playbackState.currentSongmid.ifBlank { playbackState.currentAlbumUrl },
            )
        }
    }
    val playUntilEndActive by musicPlayerViewModel.playUntilEndFlow.collectAsStateWithLifecycle()
    val radioMode by musicPlayerViewModel.radioModeFlow.collectAsStateWithLifecycle()
    val customPlaylists by libraryViewModel.customPlaylists.collectAsStateWithLifecycle()
    val favoriteSongs by libraryViewModel.favoriteSongsFlow.collectAsStateWithLifecycle()
    val cloudCreatedPlaylists by libraryViewModel.cloudCreatedPlaylists.collectAsStateWithLifecycle()
    val cloudCollectedPlaylists by libraryViewModel.cloudCollectedPlaylists.collectAsStateWithLifecycle()
    val userProfile by libraryViewModel.userProfile.collectAsStateWithLifecycle()
    val categorySearchState by homeViewModel.categorySearchState.collectAsStateWithLifecycle()
    val saveableStateHolder = rememberSaveableStateHolder()
    val playlistPlayFailedText = stringResource(R.string.home_play_list_failed)
    val cookieSavedToast = stringResource(R.string.toast_cookie_saved)
    val coroutineScope = rememberCoroutineScope()

    // 密度需在 Mini 播放器弹跳动画之前就绪（下方 LaunchedEffect 内的 dp→px 换算依赖它）
    val density = LocalDensity.current
    // IME 抬升上界：键盘占满（分屏 / 悬浮窗）时悬浮控件也必须留在屏幕内
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }
    // 底栏搜索球的真实窗口坐标（进出搜索页时用于紧凑态起跳精准衔接）
    var searchOrbBoundsInWindow by remember { mutableStateOf<Rect?>(null) }

    // ── Mini 播放器 ↔ 全屏播放页统一连续液态形变进度（0f=收于 Mini 胶囊，1f=全屏展开）──
    val playerExpandAnim = remember {
        Animatable(if (isFullScreenPlayerOpen) 1f else 0f).apply { updateBounds(0f, 1f) }
    }
    var isDraggingPlayer by remember { mutableStateOf(false) }
    var pendingFlingVelocity by remember { mutableStateOf<Float?>(null) }
    var miniPlayerBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    var miniContentBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    var miniArtworkBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    var fullArtworkBoundsInHost by remember { mutableStateOf<Rect?>(null) }
    val fullBleedStaticCover by musicPlayerViewModel.fullBleedStaticCoverFlow.collectAsStateWithLifecycle(initialValue = false)
    var isPlayerImmersiveCover by remember { mutableStateOf(false) }
    var rootHostSize by remember { mutableStateOf(IntSize.Zero) }
    var rootHostOrigin by remember { mutableStateOf(Offset.Zero) }
    val miniContentLayer = rememberGraphicsLayer()
    val isPlayerTransitioning by remember {
        derivedStateOf {
            isDraggingPlayer ||
                (isFullScreenPlayerOpen && playerExpandAnim.value < 0.998f) ||
                (!isFullScreenPlayerOpen && playerExpandAnim.value > 0.002f)
        }
    }
    val showMorphPlayerLayer by remember {
        derivedStateOf { isFullScreenPlayerOpen || isPlayerTransitioning || playerExpandAnim.value > 0.002f }
    }
    val screenCornerRadius = rememberPlayerScreenCornerRadius(rootHostSize)
    LaunchedEffect(isFullScreenPlayerOpen, isDraggingPlayer) {
        if (!isDraggingPlayer) {
            val initialVel = pendingFlingVelocity ?: 0f
            pendingFlingVelocity = null
            val target = if (isFullScreenPlayerOpen) 1f else 0f
            if (abs(playerExpandAnim.value - target) > 0.0005f || abs(initialVel) > 0.01f) {
                playerExpandAnim.animateTo(
                    targetValue = target,
                    initialVelocity = initialVel,
                    animationSpec = SpringPresets.playerMorph(),
                )
            } else {
                playerExpandAnim.snapTo(target)
            }
        }
    }

    // ── MeiloX 风格单驱动底部导航滚动压缩 ──
    val navigationViewportHost = remember { IanNavigationViewportHost() }
    val visibleBottomNavItems = remember(showSettingsTab) {
        if (showSettingsTab) BottomNavItems else BottomNavItems.filterNot { it.route == Screen.Settings }
    }
    fun Screen.isBottomNavTab(): Boolean =
        this is Screen.Listen || this is Screen.Browse || this is Screen.Library ||
            (showSettingsTab && this is Screen.Settings)

    LaunchedEffect(currentRoute) {
        if (currentRoute.isBottomNavTab()) lastMainTab = currentRoute
    }

    val showsBottomNav = currentRoute.isBottomNavTab() && !useTabletLayout
    // 私信聊天页自带输入栏，隐藏 Mini 播放器避免遮挡与键盘冲突
    var accountChatOpen by remember { mutableStateOf(false) }
    // 平板单栏态下设置页二级子页展开时，隐藏顶部 TabBar 避免遮挡 `< 返回` 与折叠标题
    var settingsSinglePaneSubPageOpen by remember { mutableStateOf(false) }
    LaunchedEffect(currentRoute) {
        if (currentRoute !is Screen.Settings) settingsSinglePaneSubPageOpen = false
    }
    val isLibrarySubPageOpen = currentRoute is Screen.Library && librarySection != null
    // 离线下载 / 本地音乐与主 Tab 保留顶部导航条；详情页及单栏推入二级子页隐藏 TabBar 防止顶栏碰撞。
    val showsTopTabs = (currentRoute.isBottomNavTab() || currentRoute is Screen.Downloads || currentRoute is Screen.Mv ||
        currentRoute is Screen.Search) && useTabletLayout && !isLibrarySubPageOpen &&
        !(currentRoute is Screen.Settings && settingsSinglePaneSubPageOpen)
    // 有顶部导航条的页面用 TabBar↔Sidebar 形变；没有顶部 bar 的详情页才用普通侧滑。
    val sidebarCanMorphFromTopBar = showsTopTabs
    val activeMiniPlayerHeight = when {
        useTabletLayout && isCompactLandscape -> IanCompactLandscapeMiniPlayerHeight
        useTabletLayout -> IanLandscapeMiniPlayerHeight
        else -> IanMiniPlayerHeight
    }
    val hasMiniPlayer = playbackState.currentTitle.isNotBlank() && currentRoute.showsMiniPlayer &&
        !(currentRoute is Screen.Account && accountChatOpen)
    val navigationScroll = rememberIanNavigationScrollState(
        viewportProvider = { navigationViewportHost.viewport },
        enabled = showsBottomNav && !isFullScreenPlayerOpen && !keepBottomBarExpanded,
    )
    LaunchedEffect(keepBottomBarExpanded, showsBottomNav) {
        if (keepBottomBarExpanded || !showsBottomNav) {
            navigationScroll.expand()
        }
    }
    val miniPlayerChromeMotion = rememberMiniPlayerChromeMotion(
        compactProvider = { showsBottomNav && !keepBottomBarExpanded && navigationScroll.compactTarget },
        playerOpen = isFullScreenPlayerOpen,
        centerTravel = IanMiniPlayerInlineVerticalTravel,
    )

    // ── MeiloX / Glasmio 三层光学采样架构（杜绝自采样与 PixelCopy 顿卡）──
    val glassColors = LocalGlassColors.current
    val realtimeSheetGlassEnabled = LocalGlasmioRealtimeSheetGlass.current && LocalGlassAppearance.current.usesBackdrop
    val hasModalSheetOpen = showQueueBottomSheet || showOptionsBottomSheet || showCommentSheet ||
        showSongInfoSheet || showRelationsSheet || showAiDictSheet || showSingerPlazaSheet ||
        showAllToplistsSheet || showNewReleasesSheet || detailCommentTarget != null ||
        artistPickerState != null || pendingDownloadSongs != null ||
        showSleepTimerDialog || showAddToPlaylistDialog != null || lyricPosterLines != null
    val liveBackdropFrame = remember { mutableIntStateOf(0) }
    // 打开抽屉时刷新一帧避免旧缓存；仅当背后全屏播放器动态流光实际播放中时按 30fps 同频推进，
    // 彻底消灭静态页面弹窗期间 OnPreDrawListener 触发的 120Hz 全屏离屏空转重绘！
    val livePlayerBehindSheet = hasModalSheetOpen && isFullScreenPlayerOpen && playbackState.isPlaying
    LaunchedEffect(realtimeSheetGlassEnabled, hasModalSheetOpen, isFullScreenPlayerOpen) {
        if (realtimeSheetGlassEnabled && hasModalSheetOpen) {
            liveBackdropFrame.intValue = liveBackdropFrame.intValue + 1
        }
    }
    LaunchedEffect(realtimeSheetGlassEnabled, livePlayerBehindSheet) {
        if (!realtimeSheetGlassEnabled || !livePlayerBehindSheet) return@LaunchedEffect
        while (true) {
            kotlinx.coroutines.delay(33L)
            liveBackdropFrame.intValue = liveBackdropFrame.intValue + 1
        }
    }
    val staticGlassBackdrop = rememberCanvasBackdrop(glassColors.groupedBackground)
    val pageContentBackdrop = rememberLayerBackdrop()
    val playerContentBackdrop = rememberLayerBackdrop()
    val bottomControlsBackdrop = rememberSharedGlassBackdrop(staticGlassBackdrop, pageContentBackdrop)
    val playerModalBackdrop = rememberSharedGlassBackdrop(staticGlassBackdrop, playerContentBackdrop)
    val modalSheetBackdrop = if (isFullScreenPlayerOpen) playerModalBackdrop else bottomControlsBackdrop

    // ── 应用内更新弹窗：必须在 bottomControlsBackdrop 之后渲染 ──
    // 传三层光学背板（静态底 + 页面内容层），弹窗才能折射背后的页面，做出真液态玻璃质感。
    AppUpdateDialog(
        state = updateState,
        currentVersionName = updateViewModel.currentVersionName,
        onDownload = updateViewModel::download,
        onCancelDownload = updateViewModel::cancelDownload,
        onInstall = { manifest, apk -> updateViewModel.install(manifest, apk) },
        onDismiss = updateViewModel::dismiss,
        backdrop = bottomControlsBackdrop,
    )

    // 底部安全距离：竖屏/平板至少 20dp，手机紧凑横屏（height < 480dp）收紧至 10dp 释放纵向空间，仍严格避让系统导航栏
    val navigationInsets = WindowInsets.navigationBars
    val horizontalSafeInsets = WindowInsets.displayCutout
        .union(navigationInsets)
        .only(WindowInsetsSides.Horizontal)
    val minBottomMargin = if (isCompactLandscape) 10.dp else IanBottomBarHorizontalPadding
    val bottomControlInsets = remember(navigationInsets, minBottomMargin) {
        navigationInsets.only(WindowInsetsSides.Bottom)
            .union(WindowInsets(bottom = minBottomMargin))
    }
    val navigationBottomMargin by remember(bottomControlInsets, density) {
        derivedStateOf {
            with(density) { bottomControlInsets.getBottom(density).toDp() }
        }
    }

    // 页面内容底部留白（保证列表最末项滚到浮岛之上可读）
    val targetPageBottomPadding = when {
        showsBottomNav && hasMiniPlayer ->
            navigationBottomMargin + IanNavigationBarHeight - IanNavigationBarBottomMargin + activeMiniPlayerHeight + 8.dp
        showsBottomNav ->
            navigationBottomMargin + IanNavigationBarHeight - IanNavigationBarBottomMargin + 8.dp
        hasMiniPlayer ->
            navigationBottomMargin + activeMiniPlayerHeight + 8.dp
        else -> navigationBottomMargin
    }
    val pageBottomPadding by animateDpAsState(
        targetValue = targetPageBottomPadding,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 360f),
        label = "PageBottomPadding",
    )

    // MiniPlayer 基础底部锚点：
    // - 主 tab 页位于导航栏上方 8dp；
    // - 手机搜索页位于底部悬浮搜索栏（50dp）正上方 10dp，WindowInsets.ime 仅在 MiniPlayer 布局期 offset 消费，
    //   避免全应用根节点 MainScreen 随输入法动画逐帧重组；
    // - 平板搜索页的搜索胶囊固定在顶部，MiniPlayer 保持贴底安全区，不被抬高；
    // - 其余页面贴底安全区。
    val searchBarHeight = PhoneSearchBarExpandedHeight
    val searchBarMiniGap = PhoneSearchBarImeGap
    val imeInsets = WindowInsets.ime

    val targetMiniBaseBottom = when {
        showsBottomNav -> navigationBottomMargin + IanNavigationBarSurfaceHeight + IanNavigationBarBottomMargin
        isSearchRoute && !useTabletLayout -> navigationBottomMargin + searchBarHeight + searchBarMiniGap
        else -> navigationBottomMargin
    }
    val miniBaseBottomState = animateDpAsState(
        targetValue = targetMiniBaseBottom,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 560f),
        label = "MiniBaseBottom",
    )

    // 滑动提示微缩锚点（对应 MeiloX navigationHint / miniPlayerHint）
    val chromeReservation = remember(hasMiniPlayer, navigationBottomMargin, activeMiniPlayerHeight) {
        {
            IanNavigationBarSurfaceHeight + navigationBottomMargin +
                if (hasMiniPlayer) IanNavigationBarBottomMargin + activeMiniPlayerHeight else 0.dp
        }
    }
    val navigationHint = remember(navigationScroll, chromeReservation, navigationBottomMargin) {
        MiniPlayerChromeHint(navigationScroll.scrollHintProgress) {
            IanNavigationBarSurfaceHeight + navigationBottomMargin - chromeReservation() / 2
        }
    }
    val miniPlayerHint = remember(
        navigationScroll,
        chromeReservation,
        miniPlayerChromeMotion,
        miniBaseBottomState,
        activeMiniPlayerHeight,
    ) {
        MiniPlayerChromeHint(navigationScroll.scrollHintProgress) {
            miniBaseBottomState.value + activeMiniPlayerHeight -
                IanMiniPlayerInlineVerticalTravel * miniPlayerChromeMotion.verticalProgress.value -
                chromeReservation() / 2
        }
    }

    val overlaySidebarOpen = useTabletLayout && adaptiveNavigation.sidebarExpanded && !isSplitSidebar
    // 更新弹窗（发现新版 / 下载中 / 待安装 / 失败）显示期间，返回键归 Dialog 自己处理，
    // 否则这里会把设置页弹出栈 —— 表现为「点检查更新后页面直接跳回首页」。
    val updateDialogShowing = updateState !is UpdateUiState.Idle &&
        updateState !is UpdateUiState.Checking &&
        updateState !is UpdateUiState.UpToDate
    // 底层导航栈兜底（最先注册 = 最低 LIFO 优先级；子页内部状态、平板浮层侧边栏与全屏播放页均在更后位置注册更高优先级 BackHandler）
    BackHandler(
        enabled = !updateDialogShowing && navBackStack.size > 1,
    ) {
        // 返回永远走正常 Push/Pop，不能沿用上一次侧边栏的淡化标记
        sidebarNavigation = false
        navBackStack = navBackStack.dropLast(1)
        currentRoute = navBackStack.last()
    }

    fun collapseOverlaySidebarIfNeeded() {
        if (!isSplitSidebar) {
            adaptiveNavigation.sidebarExpanded = false
        }
    }

    /** 统一的返回动作：等价于系统返回键（各级页面共用同一套 Push/Pop 语义）。 */
    fun navigateBack() {
        if (navBackStack.size > 1) {
            sidebarNavigation = false
            navBackStack = navBackStack.dropLast(1)
            currentRoute = navBackStack.last()
        }
    }

    fun navigateTo(route: Screen, fromSidebar: Boolean = false) {
        if (route == currentRoute) return
        if (route is Screen.Search) {
            searchEnteredFromMainTab = currentRoute.isBottomNavTab()
        }
        sidebarNavigation = fromSidebar
        navBackStack = navBackStack + route
        currentRoute = route
    }

    // 记录上一次主 Tab 的顶栏次级图标槽位数量（首页=2、发现=1、资料库=2），驱动跨 Tab「多 ↔ 少」水滴吐出/缩回动画
    var previousMainTabSlotCount by remember { mutableStateOf<Int?>(null) }
    fun mainTabSlotCount(route: Screen): Int? = when (route) {
        Screen.Listen -> 2
        Screen.Browse -> 1
        Screen.Library -> 2
        else -> null
    }

    fun selectMainTab(route: Screen, fromSidebar: Boolean = false) {
        if (route != currentRoute) {
            sidebarNavigation = fromSidebar
            previousMainTabSlotCount = mainTabSlotCount(currentRoute)
        }
        val newStack = if (route == Screen.Listen) listOf(Screen.Listen) else listOf(Screen.Listen, route)
        navBackStack = newStack
        currentRoute = route
    }

    val addedNextText = stringResource(R.string.track_added_next)
    val addedToQueueText = stringResource(R.string.track_added_to_queue)
    val savedToLibraryToastText = stringResource(R.string.online_playlist_saved_to_library)
    val artistNotFoundText = stringResource(R.string.artist_not_found)
    val albumNotFoundText = stringResource(R.string.album_not_found)
    fun openResolvedArtists(
        songmid: String,
        songTitle: String,
        fallbackArtistId: String,
        artistText: String,
        knownArtists: List<com.ianmusica.android.domain.ArtistRef> = emptyList(),
        closePlayerOnNavigate: Boolean = false,
    ) {
        if (artistText.isBlank() && fallbackArtistId.isBlank() && knownArtists.isEmpty()) return
        coroutineScope.launch {
            val resolved = musicPlayerViewModel.resolveArtistsForNavigation(
                songmid = songmid,
                fallbackArtistId = fallbackArtistId,
                artistText = artistText,
                knownArtists = knownArtists,
            )
            when {
                resolved.size > 1 -> {
                    artistPickerState = songTitle to resolved
                }
                resolved.size == 1 -> {
                    val only = resolved[0]
                    if (closePlayerOnNavigate) isFullScreenPlayerOpen = false
                    navigateTo(Screen.ArtistDetail(only.id, only.name))
                }
                else -> AppToastManager.show(artistNotFoundText)
            }
        }
    }
    fun openCurrentPlayerArtist() {
        val effectiveMid = playbackState.effectiveOnlineSongmid.ifBlank { playbackState.currentSongmid }
        openResolvedArtists(
            songmid = effectiveMid,
            songTitle = playbackState.currentTitle,
            fallbackArtistId = playbackState.currentArtistId,
            artistText = playbackState.currentArtist,
            closePlayerOnNavigate = true,
        )
    }
    fun openCurrentPlayerAlbum() {
        val effectiveMid = playbackState.effectiveOnlineSongmid.ifBlank { playbackState.currentSongmid }
        coroutineScope.launch {
            val (albumId, albumName) = musicPlayerViewModel.resolveAlbumForNavigation(
                songmid = effectiveMid,
                fallbackAlbumId = playbackState.currentAlbumId,
                fallbackAlbumName = playbackState.currentAlbumName,
                songTitle = playbackState.currentTitle,
                artistName = playbackState.currentArtist,
            )
            if (albumId.isNotBlank()) {
                isFullScreenPlayerOpen = false
                navigateTo(
                    Screen.AlbumDetail(
                        albummid = albumId,
                        albumName = albumName.ifBlank { playbackState.currentTitle },
                        cover = playbackState.currentAlbumUrl,
                    ),
                )
            } else {
                AppToastManager.show(albumNotFoundText)
            }
        }
    }
    val favoriteSongmidsState = remember { mutableStateOf(emptySet<String>()) }
    favoriteSongmidsState.value = remember(favoriteSongs) {
        val set = HashSet<String>(favoriteSongs.size)
        for (s in favoriteSongs) if (s.songmid.isNotBlank()) set.add(s.songmid)
        set
    }
    val hasUserProfile = userProfile != null
    val songActionsHost = remember(
        musicPlayerViewModel,
        libraryViewModel,
        addedNextText,
        addedToQueueText,
        hasUserProfile,
    ) {
        SongActionsHost(
            onPlayNext = { item ->
                musicPlayerViewModel.playNext(item)
                AppToastManager.show(addedNextText)
            },
            onAddToQueue = { item ->
                musicPlayerViewModel.addToQueue(item)
                AppToastManager.show(addedToQueueText)
            },
            onAddToPlaylist = { song ->
                showAddToPlaylistDialog = song
            },
            onDownload = { song ->
                triggerSongDownload(listOf(song))
            },
            onOpenArtist = { artistId, artistName ->
                navigateTo(Screen.ArtistDetail(artistId, artistName, ""))
            },
            onOpenSongArtists = { song ->
                openResolvedArtists(
                    songmid = song.id,
                    songTitle = song.title,
                    fallbackArtistId = song.artistId,
                    artistText = song.artist,
                    knownArtists = song.artists,
                    closePlayerOnNavigate = false,
                )
            },
            onOpenAlbum = { albumId, albumName, coverUrl ->
                navigateTo(Screen.AlbumDetail(albumId, albumName, coverUrl))
            },
            onPlaySimilar = { song ->
                musicPlayerViewModel.playSimilarRadio(song)
            },
            onToggleFavorite = { song ->
                musicPlayerViewModel.toggleFavorite(song.toPlaylistItem())
            },
            onDislikeSong = if (libraryViewModel.isDislikeFeatureReady && hasUserProfile) {
                { song -> libraryViewModel.dislikeSong(song.id) }
            } else null,
            onOpenSheetMusic = { song ->
                navigateTo(Screen.SheetMusic(song.id, song.title))
            },
            favoriteSongmidsState = favoriteSongmidsState,
        )
    }

    fun handleIncomingShareText(rawText: String) {
        AppToastManager.show(shareOpeningText)
        coroutineScope.launch {
            val target = shareLinkViewModel.resolveShareText(rawText)
            when (target) {
                is ShareTarget.Song -> {
                    val song = shareLinkViewModel.fetchSongByMid(target.songmid)
                    if (song != null) {
                        musicPlayerViewModel.playPlaylist(listOf(song.toPlaylistItem()), 0)
                        isFullScreenPlayerOpen = true
                    } else {
                        AppToastManager.show(shareResolveFailedText)
                    }
                }
                is ShareTarget.SongById -> {
                    val song = shareLinkViewModel.fetchSongById(target.songId)
                    if (song != null) {
                        musicPlayerViewModel.playPlaylist(listOf(song.toPlaylistItem()), 0)
                        isFullScreenPlayerOpen = true
                    } else {
                        AppToastManager.show(shareResolveFailedText)
                    }
                }
                is ShareTarget.Playlist -> {
                    isFullScreenPlayerOpen = false
                    navigateTo(Screen.OnlinePlaylist(target.dissId, playlistName = sharePlaylistFallback))
                }
                is ShareTarget.Album -> {
                    isFullScreenPlayerOpen = false
                    navigateTo(Screen.AlbumDetail(target.albumMid, albumName = shareAlbumFallback))
                }
                is ShareTarget.Artist -> {
                    isFullScreenPlayerOpen = false
                    navigateTo(Screen.ArtistDetail(target.singerMid, artistName = shareArtistFallback))
                }
                null, is ShareTarget.ShortUrl -> {
                    AppToastManager.show(shareUnsupportedText)
                }
            }
        }
    }

    LaunchedEffect(pendingShareText) {
        val incoming = pendingShareText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        onShareTextConsumed()
        handleIncomingShareText(incoming)
    }

    LaunchedEffect(pendingClipboardShareText) {
        val clip = pendingClipboardShareText?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        onClipboardShareConsumed()
        val label = when (ShareLinkParser.extractTarget(clip)) {
            is ShareTarget.Song, is ShareTarget.SongById -> clipBannerSong
            is ShareTarget.Playlist -> clipBannerPlaylist
            is ShareTarget.Album -> clipBannerAlbum
            is ShareTarget.Artist -> clipBannerArtist
            is ShareTarget.ShortUrl -> clipBannerGeneric
            null -> return@LaunchedEffect
        }
        AppToastManager.showAction(
            msg = label,
            actionLabel = clipBannerOpenAction,
            durationMs = 7_000L,
        ) {
            handleIncomingShareText(clip)
        }
    }

    CompositionLocalProvider(
        LocalGlassBackdrop provides staticGlassBackdrop,
        GlasmioLocalGlassBackdrop provides staticGlassBackdrop,
        LocalBlurBackdrop provides bottomControlsBackdrop,
        LocalIanNavigationViewportHost provides navigationViewportHost,
        LocalSongActions provides songActionsHost,
        LocalPreviousTopBarSlotCount provides previousMainTabSlotCount,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        rootHostOrigin = coords.positionInRoot()
                        rootHostSize = coords.size
                    }
                }
                .background(if (glassColors.isDark) glassColors.groupedBackground else Color.White)
                .nestedScroll(navigationScroll.nestedScrollConnection),
        ) {
            val navigationTabs = visibleBottomNavItems.map { item ->
                GlasmioTabItem<Screen>(
                    key = item.route,
                    label = stringResource(item.titleRes),
                    symbol = item.symbol,
                )
            }
            val selectedTabKey: Screen = visibleBottomNavItems
                .firstOrNull { it.route == currentRoute }?.route
                ?: lastMainTab
            val topTabSelectedKey: Screen = resolveTabletTopTabSelectedKey(
                currentRoute = currentRoute,
                visibleMainTabRoutes = visibleBottomNavItems.map { it.route },
                lastMainTab = lastMainTab,
            )

            // 侧边栏里「我喜欢 / 最近播放」有资料库子项，「本地与下载」独立路由高亮；
            // 歌单 / 专辑 / 歌手打开时仍高亮「资料库」主行，保证任何时候只亮一项。
            val librarySectionHasSidebarRow = librarySection == LibrarySection.FAVORITES ||
                librarySection == LibrarySection.RECENT

            GlasmioAdaptiveNavigationScaffold(
                state = adaptiveNavigation,
                layout = if (useTabletLayout) GlasmioNavigationLayout.TopTabs else GlasmioNavigationLayout.BottomBar,
                // 侧栏常驻：Mini 播放器展开为全屏播放页时**不**禁用侧栏。
                // 之前 `!isFullScreenPlayerOpen` 会让侧栏在展开瞬间被整体拆掉又重建（侧栏消失）。
                sidebarEnabled = useTabletLayout,
                sidebarTransition = if (sidebarCanMorphFromTopBar) {
                    GlasmioSidebarTransition.Automatic
                } else {
                    GlasmioSidebarTransition.SplitView
                },
                extendContentUnderSidebar = true,
                contentBackdrop = pageContentBackdrop,
                modifier = Modifier.fillMaxSize(),
                sidebar = {
                    if (useTabletLayout) {
                    val hideSidebarLabel = stringResource(R.string.sidebar_hide)
                    val unifiedSidebarPlaylists = remember(
                        userProfile != null,
                        customPlaylists,
                        cloudCreatedPlaylists,
                        cloudCollectedPlaylists,
                    ) {
                        com.ianmusica.android.domain.UnifiedPlaylistMerger.resolveVisiblePlaylists(
                            isLoggedIn = userProfile != null,
                            localPlaylists = customPlaylists,
                            cloudCreated = cloudCreatedPlaylists,
                            cloudCollected = cloudCollectedPlaylists,
                        )
                    }
                    val totalPlaylistCount = unifiedSidebarPlaylists.totalCount
                    val sidebarSearchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()
                    LaunchedEffect(Unit) { searchViewModel.ensureHotSearchLoaded() }
                    val sidebarFocusManager = LocalFocusManager.current
                    fun finishSidebarNavigation() {
                        sidebarFocusManager.clearFocus()
                        keyboardController?.hide()
                        collapseOverlaySidebarIfNeeded()
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .windowInsetsPadding(
                                WindowInsets.displayCutout
                                    .union(navigationInsets)
                                    .only(WindowInsetsSides.Start),
                            )
                            .padding(horizontal = 12.dp),
                    ) {
                        GlasmioSidebarToolbar(
                            leading = {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = IosTypography.title2,
                                    fontWeight = FontWeight.Bold,
                                    color = glassColors.content,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 10.dp),
                                )
                            },
                            trailing = {
                                GlasmioIconButton(
                                    onClick = { adaptiveNavigation.toggleSidebar() },
                                    size = 40.dp,
                                    modifier = Modifier.semantics { contentDescription = hideSidebarLabel },
                                ) {
                                    GlasmioSidebarToggleIcon()
                                }
                            },
                        )
                        GlasmioSidebarSearchField(
                            query = sidebarSearchUiState.query,
                            active = isSearchRoute,
                            onFocus = {
                                if (!isSearchRoute) {
                                    navigateTo(Screen.Search, fromSidebar = true)
                                }
                                if (!isSplitSidebar) {
                                    // 覆盖式抽屉侧边栏：收起侧边栏并交由搜索页顶部输入栏直接聚焦输入
                                    sidebarFocusManager.clearFocus()
                                    collapseOverlaySidebarIfNeeded()
                                }
                            },
                            onQueryChange = { next ->
                                if (!isSearchRoute) {
                                    navigateTo(Screen.Search, fromSidebar = true)
                                }
                                searchViewModel.updateQuery(next)
                            },
                            onSearch = {
                                val trimmed = sidebarSearchUiState.query.trim()
                                keyboardController?.hide()
                                sidebarFocusManager.clearFocus()
                                if (trimmed.isNotEmpty() && ShareLinkParser.extractTarget(trimmed) != null) {
                                    searchViewModel.updateQuery("")
                                    collapseOverlaySidebarIfNeeded()
                                    handleIncomingShareText(trimmed)
                                } else {
                                    if (trimmed.isNotEmpty()) {
                                        searchViewModel.updateQuery(trimmed)
                                        searchViewModel.search(trimmed)
                                    }
                                    collapseOverlaySidebarIfNeeded()
                                    navigateTo(Screen.Search, fromSidebar = true)
                                }
                            },
                            onClear = {
                                searchViewModel.updateQuery("")
                                if (!isSearchRoute) {
                                    navigateTo(Screen.Search, fromSidebar = true)
                                }
                            },
                            clearContentDescription = stringResource(R.string.action_clear),
                            placeholder = stringResource(R.string.search_hint),
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = pageBottomPadding),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            visibleBottomNavItems.forEach { item ->
                                val isLibraryRow = item.route == Screen.Library
                                GlasmioSidebarRow(
                                    title = stringResource(item.titleRes),
                                    symbol = item.symbol,
                                    selected = if (isLibraryRow) {
                                        currentRoute == Screen.Library && !librarySectionHasSidebarRow
                                    } else {
                                        currentRoute == item.route
                                    },
                                    onClick = {
                                        // 侧边栏「资料库」主行回到资料库首页；顶部标签行为保持不变
                                        if (isLibraryRow) {
                                            librarySection = null
                                            sidebarLibraryTransition = true
                                        }
                                        selectMainTab(item.route, fromSidebar = true)
                                        finishSidebarNavigation()
                                    },
                                )
                            }
                            GlasmioSidebarSectionHeader(
                                title = stringResource(R.string.sidebar_library_section),
                                expanded = sidebarLibraryExpanded,
                                onExpandedChange = { sidebarLibraryExpanded = it },
                            )
                            if (sidebarLibraryExpanded) {
                                GlasmioSidebarRow(
                                    title = stringResource(R.string.sidebar_favorites),
                                    symbol = SfSymbol.Heart,
                                    selected = currentRoute == Screen.Library &&
                                        librarySection == LibrarySection.FAVORITES,
                                    detail = favoriteSongs.size.takeIf { it > 0 }?.toString(),
                                    onClick = {
                                        sidebarLibraryTransition = true
                                        librarySection = LibrarySection.FAVORITES
                                        selectMainTab(Screen.Library, fromSidebar = true)
                                        finishSidebarNavigation()
                                    },
                                )
                                GlasmioSidebarRow(
                                    title = stringResource(R.string.sidebar_recent),
                                    symbol = SfSymbol.Clock,
                                    selected = currentRoute == Screen.Library &&
                                        librarySection == LibrarySection.RECENT,
                                    onClick = {
                                        sidebarLibraryTransition = true
                                        librarySection = LibrarySection.RECENT
                                        selectMainTab(Screen.Library, fromSidebar = true)
                                        finishSidebarNavigation()
                                    },
                                )
                                GlasmioSidebarRow(
                                    title = stringResource(R.string.offline_merged_title),
                                    symbol = SfSymbol.Download,
                                    selected = currentRoute is Screen.Downloads,
                                    onClick = {
                                        navigateTo(Screen.Downloads, fromSidebar = true)
                                        finishSidebarNavigation()
                                    },
                                )
                                GlasmioSidebarRow(
                                    title = stringResource(R.string.mv_subtitle),
                                    selected = currentRoute is Screen.Mv,
                                    onClick = {
                                        navigateTo(Screen.Mv, fromSidebar = true)
                                        finishSidebarNavigation()
                                    },
                                    leading = {
                                        SfIcon(
                                            systemName = "play.tv",
                                            contentDescription = null,
                                            size = 20.dp,
                                            tint = LocalGlassColors.current.accent,
                                        )
                                    },
                                )
                            }
                            if (totalPlaylistCount > 0) {
                                GlasmioSidebarSectionHeader(
                                    title = stringResource(R.string.sidebar_playlists_section),
                                    expanded = sidebarPlaylistsExpanded,
                                    onExpandedChange = { sidebarPlaylistsExpanded = it },
                                    detail = totalPlaylistCount.toString(),
                                )
                                if (sidebarPlaylistsExpanded) {
                                    unifiedSidebarPlaylists.createdCloud.forEach { playlist ->
                                        val selected = (currentRoute as? Screen.OnlinePlaylist)?.dissId == playlist.dissId
                                        GlasmioSidebarRow(
                                            title = playlist.title,
                                            symbol = SfSymbol.MusicNoteList,
                                            selected = selected,
                                            detail = playlist.songCount.takeIf { it > 0 }?.toString(),
                                            onClick = {
                                                navigateTo(Screen.OnlinePlaylist(playlist.dissId, playlist.title, playlist.coverUrl), fromSidebar = true)
                                                finishSidebarNavigation()
                                            },
                                        )
                                    }
                                    unifiedSidebarPlaylists.unmergedLocal.forEach { playlist ->
                                        val selected = (currentRoute as? Screen.PlaylistDetail)?.playlistId == playlist.id
                                        GlasmioSidebarRow(
                                            title = playlist.name,
                                            symbol = SfSymbol.MusicNoteList,
                                            selected = selected,
                                            detail = playlist.songCount.takeIf { it > 0 }?.toString(),
                                            onClick = {
                                                navigateTo(Screen.PlaylistDetail(playlist.id, playlist.name), fromSidebar = true)
                                                finishSidebarNavigation()
                                            },
                                        )
                                    }
                                    unifiedSidebarPlaylists.collectedCloud.forEach { playlist ->
                                        val selected = (currentRoute as? Screen.OnlinePlaylist)?.dissId == playlist.dissId
                                        GlasmioSidebarRow(
                                            title = playlist.title,
                                            symbol = SfSymbol.MusicNoteList,
                                            selected = selected,
                                            detail = playlist.songCount.takeIf { it > 0 }?.toString(),
                                            onClick = {
                                                navigateTo(Screen.OnlinePlaylist(playlist.dissId, playlist.title, playlist.coverUrl), fromSidebar = true)
                                                finishSidebarNavigation()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                },
                overlay = {
                    // ── 2b. Glasmio 原生底部导航条 + 独立液态搜索球（仅手机竖屏；进出搜索页与悬浮搜索栏同步形变交接）──
                    val morphBelowMax by remember { derivedStateOf { searchMorphAnim.value < 0.992f } }
                    val morphAboveMin by remember { derivedStateOf { searchMorphAnim.value > 0.008f } }
                    val showBottomNavHost = !useTabletLayout && (
                        showsBottomNav ||
                            (isSearchRoute && searchEnteredFromMainTab && morphBelowMax)
                        )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showBottomNavHost,
                        enter = if (morphAboveMin) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(180)) + slideInVertically(SpringPresets.liquidSheet()) { it / 2 }
                        },
                        exit = if (isSearchRoute) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(140)) + slideOutVertically(SpringPresets.liquidSheet()) { it / 2 }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(0.5f)
                            .graphicsLayer {
                                val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                alpha = (1f - p * 2.4f).coerceIn(0f, 1f)
                                translationY = 24.dp.toPx() * p
                            },
                    ) {
                        val searchTab = GlasmioTabItem<Screen>(
                            key = Screen.Search,
                            label = stringResource(R.string.nav_search),
                            symbol = SfSymbol.Search,
                        )

                        GlasmioNavigationBarWithTrailingItem(
                            items = navigationTabs,
                            trailingItem = searchTab,
                            selectedKey = selectedTabKey,
                            onSelected = { key ->
                                if (key == Screen.Search) {
                                    navigateTo(Screen.Search)
                                } else {
                                    selectMainTab(key)
                                }
                            },
                            onReselect = { key ->
                                if (key == Screen.Search) {
                                    navigateTo(Screen.Search)
                                } else {
                                    selectMainTab(key)
                                }
                            },
                            onExpand = navigationScroll::expand,
                            compactProgress = navigationScroll.compactProgress,
                            backdrop = bottomControlsBackdrop,
                            searchMorphProgress = searchMorphState,
                            // 记录底栏搜索球的真实窗口坐标：紧凑滚动态进搜索页时用于无缝起跳
                            onItemBoundsChanged = { key, bounds ->
                                if (key == Screen.Search) searchOrbBoundsInWindow = bounds
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = IanBottomBarHorizontalPadding)
                                .glasmioNavigationScrollHint(navigationHint.progress) {
                                    TransformOrigin(
                                        0.5f,
                                        navigationHint.pivotFromTop().toPx() / size.height.coerceAtLeast(1f),
                                    )
                                }
                                .padding(bottom = navigationBottomMargin),
                        )
                    }

                    // ── 2c. 手机端悬浮搜索栏（与底栏共用 searchMorphState：退场向右收拢为 58dp 搜索球，底栏同步从左侧推入）──
                    if (showPhoneSearchOverlay) {
                        PhoneFloatingSearchBarOverlay(
                            searchViewModel = searchViewModel,
                            isSearchRoute = isSearchRoute,
                            isPlayerOpen = isFullScreenPlayerOpen,
                            morphProgress = searchMorphState,
                            showsBottomNavTarget = showsBottomNav,
                            restBottomPadding = navigationBottomMargin,
                            sourceOrbBoundsInWindow = searchOrbBoundsInWindow,
                            backdrop = bottomControlsBackdrop,
                            onCloseSearch = {
                                if (navBackStack.size > 1) {
                                    navBackStack = navBackStack.dropLast(1)
                                    currentRoute = navBackStack.last()
                                } else {
                                    selectMainTab(lastMainTab)
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .zIndex(0.6f)
                                .graphicsLayer {
                                    val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                    alpha = (1f - p * 2.4f).coerceIn(0f, 1f)
                                    translationY = 24.dp.toPx() * p
                                },
                        )
                    }

                    // ── 3. 悬浮迷你播放器（置于 Scaffold overlay 层确保绝不被侧边栏遮挡）──
                    androidx.compose.animation.AnimatedVisibility(
                        visible = hasMiniPlayer,
                        enter = slideInVertically(SpringPresets.liquidSheet()) { it } + fadeIn(tween(180)),
                        exit = slideOutVertically(SpringPresets.liquidSheet()) { it } + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .then(
                                if (useTabletLayout) {
                                    Modifier
                                        .windowInsetsPadding(LocalGlasmioSidebarInsets.current)
                                        .windowInsetsPadding(horizontalSafeInsets)
                                } else {
                                    Modifier
                                },
                            )
                            .zIndex(1f)
                            .offset {
                                // 与手机悬浮搜索栏共用实时连续净抬升 + miniBaseBottom 布局期读取（零 MainScreen 根重组）
                                val baseBottomPx = miniBaseBottomState.value.roundToPx()
                                val liftPx = if (!useTabletLayout && (isSearchRoute || isPhoneSearchMorphing || showsBottomNav)) {
                                    val imePx = imeInsets.getBottom(this)
                                    val restPx = navigationBottomMargin.roundToPx()
                                    val gapPx = PhoneSearchBarImeGap.roundToPx()
                                    val maxLiftPx = (screenHeightPx - activeMiniPlayerHeight.roundToPx())
                                        .coerceAtLeast(0)
                                    computeSearchImeLiftPx(
                                        imeBottomPx = imePx,
                                        restBottomPx = restPx,
                                        imeGapPx = gapPx,
                                        maxLiftPx = maxLiftPx,
                                    )
                                } else {
                                    0
                                }
                                androidx.compose.ui.unit.IntOffset(0, -(baseBottomPx + liftPx))
                            }
                            .graphicsLayer {
                                translationY = IanMiniPlayerInlineVerticalTravel.toPx() *
                                    miniPlayerChromeMotion.verticalProgress.value
                                val transitioning = isPlayerTransitioning
                                val settledOpen = isFullScreenPlayerOpen && !transitioning
                                // 过渡期以 0.001f 保持 HWUI 实时录制 miniContentLayer 与 GlassSurface 预热（视觉完全不可见），
                                // 避免旧 miniHostCaptureLayer 孤儿录制导致缩回后 Mini 播放器空白/消失。
                                alpha = when {
                                    settledOpen -> 0f
                                    transitioning -> 0.001f
                                    else -> 1f
                                }
                            }
                            .drawWithContent {
                                val settledOpen = isFullScreenPlayerOpen && !isPlayerTransitioning
                                if (!settledOpen) {
                                    drawContent()
                                }
                            },
                    ) {
                        val artworkHiddenLambda: () -> Boolean = {
                            miniArtworkBoundsInRoot != null &&
                                playbackState.currentAlbumUrl.isNotBlank() &&
                                isPlayerTransitioning
                        }
                        if (useTabletLayout) {
                            LandscapeMiniPlayer(
                                viewModel = musicPlayerViewModel,
                                onExpand = {
                                    pendingTabletPlayerPanel = PlayerTabletRightPanel.LYRICS
                                    tabletPlayerPanelNonce++
                                    isFullScreenPlayerOpen = true
                                },
                                onOptionsClick = { showOptionsBottomSheet = true },
                                onOpenLyrics = {
                                    pendingTabletPlayerPanel = PlayerTabletRightPanel.LYRICS
                                    tabletPlayerPanelNonce++
                                    isFullScreenPlayerOpen = true
                                },
                                onOpenQueue = {
                                    pendingTabletPlayerPanel = PlayerTabletRightPanel.QUEUE
                                    tabletPlayerPanelNonce++
                                    isFullScreenPlayerOpen = true
                                },
                                backdrop = bottomControlsBackdrop,
                                compactHeight = isCompactLandscape,
                                contentLayer = miniContentLayer,
                                isTransitioningProvider = { isPlayerTransitioning },
                                onCapsuleBoundsChanged = { bounds -> miniPlayerBoundsInRoot = bounds },
                                onContentBoundsChanged = { bounds -> miniContentBoundsInRoot = bounds },
                                onArtworkBoundsChanged = { bounds -> miniArtworkBoundsInRoot = bounds },
                                artworkHiddenProvider = artworkHiddenLambda,
                            )
                        } else {
                            MiniPlayerBar(
                                viewModel = musicPlayerViewModel,
                                onExpand = { isFullScreenPlayerOpen = true },
                                backdrop = bottomControlsBackdrop,
                                chromeMotion = miniPlayerChromeMotion,
                                chromeHint = miniPlayerHint,
                                contentLayer = miniContentLayer,
                                isTransitioningProvider = { isPlayerTransitioning },
                                onCapsuleBoundsChanged = { bounds -> miniPlayerBoundsInRoot = bounds },
                                onContentBoundsChanged = { bounds -> miniContentBoundsInRoot = bounds },
                                onArtworkBoundsChanged = { bounds -> miniArtworkBoundsInRoot = bounds },
                                artworkHiddenProvider = artworkHiddenLambda,
                            )
                        }
                    }
                },
            ) {
                Box(Modifier.fillMaxSize()) {
                    // ── 1. 页面内容录制层（全屏播放器展开时轻柔景深微缩，供底栏、迷你播放器、菜单、弹窗实时光学采样）──
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                compositingStrategy = if (isPlayerTransitioning) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                                if (p > 0.001f) {
                                    val s = 1f - 0.042f * p
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                            .drawWithContent {
                                // 全屏播放器完全展开且非拖拽/形变过渡期：跳过底层主页面绘制，零 GPU 过绘，
                                // 同时完整保留组合与滚动位置，下滑瞬间第 0 帧即刻恢复绘制。
                                if (!isFullScreenPlayerOpen || isPlayerTransitioning) {
                                    drawContent()
                                }
                            }
                            .layerBackdrop(pageContentBackdrop, reuseContent = true)
                            .trackBackdropPosition(pageContentBackdrop, liveBackdropFrame),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            val routeTransition = updateTransition(
                                targetState = currentRoute,
                                label = "NavigationAnimatedContent",
                            )
                            routeTransition.AnimatedContent(
                                modifier = Modifier.fillMaxSize(),
                                transitionSpec = {
                                    // 转场规格统一来自 IanRouteTransitionDefaults / ianRouteTransform，
                                    // 与 IosPushAnimatedContent 完全同源，勿在此手写参数。
                                    val isTargetMain = targetState.isBottomNavTab()
                                    val isInitialMain = initialState.isBottomNavTab()
                                    val kind = when {
                                        sidebarNavigation -> IanRouteTransitionKind.TAB

                                        targetState is Screen.Search || initialState is Screen.Search ->
                                            IanRouteTransitionKind.SEARCH

                                        isInitialMain && isTargetMain -> IanRouteTransitionKind.TAB

                                        else -> {
                                            val isPop = if (!isTargetMain && !isInitialMain) {
                                                val initIdx = navBackStack.indexOf(initialState)
                                                val targetIdx = navBackStack.indexOf(targetState)
                                                when {
                                                    // 返回时 onBack 已先从 navBackStack 移除 initialState，因此 initIdx < 0 && targetIdx >= 0 即为 Pop
                                                    initIdx < 0 && targetIdx >= 0 -> true
                                                    initIdx >= 0 && targetIdx >= 0 -> targetIdx < initIdx
                                                    else -> false
                                                }
                                            } else {
                                                isTargetMain && !isInitialMain
                                            }
                                            if (isPop) IanRouteTransitionKind.POP else IanRouteTransitionKind.PUSH
                                        }
                                    }
                                    ianRouteTransform(kind)
                                },
                            ) { screen ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            compositingStrategy = if (routeTransition.isRunning) {
                                                CompositingStrategy.Offscreen
                                            } else {
                                                CompositingStrategy.Auto
                                            }
                                        },
                                ) {
                                    saveableStateHolder.SaveableStateProvider(screen.toString()) {
                                    when (screen) {
                                        is Screen.Listen -> {
                                            ListenNowPage(
                                                uiState = homeUiState,
                                                isRefreshing = homeIsRefreshing,
                                                onRefresh = { homeViewModel.refresh() },
                                                onSongClick = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.id,
                                                        song.mediaMid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlayAll = { songs, index ->
                                                    val playlist = songs.map { it.toPlaylistItem() }
                                                    musicPlayerViewModel.playPlaylist(playlist, index)
                                                },
                                                onAddToPlaylist = { song, playlistId ->
                                                    libraryViewModel.addSongToPlaylist(playlistId, song.toPlaylistItem())
                                                },
                                                onCreatePlaylistAndAdd = { song, name ->
                                                    libraryViewModel.createPlaylistWithSong(name, song.toPlaylistItem())
                                                },
                                                customPlaylists = customPlaylists,
                                                // 云端自建歌单：缺了这两个参数，首页加歌弹窗就看不到
                                                // QQ 音乐里建的歌单（旧实现的缺陷）。
                                                cloudPlaylists = cloudCreatedPlaylists,
                                                isLoggedIn = userProfile != null,
                                                onAddToCloudPlaylist = { cloud, song ->
                                                    libraryViewModel.addSongToCloudPlaylist(
                                                        cloud,
                                                        song.toPlaylistItem(),
                                                    )
                                                },
                                                onRetry = { homeViewModel.fetchHomeData() },
                                                layout = homeLayout,
                                                editMode = homeEditMode,
                                                onCustomizeClick = { homeViewModel.setEditMode(true) },
                                                onDoneCustomize = { homeViewModel.setEditMode(false) },
                                                onMoveModuleUp = { homeViewModel.moveModuleUp(it) },
                                                onMoveModuleDown = { homeViewModel.moveModuleDown(it) },
                                                onMoveVisibleModule = { from, to -> homeViewModel.moveVisibleModule(from, to) },
                                                onToggleModuleVisible = { homeViewModel.toggleModuleVisible(it) },
                                                onUpdateModuleConfig = { homeViewModel.updateModuleConfig(it) },
                                                onApplyPreset = { homeViewModel.applyPreset(it) },
                                                onResetLayout = { homeViewModel.resetHomeLayout() },
                                                onSetDensity = { homeViewModel.setDensity(it) },
                                                onSetRadius = { homeViewModel.setRadius(it) },
                                                onSectionMoreClick = { navigateTo(Screen.Browse) },
                                                onPlaylistClick = { dissId, name, coverUrl ->
                                                    navigateTo(Screen.OnlinePlaylist(dissId, name, coverUrl))
                                                },
                                                onToplistClick = { id, name, cover ->
                                                    navigateTo(Screen.ToplistDetail(id, name, cover))
                                                },
                                                onAlbumClick = { album ->
                                                    navigateTo(Screen.AlbumDetail(album.id, album.name, album.coverUrl))
                                                },
                                                onPlayPlaylistNow = { playlist ->
                                                    coroutineScope.launch {
                                                        val songs = runCatching { homeViewModel.getPlaylistDetail(playlist.id) }
                                                            .getOrDefault(emptyList())
                                                        if (songs.isEmpty()) {
                                                            AppToastManager.show(playlistPlayFailedText)
                                                        } else {
                                                            musicPlayerViewModel.playPlaylist(songs.map { it.toPlaylistItem() }, 0)
                                                        }
                                                    }
                                                },
                                                onPlayToplistNow = { toplist ->
                                                    coroutineScope.launch {
                                                        val songs = runCatching { homeViewModel.getToplistDetail(toplist.id) }
                                                            .getOrDefault(emptyList())
                                                        if (songs.isEmpty()) {
                                                            AppToastManager.show(playlistPlayFailedText)
                                                        } else {
                                                            musicPlayerViewModel.playPlaylist(songs.map { it.toPlaylistItem() }, 0)
                                                        }
                                                    }
                                                },
                                                onSearchClick = { navigateTo(Screen.Search) },
                                                userAvatarUrl = userProfile?.avatarUrl,
                                                onNavigateToAccount = { navigateTo(Screen.Account) },
                                                onNavigateToSettings = { navigateTo(Screen.Settings) },
                                                onNavigateToDownloads = { navigateTo(Screen.Downloads) },
                                                onSleepTimerClick = { showSleepTimerDialog = true },
                                                onClearCache = { settingsViewModel.clearCache() },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.Browse -> {
                                            val successState = homeUiState as? HomeUiState.Success
                                            val browseArtistVm: AlbumArtistViewModel = hiltViewModel(key = "browse_singer_plaza")
                                            val singerPlazaState by browseArtistVm.singerPlazaState.collectAsStateWithLifecycle()
                                            LaunchedEffect(Unit) { browseArtistVm.loadSingerPlaza() }
                                            BrowsePage(
                                                onSearchClick = { navigateTo(Screen.Search) },
                                                onPlaylistClick = { dissId, name, coverUrl ->
                                                    navigateTo(Screen.OnlinePlaylist(dissId, name, coverUrl))
                                                },
                                                onToplistClick = { id, name, cover ->
                                                    navigateTo(Screen.ToplistDetail(id, name, cover))
                                                },
                                                onSongClick = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.id,
                                                        song.mediaMid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlayAll = { songs, index ->
                                                    musicPlayerViewModel.playPlaylist(songs.map { it.toPlaylistItem() }, index)
                                                },
                                                playlists = successState?.playlists ?: emptyList(),
                                                toplists = successState?.toplists ?: emptyList(),
                                                newAlbums = successState?.newAlbums ?: emptyList(),
                                                hotSingers = singerPlazaState.items,
                                                isLoading = homeUiState is HomeUiState.Loading,
                                                isLoadingSingers = singerPlazaState.loading,
                                                onArtistClick = { artist ->
                                                    navigateTo(Screen.ArtistDetail(artist.id, artist.name, artist.coverUrl))
                                                },
                                                onAlbumClick = { album ->
                                                    navigateTo(Screen.AlbumDetail(album.id, album.name, album.coverUrl))
                                                },
                                                onOpenSingerPlaza = { showSingerPlazaSheet = true },
                                                onOpenAllToplists = { showAllToplistsSheet = true },
                                                onOpenNewReleases = { showNewReleasesSheet = true },
                                                onCategorySearch = { category, categoryId ->
                                                    homeViewModel.searchCategory(category, categoryId)
                                                },
                                                onClearCategorySearch = { homeViewModel.clearCategorySearch() },
                                                categorySearchState = categorySearchState,
                                                userAvatarUrl = userProfile?.avatarUrl,
                                                onNavigateToAccount = { navigateTo(Screen.Account) },
                                                onNavigateToSettings = { navigateTo(Screen.Settings) },
                                                onNavigateToDownloads = { navigateTo(Screen.Downloads) },
                                                onSleepTimerClick = { showSleepTimerDialog = true },
                                                onClearCache = { settingsViewModel.clearCache() },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.Search -> {
                                            LaunchedEffect(Unit) { searchViewModel.ensureHotSearchLoaded() }
                                            val searchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()
                                            var activeSearchMv by remember { mutableStateOf<com.ianmusica.android.domain.MvPreview?>(null) }
                                            val recommendedPlaylists = (homeUiState as? HomeUiState.Success)?.playlists.orEmpty()
                                            SearchPage(
                                                uiState = searchUiState,
                                                onQueryChange = { searchViewModel.updateQuery(it) },
                                                onSearch = { query ->
                                                    if (ShareLinkParser.extractTarget(query) != null) {
                                                        handleIncomingShareText(query)
                                                    } else {
                                                        searchViewModel.search(query)
                                                    }
                                                },
                                                onSongClick = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.id,
                                                        song.mediaMid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                recommendedPlaylists = recommendedPlaylists,
                                                onPlaylistClick = { dissId, name, coverUrl ->
                                                    navigateTo(Screen.OnlinePlaylist(dissId, name, coverUrl))
                                                },
                                                onRemoveHistoryItem = { searchViewModel.removeSearchHistory(it) },
                                                onClearHistory = { searchViewModel.clearSearchHistory() },
                                                onSearchTypeChange = { searchViewModel.setSearchType(it) },
                                                onMvClick = { mv ->
                                                    if (playbackState.isPlaying) {
                                                        wasPlayingBeforeMv = true
                                                        pausedTitleBeforeMv = playbackState.currentTitle
                                                        musicPlayerViewModel.playOrPause()
                                                    }
                                                    activeSearchMv = mv
                                                },
                                                onArtistClick = { artist ->
                                                    navigateTo(Screen.ArtistDetail(artist.id, artist.name, artist.coverUrl))
                                                },
                                                onAlbumClick = { album ->
                                                    navigateTo(Screen.AlbumDetail(album.id, album.name, album.coverUrl))
                                                },
                                                onBack = {
                                                    if (navBackStack.size > 1) {
                                                        navBackStack = navBackStack.dropLast(1)
                                                        currentRoute = navBackStack.last()
                                                    } else {
                                                        selectMainTab(lastMainTab)
                                                    }
                                                },
                                                searchBarRestBottomPadding = navigationBottomMargin,
                                                hasMiniPlayerAbove = hasMiniPlayer,
                                                miniPlayerHeight = activeMiniPlayerHeight,
                                                isSplitSidebar = isSplitSidebar,
                                                focusRequestKey = searchRefocusNonce,
                                            )
                                            activeSearchMv?.let { tappedMv ->
                                                val searchMvViewModel: com.ianmusica.android.ui.mv.MvViewModel = hiltViewModel()
                                                val searchMvPlayerState by searchMvViewModel.playerState.collectAsStateWithLifecycle()
                                                LaunchedEffect(tappedMv.vid) {
                                                    searchMvViewModel.openMv(tappedMv)
                                                }
                                                searchMvPlayerState?.let { active ->
                                                    com.ianmusica.android.ui.mv.MvPlayerDialog(
                                                        state = active,
                                                        onSelectQuality = { searchMvViewModel.selectQuality(it) },
                                                        onRetry = { searchMvViewModel.openMv(active.mv) },
                                                        onDismiss = {
                                                            searchMvViewModel.closeMv()
                                                            activeSearchMv = null
                                                            offerResumeAfterMv()
                                                        },
                                                    )
                                                }
                                            }
                                        }

                                        is Screen.Library -> {
                                            val localMusicViewModel: LocalMusicViewModel = hiltViewModel()
                                            val downloadsViewModel: DownloadsViewModel = hiltViewModel()
                                            val downloadsList by downloadsViewModel.downloads.collectAsStateWithLifecycle()
                                            LibraryPage(
                                                libraryViewModel = libraryViewModel,
                                                onSongClick = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.songmid,
                                                        song.mediaMid ?: song.songmid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlayAll = { items, index ->
                                                    musicPlayerViewModel.playPlaylist(items, index)
                                                },
                                                onSearchClick = { navigateTo(Screen.Search) },
                                                onNavigateToPlaylist = { id, name ->
                                                    navigateTo(Screen.PlaylistDetail(id, name))
                                                },
                                                onNavigateToOnlinePlaylist = { dissId, name, coverUrl ->
                                                    navigateTo(Screen.OnlinePlaylist(dissId, name, coverUrl))
                                                },
                                                onNavigateToAlbum = { albumMid, name, cover ->
                                                    navigateTo(Screen.AlbumDetail(albumMid, name, cover))
                                                },
                                                onNavigateToArtist = { singerMid, name, cover ->
                                                    navigateTo(Screen.ArtistDetail(singerMid, name, cover))
                                                },
                                                onNavigateToAccount = { navigateTo(Screen.Account) },
                                                downloadedCount = downloadsList.size,
                                                onOpenMv = { navigateTo(Screen.Mv) },
                                                onNavigateToSettings = { navigateTo(Screen.Settings) },
                                                onNavigateToDownloads = { navigateTo(Screen.Downloads) },
                                                onSleepTimerClick = { showSleepTimerDialog = true },
                                                onClearCache = { settingsViewModel.clearCache() },
                                                localMusicViewModel = localMusicViewModel,
                                                onLocalSongClick = { song ->
                                                    musicPlayerViewModel.playPlaylist(listOf(song.toPlaylistItem()), 0)
                                                },
                                                onLocalPlayAll = { songs, index ->
                                                    musicPlayerViewModel.playPlaylist(songs.map { it.toPlaylistItem() }, index)
                                                },
                                                openedSection = librarySection,
                                                onOpenedSectionChange = { section ->
                                                    // 页面内卡片/返回触发的子页切换仍走正常 Push/Pop
                                                    sidebarLibraryTransition = false
                                                    librarySection = section
                                                },
                                                fadeSectionTransition = sidebarLibraryTransition,
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.Account -> {
                                            val favoriteSongs by libraryViewModel.favoriteSongsFlow.collectAsStateWithLifecycle()
                                            val recentSongs by libraryViewModel.recentSongsFlow.collectAsStateWithLifecycle()
                                            val cloudCreatedPlaylists by libraryViewModel.cloudCreatedPlaylists.collectAsStateWithLifecycle()
                                            val cloudCollectedPlaylists by libraryViewModel.cloudCollectedPlaylists.collectAsStateWithLifecycle()
                                            val cloudAlbums by libraryViewModel.cloudAlbums.collectAsStateWithLifecycle()
                                            val cloudArtists by libraryViewModel.cloudArtists.collectAsStateWithLifecycle()
                                            val isSyncingCloud by libraryViewModel.isSyncingCloud.collectAsStateWithLifecycle()
                                            val lastSyncTimeMs by libraryViewModel.lastSyncTimeMs.collectAsStateWithLifecycle()
                                            val weekListenRank by libraryViewModel.weekListenRank.collectAsStateWithLifecycle()
                                            val monthListenRank by libraryViewModel.monthListenRank.collectAsStateWithLifecycle()
                                            val isCredentialExpired by libraryViewModel.isCredentialExpired.collectAsStateWithLifecycle()
                                            val soundPower by libraryViewModel.soundPower.collectAsStateWithLifecycle()
                                            val musicGene by libraryViewModel.musicGene.collectAsStateWithLifecycle()
                                            val isLoadingInsights by libraryViewModel.isLoadingInsights.collectAsStateWithLifecycle()
                                            val dislikeOverview by libraryViewModel.dislikeOverview.collectAsStateWithLifecycle()
                                            val isLoadingDislikes by libraryViewModel.isLoadingDislikes.collectAsStateWithLifecycle()
                                            val followUsers by libraryViewModel.followUsers.collectAsStateWithLifecycle()
                                            val fansUsers by libraryViewModel.fansUsers.collectAsStateWithLifecycle()
                                            val isLoadingSocial by libraryViewModel.isLoadingSocial.collectAsStateWithLifecycle()
                                            val friendListenRank by libraryViewModel.friendListenRank.collectAsStateWithLifecycle()
                                            val soundPowerTasks by libraryViewModel.soundPowerTasks.collectAsStateWithLifecycle()
                                            val isLoadingFriendRank by libraryViewModel.isLoadingFriendRank.collectAsStateWithLifecycle()
                                            val privateSessions by libraryViewModel.privateSessions.collectAsStateWithLifecycle()
                                            val activeSessionMessages by libraryViewModel.activeSessionMessages.collectAsStateWithLifecycle()
                                            val isLoadingMessages by libraryViewModel.isLoadingMessages.collectAsStateWithLifecycle()
                                            val isSendingMessage by libraryViewModel.isSendingMessage.collectAsStateWithLifecycle()
                                            val allCloudPlaylists = remember(cloudCreatedPlaylists, cloudCollectedPlaylists) {
                                                cloudCreatedPlaylists + cloudCollectedPlaylists
                                            }
                                            AccountProfilePage(
                                                userProfile = userProfile,
                                                isSyncing = isSyncingCloud,
                                                lastSyncTimeMs = lastSyncTimeMs,
                                                favoriteCount = favoriteSongs.size,
                                                recentCount = recentSongs.size,
                                                createdPlaylistCount = cloudCreatedPlaylists.size,
                                                collectedPlaylistCount = cloudCollectedPlaylists.size,
                                                collectedAlbumCount = cloudAlbums.size,
                                                followedArtistCount = cloudArtists.size,
                                                cloudPlaylists = allCloudPlaylists,
                                                weekListenRank = weekListenRank,
                                                monthListenRank = monthListenRank,
                                                isCredentialExpired = isCredentialExpired,
                                                soundPower = soundPower,
                                                musicGene = musicGene,
                                                isLoadingInsights = isLoadingInsights,
                                                dislikeOverview = dislikeOverview,
                                                isLoadingDislikes = isLoadingDislikes,
                                                followUsers = followUsers,
                                                fansUsers = fansUsers,
                                                isLoadingSocial = isLoadingSocial,
                                                friendListenRank = friendListenRank,
                                                soundPowerTasks = soundPowerTasks,
                                                isLoadingFriendRank = isLoadingFriendRank,
                                                privateSessions = privateSessions,
                                                activeSessionMessages = activeSessionMessages,
                                                isLoadingMessages = isLoadingMessages,
                                                isSendingMessage = isSendingMessage,
                                                onCheckCredential = { libraryViewModel.checkCredentialStatus() },
                                                onRefreshInsights = { libraryViewModel.refreshAccountInsights() },
                                                onRefreshDislikes = { category -> libraryViewModel.refreshDislikeList(category) },
                                                onRemoveDislikeItem = { category, id -> libraryViewModel.removeDislikeItem(category, id) },
                                                onClearAllDislikedSongs = { libraryViewModel.clearAllDislikedSongs() },
                                                onRefreshSocial = { libraryViewModel.refreshSocialRelations() },
                                                onRefreshFriendRank = { libraryViewModel.refreshFriendRankAndTasks() },
                                                onToggleLikeFriendRank = { uin -> libraryViewModel.toggleLikeFriendRank(uin) },
                                                onRefreshMessages = { libraryViewModel.refreshPrivateSessions() },
                                                onOpenMessageSession = { session ->
                                                    libraryViewModel.loadPrivateMessages(session.sessionId, session.userId)
                                                },
                                                onSendMessage = { session, text, onDone ->
                                                    libraryViewModel.sendPrivateMessage(session, text, onDone)
                                                },
                                                onMarkAllMessagesRead = { libraryViewModel.markAllPrivateMessagesRead() },
                                                onPlaySongs = { items, index ->
                                                    musicPlayerViewModel.playSongs(items, index)
                                                },
                                                onCookieIntercepted = { cookie ->
                                                    settingsViewModel.saveCookie(cookie)
                                                    AppToastManager.show(cookieSavedToast)
                                                },
                                                onSyncNow = { libraryViewModel.syncCloudNow() },
                                                onLogout = { libraryViewModel.logoutAccount() },
                                                onOpenLibrary = { selectMainTab(Screen.Library) },
                                                onOpenOnlinePlaylist = { dissId, name, coverUrl ->
                                                    navigateTo(Screen.OnlinePlaylist(dissId, name, coverUrl))
                                                },
                                                onNavigateToSettings = { navigateTo(Screen.Settings) },
                                                onChatOpenChange = { accountChatOpen = it },
                                                onBack = {
                                                    if (navBackStack.size > 1) {
                                                        navBackStack = navBackStack.dropLast(1)
                                                        currentRoute = navBackStack.last()
                                                    }
                                                },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.Downloads -> {
                                            val downloadsViewModel: DownloadsViewModel = hiltViewModel()
                                            val localMusicViewModel: LocalMusicViewModel = hiltViewModel()
                                            DownloadsPage(
                                                viewModel = downloadsViewModel,
                                                localMusicViewModel = localMusicViewModel,
                                                onBack = {
                                                    navBackStack = navBackStack.dropLast(1)
                                                    currentRoute = navBackStack.lastOrNull() ?: Screen.Library
                                                },
                                                onPlaySongs = { songs, index ->
                                                    musicPlayerViewModel.playPlaylist(
                                                        songs.map { it.toPlaylistItem() },
                                                        index,
                                                    )
                                                },
                                                currentSongmid = playbackState.currentSongmid,
                                                isPlaying = playbackState.isPlaying,
                                                showBackButton = !useTabletLayout,
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.Settings -> {
                                            val settingsSyncingCloud by libraryViewModel.isSyncingCloud.collectAsStateWithLifecycle()
                                            SettingsPage(
                                                onBack = {
                                                    if (navBackStack.size > 1) {
                                                        navBackStack = navBackStack.dropLast(1)
                                                        currentRoute = navBackStack.last()
                                                    } else {
                                                        selectMainTab(Screen.Listen)
                                                    }
                                                },
                                                showBackButton = !showSettingsTab,
                                                userProfile = userProfile,
                                                isSyncingCloud = settingsSyncingCloud,
                                                onOpenAccount = { navigateTo(Screen.Account) },
                                                onOpenDownloads = { navigateTo(Screen.Downloads) },
                                                onSinglePaneSubPageOpenChange = { settingsSinglePaneSubPageOpen = it },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.PlaylistDetail -> {
                                            PlaylistDetailPage(
                                                playlistId = screen.playlistId,
                                                playlistName = screen.playlistName,
                                                libraryViewModel = libraryViewModel,
                                                onSongClick = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.songmid,
                                                        song.mediaMid ?: song.songmid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlayAll = { songs, index ->
                                                    musicPlayerViewModel.playPlaylist(songs, index)
                                                },
                                                onBack = {
                                                    if (navBackStack.size > 1) {
                                                        navBackStack = navBackStack.dropLast(1)
                                                        currentRoute = navBackStack.last()
                                                    }
                                                },
                                                fullBleedImmersive = fullBleedStaticCover,
                                                bottomPadding = pageBottomPadding,
                                                onRemoveSongs = { ids ->
                                                    libraryViewModel.removeSongsFromPlaylist(screen.playlistId, ids)
                                                },
                                            )
                                        }

                                        is Screen.OnlinePlaylist -> {
                                            val isSavedPlaylist = remember(
                                                cloudCreatedPlaylists,
                                                cloudCollectedPlaylists,
                                                customPlaylists,
                                                screen.dissId,
                                                screen.playlistName,
                                            ) {
                                                cloudCreatedPlaylists.any { it.dissId == screen.dissId } ||
                                                    cloudCollectedPlaylists.any { it.dissId == screen.dissId } ||
                                                    customPlaylists.any { it.name == screen.playlistName }
                                            }
                                            val ownedCloudPlaylist = remember(cloudCreatedPlaylists, screen.dissId) {
                                                cloudCreatedPlaylists.firstOrNull {
                                                    it.dissId == screen.dissId && it.dirId > 0
                                                }
                                            }
                                            OnlinePlaylistDetailPage(
                                                fetchKey = screen.dissId,
                                                title = screen.playlistName,
                                                coverUrl = screen.coverUrl,
                                                shareUrl = ShareLinkParser.buildPlaylistShareUrl(screen.dissId),
                                                deepLinkUrl = ShareLinkParser.buildPlaylistDeepLink(screen.dissId),
                                                isSaved = isSavedPlaylist,
                                                onToggleSavePlaylist = {
                                                    libraryViewModel.toggleCollectOnlinePlaylist(
                                                        dissId = screen.dissId,
                                                        save = !isSavedPlaylist,
                                                    )
                                                },
                                                fullBleedImmersive = fullBleedStaticCover,
                                                onOpenComments = if (screen.dissId.isNotBlank() && screen.dissId.all(Char::isDigit)) {
                                                    {
                                                        detailCommentTarget = Triple(
                                                            screen.dissId,
                                                            screen.playlistName,
                                                            com.ianmusica.android.domain.CommentBizType.PLAYLIST,
                                                        )
                                                    }
                                                } else null,
                                                onReorderTracks = ownedCloudPlaylist?.let { owned ->
                                                    { reordered, onDone ->
                                                        libraryViewModel.reorderCloudPlaylist(
                                                            dirId = owned.dirId,
                                                            tid = owned.dissId.toLongOrNull() ?: 0L,
                                                            songs = reordered,
                                                            onResult = onDone,
                                                        )
                                                    }
                                                },
                                                onLoad = { loadPlaylist(screen.dissId) },
                                                onBack = {
                                                    navBackStack = navBackStack.dropLast(1)
                                                    currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                                },
                                                onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                                onPlaySong = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.id,
                                                        song.mediaMid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlaySongs = { songs, index ->
                                                    musicPlayerViewModel.playPlaylist(songs.map { it.toPlaylistItem() }, index)
                                                },
                                                onImportSongsToNewPlaylist = { name, items ->
                                                    libraryViewModel.importSongsToNewPlaylist(name, items)
                                                },
                                                onBatchAddToPlaylist = { selected ->
                                                    if (selected.isNotEmpty()) {
                                                        libraryViewModel.importSongsToNewPlaylist(
                                                            screen.playlistName,
                                                            selected.map { it.toPlaylistItem() },
                                                        )
                                                        AppToastManager.show(savedToLibraryToastText)
                                                    }
                                                },
                                                onBatchDownload = { selected ->
                                                    if (selected.isNotEmpty()) {
                                                        triggerSongDownload(selected)
                                                    }
                                                },
                                                onBatchPlayNext = { selected ->
                                                    if (selected.isNotEmpty()) {
                                                        selected.asReversed().forEach { musicPlayerViewModel.playNext(it.toPlaylistItem()) }
                                                        AppToastManager.show(addedNextText)
                                                    }
                                                },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.ToplistDetail -> {
                                            OnlinePlaylistDetailPage(
                                                fetchKey = screen.topId,
                                                title = screen.playlistName,
                                                coverUrl = screen.cover,
                                                subtitle = stringResource(R.string.main_toplist_subtitle),
                                                fullBleedImmersive = fullBleedStaticCover,
                                                onLoad = { loadToplist(screen.topId) },
                                                onBack = {
                                                    navBackStack = navBackStack.dropLast(1)
                                                    currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                                },
                                                onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                                onPlaySong = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.id,
                                                        song.mediaMid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlaySongs = { songs, index ->
                                                    musicPlayerViewModel.playPlaylist(songs.map { it.toPlaylistItem() }, index)
                                                },
                                                onImportSongsToNewPlaylist = { name, items ->
                                                    libraryViewModel.importSongsToNewPlaylist(name, items)
                                                },
                                                onBatchAddToPlaylist = { selected ->
                                                    if (selected.isNotEmpty()) {
                                                        libraryViewModel.importSongsToNewPlaylist(
                                                            screen.playlistName,
                                                            selected.map { it.toPlaylistItem() },
                                                        )
                                                        AppToastManager.show(savedToLibraryToastText)
                                                    }
                                                },
                                                onBatchDownload = { selected ->
                                                    if (selected.isNotEmpty()) {
                                                        triggerSongDownload(selected)
                                                    }
                                                },
                                                onBatchPlayNext = { selected ->
                                                    if (selected.isNotEmpty()) {
                                                        selected.asReversed().forEach { musicPlayerViewModel.playNext(it.toPlaylistItem()) }
                                                        AppToastManager.show(addedNextText)
                                                    }
                                                },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.SheetMusic -> {
                                            SheetMusicPage(
                                                songMid = screen.songmid,
                                                songTitle = screen.songTitle,
                                                bottomPadding = pageBottomPadding,
                                                onBack = { navigateBack() },
                                                onOpenSheet = { sheet ->
                                                    selectedSheet = sheet
                                                    navigateTo(
                                                        Screen.SheetMusicDetail(screen.songmid, sheet.scoreMid),
                                                    )
                                                },
                                            )
                                        }

                                        is Screen.SheetMusicDetail -> {
                                            val sheet = selectedSheet
                                            if (sheet == null) {
                                                // 进程被回收后回来找不到选中项：退回列表而不是白屏
                                                LaunchedEffect(Unit) { navigateBack() }
                                            } else {
                                                SheetMusicDetailPage(
                                                    sheet = sheet,
                                                    bottomPadding = pageBottomPadding,
                                                    onBack = { navigateBack() },
                                                )
                                            }
                                        }

                                        is Screen.Mv -> {
                                            MvPage(
                                                onBack = { navigateBack() },
                                                onPauseMusic = {
                                                    if (playbackState.isPlaying) {
                                                        musicPlayerViewModel.playOrPause()
                                                    }
                                                },
                                                userEncryptUin = userProfile?.encryptUin.orEmpty(),
                                                showBackButton = !useTabletLayout,
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.AlbumDetail -> {
                                            val albumArtistViewModel: AlbumArtistViewModel = hiltViewModel()
                                            val cloudAlbums by libraryViewModel.cloudAlbums.collectAsStateWithLifecycle()
                                            val isSavedAlbum = remember(cloudAlbums, screen.albummid) {
                                                cloudAlbums.any { it.albumMid == screen.albummid }
                                            }
                                            AlbumDetailPage(
                                                albummid = screen.albummid,
                                                albumName = screen.albumName,
                                                initialCoverUrl = screen.cover,
                                                viewModel = albumArtistViewModel,
                                                isSaved = isSavedAlbum,
                                                onToggleSaveAlbum = { albumId, save ->
                                                    libraryViewModel.toggleCollectAlbum(albumId, save)
                                                },
                                                fullBleedImmersive = fullBleedStaticCover,
                                                onOpenComments = { numericAlbumId, albumTitle ->
                                                    detailCommentTarget = Triple(
                                                        numericAlbumId,
                                                        albumTitle,
                                                        com.ianmusica.android.domain.CommentBizType.ALBUM,
                                                    )
                                                },
                                                onBack = {
                                                    navBackStack = navBackStack.dropLast(1)
                                                    currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                                },
                                                onSongClick = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.id,
                                                        song.mediaMid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlayAll = { songs, index -> musicPlayerViewModel.playSongs(songs, index) },
                                                onShuffleAll = { songs ->
                                                    if (!playbackState.shuffleMode) musicPlayerViewModel.toggleShuffleMode()
                                                    musicPlayerViewModel.playSongs(songs, 0)
                                                },
                                                onAddAllToPlaylist = { songs ->
                                                    libraryViewModel.importSongsToNewPlaylist(
                                                        screen.albumName.ifEmpty { "专辑" },
                                                        songs.map { it.toPlaylistItem() },
                                                    )
                                                },
                                                onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                                onOpenArtist = { artistId, artistName ->
                                                    navigateTo(Screen.ArtistDetail(artistId, artistName))
                                                },
                                                onOpenSongArtists = { song ->
                                                    openResolvedArtists(
                                                        songmid = song.id,
                                                        songTitle = song.title,
                                                        fallbackArtistId = song.artistId,
                                                        artistText = song.artist,
                                                        knownArtists = song.artists,
                                                        closePlayerOnNavigate = false,
                                                    )
                                                },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }

                                        is Screen.ArtistDetail -> {
                                            val albumArtistViewModel: AlbumArtistViewModel = hiltViewModel()
                                            val cloudArtists by libraryViewModel.cloudArtists.collectAsStateWithLifecycle()
                                            val recentSongs by libraryViewModel.recentSongsFlow.collectAsStateWithLifecycle()
                                            val favoriteSongs by libraryViewModel.favoriteSongsFlow.collectAsStateWithLifecycle()
                                            val isFollowedArtist = remember(cloudArtists, screen.singermid) {
                                                cloudArtists.any { it.singerMid == screen.singermid }
                                            }
                                            val listenedSongmids = remember(recentSongs, favoriteSongs) {
                                                buildSet {
                                                    recentSongs.forEach { if (it.songmid.isNotBlank()) add(it.songmid) }
                                                    favoriteSongs.forEach { if (it.songmid.isNotBlank()) add(it.songmid) }
                                                }
                                            }
                                            ArtistDetailPage(
                                                singermid = screen.singermid,
                                                artistName = screen.artistName,
                                                initialCoverUrl = screen.cover,
                                                viewModel = albumArtistViewModel,
                                                isFollowed = isFollowedArtist,
                                                onToggleFollow = { follow ->
                                                    libraryViewModel.toggleFollowArtist(screen.singermid, follow)
                                                },
                                                listenedSongmids = listenedSongmids,
                                                onBack = {
                                                    navBackStack = navBackStack.dropLast(1)
                                                    currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                                },
                                                onSongClick = { song ->
                                                    musicPlayerViewModel.playSong(
                                                        song.title,
                                                        song.artist,
                                                        song.albumUrl,
                                                        song.id,
                                                        song.mediaMid,
                                                        song.artistId,
                                                        song.albumName,
                                                    )
                                                },
                                                onPlayAll = { songs, index -> musicPlayerViewModel.playSongs(songs, index) },
                                                onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                                onOpenAlbum = { album ->
                                                    navigateTo(Screen.AlbumDetail(album.id, album.name, album.coverUrl))
                                                },
                                                onOpenArtist = { artist ->
                                                    navigateTo(Screen.ArtistDetail(artist.id, artist.name, artist.coverUrl))
                                                },
                                                onOpenMv = { mv ->
                                                    if (playbackState.isPlaying) {
                                                        wasPlayingBeforeMv = true
                                                        pausedTitleBeforeMv = playbackState.currentTitle
                                                        musicPlayerViewModel.playOrPause()
                                                    }
                                                    activeSongMv = mv
                                                },
                                                bottomPadding = pageBottomPadding,
                                            )
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }

                    // ── 2a. 平板 / 折叠屏 / 手机横屏顶部液态导航栏（同步避让挖孔与三键导航栏，防止与右上角操作簇碰撞）──
                    if (useTabletLayout) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(horizontalSafeInsets)
                            .zIndex(0.6f),
                    ) {
                        val tabPreferredWidth = minOf(
                            560.dp,
                            GlasmioTabBarDefaults.preferredWidth(navigationTabs, showsSidebar = true),
                        )
                        val rightClusterClearance = 176.dp
                        val canCenterTabBar = (maxWidth - tabPreferredWidth) / 2f >= rightClusterClearance
                        // TabBar 居中（用户要求）。标题避让改由 IanPinnedListPage 的
                        // 顶部内边距解决 —— 见 IanPinnedPage 的 topTabsTitleClearance。
                        Box(
                            modifier = Modifier
                                .align(if (canCenterTabBar) Alignment.TopCenter else Alignment.TopStart)
                                .statusBarsPadding()
                                .then(
                                    if (canCenterTabBar) {
                                        Modifier.padding(top = 6.dp)
                                    } else {
                                        Modifier.padding(start = 16.dp, top = 6.dp, end = rightClusterClearance)
                                    },
                                )
                                .graphicsLayer {
                                    val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                    // 侧边栏处于 SplitView 无顶栏页时直接强制透明，彻底杜绝切页首帧幽灵顶栏闪现
                                    val hiddenBehindOpenSidebar = adaptiveNavigation.sidebarExpanded && !showsTopTabs
                                    alpha = if (hiddenBehindOpenSidebar) 0f else (1f - p * 2.4f).coerceIn(0f, 1f)
                                    translationY = (-14).dp.toPx() * p
                                },
                        ) {
                            // Host 必须常驻（active=true），不能包在 AnimatedVisibility 里面：
                            // 进入「离线下载」等无顶栏页面时如果 tabHosts 归零，侧边栏的
                            // TabBar↔Sidebar 液态形变会被强制 snap，看起来就是顶栏突然缩进侧边栏。
                            // 侧边栏已展开时顶部 TabBar 本就隐没于侧边栏内，显隐切页不播淡出/淡入，防止幽灵顶栏闪现。
                            GlasmioAdaptiveTabBarHost(active = true) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = showsTopTabs,
                                    enter = if (adaptiveNavigation.sidebarExpanded) {
                                        EnterTransition.None
                                    } else {
                                        fadeIn(tween(180)) + scaleIn(
                                            initialScale = 0.94f,
                                            animationSpec = SpringPresets.liquidDroplet(),
                                        )
                                    },
                                    exit = if (adaptiveNavigation.sidebarExpanded) {
                                        ExitTransition.None
                                    } else {
                                        fadeOut(tween(140)) + scaleOut(
                                            targetScale = 0.94f,
                                            animationSpec = tween(140, easing = FastOutLinearInEasing),
                                        )
                                    },
                                ) {
                                    GlasmioTabBar(
                                        items = navigationTabs,
                                        selectedKey = topTabSelectedKey,
                                        onSelected = { selectMainTab(it) },
                                        onReselect = { key ->
                                            if (key is Screen.Search) {
                                                searchRefocusNonce++
                                            } else if (key == Screen.Library) {
                                                librarySection = null
                                                selectMainTab(key)
                                            } else {
                                                selectMainTab(key)
                                            }
                                        },
                                        onSearchClick = { navigateTo(Screen.Search) },
                                        searchKey = Screen.Search,
                                        searchLabel = stringResource(R.string.nav_search),
                                        onSidebarToggle = { adaptiveNavigation.toggleSidebar() },
                                        sidebarToggleLabel = stringResource(R.string.sidebar_show),
                                        backdrop = bottomControlsBackdrop,
                                        onSearchBoundsChanged = { bounds ->
                                            adaptiveNavigation.tabBarBounds.value = bounds
                                        },
                                        modifier = if (canCenterTabBar) {
                                            Modifier.width(tabPreferredWidth)
                                        } else {
                                            Modifier.widthIn(max = tabPreferredWidth)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }

            // 平板浮层侧边栏返回优先级高于底层各页面，且低于其后的全屏播放页
            BackHandler(enabled = !updateDialogShowing && overlaySidebarOpen) {
                adaptiveNavigation.sidebarExpanded = false
            }

            // ── 4. 全屏播放器真·液态玻璃壳体连续形变层（Glasmio GPU Morph + 实录 Mini 淡出 + 容器锚定 Shared Hero 封面）──
            fun hostRect(): Rect = Rect(
                left = 0f,
                top = 0f,
                right = rootHostSize.width.toFloat().coerceAtLeast(1f),
                bottom = rootHostSize.height.toFloat().coerceAtLeast(1f),
            )

            fun sourceContainerInHost(): Rect {
                val host = hostRect()
                val raw = miniPlayerBoundsInRoot?.translate(-rootHostOrigin)
                if (raw != null && raw.isUsableBounds()) return raw
                val fallbackH = with(density) { activeMiniPlayerHeight.toPx() }
                val fallbackPad = with(density) { IanBottomBarHorizontalPadding.toPx() }
                val fallbackTop = (host.height - fallbackH - with(density) { 96.dp.toPx() }).coerceAtLeast(0f)
                return Rect(
                    left = fallbackPad.coerceIn(0f, host.width),
                    top = fallbackTop.coerceIn(0f, host.height),
                    right = (host.width - fallbackPad).coerceAtLeast(fallbackPad + 1f),
                    bottom = (fallbackTop + fallbackH).coerceAtMost(host.height),
                )
            }

            fun currentContainerInHost(p: Float): Rect =
                playerContainerRect(sourceContainerInHost(), hostRect(), p)

            fun currentCornerRadius(p: Float): Float =
                playerContainerCornerRadius(sourceContainerInHost().height / 2f, screenCornerRadius, p)

            // 预热并在展开/收起期间实时折射下层页面内容的真实液态玻璃变形壳体（无黑/灰实心块）
            if (hasMiniPlayer || showMorphPlayerLayer) {
                PlayerTransitionGlassShell(
                    backdrop = bottomControlsBackdrop,
                    active = isPlayerTransitioning,
                    progressProvider = { playerExpandAnim.value },
                    containerBoundsProvider = { currentContainerInHost(playerExpandAnim.value) },
                    cornerRadiusProvider = { currentCornerRadius(playerExpandAnim.value) },
                    modifier = Modifier.zIndex(2.0f),
                )
            }

            if (showMorphPlayerLayer) {
                // 底层景深暗幕（随展开进度平滑浮现，收起时自然散去）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(1.9f)
                        .graphicsLayer {
                            val p = playerExpandAnim.value.coerceIn(0f, 1f)
                            alpha = playerEaseOutCubic(p) * 0.28f
                        }
                        .background(Color.Black),
                )

                // A. 全屏播放器主体：恒定全屏尺寸与坐标（零逐帧重排、帧 0 精准回传目标封面坐标），
                //    通过连续圆角裁剪与分段立方背景/前景淡入，与底层液态玻璃壳体无缝融为一体。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.05f)
                        .clipPlayerMorphContainer(
                            activeProvider = { isPlayerTransitioning },
                            boundsProvider = { currentContainerInHost(playerExpandAnim.value) },
                            cornerRadiusProvider = { currentCornerRadius(playerExpandAnim.value) },
                        )
                        .layerBackdrop(playerContentBackdrop, reuseContent = true)
                        .trackBackdropPosition(playerContentBackdrop, liveBackdropFrame),
                ) {
                    FullScreenPlayer(
                        viewModel = musicPlayerViewModel,
                        onCollapse = { isFullScreenPlayerOpen = false },
                        isOpen = isFullScreenPlayerOpen,
                        onShowQueue = { showQueueBottomSheet = true },
                        onOptionsClick = { showOptionsBottomSheet = true },
                        onCommentsClick = { showCommentSheet = true },
                        onSleepTimerClick = { showSleepTimerDialog = true },
                        onOpenLyricPoster = { lines -> lyricPosterLines = lines },
                        onArtistClick = { openCurrentPlayerArtist() },
                        initialTabletPanel = pendingTabletPlayerPanel,
                        tabletPanelRequestKey = tabletPlayerPanelNonce,
                        currentUserNickname = userProfile?.nickname.orEmpty(),
                        currentUserAvatarUrl = userProfile?.avatarUrl.orEmpty(),
                        onLoginClick = {
                            isFullScreenPlayerOpen = false
                            navigateTo(Screen.Account)
                        },
                        backgroundAlphaProvider = {
                            if (isPlayerTransitioning) playerBackgroundAlpha(playerExpandAnim.value) else 1f
                        },
                        foregroundAlphaProvider = {
                            if (isPlayerTransitioning) playerContentAlpha(playerExpandAnim.value) else 1f
                        },
                        onArtworkBoundsChanged = { bounds ->
                            if (bounds.isUsableBounds()) {
                                fullArtworkBoundsInHost = bounds
                            }
                        },
                        onImmersiveCoverModeChanged = { immersive ->
                            if (!isPlayerTransitioning || isFullScreenPlayerOpen) {
                                isPlayerImmersiveCover = immersive
                            }
                        },
                        artworkHiddenProvider = {
                            miniArtworkBoundsInRoot != null &&
                                playbackState.currentAlbumUrl.isNotBlank() &&
                                isPlayerTransitioning
                        },
                        onVerticalDragProgress = { draggedDownPx ->
                            isDraggingPlayer = true
                            val travel = (rootHostSize.height.toFloat() * 0.62f).coerceAtLeast(320f)
                            val nextP = (1f - draggedDownPx / travel).coerceIn(0.04f, 1f)
                            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                if (isDraggingPlayer) {
                                    playerExpandAnim.snapTo(nextP)
                                }
                            }
                        },
                        onVerticalDragEnd = { totalDragDownPx, velocityY ->
                            val travel = (rootHostSize.height.toFloat() * 0.62f).coerceAtLeast(320f)
                            val thresholdPx = minOf(
                                with(density) { 128.dp.toPx() },
                                rootHostSize.height.toFloat() * 0.24f,
                            ).coerceAtLeast(with(density) { 64.dp.toPx() })
                            val shouldCollapse = totalDragDownPx >= thresholdPx || velocityY >= 850f
                            val flingVelocity = (-velocityY / travel).coerceIn(-6f, 6f)
                            pendingFlingVelocity = flingVelocity
                            isDraggingPlayer = false
                            if (shouldCollapse) {
                                isFullScreenPlayerOpen = false
                            }
                        },
                    )
                }

                // B. Mini 播放器真实内容层平滑淡出（实录 GraphicsLayer，随形变容器精准平移，杜绝重影与假行拼接）
                if (isPlayerTransitioning) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(2.1f),
                    ) {
                        val p = playerExpandAnim.value.coerceIn(0f, 1f)
                        val miniAlpha = playerMiniContentAlpha(p)
                        if (miniAlpha <= 0.001f || miniContentLayer.size.width <= 0) return@Canvas
                        val srcContainer = sourceContainerInHost()
                        val bounds = currentContainerInHost(p)
                        val srcContent = miniContentBoundsInRoot?.translate(-rootHostOrigin)
                            ?.takeIf { it.isUsableBounds() }
                            ?: srcContainer
                        val origin = playerMiniContentOrigin(srcContent, srcContainer, bounds)
                        clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom) {
                            miniContentLayer.alpha = miniAlpha
                            withTransform({
                                translate(origin.x, origin.y)
                            }) {
                                drawLayer(miniContentLayer)
                            }
                        }
                    }
                }

                // C. 容器锚定 Shared Hero Artwork 直飞层：
                //    - 沉浸封面模式：顶屏全宽(0dp圆角+柔化底边) ↔ Mini 封面(8dp圆角) 等比 Crop 连续直飞，绝不蹦出正常模式方框；
                //    - 经典方框/歌词小图模式：固定目标尺寸 GPU 缩放 + 反比连续圆角直飞。
                val heroArtBoundsRoot = miniArtworkBoundsInRoot
                if (isPlayerTransitioning && heroArtBoundsRoot != null && playbackState.currentAlbumUrl.isNotBlank()) {
                    val host = hostRect()
                    val useImmersiveHero = !useTabletLayout && !isCompactLandscape &&
                        (isPlayerImmersiveCover || (isFullScreenPlayerOpen && fullBleedStaticCover))
                    val miniArtCornerDp = if (useTabletLayout) 7.dp else IanMiniPlayerArtworkCornerRadius
                    if (useImmersiveHero) {
                        val immersiveDst = Rect(0f, 0f, host.width, host.height * 0.66f)
                        val hdHeroUrl = remember(playbackState.currentAlbumUrl) {
                            com.ianmusica.android.network.QqCoverUrlUtils.upgradeCoverUrl(playbackState.currentAlbumUrl, 800)
                        }
                        Box(
                            modifier = Modifier
                                .zIndex(2.2f)
                                .layout { measurable, _ ->
                                    val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                    val srcContainer = sourceContainerInHost()
                                    val srcArt = heroArtBoundsRoot.translate(-rootHostOrigin)
                                    val rect = playerContainerAnchoredArtworkRect(
                                        sourceArtwork = srcArt,
                                        targetArtwork = immersiveDst,
                                        sourceContainer = srcContainer,
                                        targetContainer = hostRect(),
                                        progress = p,
                                    )
                                    val w = rect.width.roundToInt().coerceAtLeast(1)
                                    val h = rect.height.roundToInt().coerceAtLeast(1)
                                    val placeable = measurable.measure(Constraints.fixed(w, h))
                                    layout(w, h) {
                                        placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                                    }
                                }
                                .graphicsLayer {
                                    val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                    val screenCornerPx = lerp(miniArtCornerDp.toPx(), 0f, p)
                                    clip = true
                                    shape = ContinuousRoundedRectangle(screenCornerPx.toDp())
                                    compositingStrategy = CompositingStrategy.Offscreen
                                }
                                .drawWithContent {
                                    drawContent()
                                    val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                    val feather = ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
                                    if (feather > 0.01f) {
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.0f to Color.Black,
                                                0.62f to Color.Black,
                                                0.86f to Color.Black.copy(alpha = lerp(1f, 0.44f, feather)),
                                                1.0f to Color.Black.copy(alpha = lerp(1f, 0f, feather)),
                                                endY = size.height,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    }
                                },
                        ) {
                            AsyncImage(
                                model = hdHeroUrl.ifBlank { playbackState.currentAlbumUrl },
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else {
                        val fallbackSizePx = when {
                            isCompactLandscape -> with(density) { 116.dp.toPx() }
                            useTabletLayout -> (host.width * 0.34f).coerceIn(
                                with(density) { 180.dp.toPx() },
                                with(density) { 300.dp.toPx() },
                            )
                            else -> (host.width * 0.76f).coerceAtMost(with(density) { 310.dp.toPx() })
                        }
                        val fallbackLeft = when {
                            isCompactLandscape -> with(density) { 36.dp.toPx() }
                            useTabletLayout -> ((host.width * 0.42f - fallbackSizePx) / 2f)
                                .coerceAtLeast(with(density) { 28.dp.toPx() })
                            else -> (host.width - fallbackSizePx) / 2f
                        }
                        val fallbackTop = if (isCompactLandscape) {
                            (host.height * 0.16f).coerceAtLeast(with(density) { 36.dp.toPx() })
                        } else {
                            (host.height * 0.14f).coerceAtLeast(with(density) { 88.dp.toPx() })
                        }
                        val fallbackDst = Rect(
                            left = fallbackLeft,
                            top = fallbackTop,
                            right = fallbackLeft + fallbackSizePx,
                            bottom = fallbackTop + fallbackSizePx,
                        )
                        val dstForLayout = fullArtworkBoundsInHost?.takeIf { it.isUsableBounds() } ?: fallbackDst
                        val heroBaseWidthDp = with(density) { dstForLayout.width.toDp() }
                        val heroBaseHeightDp = with(density) { dstForLayout.height.toDp() }

                        Box(
                            modifier = Modifier
                                .zIndex(2.2f)
                                .size(heroBaseWidthDp, heroBaseHeightDp)
                                .graphicsLayer {
                                    val p = playerExpandAnim.value.coerceIn(0f, 1f)
                                    val srcContainer = sourceContainerInHost()
                                    val srcArt = heroArtBoundsRoot.translate(-rootHostOrigin)
                                    val dstArt = fullArtworkBoundsInHost?.takeIf { it.isUsableBounds() } ?: fallbackDst
                                    val rect = playerContainerAnchoredArtworkRect(
                                        sourceArtwork = srcArt,
                                        targetArtwork = dstArt,
                                        sourceContainer = srcContainer,
                                        targetContainer = hostRect(),
                                        progress = p,
                                    )
                                    val baseW = size.width.coerceAtLeast(1f)
                                    val baseH = size.height.coerceAtLeast(1f)
                                    val sx = (rect.width / baseW).coerceAtLeast(0.01f)
                                    val sy = (rect.height / baseH).coerceAtLeast(0.01f)
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    translationX = rect.left
                                    translationY = rect.top
                                    scaleX = sx
                                    scaleY = sy
                                    val targetCornerPx = if (dstArt.width < 120.dp.toPx()) 9.dp.toPx() else 14.dp.toPx()
                                    val screenCornerPx = lerp(miniArtCornerDp.toPx(), targetCornerPx, p)
                                    clip = true
                                    shape = ContinuousRoundedRectangle((screenCornerPx / sx).toDp())
                                    shadowElevation = lerp(0f, 18.dp.toPx(), p)
                                },
                        ) {
                            AsyncImage(
                                model = playbackState.currentAlbumUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            // ── 5. 模态弹层与对话框（打开全屏播放页时折射播放页，否则折射当前主页面）──
            CompositionLocalProvider(LocalBlurBackdrop provides modalSheetBackdrop) {
                if (showQueueBottomSheet) {
                    QueueBottomSheet(
                        queue = playbackState.playlist,
                        currentIndex = playbackState.currentIndex,
                        onDismiss = { showQueueBottomSheet = false },
                        onPlayNext = { index -> musicPlayerViewModel.playFromPlaylist(index) },
                        onRemove = { index -> musicPlayerViewModel.removeFromPlaylist(index) },
                        onMove = { from, to -> musicPlayerViewModel.moveInPlaylist(from, to) },
                        onClear = { musicPlayerViewModel.clearQueue() },
                        radioMode = radioMode,
                        isRadioLoading = playbackState.isRadioPrefetching,
                        onToggleRadioMode = { musicPlayerViewModel.toggleRadioMode() },
                    )
                }

                if (showOptionsBottomSheet) {
                    PlayerOptionsBottomSheet(
                        uiState = playbackState,
                        viewModel = musicPlayerViewModel,
                        onDismiss = { showOptionsBottomSheet = false },
                        onAddToPlaylist = {
                            showAddToPlaylistDialog = Song(
                                id = playbackState.currentSongmid,
                                title = playbackState.currentTitle,
                                artist = playbackState.currentArtist,
                                albumUrl = playbackState.currentAlbumUrl,
                                mediaMid = "",
                            )
                        },
                        onSleepTimerClick = { showSleepTimerDialog = true },
                        onQualityChange = { quality ->
                            musicPlayerViewModel.reloadCurrentTrack(
                                maxQualityOverride = quality,
                                bypassCache = true,
                            )
                        },
                        onCommentsClick = { showCommentSheet = true },
                        onAlbumClick = if (playbackState.currentTitle.isNotBlank()) {
                            { openCurrentPlayerAlbum() }
                        } else null,
                        onSongInfoClick = { showSongInfoSheet = true },
                        onRelationsClick = { showRelationsSheet = true },
                        onSheetMusicClick = run {
                            val sheetMid = playbackState.effectiveOnlineSongmid.ifBlank { playbackState.currentSongmid }
                            if (sheetMid.isNotBlank() && !com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(sheetMid)) {
                                {
                                    isFullScreenPlayerOpen = false
                                    navigateTo(Screen.SheetMusic(sheetMid, playbackState.currentTitle))
                                }
                            } else null
                        },
                        onAiDictClick = { showAiDictSheet = true },
                        onDislikeClick = run {
                            val dislikeMid = playbackState.effectiveOnlineSongmid.ifBlank { playbackState.currentSongmid }
                            if (libraryViewModel.isDislikeFeatureReady && userProfile != null &&
                                dislikeMid.isNotBlank() && !com.ianmusica.android.domain.LocalTrackIds.isLocalTrackId(dislikeMid)
                            ) {
                                {
                                    libraryViewModel.dislikeSong(dislikeMid)
                                    musicPlayerViewModel.skipToNext()
                                }
                            } else null
                        },
                        radioMode = radioMode,
                        onToggleRadioMode = { musicPlayerViewModel.toggleRadioMode() },
                        onDownloadClick = {
                            musicPlayerViewModel.buildCurrentTrackSong()?.let { track ->
                                triggerSongDownload(listOf(track))
                            }
                        },
                    )
                }

                if (showSongInfoSheet || showRelationsSheet) {
                val songInsight by musicPlayerViewModel.songInsight.collectAsStateWithLifecycle()
                val dynamicCoverStatus by musicPlayerViewModel.dynamicCoverDiagnosticFlow.collectAsStateWithLifecycle()

                // 打开「歌曲信息 / 相似与相关」时才请求扩展资料，避免每次播放都多两个网络往返
                LaunchedEffect(showSongInfoSheet, showRelationsSheet, playbackState.currentSongmid) {
                    if (showSongInfoSheet || showRelationsSheet) {
                        musicPlayerViewModel.loadSongInsight(playbackState.currentSongmid)
                    }
                }

                if (showSongInfoSheet && playbackState.currentTitle.isNotEmpty()) {
                    SongInfoBottomSheet(
                        uiState = playbackState,
                        isDownloaded = musicPlayerViewModel.isCurrentTrackDownloaded(),
                        onDismiss = { showSongInfoSheet = false },
                        onArtistClick = { openCurrentPlayerArtist() },
                        onAlbumClick = { openCurrentPlayerAlbum() },
                        dynamicCoverStatus = dynamicCoverStatus,
                        insight = songInsight,
                        onMvClick = { mv ->
                            if (playbackState.isPlaying) {
                                wasPlayingBeforeMv = true
                                pausedTitleBeforeMv = playbackState.currentTitle
                                musicPlayerViewModel.playOrPause()
                            }
                            activeSongMv = mv
                        },
                    )
                }

                if (showRelationsSheet) {
                    SongRelationsBottomSheet(
                        insight = songInsight,
                        isLoading = songInsight == null,
                        onDismiss = { showRelationsSheet = false },
                        onSongClick = { song ->
                            musicPlayerViewModel.playSong(
                                song.title,
                                song.artist,
                                song.albumUrl,
                                song.id,
                                song.mediaMid ?: song.id,
                                song.artistId,
                                song.albumName,
                            )
                        },
                        onPlaylistClick = { playlist ->
                            navigateTo(Screen.OnlinePlaylist(playlist.id, playlist.title, playlist.coverUrl))
                        },
                        onMvClick = { mv ->
                            if (playbackState.isPlaying) {
                                wasPlayingBeforeMv = true
                                pausedTitleBeforeMv = playbackState.currentTitle
                                musicPlayerViewModel.playOrPause()
                            }
                            activeSongMv = mv
                        },
                    )
                }

                }

                activeSongMv?.let { tappedMv ->
                    val songMvViewModel: com.ianmusica.android.ui.mv.MvViewModel =
                        hiltViewModel(key = "song_insight_mv")
                    val songMvPlayerState by songMvViewModel.playerState.collectAsStateWithLifecycle()
                    LaunchedEffect(tappedMv.vid) {
                        songMvViewModel.openMv(tappedMv)
                    }
                    songMvPlayerState?.let { active ->
                        com.ianmusica.android.ui.mv.MvPlayerDialog(
                            state = active,
                            onSelectQuality = { songMvViewModel.selectQuality(it) },
                            onRetry = { songMvViewModel.openMv(active.mv) },
                            onDismiss = {
                                songMvViewModel.closeMv()
                                activeSongMv = null
                                offerResumeAfterMv()
                            },
                        )
                    }
                }
                if (showAiDictSheet) {
                    com.ianmusica.android.ui.components.AiLyricDictBottomSheet(
                        songTitle = playbackState.currentTitle,
                        entries = playbackState.aiDictEntries,
                        onSeekTo = { posMs -> musicPlayerViewModel.seekTo(posMs) },
                        onDismiss = { showAiDictSheet = false },
                    )
                }

                if (showSingerPlazaSheet) {
                    val plazaVm: AlbumArtistViewModel = hiltViewModel(key = "browse_singer_plaza")
                    com.ianmusica.android.ui.browse.SingerPlazaSheet(
                        viewModel = plazaVm,
                        onSelectArtist = { artist ->
                            navigateTo(Screen.ArtistDetail(artist.id, artist.name, artist.coverUrl))
                        },
                        onDismiss = { showSingerPlazaSheet = false },
                    )
                }

                if (showAllToplistsSheet) {
                    val toplistGroups = (homeUiState as? HomeUiState.Success)?.toplistGroups.orEmpty()
                    com.ianmusica.android.ui.browse.AllToplistsSheet(
                        groups = toplistGroups,
                        isLoading = homeUiState is HomeUiState.Loading,
                        onSelectToplist = { tl ->
                            navigateTo(Screen.ToplistDetail(tl.id, tl.title, tl.coverUrl))
                        },
                        onDismiss = { showAllToplistsSheet = false },
                    )
                }

                if (showNewReleasesSheet) {
                    com.ianmusica.android.ui.browse.NewReleasesSheet(
                        viewModel = homeViewModel,
                        onSelectAlbum = { album ->
                            navigateTo(Screen.AlbumDetail(album.id, album.name, album.coverUrl))
                        },
                        onPlaySongs = { songs, idx ->
                            musicPlayerViewModel.playSongs(songs, idx)
                        },
                        onDismiss = { showNewReleasesSheet = false },
                    )
                }

                detailCommentTarget?.let { (bizId, targetTitle, bizType) ->
                    val detailCommentVm: CommentViewModel =
                        hiltViewModel(key = "detail_comment_${bizType.name}_$bizId")
                    CommentSheet(
                        songmid = bizId,
                        songTitle = targetTitle,
                        bizType = bizType,
                        viewModel = detailCommentVm,
                        onDismiss = { detailCommentTarget = null },
                        onLoginClick = {
                            detailCommentTarget = null
                            navigateTo(Screen.Account)
                        },
                        currentUserNickname = userProfile?.nickname.orEmpty(),
                        currentUserAvatarUrl = userProfile?.avatarUrl.orEmpty(),
                    )
                }

                artistPickerState?.let { (pickedTitle, pickedArtists) ->
                    com.ianmusica.android.ui.components.ArtistPickerBottomSheet(
                        artists = pickedArtists,
                        songTitle = pickedTitle,
                        onSelectArtist = { artist ->
                            artistPickerState = null
                            isFullScreenPlayerOpen = false
                            navigateTo(
                                Screen.ArtistDetail(
                                    artist.id,
                                    artist.name,
                                    com.ianmusica.android.network.QqCoverUrlUtils.artistArtUrl(artist.id, 500),
                                ),
                            )
                        },
                        onDismiss = { artistPickerState = null },
                    )
                }

                val commentSongMid = playbackState.effectiveOnlineSongmid.ifBlank { playbackState.currentSongmid }
                if (showCommentSheet && commentSongMid.isNotEmpty()) {
                    val commentViewModel: CommentViewModel = hiltViewModel()
                    CommentSheet(
                        songmid = commentSongMid,
                        songTitle = playbackState.currentTitle,
                        viewModel = commentViewModel,
                        onDismiss = { showCommentSheet = false },
                        onLoginClick = {
                            showCommentSheet = false
                            isFullScreenPlayerOpen = false
                            navigateTo(Screen.Account)
                        },
                        onSeekToMoment = { posMs -> musicPlayerViewModel.seekTo(posMs) },
                        currentUserNickname = userProfile?.nickname.orEmpty(),
                        currentUserAvatarUrl = userProfile?.avatarUrl.orEmpty(),
                    )
                }

                if (showSleepTimerDialog) {
                    val sleepTimerActive by musicPlayerViewModel.sleepTimerActiveFlow
                        .collectAsStateWithLifecycle()
                    val sleepTimerRemainingMs by musicPlayerViewModel.sleepTimerRemainingMsFlow
                        .collectAsStateWithLifecycle()
                    val sleepTimerFadeOut by musicPlayerViewModel.sleepTimerFadeOutFlow
                        .collectAsStateWithLifecycle(initialValue = true)
                    SleepTimerDialog(
                        onDismiss = { showSleepTimerDialog = false },
                        onTimerSet = { minutes -> musicPlayerViewModel.setSleepTimer(minutes) },
                        playUntilEndActive = playUntilEndActive,
                        onPlayUntilEndChange = { enabled -> musicPlayerViewModel.setPlayUntilEnd(enabled) },
                        fadeOutEnabled = sleepTimerFadeOut,
                        onFadeOutChange = { enabled -> musicPlayerViewModel.setSleepTimerFadeOut(enabled) },
                        timerActive = sleepTimerActive,
                        remainingMs = sleepTimerRemainingMs,
                        backdrop = modalSheetBackdrop,
                    )
                }

                lyricPosterLines?.takeIf { it.isNotEmpty() }?.let { posterLines ->
                    val albumPalette by musicPlayerViewModel.albumPaletteFlow.collectAsStateWithLifecycle()
                    val posterLyricSettings by musicPlayerViewModel.lyricSettingsFlow.collectAsStateWithLifecycle(
                        initialValue = com.ianmusica.android.domain.LyricSettings(),
                    )
                    LyricPosterSheet(
                        lines = posterLines,
                        songTitle = playbackState.currentTitle,
                        songArtist = playbackState.currentArtist,
                        coverUrl = playbackState.currentAlbumUrl,
                        albumPalette = albumPalette,
                        lyricFontPreset = posterLyricSettings.fontPreset,
                        customFontPath = posterLyricSettings.customFontPath,
                        onDismiss = { lyricPosterLines = null },
                    )
                }

                showAddToPlaylistDialog?.let { song ->
                    val item = PlaylistItem(song.id, song.title, song.artist, song.albumUrl, streamUrl = "")
                    AddToPlaylistDialog(
                        playlists = customPlaylists,
                        cloudPlaylists = cloudCreatedPlaylists,
                        isLoggedIn = userProfile != null,
                        onDismiss = { showAddToPlaylistDialog = null },
                        onPlaylistSelected = { playlistId ->
                            libraryViewModel.addSongToPlaylist(playlistId, item)
                            showAddToPlaylistDialog = null
                        },
                        onCloudPlaylistSelected = { cloudPlaylist ->
                            libraryViewModel.addSongToCloudPlaylist(cloudPlaylist, item)
                            showAddToPlaylistDialog = null
                        },
                        onCreatePlaylist = { name ->
                            libraryViewModel.createPlaylistWithSong(name, item)
                            showAddToPlaylistDialog = null
                        },
                    )
                }

                pendingDownloadSongs?.let { songsToDownload ->
                    val singleKnownQualities = remember(songsToDownload) {
                        if (songsToDownload.size == 1) {
                            musicPlayerViewModel.availableQualitiesFor(songsToDownload.first().id)?.toSet()
                        } else null
                    }
                    com.ianmusica.android.ui.components.DownloadQualitySheet(
                        songs = songsToDownload,
                        deviceOutputChannels = musicPlayerViewModel.currentOutputChannels(),
                        knownAvailableQualities = singleKnownQualities,
                        onDismiss = { pendingDownloadSongs = null },
                        onSelectQuality = { quality, rememberAsDefault ->
                            if (rememberAsDefault) {
                                musicPlayerViewModel.saveDownloadQuality(quality.prefKey)
                            }
                            songsToDownload.forEach { song ->
                                musicPlayerViewModel.downloadSong(song, preferredQuality = quality)
                            }
                            if (songsToDownload.size > 1) {
                                AppToastManager.show(batchDownloadStartedText)
                            }
                        },
                    )
                }
            }

            // ── 圣诞限定全屏氛围特效：本地 12/24–12/25 自动飘雪、光斑与圣诞老人雪橇；到期自动消失，不拦截触摸 ──
            ChristmasSurpriseOverlay(
                modifier = Modifier.zIndex(0.7f),
            )

            AppToastHost(
                backdrop = modalSheetBackdrop,
                topOffset = when {
                    isSearchRoute && useTabletLayout && !adaptiveNavigation.sidebarExpanded ->
                        if (isCompactLandscape) 106.dp else 124.dp
                    isCompactLandscape -> 54.dp
                    else -> 68.dp
                },
                modifier = Modifier
                    .zIndex(5f)
                    .then(
                        if (useTabletLayout && !isFullScreenPlayerOpen) {
                            Modifier.windowInsetsPadding(LocalGlasmioSidebarInsets.current)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
