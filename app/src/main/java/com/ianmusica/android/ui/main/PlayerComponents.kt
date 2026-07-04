package com.ianmusica.android.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ianmusica.android.playback.MusicPlayerViewModel
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.theme.IanMusicTheme
import com.ianmusica.android.theme.IanMusicTypography
import com.ianmusica.android.ui.components.IanMusicSlider
import com.ianmusica.android.ui.components.JellyLyricsList
import com.ianmusica.android.ui.components.LiquidButton
import com.ianmusica.android.ui.components.LiquidIconButton
import com.ianmusica.android.ui.components.LocalGlassBackdrop
import com.ianmusica.android.ui.components.PlayerControls
import com.ianmusica.android.ui.components.ProgressSection
import com.ianmusica.android.ui.components.SystemVolumeSlider
import com.ianmusica.android.ui.components.rememberPlayerDragGestures
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.ianmusica.android.ui.components.bounceClick

private const val CONTROLS_AUTO_HIDE_DELAY_MS = 3000L

@Composable
fun PlayerBackgroundLayer(
    backdrop: com.kyant.backdrop.backdrops.LayerBackdrop,
    palette: com.ianmusica.android.playback.AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    modifier: Modifier = Modifier
) {
    // 默认调色板：中性深灰，绝不引入封面之外的颜色
    val neutralPalette = remember {
        com.ianmusica.android.playback.AlbumPalette(
            primary = Color(0xFF2A2A2A),
            secondary = Color(0xFF1F1F1F),
            tertiary = Color(0xFF333333),
            base = Color(0xFF121212)
        )
    }
    val current = palette ?: neutralPalette

    // 颜色平滑过渡（切歌时 800ms 渐变）
    val primary by animateColorAsState(current.primary, tween(800), label = "primary")
    val secondary by animateColorAsState(current.secondary, tween(800), label = "secondary")
    val tertiary by animateColorAsState(current.tertiary, tween(800), label = "tertiary")
    val base by animateColorAsState(current.base, tween(800), label = "base")

    // 三个径向渐变的中心点漂移，不同周期避免同步感
    // driftSpeed=0 时周期无限大（静止）；driftSpeed=1 时为 base 周期；driftSpeed=2 时周期减半
    val speedFactor = if (driftSpeed <= 0.01f) 0f else 1f / driftSpeed
    val transition = rememberInfiniteTransition(label = "bg_drift")
    val phase1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((14000 * speedFactor).toInt().coerceAtLeast(1), easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase1"
    )
    val phase2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((18000 * speedFactor).toInt().coerceAtLeast(1), easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase2"
    )
    val phase3 by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((24000 * speedFactor).toInt().coerceAtLeast(1), easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase3"
    )

    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }

    // 三个渐变中心点，在屏幕范围内做圆周漂移
    val center1 = Offset(
        x = screenWidthPx * (0.3f + 0.35f * kotlin.math.cos(phase1).toFloat()),
        y = screenHeightPx * (0.3f + 0.30f * kotlin.math.sin(phase1).toFloat())
    )
    val center2 = Offset(
        x = screenWidthPx * (0.7f + 0.35f * kotlin.math.cos(phase2 + Math.PI).toFloat()),
        y = screenHeightPx * (0.4f + 0.30f * kotlin.math.sin(phase2 + Math.PI).toFloat())
    )
    val center3 = Offset(
        x = screenWidthPx * (0.5f + 0.40f * kotlin.math.cos(phase3 + Math.PI / 2).toFloat()),
        y = screenHeightPx * (0.7f + 0.30f * kotlin.math.sin(phase3 + Math.PI / 2).toFloat())
    )
    // 缩小半径让色块更集中，漂移时视觉变化更明显
    val radius = maxOf(screenWidthPx, screenHeightPx) * 0.55f

    Box(modifier.fillMaxSize().layerBackdrop(backdrop)) {
        // 基底深色（不受 intensity 影响，始终保留底色避免纯白）
        Box(Modifier.fillMaxSize().background(base))
        // 主色径向渐变
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = (0.75f * colorIntensity).coerceIn(0f, 1f)), Color.Transparent),
                    center = center1,
                    radius = radius
                )
            )
        )
        // 次色径向渐变
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(secondary.copy(alpha = (0.65f * colorIntensity).coerceIn(0f, 1f)), Color.Transparent),
                    center = center2,
                    radius = radius
                )
            )
        )
        // 第三色径向渐变
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    colors = listOf(tertiary.copy(alpha = (0.55f * colorIntensity).coerceIn(0f, 1f)), Color.Transparent),
                    center = center3,
                    radius = radius
                )
            )
        )
    }
}

