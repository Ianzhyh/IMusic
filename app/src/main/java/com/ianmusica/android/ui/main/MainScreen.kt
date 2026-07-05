package com.ianmusica.android.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.util.lerp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ianmusica.android.domain.PlaylistItem
import kotlinx.coroutines.launch
import com.ianmusica.android.domain.*
import com.ianmusica.android.navigation.Screen
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.theme.Spacing
import com.ianmusica.android.ui.browse.BrowsePage
import com.ianmusica.android.ui.components.AddToPlaylistDialog
import com.ianmusica.android.ui.components.BottomNavItems
import com.ianmusica.android.ui.components.FloatingOrb
import com.ianmusica.android.ui.components.LiquidBottomTab
import com.ianmusica.android.ui.components.LiquidBottomTabs
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.ianmusica.android.ui.components.PlayerOptionsBottomSheet
import com.ianmusica.android.ui.components.QueueBottomSheet
import com.ianmusica.android.ui.library.LibraryPage
import com.ianmusica.android.ui.library.LibraryViewModel
import com.ianmusica.android.ui.library.PlaylistDetailPage
import com.ianmusica.android.ui.listen.HomeUiState
import com.ianmusica.android.ui.listen.HomeViewModel
import com.ianmusica.android.ui.listen.ListenNowPage
import com.ianmusica.android.ui.listen.OnlinePlaylistDetailPage
import com.ianmusica.android.ui.search.SearchPage
import com.ianmusica.android.ui.search.SearchViewModel
import com.ianmusica.android.ui.settings.SettingsPage
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@Composable
fun BoxScope.FloatingBottomBarArea(
    isFullScreenPlayerOpen: Boolean,
    currentRoute: Screen,
    playbackState: PlaybackUiState,
    musicPlayerViewModel: MusicPlayerViewModel,
    isFloating: Boolean,
    floatingProgress: Float,
    onResetFloating: () -> Unit,
    onNavChange: (List<Screen>, Screen) -> Unit,
    onExpandPlayer: () -> Unit,
    backdrop: LayerBackdrop
) {
    AnimatedVisibility(
        visible = !isFullScreenPlayerOpen && currentRoute.showsMiniPlayer,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = Modifier.align(Alignment.BottomCenter)
    ) {
        val hasMiniPlayer = !isFullScreenPlayerOpen && playbackState.currentTitle.isNotBlank()
        val showBottomNav = currentRoute.showsBottomNav
        val bottomNavProgress by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (showBottomNav) 1f else 0f,
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 400f),
            label = "bottomNavProgress"
        )

        val onTabSelected: (Screen) -> Unit = { screen ->
            onNavChange(emptyList(), screen)
        }
        val currentItem = BottomNavItems.find { it.route == currentRoute } ?: BottomNavItems.first()

        androidx.compose.ui.layout.Layout(
            content = {
                Box(modifier = Modifier.layoutId("tabs").graphicsLayer {
                    alpha = (1f - floatingProgress) * bottomNavProgress
                }) {
                    LiquidBottomTabs(
                        selectedTabIndex = { BottomNavItems.indexOfFirst { it.route == currentRoute } },
                        onTabSelected = { index -> onTabSelected(BottomNavItems[index].route) },
                        backdrop = backdrop,
                        tabsCount = BottomNavItems.size,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        BottomNavItems.forEach { item ->
                            LiquidBottomTab(onClick = { onTabSelected(item.route) }) {
                                Icon(imageVector = item.selectedIcon, contentDescription = item.title, tint = MaterialTheme.colorScheme.onSurface)
                                Text(text = item.title, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                Box(modifier = Modifier.layoutId("orb").graphicsLayer {
                    alpha = floatingProgress * bottomNavProgress
                    scaleX = 0.8f + 0.2f * floatingProgress
                    scaleY = 0.8f + 0.2f * floatingProgress
                }) {
                    FloatingOrb(
                        icon = currentItem.selectedIcon,
                        onClick = onResetFloating,
                        backdrop = backdrop
                    )
                }
                if (hasMiniPlayer) {
                    Box(modifier = Modifier.layoutId("miniPlayer")) {
                        MiniPlayerBar(
                            viewModel = musicPlayerViewModel,
                            onExpand = onExpandPlayer,
                            backdrop = backdrop,
                            modifier = Modifier
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp)
                .padding(bottom = 8.dp)
        ) { measurables, constraints ->
            val tabsMeasurable = measurables.find { it.layoutId == "tabs" }
            val orbMeasurable = measurables.find { it.layoutId == "orb" }
            val playerMeasurable = measurables.find { it.layoutId == "miniPlayer" }

            val tabsHeightPx = 72.dp.roundToPx()
            val orbSizePx = 64.dp.roundToPx()
            val spacingPx = 8.dp.roundToPx()
            val playerPaddingPx = 8.dp.roundToPx() // Spacer between player and tabs in expanded mode

            val expandedTabsWidth = constraints.maxWidth
            val floatingTabsWidth = orbSizePx
            val currentTabsWidth = lerp(expandedTabsWidth.toFloat(), floatingTabsWidth.toFloat(), floatingProgress).toInt()

            val tabsPlaceable = tabsMeasurable?.measure(constraints.copy(
                minWidth = currentTabsWidth,
                maxWidth = currentTabsWidth,
                minHeight = tabsHeightPx,
                maxHeight = tabsHeightPx
            ))

            val orbPlaceable = orbMeasurable?.measure(constraints.copy(
                minWidth = orbSizePx,
                maxWidth = orbSizePx,
                minHeight = orbSizePx,
                maxHeight = orbSizePx
            ))

            val expandedPlayerWidth = constraints.maxWidth
            val floatingPlayerWidth = constraints.maxWidth - orbSizePx - spacingPx
            val currentPlayerWidthFull = lerp(expandedPlayerWidth.toFloat(), floatingPlayerWidth.toFloat(), floatingProgress).toInt()
            
            val playerWidthHidden = constraints.maxWidth
            val currentPlayerWidth = lerp(playerWidthHidden.toFloat(), currentPlayerWidthFull.toFloat(), bottomNavProgress).toInt()

            val playerPlaceable = playerMeasurable?.measure(constraints.copy(
                minWidth = currentPlayerWidth,
                maxWidth = currentPlayerWidth
            ))

            val playerHeightPx = playerPlaceable?.height ?: 0

            val expandedLayoutHeightFull = playerHeightPx + tabsHeightPx + playerPaddingPx
            val floatingLayoutHeightFull = maxOf(playerHeightPx, orbSizePx)
            val currentLayoutHeightFull = lerp(expandedLayoutHeightFull.toFloat(), floatingLayoutHeightFull.toFloat(), floatingProgress).toInt()

            val currentLayoutHeightHidden = playerHeightPx
            val currentLayoutHeight = lerp(currentLayoutHeightHidden.toFloat(), currentLayoutHeightFull.toFloat(), bottomNavProgress).toInt()

            layout(constraints.maxWidth, currentLayoutHeight) {
                val slideOutY = ((1f - bottomNavProgress) * 100.dp.toPx()).toInt()

                // Place Tabs
                val tabsY = currentLayoutHeight - tabsHeightPx + slideOutY
                tabsPlaceable?.placeRelative(0, tabsY)

                // Place Orb
                val orbY = currentLayoutHeight - floatingLayoutHeightFull + (floatingLayoutHeightFull - orbSizePx) / 2 + slideOutY
                orbPlaceable?.placeRelative(0, orbY)

                // Place Player
                val playerExpandedYFull = currentLayoutHeight - tabsHeightPx - playerPaddingPx - playerHeightPx
                val playerFloatingYFull = currentLayoutHeight - floatingLayoutHeightFull + (floatingLayoutHeightFull - playerHeightPx) / 2
                val currentPlayerYFull = lerp(playerExpandedYFull.toFloat(), playerFloatingYFull.toFloat(), floatingProgress).toInt()
                
                val playerYHidden = currentLayoutHeight - playerHeightPx
                val currentPlayerY = lerp(playerYHidden.toFloat(), currentPlayerYFull.toFloat(), bottomNavProgress).toInt()
                
                val currentPlayerXFull = lerp(0f, (orbSizePx + spacingPx).toFloat(), floatingProgress).toInt()
                val currentPlayerX = lerp(0f, currentPlayerXFull.toFloat(), bottomNavProgress).toInt()
                
                playerPlaceable?.placeRelative(currentPlayerX, currentPlayerY)
            }
        }
    }
}

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
) {
    var currentRoute by rememberSaveable { mutableStateOf<Screen>(Screen.Listen) }
    var navBackStack by rememberSaveable { mutableStateOf(listOf<Screen>(Screen.Listen)) }
    var isFullScreenPlayerOpen by rememberSaveable { mutableStateOf(false) }
    var showQueueBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showOptionsBottomSheet by rememberSaveable { mutableStateOf(false) }
    var showAddToPlaylistDialog by rememberSaveable { mutableStateOf<Song?>(null) }
    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }

    // 简单状态管理:floating 导航栏
    val isFloating = rememberSaveable { mutableStateOf(false) }
    val settingsViewModel: com.ianmusica.android.ui.settings.SettingsViewModel = hiltViewModel()
    val floatingOrbEnabled by settingsViewModel.floatingOrbEnabled.collectAsStateWithLifecycle(initialValue = false)

    // 关闭时强制收起 floating
    LaunchedEffect(floatingOrbEnabled) {
        if (!floatingOrbEnabled) isFloating.value = false
    }

    val floatingProgress by animateFloatAsState(
        targetValue = if (isFloating.value) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 200f),
        label = "floatingProgress"
    )
    val nestedScrollConnection = remember(floatingOrbEnabled) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (!floatingOrbEnabled || isFullScreenPlayerOpen) return Offset.Zero
                val threshold = 50f
                when {
                    consumed.y > threshold -> isFloating.value = true
                    consumed.y < -threshold -> isFloating.value = false
                }
                return Offset.Zero
            }
        }
    }

    val backdrop = rememberLayerBackdrop()

    val homeViewModel: HomeViewModel = hiltViewModel()
    val musicPlayerViewModel: MusicPlayerViewModel = hiltViewModel()
    val searchViewModel: SearchViewModel = hiltViewModel()

    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val searchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by musicPlayerViewModel.uiState.collectAsStateWithLifecycle()
    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val customPlaylists by libraryViewModel.customPlaylists.collectAsStateWithLifecycle()
    val categorySearchState by homeViewModel.categorySearchState.collectAsStateWithLifecycle()
    val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    // Handle back press for full screen player
    BackHandler(enabled = isFullScreenPlayerOpen) {
        isFullScreenPlayerOpen = false
    }

    fun navigateTo(route: Screen) {
        if (route == currentRoute) return
        navBackStack = navBackStack + route
        currentRoute = route
    }

    val drawerState = androidx.compose.material3.rememberDrawerState(initialValue = androidx.compose.material3.DrawerValue.Closed)
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()

    // Handle back press for drawer: close drawer instead of navigating back
    BackHandler(enabled = drawerState.isOpen) {
        coroutineScope.launch { drawerState.close() }
    }

    // Handle back press for navigation
    BackHandler(enabled = !isFullScreenPlayerOpen && !drawerState.isOpen && navBackStack.size > 1) {
        navBackStack = navBackStack.dropLast(1)
        currentRoute = navBackStack.last()
    }

    androidx.compose.material3.ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            com.ianmusica.android.ui.components.SideMenuDrawer(
                onNavigateToSettings = { 
                    coroutineScope.launch {
                        drawerState.close()
                        navigateTo(Screen.Settings)
                    }
                },
                onSleepTimerClick = {
                    coroutineScope.launch {
                        drawerState.close()
                        showSleepTimerDialog = true
                    }
                },
                onClose = { coroutineScope.launch { drawerState.close() } },
                backdrop = backdrop
            )
        },
        gesturesEnabled = !isFullScreenPlayerOpen
    ) {
    Box(modifier = modifier.fillMaxSize().nestedScroll(nestedScrollConnection)) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background
        ) { paddingValues ->
            val bottomNavHeight = when {
                isFloating.value -> 80.dp
                playbackState.currentTitle.isNotBlank() -> 160.dp
                else -> 80.dp
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides null) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
            androidx.compose.animation.Crossfade(targetState = currentRoute, label = "NavigationCrossfade") { screen ->
                saveableStateHolder.SaveableStateProvider(screen.toString()) {
                    when (screen) {
                        is Screen.Listen -> {
                            ListenNowPage(
                                uiState = homeUiState,
                                onSongClick = { song -> 
                                    musicPlayerViewModel.playSong(song.title, song.artist, song.albumUrl, song.id, song.mediaMid) 
                                },
                                onPlayAll = { songs, index ->
                                    val playlist = songs.map { PlaylistItem(songmid = it.id, title = it.title, artist = it.artist, albumUrl = it.albumUrl, streamUrl = "") }
                                    musicPlayerViewModel.playPlaylist(playlist, index)
                                },
                                onAddToPlaylist = { song, playlistId ->
                                    libraryViewModel.addSongToPlaylist(playlistId, PlaylistItem(song.id, song.title, song.artist, song.albumUrl, streamUrl = ""))
                                },
                                customPlaylists = customPlaylists,
                                onRetry = { homeViewModel.fetchHomeData() },
                                onPlaylistClick = { dissId, name -> navigateTo(Screen.OnlinePlaylist(dissId, name)) },
                                onToplistClick = { id, name, cover -> navigateTo(Screen.ToplistDetail(id, name, cover)) },
                                onSearchClick = { navigateTo(Screen.Search) },
                                onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                                bottomPadding = bottomNavHeight + paddingValues.calculateBottomPadding()
                            )
                        }
                        is Screen.Browse -> {
                            val successState = homeUiState as? HomeUiState.Success
                            BrowsePage(
                                onSearchClick = { navigateTo(Screen.Search) },
                                onPlaylistClick = { dissId, name -> navigateTo(Screen.OnlinePlaylist(dissId, name)) },
                                onToplistClick = { id, name, cover -> navigateTo(Screen.ToplistDetail(id, name, cover)) },
                                onSongClick = { song -> musicPlayerViewModel.playSong(song.title, song.artist, song.albumUrl, song.id, song.mediaMid) },
                                onPlayAll = { songs, index ->
                                    val playlist = songs.map { PlaylistItem(songmid = it.id, title = it.title, artist = it.artist, albumUrl = it.albumUrl, streamUrl = "") }
                                    musicPlayerViewModel.playPlaylist(playlist, index)
                                },
                                playlists = successState?.playlists ?: emptyList(),
                                toplists = successState?.toplists ?: emptyList(),
                                onCategorySearch = { category -> homeViewModel.searchCategory(category) },
                                onClearCategorySearch = { homeViewModel.clearCategorySearch() },
                                categorySearchState = categorySearchState,
                                onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                                bottomPadding = bottomNavHeight + paddingValues.calculateBottomPadding()
                            )
                        }
                        is Screen.Search -> {
                            SearchPage(
                                uiState = searchUiState,
                                onQueryChange = { searchViewModel.updateQuery(it) },
                                onSearch = { searchViewModel.search(it) },
                                onSongClick = { song ->
                                    musicPlayerViewModel.playSong(song.title, song.artist, song.albumUrl, song.id, song.mediaMid)
                                },
                                onClearHistory = { searchViewModel.clearSearchHistory() },
                                onBack = {
                                    if (navBackStack.size > 1) {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.last()
                                    }
                                }
                            )
                        }
                        is Screen.Library -> {
                            LibraryPage(
                                libraryViewModel = libraryViewModel,
                                onSongClick = { song -> musicPlayerViewModel.playSong(song.title, song.artist, song.albumUrl, song.songmid, song.songmid) },
                                onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                                onSearchClick = { navigateTo(Screen.Search) },
                                onNavigateToPlaylist = { id, name -> navigateTo(Screen.PlaylistDetail(id, name)) },
                                bottomPadding = bottomNavHeight + paddingValues.calculateBottomPadding()
                            )
                        }
                        is Screen.Settings -> {
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalGlassBackdrop provides null
                            ) {
                                SettingsPage(
                                    onBack = {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.lastOrNull() ?: Screen.Library
                                    },
                                    bottomPadding = bottomNavHeight + paddingValues.calculateBottomPadding()
                                )
                            }
                        }
                        is Screen.PlaylistDetail -> {
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalGlassBackdrop provides null
                            ) {
                                PlaylistDetailPage(
                                    playlistId = screen.playlistId,
                                    playlistName = screen.playlistName,
                                    libraryViewModel = libraryViewModel,
                                    onSongClick = { song ->
                                        musicPlayerViewModel.playSong(song.title, song.artist, song.albumUrl, song.songmid, song.songmid)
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
                                    bottomPadding = bottomNavHeight + paddingValues.calculateBottomPadding()
                                )
                            }
                        }
                        is Screen.OnlinePlaylist -> {
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalGlassBackdrop provides null
                            ) {
                                OnlinePlaylistDetailPage(
                                    fetchKey = screen.dissId,
                                    title = screen.playlistName,
                                    onLoad = { loadPlaylist(screen.dissId) },
                                    onBack = {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                    },
                                    onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                    onPlaySong = { song -> musicPlayerViewModel.playSong(song.title, song.artist, song.albumUrl, song.id, song.mediaMid) },
                                    onPlaySongs = { songs, index ->
                                        val playlist = songs.map { PlaylistItem(songmid = it.id, title = it.title, artist = it.artist, albumUrl = it.albumUrl, streamUrl = "") }
                                        musicPlayerViewModel.playPlaylist(playlist, index)
                                    },
                                    onImportSongsToNewPlaylist = { name, items -> libraryViewModel.importSongsToNewPlaylist(name, items) },
                                    bottomPadding = bottomNavHeight + paddingValues.calculateBottomPadding()
                                )
                            }
                        }
                        is Screen.ToplistDetail -> {
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalGlassBackdrop provides null
                            ) {
                                OnlinePlaylistDetailPage(
                                    fetchKey = screen.topId,
                                    title = screen.playlistName,
                                    coverUrl = screen.cover,
                                    subtitle = "巅峰榜",
                                    onLoad = { loadToplist(screen.topId) },
                                    onBack = {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                    },
                                    onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                    onPlaySong = { song -> musicPlayerViewModel.playSong(song.title, song.artist, song.albumUrl, song.id, song.mediaMid) },
                                    onPlaySongs = { songs, index ->
                                        val playlist = songs.map { PlaylistItem(songmid = it.id, title = it.title, artist = it.artist, albumUrl = it.albumUrl, streamUrl = "") }
                                        musicPlayerViewModel.playPlaylist(playlist, index)
                                    },
                                    onImportSongsToNewPlaylist = { name, items -> libraryViewModel.importSongsToNewPlaylist(name, items) },
                                    bottomPadding = bottomNavHeight + paddingValues.calculateBottomPadding()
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

        // 浮动导航栏区域
        FloatingBottomBarArea(
            isFullScreenPlayerOpen = isFullScreenPlayerOpen,
            currentRoute = currentRoute,
            playbackState = playbackState,
            musicPlayerViewModel = musicPlayerViewModel,
            isFloating = isFloating.value,
            floatingProgress = floatingProgress,
            onResetFloating = { isFloating.value = false },
            onNavChange = { stack, route ->
                if (stack.isNotEmpty()) {
                    navBackStack = stack
                }
                currentRoute = route
            },
            onExpandPlayer = { isFullScreenPlayerOpen = true },
            backdrop = backdrop
        )
    }

    androidx.compose.animation.AnimatedVisibility(
        visible = isFullScreenPlayerOpen,
        enter = androidx.compose.animation.slideInVertically(initialOffsetY = { it }) + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { it }) + androidx.compose.animation.fadeOut()
    ) {
        FullScreenPlayer(
            viewModel = musicPlayerViewModel,
            onCollapse = { isFullScreenPlayerOpen = false },
            isOpen = isFullScreenPlayerOpen,
            onShowQueue = { showQueueBottomSheet = true },
            onOptionsClick = { showOptionsBottomSheet = true }
        )
    }

    if (showQueueBottomSheet) {
        QueueBottomSheet(
            queue = playbackState.playlist,
            currentIndex = playbackState.currentIndex,
            onDismiss = { showQueueBottomSheet = false },
            onPlayNext = { index -> musicPlayerViewModel.playFromPlaylist(index) }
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
                    mediaMid = ""
                )
            },
            onSleepTimerClick = { showSleepTimerDialog = true },
            onQualityChange = { musicPlayerViewModel.reloadCurrentTrack() }
        )
    }

    if (showSleepTimerDialog) {
        com.ianmusica.android.ui.components.SleepTimerDialog(
            onDismiss = { showSleepTimerDialog = false },
            onTimerSet = { minutes ->
                musicPlayerViewModel.setSleepTimer(minutes)
            },
            backdrop = backdrop
        )
    }

    showAddToPlaylistDialog?.let { song ->
        AddToPlaylistDialog(
            playlists = customPlaylists,
            onDismiss = { showAddToPlaylistDialog = null },
            onPlaylistSelected = { playlistId ->
                libraryViewModel.addSongToPlaylist(playlistId, PlaylistItem(song.id, song.title, song.artist, song.albumUrl, streamUrl = ""))
                showAddToPlaylistDialog = null
            },
            backdrop = backdrop
        )
    }

    com.ianmusica.android.ui.components.AppToastHost(
        backdrop = backdrop
    )
    }
}
