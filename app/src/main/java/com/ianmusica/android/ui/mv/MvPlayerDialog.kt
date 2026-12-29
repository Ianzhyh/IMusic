package com.ianmusica.android.ui.mv

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Matrix
import android.os.Build
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.ianmusica.android.R
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SpringPresets
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.rememberSharedGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import kotlinx.coroutines.delay

/**
 * Apple TV / Apple Music 风格全屏 MV 影院播放弹层：
 * - 独立 ExoPlayer + TextureView（不打孔穿透液态玻璃浮控，退出即彻底 release 释放硬解）；
 * - 支持竖屏影院卡片与横屏沉浸全屏无缝切换（复用同一 TextureView，旋转不断流、不变形）；
 * - 物理横屏旋转与按钮切换均自动隐藏系统栏并适配挖孔安全区，返回键优先退出横屏；
 * - 顶部与视频区浮层全部使用原生 Glasmio `GlassSurface` 液态玻璃胶囊。
 */
@OptIn(UnstableApi::class)
@Composable
fun MvPlayerDialog(
    state: MvPlayerUiState,
    onSelectQuality: (Int) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val context = LocalContext.current
        val activity = remember(context) { context.findActivity() }
        val originalOrientation = remember(activity) {
            activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        val configuration = LocalConfiguration.current
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        // 记录是否由用户主动点击旋转进入横屏：平板天然横屏时点返回/关闭直接退出弹层，绝不强制锁竖屏或死循环
        var userForcedLandscape by remember { mutableStateOf(false) }

        val enterLandscape = {
            userForcedLandscape = true
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        val exitLandscape = {
            userForcedLandscape = false
            activity?.requestedOrientation = originalOrientation
        }

        // 退出 MV 弹层时始终恢复宿主 Activity 原本的屏幕方向
        DisposableEffect(activity, originalOrientation) {
            onDispose {
                activity?.requestedOrientation = originalOrientation
            }
        }

        // 横屏自动进入沉浸式（隐藏状态栏与手势条 + 适配挖孔），竖屏或退出时恢复
        DisposableEffect(dialogWindow, activity, isLandscape) {
            dialogWindow?.let { win ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    win.attributes = win.attributes.apply {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    }
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    win.attributes = win.attributes.apply {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
            }
            val windows = listOfNotNull(dialogWindow, activity?.window)
            windows.forEach { win ->
                val controller = WindowInsetsControllerCompat(win, win.decorView)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (isLandscape) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose {
                windows.forEach { win ->
                    WindowInsetsControllerCompat(win, win.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }

        BackHandler {
            if (userForcedLandscape && isLandscape) {
                exitLandscape()
            } else {
                onDismiss()
            }
        }

        val colors = LocalGlassColors.current
        val haptics = LocalHapticFeedback.current
        // 采样真实背景渐变与 TextureView 视频帧，避免纯黑 Canvas 背板让所有液态玻璃按钮变成死黑实心
        val mediaBackdrop = rememberLayerBackdrop()
        val darkCanvasBackdrop = rememberCanvasBackdrop { drawRect(Color(0xFF0A0A0D)) }
        val theaterBackdrop = rememberSharedGlassBackdrop(darkCanvasBackdrop, mediaBackdrop)
        val videoShape = remember { ContinuousRoundedRectangle(20.dp) }

        var showControls by remember { mutableStateOf(true) }
        var hudInteractionNonce by remember { mutableIntStateOf(0) }
        var isPlaying by remember { mutableStateOf(true) }
        var isBuffering by remember { mutableStateOf(true) }
        var positionMs by remember { mutableLongStateOf(0L) }
        var durationMs by remember { mutableLongStateOf(0L) }
        var playbackFailed by remember { mutableStateOf(false) }
        var videoWidth by remember { mutableIntStateOf(16) }
        var videoHeight by remember { mutableIntStateOf(9) }
        val latestVideoWidth by rememberUpdatedState(videoWidth)
        val latestVideoHeight by rememberUpdatedState(videoHeight)
        val latestDurationMs by rememberUpdatedState(durationMs)

        // 双击左/右 35% 快退/快进（支持连击叠加 ±10s/±20s/±30s）与液态波纹指示
        var seekRippleSide by remember { mutableIntStateOf(0) } // -1 左退, 1 右进
        var seekAccumulatedSec by remember { mutableIntStateOf(0) }
        var seekRippleNonce by remember { mutableIntStateOf(0) }
        var lastSeekTapMs by remember { mutableLongStateOf(0L) }
        val seekRippleAlpha = remember { Animatable(0f) }
        val seekRipplePop = remember { Animatable(0f) }

        LaunchedEffect(seekRippleNonce) {
            if (seekRippleNonce == 0) return@LaunchedEffect
            seekRippleAlpha.snapTo(1f)
            seekRipplePop.snapTo(0.72f)
            seekRipplePop.animateTo(1f, SpringPresets.liquidDroplet())
            delay(360L)
            seekRippleAlpha.animateTo(0f, tween(280))
            if (seekRippleAlpha.value <= 0.01f) {
                seekRippleSide = 0
                seekAccumulatedSec = 0
            }
        }

        val exoPlayer = remember(context) {
            ExoPlayer.Builder(context).build().apply {
                playWhenReady = true
            }
        }

        DisposableEffect(exoPlayer) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                        playbackFailed = false
                    }
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        videoWidth = videoSize.width
                        videoHeight = videoSize.height
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    playbackFailed = true
                    isBuffering = false
                }
            }
            exoPlayer.addListener(listener)
            onDispose {
                exoPlayer.removeListener(listener)
                exoPlayer.release()
            }
        }

        val activeUrl = state.activeUrl
        LaunchedEffect(activeUrl) {
            if (!activeUrl.isNullOrBlank()) {
                val resumePosition = exoPlayer.currentPosition.coerceAtLeast(0L)
                playbackFailed = false
                isBuffering = true
                exoPlayer.setMediaItem(MediaItem.fromUri(activeUrl))
                exoPlayer.prepare()
                if (resumePosition > 1_000L) {
                    exoPlayer.seekTo(resumePosition)
                }
                exoPlayer.playWhenReady = true
            }
        }

        LaunchedEffect(exoPlayer, isPlaying) {
            while (true) {
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (exoPlayer.duration > 0L) durationMs = exoPlayer.duration
                delay(250L)
            }
        }

        LaunchedEffect(showControls, isPlaying, hudInteractionNonce) {
            if (showControls && isPlaying) {
                delay(3_500L)
                showControls = false
            }
        }

        val hudAlphaState = animateFloatAsState(
            targetValue = if (showControls || !isPlaying || playbackFailed) 1f else 0f,
            animationSpec = tween(220),
            label = "MvHudAlpha",
        )

        val metaText = remember(state.mv.artist, state.mv.publishDate) {
            listOfNotNull(
                state.mv.artist.takeIf { it.isNotBlank() },
                state.mv.publishDate.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
        }
        val qualities = state.streamUrls?.qualities.orEmpty()
        val closeDesc = stringResource(R.string.mv_close)
        val enterFullscreenDesc = stringResource(R.string.mv_enter_fullscreen)
        val exitFullscreenDesc = stringResource(R.string.mv_exit_fullscreen)
        val controlsVisible = showControls || !isPlaying || playbackFailed

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0D)),
        ) {
            // ── 可被液态玻璃真实采样的媒体底层（背景光晕 + 共享 TextureView 视频画布） ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(mediaBackdrop)
                    .trackBackdropPosition(mediaBackdrop)
                    .background(
                        if (isLandscape) {
                            Brush.verticalGradient(listOf(Color.Black, Color.Black))
                        } else {
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF1A1B24), Color(0xFF0B0B10), Color(0xFF161822)),
                            )
                        },
                    )
                    .then(
                        if (isLandscape) Modifier else Modifier.statusBarsPadding().navigationBarsPadding(),
                    ),
            ) {
                // ── 单一共享视频画布：横竖屏切换复用同一 TextureView，不断流、不黑闪 ──
                Box(
                    modifier = (
                        if (isLandscape) {
                            Modifier.fillMaxSize()
                        } else {
                            Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(videoShape)
                                .homeArtworkBorder(videoShape)
                        }
                        )
                        .background(if (isLandscape) Color.Black else Color(0xFF141418))
                        .pointerInput(exoPlayer) {
                            detectTapGestures(
                                onTap = {
                                    showControls = !showControls
                                    hudInteractionNonce++
                                },
                                onDoubleTap = { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val fraction = offset.x / w
                                    when {
                                        fraction < 0.35f || fraction > 0.65f -> {
                                            val side = if (fraction < 0.35f) -1 else 1
                                            val now = System.currentTimeMillis()
                                            val stacked = side == seekRippleSide && now - lastSeekTapMs < 750L
                                            seekRippleSide = side
                                            seekAccumulatedSec = if (stacked) seekAccumulatedSec + 10 else 10
                                            lastSeekTapMs = now
                                            seekRippleNonce++
                                            val dur = exoPlayer.duration.takeIf { it > 0L } ?: latestDurationMs
                                            val target = (exoPlayer.currentPosition + side * 10_000L).let { raw ->
                                                if (dur > 0L) raw.coerceIn(0L, dur) else raw.coerceAtLeast(0L)
                                            }
                                            exoPlayer.seekTo(target)
                                            positionMs = target
                                            hudInteractionNonce++
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        else -> {
                                            hudInteractionNonce++
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                        }
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (!activeUrl.isNullOrBlank() && !playbackFailed) {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).also { tv ->
                                    exoPlayer.setVideoTextureView(tv)
                                    tv.addOnLayoutChangeListener(
                                        View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                                            applyCenterFitMatrix(
                                                view as TextureView,
                                                latestVideoWidth,
                                                latestVideoHeight,
                                            )
                                        },
                                    )
                                }
                            },
                            update = { tv ->
                                applyCenterFitMatrix(tv, videoWidth, videoHeight)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (seekRippleSide != 0) {
                        MvSeekRippleOverlay(
                            side = seekRippleSide,
                            seconds = seekAccumulatedSec,
                            isLandscape = isLandscape,
                            alphaProvider = { seekRippleAlpha.value },
                            popProvider = { seekRipplePop.value },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (state.loading || (isBuffering && !playbackFailed && state.error == null)) {
                        IanProgressIndicator(color = Color.White, size = 28.dp)
                    } else if (state.error != null || playbackFailed) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            SfIcon(
                                systemName = "exclamationmark.triangle",
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.72f),
                                size = 34.dp,
                            )
                            Text(
                                text = stringResource(R.string.mv_stream_failed),
                                style = IosTypography.subheadline,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            GlasmioButton(
                                onClick = onRetry,
                                size = GlasmioButtonSize.Small,
                            ) {
                                Text(stringResource(R.string.sheet_music_retry))
                            }
                        }
                    }
                }
            }

            // ── 前景液态玻璃 HUD 容器（独立于 mediaBackdrop，杜绝自采样） ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isLandscape) Modifier else Modifier.statusBarsPadding().navigationBarsPadding(),
                    ),
            ) {

            // ── 中央液态玻璃播放/暂停浮球（零组合期重组） ──
            if (!state.loading && !isBuffering && state.error == null && !playbackFailed) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer { alpha = hudAlphaState.value }
                        .size(if (isLandscape) 68.dp else 62.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (controlsVisible) {
                        GlassSurface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                hudInteractionNonce++
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                            emphasis = GlassEmphasis.Regular,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            backdrop = theaterBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                SfIcon(
                                    systemName = if (isPlaying) "pause.fill" else "play.fill",
                                    contentDescription = null,
                                    tint = Color.White,
                                    size = if (isLandscape) 26.dp else 24.dp,
                                )
                            }
                        }
                    }
                }
            }

            // ── 顶部与底部 HUD（横屏随点击淡入/淡出，竖屏常驻上下影院留白区） ──
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (isLandscape) {
                            Modifier.graphicsLayer { alpha = hudAlphaState.value }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (isLandscape && controlsVisible) {
                    // 横屏上下渐隐暗幕，确保文字与进度条在亮画面下也清晰可读
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(104.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent),
                                ),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(136.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f)),
                                ),
                            ),
                    )
                }

                // ── 顶部液态玻璃操作栏 ──
                if (!isLandscape || controlsVisible) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .then(if (isLandscape) Modifier.displayCutoutPadding() else Modifier)
                            .padding(
                                horizontal = if (isLandscape) 20.dp else 16.dp,
                                vertical = if (isLandscape) 14.dp else 12.dp,
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val canExitForcedLandscape = userForcedLandscape && isLandscape
                            GlassSurface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (canExitForcedLandscape) exitLandscape() else onDismiss()
                                },
                                emphasis = GlassEmphasis.Regular,
                                style = GlassSurfaceStyle.Navigation,
                                shape = Capsule(),
                                backdrop = theaterBackdrop,
                                nativeNavigationFlex = true,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    SfIcon(
                                        systemName = if (canExitForcedLandscape) "chevron.left" else "xmark",
                                        contentDescription = if (canExitForcedLandscape) exitFullscreenDesc else closeDesc,
                                        tint = Color.White,
                                        size = 16.dp,
                                    )
                                }
                            }

                            if (isLandscape) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = state.mv.title,
                                        style = IosTypography.headline,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (metaText.isNotBlank()) {
                                        Text(
                                            text = metaText,
                                            style = IosTypography.caption1,
                                            color = Color.White.copy(alpha = 0.72f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.activeQualityLabel.isNotBlank()) {
                                GlassSurface(
                                    emphasis = GlassEmphasis.Regular,
                                    style = GlassSurfaceStyle.Navigation,
                                    shape = Capsule(),
                                    backdrop = theaterBackdrop,
                                    modifier = Modifier.height(34.dp),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = state.activeQualityLabel,
                                            style = IosTypography.caption1,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }

                            GlassSurface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    hudInteractionNonce++
                                    if (isLandscape) onDismiss() else enterLandscape()
                                },
                                emphasis = GlassEmphasis.Regular,
                                style = GlassSurfaceStyle.Navigation,
                                shape = Capsule(),
                                backdrop = theaterBackdrop,
                                nativeNavigationFlex = true,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    SfIcon(
                                        systemName = if (isLandscape) {
                                            "xmark"
                                        } else {
                                            "arrow.up.left.and.arrow.down.right"
                                        },
                                        contentDescription = if (isLandscape) closeDesc else enterFullscreenDesc,
                                        tint = Color.White,
                                        size = 16.dp,
                                    )
                                }
                            }
                        }
                    }
                }

                // ── 底部信息 + 进度条 + 多清晰度胶囊切换 + 横竖屏按钮 ──
                if (!isLandscape || controlsVisible) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .then(if (isLandscape) Modifier.displayCutoutPadding() else Modifier)
                            .padding(
                                horizontal = if (isLandscape) 20.dp else 16.dp,
                                vertical = if (isLandscape) 12.dp else 12.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 12.dp),
                    ) {
                        if (!isLandscape) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = state.mv.title,
                                    style = IosTypography.title3,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (metaText.isNotBlank()) {
                                    Text(
                                        text = metaText,
                                        style = IosTypography.subheadline,
                                        color = Color.White.copy(alpha = 0.68f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (durationMs > 0L) {
                            val fraction = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                GlasmioSlider(
                                    value = fraction,
                                    onValueChange = { f ->
                                        val target = (f * durationMs).toLong()
                                        positionMs = target
                                        hudInteractionNonce++
                                        exoPlayer.seekTo(target)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = formatMs(positionMs),
                                        style = IosTypography.caption1,
                                        color = Color.White.copy(alpha = 0.65f),
                                    )
                                    Text(
                                        text = formatMs(durationMs),
                                        style = IosTypography.caption1,
                                        color = Color.White.copy(alpha = 0.65f),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (qualities.size > 1) {
                                LazyRow(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    itemsIndexed(qualities) { index, label ->
                                        val selected = index == state.selectedQualityIndex
                                        GlassSurface(
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                hudInteractionNonce++
                                                onSelectQuality(index)
                                            },
                                            emphasis = GlassEmphasis.Regular,
                                            style = GlassSurfaceStyle.Navigation,
                                            shape = Capsule(),
                                            navigationSurfaceColor = if (selected) {
                                                colors.accent.copy(alpha = 0.34f)
                                            } else {
                                                Color.Unspecified
                                            },
                                            backdrop = theaterBackdrop,
                                            nativeNavigationFlex = true,
                                            modifier = Modifier.height(34.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = label.ifBlank { "#${index + 1}" },
                                                    style = IosTypography.caption1,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }

                            if (userForcedLandscape && isLandscape) {
                                Spacer(Modifier.size(12.dp))
                                GlassSurface(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        hudInteractionNonce++
                                        exitLandscape()
                                    },
                                    emphasis = GlassEmphasis.Regular,
                                    style = GlassSurfaceStyle.Navigation,
                                    shape = Capsule(),
                                    backdrop = theaterBackdrop,
                                    nativeNavigationFlex = true,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        SfIcon(
                                            systemName = "arrow.down.right.and.arrow.up.left",
                                            contentDescription = exitFullscreenDesc,
                                            tint = Color.White,
                                            size = 16.dp,
                                        )
                                    }
                                }
                            }
                        }

                        if (!isLandscape) {
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun applyCenterFitMatrix(view: TextureView, videoWidth: Int, videoHeight: Int) {
    val vw = view.width.toFloat()
    val vh = view.height.toFloat()
    if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return
    val viewAspect = vw / vh
    val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (videoAspect > viewAspect) {
        scaleX = 1f
        scaleY = viewAspect / videoAspect
    } else {
        scaleX = videoAspect / viewAspect
        scaleY = 1f
    }
    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, vw / 2f, vh / 2f)
    }
    view.setTransform(matrix)
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

/**
 * MV 双击快进/快退液态弧光波纹层：
 * - 零组合期动画状态读取，全部缩放、位移与透明度延迟到 `drawBehind` / `graphicsLayer`；
 * - 横屏自动避开挖孔安全区；三枚箭头错相位流动，叠加带主色微光的液态胶囊数字提示。
 */
@Composable
private fun MvSeekRippleOverlay(
    side: Int,
    seconds: Int,
    isLandscape: Boolean,
    alphaProvider: () -> Float,
    popProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val isForward = side > 0
    val alignment = if (isForward) Alignment.CenterEnd else Alignment.CenterStart
    val labelText = if (isForward) "+${seconds}s" else "−${seconds}s"
    val iconName = if (isForward) "chevron.right" else "chevron.left"

    Box(
        modifier = modifier
            .graphicsLayer { alpha = alphaProvider().coerceIn(0f, 1f) }
            .drawBehind {
                val progress = alphaProvider().coerceIn(0f, 1f)
                val centerX = if (isForward) size.width * 0.92f else size.width * 0.08f
                val radius = size.height * (0.68f + 0.14f * (1f - progress))
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color.White.copy(alpha = 0.22f),
                            0.55f to Color.White.copy(alpha = 0.08f),
                            1f to Color.Transparent,
                        ),
                        center = Offset(centerX, size.height * 0.5f),
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset(centerX, size.height * 0.5f),
                )
            },
        contentAlignment = alignment,
    ) {
        Column(
            modifier = Modifier
                .then(if (isLandscape) Modifier.displayCutoutPadding() else Modifier)
                .padding(horizontal = if (isLandscape) 56.dp else 30.dp)
                .graphicsLayer {
                    val pop = popProvider()
                    scaleX = pop
                    scaleY = pop
                    translationX = (if (isForward) 1f else -1f) * (1f - pop.coerceAtMost(1.2f)) * 18.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy((-4).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in 0..2) {
                    val order = if (isForward) i else (2 - i)
                    val chevronAlpha = 0.42f + 0.29f * order
                    SfIcon(
                        systemName = iconName,
                        contentDescription = null,
                        tint = Color.White,
                        size = 16.dp,
                        modifier = Modifier.graphicsLayer {
                            val pop = popProvider().coerceIn(0f, 1.3f)
                            alpha = (chevronAlpha * (0.55f + 0.45f * pop)).coerceIn(0f, 1f)
                            translationX = (if (isForward) 1f else -1f) * (pop - 0.72f) * (4f + order * 3.5f).dp.toPx()
                        },
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(Capsule())
                    .background(Color.Black.copy(alpha = 0.44f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.20f), Capsule())
                    .padding(horizontal = 14.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelText,
                    style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
