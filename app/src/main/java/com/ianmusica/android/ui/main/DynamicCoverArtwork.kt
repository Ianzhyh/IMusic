package com.ianmusica.android.ui.main

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
 * - 渲染至原生 `FeatheredTextureContainer` + `TextureView`（实时 `CenterCrop` 矩阵），
 *   当 `featherBottom = true` 时在 Android View 硬件离屏层 `dispatchDraw` 中直接以 `PorterDuff.Mode.DST_IN`
 *   执行真实视频通道羽化，彻底解决 Compose 外层 `BlendMode.DstIn` 无法遮罩 `AndroidView(TextureView)` 的硬截断问题；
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
    featherBottom: Boolean = false,
    onFirstFrameChange: (Boolean) -> Unit = {},
    onPlaybackFailed: () -> Unit = {},
) {
    val context = LocalContext.current
    val latestOnFirstFrame by rememberUpdatedState(onFirstFrameChange)
    val latestOnFailed by rememberUpdatedState(onPlaybackFailed)
    val activeCover = cover?.takeIf { isVisible && it.uri.isNotBlank() }

    var firstFrameRendered by remember(activeCover?.uri) { mutableStateOf(false) }
    var videoWidth by remember(activeCover?.uri) { mutableIntStateOf(0) }
    var videoHeight by remember(activeCover?.uri) { mutableIntStateOf(0) }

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
        // 限制动态封面 HLS 最高选流分辨率（1080×1440 / 3.5Mbps），显著加快蜂窝/Wi-Fi 起播并避免 4K 硬件解码器卡顿
        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .setMaxVideoSize(1080, 1440)
                .setMaxVideoBitrate(3_500_000)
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
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("DynamicCover", "动态封面解码失败，自动回退静态高清封面", error)
                firstFrameRendered = false
                latestOnFailed()
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            latestOnFirstFrame(false)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, activeCover.uri, activeCover.isHls) {
        firstFrameRendered = false
        val mediaItem = MediaItem.fromUri(activeCover.uri)
        if (activeCover.isHls) {
            val dataSourceFactory = DefaultHttpDataSource.Factory()
                .setUserAgent("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36")
                .setConnectTimeoutMs(8_000)
                .setReadTimeoutMs(10_000)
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
                FeatheredTextureContainer(ctx).apply {
                    this.featherBottom = featherBottom
                    val tv = TextureView(ctx).apply {
                        isOpaque = false
                        exoPlayer.setVideoTextureView(this)
                        addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                            val textureView = v as TextureView
                            val dims = textureView.tag as? Long ?: return@addOnLayoutChangeListener
                            val w = (dims shr 32).toInt()
                            val h = (dims and 0xFFFFFFFFL).toInt()
                            applyCenterCropMatrix(textureView, w, h)
                        }
                    }
                    addView(
                        tv,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                        ),
                    )
                    textureView = tv
                }
            },
            update = { container ->
                container.featherBottom = featherBottom
                val tv = container.textureView ?: return@AndroidView
                tv.tag = (videoWidth.toLong() shl 32) or (videoHeight.toLong() and 0xFFFFFFFFL)
                applyCenterCropMatrix(tv, videoWidth, videoHeight)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * 原生 Android 硬件层羽化容器：
 * 将 `TextureView` 包裹在独立的 `LAYER_TYPE_HARDWARE` 容器内，并在 `dispatchDraw` 中通过
 * `saveLayer + PorterDuff.Mode.DST_IN` 对视频帧直接执行垂直透明通道渐隐，
 * 使 3:4 与 1:1 贴顶全宽动态封面底边与静态封面同样丝滑融入任意动态流光背景。
 */
private class FeatheredTextureContainer(context: Context) : FrameLayout(context) {
    var textureView: TextureView? = null
    var featherBottom: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                setLayerType(if (value) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE, null)
                invalidate()
            }
        }

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private var lastShaderHeight = -1

    init {
        setWillNotDraw(false)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (!featherBottom || width <= 0 || height <= 0) {
            super.dispatchDraw(canvas)
            return
        }
        if (lastShaderHeight != height) {
            lastShaderHeight = height
            maskPaint.shader = LinearGradient(
                0f,
                0f,
                0f,
                height.toFloat(),
                intArrayOf(
                    android.graphics.Color.BLACK,
                    android.graphics.Color.BLACK,
                    0x70000000,
                    android.graphics.Color.TRANSPARENT,
                ),
                floatArrayOf(0.0f, 0.62f, 0.86f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        }
        val saveCount = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.dispatchDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), maskPaint)
        canvas.restoreToCount(saveCount)
    }
}

/**
 * Apple Music 贴顶全宽沉浸动态封面容器（3:4 与 1:1 动态封面统一构图）：
 * - 从状态栏最顶端边缘到边缘铺满上半屏（`CenterCrop` 自动裁切无黑带），顶部叠加柔和状态栏可读性暗影；
 * - 底部由原生 [FeatheredTextureContainer] 在硬件层执行 `DST_IN` 羽化，无缝融入播放器流光背景。
 */
@Composable
fun AppleMusicFullBleedDynamicCover(
    cover: ResolvedDynamicCover?,
    isPlaying: Boolean,
    isVisible: Boolean,
    hideForMorphProvider: () -> Boolean = { false },
    alphaProvider: () -> Float,
    onFirstFrameChange: (Boolean) -> Unit,
    onPlaybackFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topReadabilityScrim = remember {
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.34f),
            0.22f to Color.Transparent,
        )
    }
    Box(
        modifier = modifier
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
            featherBottom = true,
            onFirstFrameChange = onFirstFrameChange,
            onPlaybackFailed = onPlaybackFailed,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(topReadabilityScrim),
        )
    }
}

/**
 * Apple Music 风格贴顶全宽沉浸静态封面层：
 * 无动态封面且用户开启「静态封面全屏沉浸」时，将高清专辑封面贴顶边缘到边缘铺满上半屏，
 * 顶部叠加状态栏可读暗影，底部采用与动态封面完全一致的 `0.62 -> 0.86 -> 1.0` 羽化曲线融入背景。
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

private fun applyCenterCropMatrix(view: TextureView, videoWidth: Int, videoHeight: Int) {
    val vw = view.width.toFloat()
    val vh = view.height.toFloat()
    if (vw <= 0f || vh <= 0f || videoWidth <= 0 || videoHeight <= 0) return
    val viewAspect = vw / vh
    val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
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
}
