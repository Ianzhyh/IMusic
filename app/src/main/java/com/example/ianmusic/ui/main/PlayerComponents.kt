package com.example.ianmusic.ui.main

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import android.content.IntentFilter
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ianmusic.playback.MusicPlayerViewModel
import com.example.ianmusic.playback.PlaybackUiState
import com.example.ianmusic.playback.RepeatMode
import com.example.ianmusic.theme.IanMusicTheme
import com.example.ianmusic.theme.IanMusicTypography
import com.example.ianmusic.ui.components.IanMusicSlider
import com.example.ianmusic.ui.components.JellyLyricsList
import com.example.ianmusic.ui.components.LiquidButton
import com.example.ianmusic.ui.components.LiquidIconButton
import com.example.ianmusic.ui.components.LocalGlassBackdrop
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import com.example.ianmusic.ui.components.MeshGradientBackground
import com.example.ianmusic.ui.components.bounceClick

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MiniPlayerBar(
    viewModel: MusicPlayerViewModel,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    if (uiState.currentTitle.isBlank()) return

    val currentPositionMs by viewModel.currentPositionMs.collectAsState()
    val progress = if (uiState.durationMs > 0) {
        currentPositionMs.toFloat() / uiState.durationMs.toFloat()
    } else 0f

    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = uiState.currentIndex.coerceAtLeast(0),
        pageCount = { uiState.playlist.size.coerceAtLeast(1) }
    )

    LaunchedEffect(uiState.currentIndex) {
        if (pagerState.currentPage != uiState.currentIndex && uiState.currentIndex in uiState.playlist.indices) {
            pagerState.animateScrollToPage(uiState.currentIndex)
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != uiState.currentIndex && pagerState.currentPage in uiState.playlist.indices) {
            viewModel.playFromPlaylist(pagerState.currentPage)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
            .clickable { onExpand() }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.pager.HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f)
                ) { page ->
                    val item = uiState.playlist.getOrNull(page)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = item?.albumUrl ?: uiState.currentAlbumUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .border(0.5.dp, Color.Gray.copy(alpha = 0.2f), CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item?.title ?: uiState.currentTitle,
                                style = IanMusicTypography.Subheadline,
                                color = IanMusicTheme.extendedColors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item?.artist ?: uiState.currentArtist,
                                style = IanMusicTypography.Caption1,
                                color = IanMusicTheme.extendedColors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (uiState.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.dp,
                        color = IanMusicTheme.extendedColors.accent
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .bounceClick { viewModel.playOrPause() },
                        contentAlignment = Alignment.Center
                    ) {
                        AnimatedContent(
                            targetState = uiState.isPlaying,
                            transitionSpec = {
                                (scaleIn(tween(200)) + fadeIn(tween(200))).togetherWith(scaleOut(tween(200)) + fadeOut(tween(200)))
                            },
                            label = "PlayPauseMorph"
                        ) { isPlaying ->
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = IanMusicTheme.extendedColors.textPrimary
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(IanMusicTheme.extendedColors.textTertiary)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.dp)
                        .background(IanMusicTheme.extendedColors.accent)
                )
            }
        }
    }
}

@Composable
fun SystemVolumeSlider(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var volume by remember { mutableStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == "android.media.VOLUME_CHANGED_ACTION") {
                    volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), android.content.Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, IntentFilter("android.media.VOLUME_CHANGED_ACTION"))
        }
        onDispose { context.unregisterReceiver(receiver) }
    }

    IanMusicSlider(
        value = if (maxVolume > 0) volume.toFloat() / maxVolume else 0f,
        onValueChange = { 
            val newVol = (it * maxVolume).toInt()
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
            volume = newVol
        },
        modifier = modifier,
        trackHeight = 6.dp,
        thumbRadius = 0.dp,
        activeColor = Color.White,
        inactiveColor = Color.White.copy(alpha = 0.2f),
        thumbColor = Color.Transparent
    )
}

