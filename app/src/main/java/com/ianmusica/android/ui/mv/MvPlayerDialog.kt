package com.ianmusica.android.ui.mv

import android.graphics.Matrix
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.ianmusica.android.R
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.homeArtworkBorder
import com.kyant.capsule.ContinuousRoundedRectangle
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioSlider
import kotlinx.coroutines.delay

/**
 * Apple TV / Apple Music 风格全屏 MV 影院播放弹层：
 * - 独立 ExoPlayer + TextureView（不打孔穿透液态玻璃浮控，退出即彻底 release 释放硬解）；
 * - 顶部与视频区浮层全部使用原生 Glasmio `GlassSurface` 液态玻璃胶囊；
 * - 支持多清晰度无缝切源（保留当前播放进度）、点按呼出/隐藏 HUD、拖条精准寻址。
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
        BackHandler(onBack = onDismiss)

        val context = LocalContext.current
        val colors = LocalGlassColors.current
        val haptics = LocalHapticFeedback.current
        val theaterBackdrop = rememberCanvasBackdrop { drawRect(Color(0xFF0A0A0D)) }
        val videoShape = remember { ContinuousRoundedRectangle(20.dp) }

        var showControls by remember { mutableStateOf(true) }
        var isPlaying by remember { mutableStateOf(true) }
        var isBuffering by remember { mutableStateOf(true) }
        var positionMs by remember { mutableLongStateOf(0L) }
        var durationMs by remember { mutableLongStateOf(0L) }
        var playbackFailed by remember { mutableStateOf(false) }
        var videoWidth by remember { mutableStateOf(16) }
        var videoHeight by remember { mutableStateOf(9) }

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

        LaunchedEffect(showControls, isPlaying) {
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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF0E0E12), Color.Black, Color(0xFF0A0A0D)),
                    ),
                )
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // ── 顶部液态玻璃操作栏 ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassSurface(
                        onClick = onDismiss,
                        emphasis = GlassEmphasis.Regular,
                        style = GlassSurfaceStyle.Navigation,
                        shape = Capsule(),
                        backdrop = theaterBackdrop,
                        nativeNavigationFlex = true,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SfIcon(
                                systemName = "xmark",
                                contentDescription = stringResource(R.string.mv_close),
                                tint = Color.White,
                                size = 16.dp,
                            )
                        }
                    }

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
                }

                // ── 中央 16:9 影院视频画布 ──
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(videoShape)
                        .background(Color(0xFF141418))
                        .homeArtworkBorder(videoShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { showControls = !showControls },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!activeUrl.isNullOrBlank() && !playbackFailed) {
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).also { tv ->
                                    exoPlayer.setVideoTextureView(tv)
                                }
                            },
                            update = { tv ->
                                applyCenterFitMatrix(tv, videoWidth, videoHeight)
                            },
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
                    } else {
                        // 中央液态玻璃播放/暂停浮球（零组合期重组）
                        Box(
                            modifier = Modifier
                                .graphicsLayer { alpha = hudAlphaState.value }
                                .size(62.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (showControls || !isPlaying) {
                                GlassSurface(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                                            size = 24.dp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 底部信息 + 进度条 + 多清晰度胶囊切换 ──
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = state.mv.title,
                            style = IosTypography.title3,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            state.mv.artist.takeIf { it.isNotBlank() },
                            state.mv.publishDate.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                text = meta,
                                style = IosTypography.subheadline,
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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

                    val qualities = state.streamUrls?.qualities.orEmpty()
                    if (qualities.size > 1) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(qualities) { index, label ->
                                val selected = index == state.selectedQualityIndex
                                GlassSurface(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectQuality(index)
                                    },
                                    emphasis = GlassEmphasis.Regular,
                                    style = GlassSurfaceStyle.Navigation,
                                    shape = Capsule(),
                                    navigationSurfaceColor = if (selected) {
                                        colors.accent.copy(alpha = 0.28f)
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
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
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
