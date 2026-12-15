package com.ianmusica.android.ui.main

import android.app.ActivityManager
import android.content.Context
import android.graphics.Matrix
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.network.ResolvedDynamicCover
import com.ianmusica.android.ui.components.IanAsyncImage

/**
 * 轻量静音动态歌曲封面视频层（兼容 QQ 音乐本地缓存 MP4 与 Apple Music 公开 HLS `.m3u8` 流）：
 * - 独立静音 [ExoPlayer]（`handleAudioFocus = false`、`volume = 0f`、`REPEAT_MODE_ONE`），绝不抢占音频焦点；
 * - 渲染至 `TextureView`，并在 `onVideoSizeChanged`、`onRenderedFirstFrame`、`onLayoutChange` 与 `update`
 *   四处同步刷新 `CenterCrop` 矩阵（含像素宽高比校正）与 `invalidate()`，确保 1:1 / 3:4 任何比例首帧即铺满不畸变；
 * - 首帧前保底 `alpha >= 0.004f` 防止 HardwareRenderer 剔除图层造成 `onRenderedFirstFrame` 死锁，
 *   离开组合立即 `release()` 释放硬件解码器。
 */
@OptIn(UnstableApi::class)
@Composable
fun DynamicCoverVideoLayer(
    cover: ResolvedDynamicCover?,
    isPlaying: Boolean,
    isVisible: Boolean,
    modifier: Modifier = Modifier,
    onFirstFrameChange: (Boolean) -> Unit = {},
    onPlaybackFailed: () -> Unit = {},
    onPlaybackFailedWithReason: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val latestOnFirstFrame by rememberUpdatedState(onFirstFrameChange)
    val latestOnFailed by rememberUpdatedState(onPlaybackFailed)
    val latestOnFailedReason by rememberUpdatedState(onPlaybackFailedWithReason)
    val activeCover = cover?.takeIf { isVisible && it.uri.isNotBlank() }

    var firstFrameRendered by remember(activeCover?.uri) { mutableStateOf(false) }
    var videoWidth by remember(activeCover?.uri) { mutableIntStateOf(0) }
    var videoHeight by remember(activeCover?.uri) { mutableIntStateOf(0) }
    var pixelRatio by remember(activeCover?.uri) { mutableFloatStateOf(1f) }
    val textureViewHolder = remember { arrayOfNulls<TextureView>(1) }

    LaunchedEffect(activeCover?.uri, firstFrameRendered) {
        latestOnFirstFrame(activeCover != null && firstFrameRendered)
    }

    // 关键：Android HardwareRenderer 会直接剔除 alpha == 0f 的 RenderNode，
    // 导致 TextureView.onSurfaceTextureAvailable 永远不回调、ExoPlayer 永远没有 Surface，
    // onRenderedFirstFrame() 进而陷入死锁！保持最小 0.004f（≈1/255，肉眼不可见但强制挂载 SurfaceTexture）
    // 直至首帧就绪再平滑淡入到 1f，彻底杜绝黑帧与静默不可见。
    val videoAlphaState = animateFloatAsState(
        targetValue = if (activeCover != null && firstFrameRendered) 1f else 0.004f,
        animationSpec = tween(durationMillis = 420),
        label = "DynamicCoverVideoAlpha",
    )

    if (activeCover == null) return

    val exoPlayer = remember(context) {
        val isLowRam = (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.isLowRamDevice == true
        // 优先选择 8-bit H.264（avc1）避开部分安卓 SoC 硬件解码 Apple 10-bit HEVC（hvc1）失败/黑帧；
        // 标准/高配设备上限 1080×1440 / 5.5Mbps，低内存设备自适应收紧至 720×960 / 2.5Mbps 保流畅不降画质观感
        val maxW = if (isLowRam) 720 else 1080
        val maxH = if (isLowRam) 960 else 1440
        val maxBitrate = if (isLowRam) 2_500_000 else 5_500_000
        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setPreferredVideoMimeTypes(MimeTypes.VIDEO_H264)
                .setMaxVideoSize(maxW, maxH)
                .setMaxVideoBitrate(maxBitrate)
                .build()
        }
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .build()
            .apply {
                setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                playWhenReady = isPlaying && isVisible
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
                textureViewHolder[0]?.let { tv ->
                    val sz = exoPlayer.videoSize
                    if (sz.width > 0 && sz.height > 0) {
                        videoWidth = sz.width
                        videoHeight = sz.height
                        pixelRatio = sz.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
                        applyCenterCropMatrix(tv, sz.width, sz.height, pixelRatio)
                    }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                    pixelRatio = videoSize.pixelWidthHeightRatio.takeIf { it > 0f } ?: 1f
                    textureViewHolder[0]?.let { tv ->
                        applyCenterCropMatrix(tv, videoWidth, videoHeight, pixelRatio)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("DynamicCover", "动态封面解码失败，自动回退静态高清封面", error)
                firstFrameRendered = false
                val causeMsg = error.cause?.message?.take(48).orEmpty()
                val detail = if (causeMsg.isNotEmpty()) "${error.errorCodeName}: $causeMsg" else error.errorCodeName
                latestOnFailedReason(detail)
                latestOnFailed()
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            latestOnFirstFrame(false)
            textureViewHolder[0] = null
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, activeCover.uri, activeCover.isHls) {
        firstFrameRendered = false
        val mediaItem = MediaItem.fromUri(activeCover.uri)
        if (activeCover.isHls) {
            val dataSourceFactory = DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")
                .setConnectTimeoutMs(10_000)
                .setReadTimeoutMs(12_000)
                .setAllowCrossProtocolRedirects(true)
            val hlsSource = HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(mediaItem)
            exoPlayer.setMediaSource(hlsSource)
        } else {
            exoPlayer.setMediaItem(mediaItem)
        }
        exoPlayer.prepare()
        exoPlayer.playWhenReady = isPlaying && isVisible
    }

    LaunchedEffect(exoPlayer, isPlaying, isVisible) {
        exoPlayer.playWhenReady = isPlaying && isVisible
    }

    Box(
        modifier = modifier
            .graphicsLayer { alpha = videoAlphaState.value },
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    textureViewHolder[0] = this
                    exoPlayer.setVideoTextureView(this)
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        val tv = v as TextureView
                        val dims = tv.tag as? Long ?: return@addOnLayoutChangeListener
                        val w = (dims shr 32).toInt()
                        val h = (dims and 0xFFFFFFFFL).toInt()
                        applyCenterCropMatrix(tv, w, h, pixelRatio)
                    }
                }
            },
            update = { tv ->
                textureViewHolder[0] = tv
                tv.tag = (videoWidth.toLong() shl 32) or (videoHeight.toLong() and 0xFFFFFFFFL)
                applyCenterCropMatrix(tv, videoWidth, videoHeight, pixelRatio)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Apple Music 贴顶全宽沉浸动态封面容器（3:4 与 1:1 动态封面统一构图）：
 * - 在整屏容器内，视频占顶部 `0%..66%`（`CenterCrop` 自动铺满无黑带）；
 * - 针对 Android Vulkan HardwareRenderer 对 `TextureView` 外部 OES 纹理跳过 `DST_IN` 遮罩的硬件限制，
 *   采用 Apple Music 原生同款**连续色桥过渡带**：在整屏上方叠加一条贯穿 `0%..100%` 的单层平滑渐变，
 *   于视频底边 `66%` 处以专辑基色 [bridgeColor] `alpha = 1.0f` 精准合缝，向上柔和渐隐入视频、
 *   向下柔和渐隐回底层流光网格，在所有 GPU / ROM 上 100% 杜绝底边硬截断。
 */
@Composable
fun AppleMusicFullBleedDynamicCover(
    cover: ResolvedDynamicCover?,
    isPlaying: Boolean,
    isVisible: Boolean,
    bridgeColor: Color,
    hideForMorphProvider: () -> Boolean = { false },
    alphaProvider: () -> Float,
    onFirstFrameChange: (Boolean) -> Unit,
    onPlaybackFailed: () -> Unit,
    onPlaybackFailedWithReason: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val continuousScrim = remember(bridgeColor) {
        Brush.verticalGradient(
            0.00f to Color.Black.copy(alpha = 0.34f),
            0.16f to Color.Transparent,
            0.42f to Color.Transparent,
            0.52f to bridgeColor.copy(alpha = 0.34f),
            0.60f to bridgeColor.copy(alpha = 0.80f),
            0.655f to bridgeColor,
            0.675f to bridgeColor,
            0.76f to bridgeColor.copy(alpha = 0.54f),
            0.89f to Color.Transparent,
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                // 正常显示待首帧期间保底 0.004f 防止 RenderNode 剔除 TextureView；
                // 仅在播放器展开/收起 Shared Hero 交接帧允许完全隐去避免重影。
                val requested = alphaProvider().coerceIn(0f, 1f)
                alpha = if (hideForMorphProvider()) {
                    0f
                } else if (isVisible && cover != null) {
                    requested.coerceAtLeast(0.004f)
                } else {
                    requested
                }
            },
    ) {
        DynamicCoverVideoLayer(
            cover = cover,
            isPlaying = isPlaying,
            isVisible = isVisible,
            onFirstFrameChange = onFirstFrameChange,
            onPlaybackFailed = onPlaybackFailed,
            onPlaybackFailedWithReason = onPlaybackFailedWithReason,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.66f),
        )
        // 连续色桥层：覆盖 0..100% 并在 66% 边界处平滑过渡，所有 GPU 零硬截断
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(continuousScrim),
        )
    }
}

/**
 * Apple Music 风格贴顶全宽沉浸静态封面层：
 * 无动态封面且用户开启「静态封面全屏沉浸」时，将高清专辑封面贴顶边缘到边缘铺满上半屏，
 * 顶部叠加状态栏可读暗影，底部采用 `BlendMode.DstIn` 平滑羽化融入播放器流光背景。
 */
@Composable
fun AppleMusicFullBleedStaticCover(
    hdCoverUrl: String,
    alphaProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    if (hdCoverUrl.isBlank()) return
    val context = LocalContext.current
    val hdRequest = remember(hdCoverUrl, context) {
        ImageRequest.Builder(context)
            .data(hdCoverUrl)
            .size(1000, 1000)
            .precision(Precision.INEXACT)
            .memoryCacheKey("${hdCoverUrl}_1000_fb")
            .crossfade(true)
            .build()
    }
    val topReadabilityScrim = remember {
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.34f),
            0.22f to Color.Transparent,
        )
    }
    Box(
        modifier = modifier
            .graphicsLayer {
                alpha = alphaProvider().coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithCache {
                val featherMask = Brush.verticalGradient(
                    0.0f to Color.Black,
                    0.62f to Color.Black,
                    0.86f to Color.Black.copy(alpha = 0.44f),
                    1.0f to Color.Transparent,
                    endY = size.height,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = featherMask, blendMode = BlendMode.DstIn)
                }
            },
    ) {
        IanAsyncImage(
            model = hdRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(topReadabilityScrim),
        )
    }
}

private fun applyCenterCropMatrix(
    view: TextureView,
    videoWidth: Int,
    videoHeight: Int,
    pixelWidthHeightRatio: Float = 1f,
) {
    val vw = view.width.toFloat()
    val vh = view.height.toFloat()
    if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return
    val viewAspect = vw / vh
    val videoAspect = (videoWidth.toFloat() * pixelWidthHeightRatio) / videoHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (videoAspect > viewAspect) {
        scaleX = videoAspect / viewAspect
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewAspect / videoAspect
    }
    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, vw / 2f, vh / 2f)
    }
    view.setTransform(matrix)
    view.invalidate()
}