@Composable
fun FullScreenPlayer(
    viewModel: MusicPlayerViewModel,
    onCollapse: () -> Unit,
    isOpen: Boolean,
    onShowQueue: () -> Unit,
    onOptionsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsState()
    var showLyrics by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }

    BackHandler(enabled = showLyrics) {
        showLyrics = false
        controlsVisible = true
    }

    val coroutineScope = rememberCoroutineScope()
    val dragOffsetX = remember { androidx.compose.animation.core.Animatable(0f) }
    val dragOffsetY = remember { androidx.compose.animation.core.Animatable(0f) }
    val pageOffsetY = remember { androidx.compose.animation.core.Animatable(0f) }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            pageOffsetY.snapTo(0f)
        }
    }

    LaunchedEffect(controlsVisible, showLyrics, uiState.isPlaying) {
        if (controlsVisible && showLyrics && uiState.isPlaying) {
            kotlinx.coroutines.delay(3000)
            controlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { androidx.compose.ui.unit.IntOffset(0, pageOffsetY.value.toInt()) }
            .background(Color.Black)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) {
                if (showLyrics && !controlsVisible) {
                    controlsVisible = true
                }
            }
    ) {
        // Background: Heavy Blur of Album Cover
        val colorMatrix = remember { androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(1.5f) } }
        AsyncImage(
            model = uiState.currentAlbumUrl,
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .blur(radius = 100.dp, edgeTreatment = androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded)
                .graphicsLayer { 
                    alpha = 1.0f 
                    scaleX = 1.5f
                    scaleY = 1.5f
                },
            contentScale = ContentScale.Crop,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(colorMatrix)
        )
        
        // Dark overlay to ensure white text remains legible
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.4f))
        )

        // Drag handlers
        val unifiedGestures = Modifier.pointerInput(Unit) {
            var isDragging = false
            var totalDragX = 0f
            var totalDragY = 0f

            detectDragGestures(
                onDragStart = { isDragging = true },
                onDragEnd = {
                    if (!isDragging) return@detectDragGestures
                    isDragging = false
                    coroutineScope.launch {
                        val dx = totalDragX
                        val dy = totalDragY
                        if (dy > 200f && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                            // 向下滑动：关闭
                            onCollapse()
                            dragOffsetY.snapTo(0f)
                            pageOffsetY.snapTo(0f)
                        } else if (dx < -150f && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            // 向左滑动：下一首
                            dragOffsetX.animateTo(-1000f, tween(200))
                            viewModel.skipToNext()
                            dragOffsetX.snapTo(1000f)
                            dragOffsetX.animateTo(0f, spring(stiffness = androidx.compose.animation.core.Spring.StiffnessLow))
                        } else if (dx > 150f && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            // 向右滑动：上一首
                            dragOffsetX.animateTo(1000f, tween(200))
                            viewModel.skipToPrevious()
                            dragOffsetX.snapTo(-1000f)
                            dragOffsetX.animateTo(0f, spring(stiffness = androidx.compose.animation.core.Spring.StiffnessLow))
                        } else {
                            // 回弹
                            launch { dragOffsetX.animateTo(0f, spring()) }
                            launch { dragOffsetY.animateTo(0f, spring()) }
                            launch { pageOffsetY.animateTo(0f, spring()) }
                        }
                        totalDragX = 0f
                        totalDragY = 0f
                    }
                },
                onDragCancel = {
                    isDragging = false
                    totalDragX = 0f
                    totalDragY = 0f
                    coroutineScope.launch {
                        launch { dragOffsetX.animateTo(0f, spring()) }
                        launch { dragOffsetY.animateTo(0f, spring()) }
                        launch { pageOffsetY.animateTo(0f, spring()) }
                    }
                }
            ) { change, dragAmount ->
                change.consume()
                totalDragX += dragAmount.x
                totalDragY += dragAmount.y
                coroutineScope.launch {
                    dragOffsetX.snapTo(dragOffsetX.value + dragAmount.x)
                    dragOffsetY.snapTo(dragOffsetY.value + dragAmount.y)
                    if (kotlin.math.abs(totalDragY) > kotlin.math.abs(totalDragX)) {
                        pageOffsetY.snapTo((pageOffsetY.value + dragAmount.y).coerceAtLeast(0f))
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 28.dp)
        ) {
            // Header Drag Handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 16.dp)
                    .then(unifiedGestures),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(Color.White.copy(alpha = 0.5f))
                )
            }

            // Transitioning layout state variables
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // Total height needed for Title Row (~60dp) + gap (32dp) = 92dp
                val titleBlockReservedHeight = 92.dp
                val maxAlbumSize = maxHeight - titleBlockReservedHeight
                val albumModeSize = minOf(maxWidth, maxAlbumSize).coerceAtLeast(100.dp)
                val lyricsModeSize = 64.dp
                
                // Vertically center the entire (Album + Gap + Title) block in the available space
                val albumModeY = ((maxHeight - (albumModeSize + titleBlockReservedHeight)) / 2f).coerceAtLeast(0.dp)
                val albumModeX = 0.dp
                
                val lyricsModeX = 0.dp
                val lyricsModeY = 0.dp
                
                val albumSize by animateDpAsState(if (showLyrics) lyricsModeSize else albumModeSize, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "size")
                val albumX by animateDpAsState(if (showLyrics) lyricsModeX else albumModeX, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "x")
                val albumY by animateDpAsState(if (showLyrics) lyricsModeY else albumModeY, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "y")
                val cornerRadius by animateDpAsState(if (showLyrics) 8.dp else 16.dp, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "corner")

                val titleAlbumX = 0.dp
                val titleAlbumY = albumModeY + albumModeSize + 32.dp

                val titleLyricsX = lyricsModeSize + 16.dp
                val titleLyricsY = lyricsModeY + 12.dp 

                val titleX by animateDpAsState(if (showLyrics) titleLyricsX else titleAlbumX, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "titleX")
                val titleY by animateDpAsState(if (showLyrics) titleLyricsY else titleAlbumY, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "titleY")

                val playPauseScale by animateFloatAsState(
                    targetValue = if (!showLyrics && !uiState.isPlaying) 0.8f else 1f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
                    label = "playPauseScale"
                )
                
                val shadowAlpha by animateFloatAsState(
                    targetValue = if (uiState.isPlaying) 0.8f else 0.0f,
                    animationSpec = tween(400),
                    label = "shadowAlpha"
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = showLyrics,
                    enter = fadeIn(tween(400, delayMillis = 100)) + slideInVertically(initialOffsetY = { 50 }),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height((maxHeight - lyricsModeSize - 24.dp).coerceAtLeast(0.dp))
                ) {
                    val currentPositionMs by viewModel.currentPositionMs.collectAsState()
                    val showTranslation by viewModel.showTranslationFlow.collectAsState(initial = true)
                    JellyLyricsList(
                        lyrics = uiState.lyrics,
                        currentPositionMs = currentPositionMs,
                        onSeekTo = { viewModel.seekTo(it) },
                        showTranslation = showTranslation,
                        bottomPadding = 40.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }



                // Album Art
                AsyncImage(
                    model = uiState.currentAlbumUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(dragOffsetX.value.toInt(), 0) }
                        .offset(x = albumX, y = albumY)
                        .size(albumSize)
                        .graphicsLayer {
                            scaleX = playPauseScale
                            scaleY = playPauseScale
                        }
                        .clip(RoundedCornerShape(cornerRadius))
                        .then(
                            if (!showLyrics) unifiedGestures 
                            else Modifier.clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                showLyrics = false
                                controlsVisible = true
                            }
                        ),
                    contentScale = ContentScale.Crop
                )

                // Title, Artist, and Buttons Row
                Row(
                    modifier = Modifier
                        .offset(x = titleX, y = titleY)
                        .width(maxWidth - if (showLyrics) (lyricsModeSize + 16.dp) else 0.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                        Text(
                            text = uiState.currentTitle,
                            style = IanMusicTypography.Title2,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                        Text(
                            text = uiState.currentArtist,
                            style = IanMusicTypography.Subheadline,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                        )
                    }
                    // Favorite button — Tinted(已收藏)/Transparent(未收藏)
                    LiquidIconButton(
                        onClick = { viewModel.toggleFavorite() },
                        backdrop = LocalGlassBackdrop.current,
                        tint = if (uiState.isFavorite) IanMusicTheme.extendedColors.accent else Color.Unspecified,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = if (uiState.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    // More button — Surface
                    LiquidIconButton(
                        onClick = onOptionsClick,
                        backdrop = LocalGlassBackdrop.current,
                        surfaceColor = Color.White.copy(alpha = 0.3f),
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // 播放错误提示
            val playbackError = uiState.playbackError
            if (playbackError != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.15f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = playbackError,
                        style = IanMusicTypography.Caption1,
                        color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    LiquidButton(
                        onClick = { viewModel.clearError() },
                        backdrop = LocalGlassBackdrop.current
                    ) {
                        Text(
                            text = "关闭",
                            color = Color.White.copy(alpha = 0.7f),
                            style = IanMusicTypography.Caption1
                        )
                    }
                }
            }
        // Controls section
        androidx.compose.animation.AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(400)) + androidx.compose.animation.expandVertically(tween(400), expandFrom = Alignment.Top),
            exit = fadeOut(tween(400)) + androidx.compose.animation.shrinkVertically(tween(400), shrinkTowards = Alignment.Top)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp)
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                val currentPositionMs by viewModel.currentPositionMs.collectAsState()
                ProgressSection(
                    uiState = uiState,
                    currentPositionMs = currentPositionMs,
                    onSeek = { viewModel.seekTo(it) }
                )
                Spacer(modifier = Modifier.height(24.dp))
                PlayerControls(
                    uiState = uiState,
                    onPlayPause = { viewModel.playOrPause() },
                    onSkipNext = { viewModel.skipToNext() },
                    onSkipPrevious = { viewModel.skipToPrevious() },
                    onToggleShuffle = { viewModel.toggleShuffleMode() },
                    onToggleRepeat = { viewModel.toggleRepeatMode() }
                )

                Spacer(modifier = Modifier.height(32.dp))

                // Volume Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeMute, contentDescription = null, tint = Color.White.copy(alpha=0.6f), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    SystemVolumeSlider(modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(12.dp))
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, tint = Color.White.copy(alpha=0.6f), modifier = Modifier.size(20.dp))
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Bottom Toolbar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Lyrics button — Transparent
                    LiquidIconButton(
                        onClick = { showLyrics = !showLyrics },
                        backdrop = LocalGlassBackdrop.current,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = if (showLyrics) Color.White else Color.White.copy(alpha=0.5f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                MediaRouteButton(ctx).apply {
                                    CastButtonFactory.setUpMediaRouteButton(ctx, this)
                                }
                            },
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    // Queue button — Transparent
                    LiquidIconButton(
                        onClick = onShowQueue,
                        backdrop = LocalGlassBackdrop.current,
                        size = 40.dp
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = Color.White.copy(alpha=0.5f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            }
        }
    }
}
@Composable
fun PlayerControls(
    uiState: PlaybackUiState,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit = {},
    onToggleRepeat: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Shuffle
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                .bounceClick { onToggleShuffle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (uiState.shuffleMode) Color.White else Color.White.copy(alpha = 0.6f)
            )
        }
        // Skip Previous — Transparent
        LiquidIconButton(
            onClick = onSkipPrevious,
            backdrop = LocalGlassBackdrop.current,
            size = 64.dp
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = Color.White
            )
        }
        // Play/Pause — Surface
        LiquidIconButton(
            onClick = onPlayPause,
            backdrop = LocalGlassBackdrop.current,
            surfaceColor = Color.White.copy(alpha = 0.3f),
            size = 88.dp
        ) {
            if (uiState.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp,
                    color = Color.White
                )
            } else {
                AnimatedContent(
                    targetState = uiState.isPlaying,
                    transitionSpec = {
                        (scaleIn(tween(200)) + fadeIn(tween(200))).togetherWith(scaleOut(tween(200)) + fadeOut(tween(200)))
                    },
                    label = "PlayPauseMorph"
                ) { isPlaying ->
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                        tint = Color.White
                    )
                }
            }
        }
        // Skip Next — Transparent
        LiquidIconButton(
            onClick = onSkipNext,
            backdrop = LocalGlassBackdrop.current,
            size = 64.dp
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = Color.White
            )
        }
        // Repeat — Transparent, RoundedCornerShape(8.dp)
        LiquidIconButton(
            onClick = onToggleRepeat,
            backdrop = LocalGlassBackdrop.current,
            shape = RoundedCornerShape(8.dp),
            size = 48.dp
        ) {
            Icon(
                imageVector = when (uiState.repeatMode) {
                    RepeatMode.ONE -> Icons.Rounded.RepeatOne
                    else -> Icons.Rounded.Repeat
                },
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = if (uiState.repeatMode != RepeatMode.OFF) Color.White else Color.White.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
fun ProgressSection(
    uiState: PlaybackUiState,
    currentPositionMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var sliderPosition by remember { mutableStateOf<Long?>(null) }
    val currentPos = sliderPosition ?: currentPositionMs

    // Using remember updated state for duration fallback
    val duration = if (uiState.durationMs > 0) uiState.durationMs else 1L

    val progress = if (uiState.durationMs > 0) {
        (currentPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(modifier = modifier.fillMaxWidth()) {
        IanMusicSlider(
            value = progress,
            onValueChange = { fraction ->
                sliderPosition = (fraction * duration).toLong()
            },
            onValueChangeFinished = {
                sliderPosition?.let { pos ->
                    onSeek(pos)
                }
                sliderPosition = null
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = uiState.durationMs > 0, // Enabled only if we have a valid duration
            trackHeight = 6.dp,
            thumbRadius = 0.dp,
            activeColor = Color.White,
            inactiveColor = Color.White.copy(alpha = 0.2f),
            thumbColor = Color.Transparent
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp), // Reverted back to 4.dp because custom slider aligns perfectly without internal padding
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDuration(currentPos),
                style = IanMusicTypography.Caption2,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            
            Box(
                modifier = Modifier
                    .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = uiState.audioQualityLabel,
                    style = IanMusicTypography.Caption2.copy(fontSize = 8.sp),
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
            
            Text(
                text = if (uiState.durationMs > 0) "-${formatDuration(uiState.durationMs - currentPos)}" else "0:00",
                style = IanMusicTypography.Caption2,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 11.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    return com.example.ianmusic.utils.TimeUtils.formatIntervalMs(ms)
}
