package com.example.ianmusic.ui.main

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateContentSize
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ianmusic.navigation.Screen
import com.example.ianmusic.playback.MusicPlayerViewModel
import com.example.ianmusic.playback.PlaylistItem
import com.example.ianmusic.ui.browse.BrowsePage
import com.example.ianmusic.theme.Motion
import com.example.ianmusic.theme.Spacing
import com.example.ianmusic.ui.components.AddToPlaylistDialog
import com.example.ianmusic.ui.components.BottomNavItems
import com.example.ianmusic.ui.components.GlassBottomNavigation
import com.example.ianmusic.ui.components.PlayerOptionsBottomSheet
import com.example.ianmusic.ui.components.QueueBottomSheet
import com.example.ianmusic.ui.components.rememberGlassRenderConfig
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.example.ianmusic.ui.library.LibraryPage
import com.example.ianmusic.ui.library.PlaylistDetailPage
import com.example.ianmusic.ui.listen.HomeUiState
import com.example.ianmusic.ui.listen.HomeViewModel
import com.example.ianmusic.ui.listen.ListenNowPage
import com.example.ianmusic.ui.listen.OnlinePlaylistPage
import com.example.ianmusic.ui.listen.ToplistDetailPage
import com.example.ianmusic.ui.search.SearchPage
import com.example.ianmusic.ui.search.SearchViewModel
import com.example.ianmusic.ui.settings.SettingsPage
import com.example.ianmusic.domain.*


import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop

@androidx.compose.foundation.ExperimentalFoundationApi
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
    
    var isNavBarFloating by rememberSaveable { mutableStateOf(false) }

    val backdrop = rememberLayerBackdrop()
    val glassConfig = rememberGlassRenderConfig()

    val homeViewModel: HomeViewModel = hiltViewModel()
    val musicPlayerViewModel: MusicPlayerViewModel = hiltViewModel()
    val searchViewModel: SearchViewModel = hiltViewModel()

    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val searchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by musicPlayerViewModel.uiState.collectAsStateWithLifecycle()
    val customPlaylists by musicPlayerViewModel.customPlaylists.collectAsStateWithLifecycle(initialValue = emptyList())
    val saveableStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    // Handle back press for full screen player
    BackHandler(enabled = isFullScreenPlayerOpen) {
        isFullScreenPlayerOpen = false
    }

    // Handle back press for navigation
    BackHandler(enabled = !isFullScreenPlayerOpen && navBackStack.size > 1) {
        Log.d("NavDebug", "BackHandler: stack before=$navBackStack")
        navBackStack = navBackStack.dropLast(1)
        currentRoute = navBackStack.last()
        Log.d("NavDebug", "BackHandler after: currentRoute=$currentRoute, stack=$navBackStack")
    }

    fun navigateTo(route: Screen) {
        Log.d("NavDebug", "navigateTo: route=$route, currentRoute=$currentRoute, stack=$navBackStack")
        if (route == currentRoute) return
        navBackStack = navBackStack + route
        currentRoute = route
        Log.d("NavDebug", "navigateTo after: currentRoute=$currentRoute, stack=$navBackStack")
    }

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val containerWidth = screenWidth - Spacing.xxl

    val orbInteractionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isOrbPressed by orbInteractionSource.collectIsPressedAsState()
    val orbBaseSize = Spacing.xxxl + Spacing.lg  // 64dp,skill B1 floating 圆球
    val navBarExpandedHeight = Dp(80f)  // skill B1 底部导航栏高度
    val targetWidth = if (isNavBarFloating) {
        if (isOrbPressed) orbBaseSize * 1.25f else orbBaseSize
    } else containerWidth
    val targetHeight = if (isNavBarFloating) {
        if (isOrbPressed) orbBaseSize * 1.25f else orbBaseSize
    } else navBarExpandedHeight

    val targetStartPadding = if (isNavBarFloating) 76.dp else 0.dp
    val targetBottomOffset = if (isNavBarFloating) 0.dp else 84.dp

    val animatedWidth by androidx.compose.animation.core.animateDpAsState(targetWidth, androidx.compose.animation.core.spring(dampingRatio = Motion.springBouncy, stiffness = Motion.springStiffness), label = "width")
    val animatedHeight by androidx.compose.animation.core.animateDpAsState(targetHeight, androidx.compose.animation.core.spring(dampingRatio = Motion.springBouncy, stiffness = Motion.springStiffness), label = "height")
    val animatedStartPadding by androidx.compose.animation.core.animateDpAsState(targetStartPadding, androidx.compose.animation.core.spring(dampingRatio = Motion.springBouncy, stiffness = Motion.springStiffness), label = "startPadding")
    val animatedBottomOffset by androidx.compose.animation.core.animateDpAsState(targetBottomOffset, androidx.compose.animation.core.spring(dampingRatio = Motion.springBouncy, stiffness = Motion.springStiffness), label = "bottomOffset")

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 15f) {
                    isNavBarFloating = true
                } else if (available.y < -15f) {
                    isNavBarFloating = false
                }
                return Offset.Zero
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().nestedScroll(nestedScrollConnection)) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                AnimatedVisibility(
                    visible = !isFullScreenPlayerOpen,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = Spacing.lg)
                            .padding(bottom = Spacing.lg, top = Spacing.lg)
                            .animateContentSize(androidx.compose.animation.core.spring(dampingRatio = Motion.springBouncy, stiffness = Motion.springStiffness))
                    ) {
                        if (playbackState.currentSongmid.isNotEmpty()) {
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(Spacing.xxxl + Spacing.lg))
                            if (!isNavBarFloating) {
                                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(Spacing.md))
                            }
                        }
                        if (!isNavBarFloating) {
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(72.dp))
                        }
                    }
                }
            }
        ) { paddingValues ->
            androidx.compose.runtime.CompositionLocalProvider(LocalGlassBackdrop provides null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
            ) {
            androidx.compose.animation.Crossfade(targetState = currentRoute, label = "NavigationCrossfade") { screen ->
                Log.d("NavDebug", "Crossfade rendering screen=$screen")
                saveableStateHolder.SaveableStateProvider(screen.toString()) {
                    when (screen) {
                        is Screen.Listen -> {
                            Log.d("NavDebug", "Rendering Listen branch")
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
                                    musicPlayerViewModel.addSongToPlaylist(playlistId, PlaylistItem(song.id, song.title, song.artist, song.albumUrl, streamUrl = ""))
                                },
                                customPlaylists = customPlaylists,
                                onRetry = { homeViewModel.fetchHomeData() },
                                onPlaylistClick = { dissId, name -> navigateTo(Screen.OnlinePlaylist(dissId, name)) },
                                onToplistClick = { id, name, cover -> navigateTo(Screen.ToplistDetail(id, name, cover)) },
                                bottomPadding = paddingValues.calculateBottomPadding()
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
                                bottomPadding = paddingValues.calculateBottomPadding()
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
                                onClearHistory = { searchViewModel.clearSearchHistory() }
                            )
                        }
                        is Screen.Library -> {
                            Log.d("NavDebug", "Rendering Library branch")
                            LibraryPage(
                                musicPlayerViewModel = musicPlayerViewModel,
                                onNavigateToSettings = { Log.d("NavDebug", "onNavigateToSettings clicked"); navigateTo(Screen.Settings) },
                                onNavigateToPlaylist = { id, name -> navigateTo(Screen.PlaylistDetail(id, name)) },
                                bottomPadding = paddingValues.calculateBottomPadding()
                            )
                        }
                        is Screen.Settings -> {
                            Log.d("NavDebug", "Rendering Settings branch, currentRoute=$currentRoute")
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalGlassBackdrop provides null
                            ) {
                                SettingsPage(
                                    onBack = {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.lastOrNull() ?: Screen.Library
                                    },
                                    bottomPadding = paddingValues.calculateBottomPadding()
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
                                    musicPlayerViewModel = musicPlayerViewModel,
                                    onBack = {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.lastOrNull() ?: Screen.Library
                                    },
                                    bottomPadding = paddingValues.calculateBottomPadding()
                                )
                            }
                        }
                        is Screen.OnlinePlaylist -> {
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalGlassBackdrop provides null
                            ) {
                                OnlinePlaylistPage(
                                    dissId = screen.dissId,
                                    title = screen.playlistName,
                                    musicPlayerViewModel = musicPlayerViewModel,
                                    onBack = {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                    },
                                    onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                    fetchData = {
                                        homeViewModel.getPlaylistDetail(screen.dissId)
                                    },
                                    bottomPadding = paddingValues.calculateBottomPadding()
                                )
                            }
                        }
                        is Screen.ToplistDetail -> {
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalGlassBackdrop provides null
                            ) {
                                ToplistDetailPage(
                                    topId = screen.topId,
                                    title = screen.playlistName,
                                    coverUrl = screen.cover,
                                    musicPlayerViewModel = musicPlayerViewModel,
                                    onBack = {
                                        navBackStack = navBackStack.dropLast(1)
                                        currentRoute = navBackStack.lastOrNull() ?: Screen.Listen
                                    },
                                    onAddToPlaylist = { song -> showAddToPlaylistDialog = song },
                                    fetchData = {
                                        homeViewModel.getToplistDetail(screen.topId)
                                    },
                                    bottomPadding = paddingValues.calculateBottomPadding()
                                )
                            }
                    } // 1. closes is Screen.ToplistDetail
                } // 2. closes when
            } // 3. closes SaveableStateProvider
        } // 4. closes Crossfade
        } // 5. closes Box (inner)
        } // 6. closes Scaffold
        // Floating overlay for the Navigation Bar
        AnimatedVisibility(
            visible = !isFullScreenPlayerOpen,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                com.example.ianmusic.ui.components.WaterGlassLayer(
                    backdrop = backdrop,
                    config = glassConfig,
                    isFloating = isNavBarFloating,
                    isOrbPressed = isOrbPressed,
                    navBarWidth = animatedWidth,
                    navBarHeight = animatedHeight,
                    playerStartPadding = animatedStartPadding,
                    playerBottomOffset = animatedBottomOffset,
                    modifier = Modifier.padding(horizontal = Spacing.lg)
                ) {
                    if (playbackState.currentSongmid.isNotEmpty()) {
                        MiniPlayerBar(
                            viewModel = musicPlayerViewModel,
                            onExpand = { isFullScreenPlayerOpen = true },
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = animatedStartPadding.coerceAtLeast(0.dp), bottom = (animatedBottomOffset + Spacing.lg).coerceAtLeast(0.dp))
                        )
                    }

                    GlassBottomNavigation(
                        items = BottomNavItems,
                        currentRoute = currentRoute,
                        onItemClick = { item ->
                            Log.d("NavDebug", "onItemClick: item=${item.route}, currentRoute=$currentRoute")
                            val screen = item.route
                            if (screen != currentRoute) {
                                navBackStack = listOf(screen)
                                currentRoute = screen
                            }
                        },
                        isFloating = isNavBarFloating,
                        isOrbPressed = isOrbPressed,
                        onFloatingChange = { isNavBarFloating = it },
                        backdrop = backdrop,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(bottom = Spacing.lg)
                            .size(animatedWidth, animatedHeight)
                            .then(
                                if (isNavBarFloating) {
                                    Modifier.combinedClickable(
                                        interactionSource = orbInteractionSource,
                                        indication = null,
                                        onClick = { isNavBarFloating = false }
                                    )
                                } else Modifier
                            )
                    )
                }
            }
        }
        } // 7. closes CompositionLocalProvider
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
        com.example.ianmusic.ui.components.SleepTimerDialog(
            onDismiss = { showSleepTimerDialog = false },
            onTimerSet = { minutes ->
                musicPlayerViewModel.setSleepTimer(minutes)
                showSleepTimerDialog = false
            },
            backdrop = backdrop
        )
    }

    showAddToPlaylistDialog?.let { song ->
        AddToPlaylistDialog(
            playlists = customPlaylists,
            onDismiss = { showAddToPlaylistDialog = null },
            onPlaylistSelected = { playlistId ->
                musicPlayerViewModel.addSongToPlaylist(playlistId, PlaylistItem(song.id, song.title, song.artist, song.albumUrl, streamUrl = ""))
                showAddToPlaylistDialog = null
            },
            backdrop = backdrop
        )
    }

    com.example.ianmusic.ui.components.AppToastHost(
        backdrop = backdrop
    )
}