@Composable
fun PlayerTitleRow(
    currentTitle: String,
    currentArtist: String,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOptionsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                text = currentTitle,
                style = IanMusicTypography.Title2,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            Text(
                text = currentArtist,
                style = IanMusicTypography.Subheadline,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
            )
        }
        LiquidIconButton(
            onClick = onToggleFavorite,
            backdrop = null,
            tint = if (isFavorite) IanMusicTheme.extendedColors.accent else Color.Unspecified,
            size = 40.dp
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
        LiquidIconButton(
            onClick = onOptionsClick,
            backdrop = LocalGlassBackdrop.current,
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

@Composable
fun PlayerBottomToolbar(
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    onShowQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiquidIconButton(
            onClick = onToggleLyrics,
            backdrop = null,
            size = 40.dp
        ) {
            Icon(
                imageVector = Icons.Rounded.Lyrics,
                contentDescription = null,
                tint = if (showLyrics) Color.White else Color.White.copy(alpha = 0.5f),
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
        LiquidIconButton(
            onClick = onShowQueue,
            backdrop = null,
            size = 40.dp
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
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
    // 播放页用独立 backdrop，避免污染主 backdrop（退出时导航栏不会染上播放页颜色）
    val backdrop = rememberLayerBackdrop()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showLyrics by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }

    BackHandler(enabled = showLyrics) {
        showLyrics = false
        controlsVisible = true
    }

    val dragOffsetX = remember { androidx.compose.animation.core.Animatable(0f) }
    val dragOffsetY = remember { androidx.compose.animation.core.Animatable(0f) }
    val pageOffsetY = remember { androidx.compose.animation.core.Animatable(0f) }

    val albumPalette by viewModel.albumPaletteFlow.collectAsStateWithLifecycle()
    val bgDriftSpeed by viewModel.bgDriftSpeedFlow.collectAsStateWithLifecycle(initialValue = 1f)
    val bgColorIntensity by viewModel.bgColorIntensityFlow.collectAsStateWithLifecycle(initialValue = 1f)

    LaunchedEffect(isOpen) {
        if (isOpen) {
            pageOffsetY.snapTo(0f)
        }
    }

    LaunchedEffect(controlsVisible, showLyrics, uiState.isPlaying) {
        if (controlsVisible && showLyrics && uiState.isPlaying) {
            kotlinx.coroutines.delay(CONTROLS_AUTO_HIDE_DELAY_MS)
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
        // Background layer - RECORD to backdrop
        PlayerBackgroundLayer(
            backdrop = backdrop,
            palette = albumPalette,
            driftSpeed = bgDriftSpeed,
            colorIntensity = bgColorIntensity
        )

        // Content - provide backdrop to children
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        // Drag handlers
        val unifiedGestures = rememberPlayerDragGestures(
            dragOffsetX = dragOffsetX,
            dragOffsetY = dragOffsetY,
            pageOffsetY = pageOffsetY,
            onCollapse = onCollapse,
            onSkipNext = viewModel::skipToNext,
            onSkipPrevious = viewModel::skipToPrevious
        )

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
                
                val albumSizeState = animateDpAsState(if (showLyrics) lyricsModeSize else albumModeSize, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "size")
                val albumXState = animateDpAsState(if (showLyrics) lyricsModeX else albumModeX, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "x")
                val albumYState = animateDpAsState(if (showLyrics) lyricsModeY else albumModeY, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "y")
                val cornerRadiusState = animateDpAsState(if (showLyrics) 8.dp else 16.dp, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "corner")

                val titleAlbumX = 0.dp
                val titleAlbumY = albumModeY + albumModeSize + 32.dp

                val titleLyricsX = lyricsModeSize + 16.dp
                val titleLyricsY = lyricsModeY + 12.dp 

                val titleXState = animateDpAsState(if (showLyrics) titleLyricsX else titleAlbumX, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "titleX")
                val titleYState = animateDpAsState(if (showLyrics) titleLyricsY else titleAlbumY, spring(stiffness = Spring.StiffnessLow, dampingRatio = 0.8f), label = "titleY")

                val playPauseScaleState = animateFloatAsState(
                    targetValue = if (!showLyrics && !uiState.isPlaying) 0.8f else 1f,
                    animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
                    label = "playPauseScale"
                )
                
                val shadowAlpha by animateFloatAsState(
                    targetValue = if (uiState.isPlaying) 0.8f else 0.0f,
                    animationSpec = tween(400),
                    label = "shadowAlpha"
                )

                val lyricsAlphaState = animateFloatAsState(
                    targetValue = if (showLyrics) 1f else 0f,
                    animationSpec = tween(if (showLyrics) 400 else 200, delayMillis = if (showLyrics) 100 else 0),
                    label = "lyricsAlpha"
                )
                val lyricsOffsetState = animateDpAsState(
                    targetValue = if (showLyrics) 0.dp else 50.dp,
                    animationSpec = tween(if (showLyrics) 400 else 200, delayMillis = if (showLyrics) 100 else 0),
                    label = "lyricsOffset"
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height((maxHeight - lyricsModeSize - 24.dp).coerceAtLeast(0.dp))
                        .graphicsLayer {
                            alpha = lyricsAlphaState.value
                            translationY = if (lyricsAlphaState.value == 0f) 10000f else lyricsOffsetState.value.toPx()
                        }
                ) {
                    val currentPositionMs by viewModel.currentPositionMs.collectAsStateWithLifecycle()
                    var activePosition by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0L) }
                    androidx.compose.runtime.LaunchedEffect(showLyrics, currentPositionMs) {
                        if (showLyrics) {
                            activePosition = currentPositionMs
                        }
                    }
                    val showTranslation by viewModel.showTranslationFlow.collectAsStateWithLifecycle(initialValue = true)
                    JellyLyricsList(
                        lyrics = uiState.lyrics,
                        isLoading = uiState.lyricsLoading,
                        currentPositionMs = activePosition,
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
                        .offset { androidx.compose.ui.unit.IntOffset(albumXState.value.roundToPx(), albumYState.value.roundToPx()) }
                        .layout { measurable, _ -> 
                            val sizePx = albumSizeState.value.roundToPx()
                            val placeable = measurable.measure(androidx.compose.ui.unit.Constraints.fixed(sizePx, sizePx))
                            layout(sizePx, sizePx) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                        .graphicsLayer {
                            val scale = playPauseScaleState.value
                            scaleX = scale
                            scaleY = scale
                            clip = true
                            shape = RoundedCornerShape(cornerRadiusState.value)
                        }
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
                PlayerTitleRow(
                    currentTitle = uiState.currentTitle,
                    currentArtist = uiState.currentArtist,
                    isFavorite = uiState.isFavorite,
                    onToggleFavorite = { viewModel.toggleFavorite() },
                    onOptionsClick = onOptionsClick,
                    modifier = Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(titleXState.value.roundToPx(), titleYState.value.roundToPx()) }
                        .width(maxWidth - if (showLyrics) (lyricsModeSize + 16.dp) else 0.dp)
                )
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
                        backdrop = null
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
                val currentPositionMs by viewModel.currentPositionMs.collectAsStateWithLifecycle()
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
                PlayerBottomToolbar(
                    showLyrics = showLyrics,
                    onToggleLyrics = { showLyrics = !showLyrics },
                    onShowQueue = onShowQueue,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            }
        }
        } // CompositionLocalProvider
    }
}

