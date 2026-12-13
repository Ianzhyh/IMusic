package com.ianmusica.android.ui.main

import android.graphics.Matrix
import android.view.TextureView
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.ianmusica.android.playback.AlbumPalette
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop

/**
 * Apple Music 风格播放页动态封面背景（QQ 音乐动态封面视频循环）：
 * - 底层常驻 [CoverBlurBackground] 作为瞬时底布与无动态封面 / 弱网 / 仅 Wi-Fi 限流时的无缝回退；
 * - 独立静音 [ExoPlayer]（不抢占音频焦点、`REPEAT_MODE_ONE`）渲染至 `TextureView`（CenterCrop），
 *   完美兼容 Glasmio `layerBackdrop` 液态玻璃折射，彻底规避 `SurfaceView` 打孔黑框；
 * - 仅在首帧渲染回调 `onRenderedFirstFrame` 触发后，以零重组 `graphicsLayer { alpha = ... }` 淡入；
 * - 播放器收起（`isVisible = false`）或音乐暂停时自动暂停解码，离开组合即彻底 `release()` 不残留 Codec。
 */
@OptIn(UnstableApi::class)
@Composable
fun DynamicCoverBackground(
    songMid: String,
    albumMid: String,
    coverUrl: String,
    palette: AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    isPlaying: Boolean,
    isVisible: Boolean,
    backdrop: LayerBackdrop,
    resolveMediaUri: suspend (songMid: String, albumMid: String, coverUrl: String) -> String?,
    modifier: Modifier = Modifier,
    behindLyrics: Boolean = false,
) {
    val context = LocalContext.current

    var activeMediaUri by remember { mutableStateOf<String?>(null) }
    var firstFrameRendered by remember { mutableStateOf(false) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }

    // 切歌或打开播放器时解析当前歌曲的动态封面（内部带内存 LRU + 本地 64MB 磁盘缓存 + Wi-Fi 守卫）
    LaunchedEffect(songMid, albumMid, coverUrl, isVisible) {
        if (!isVisible || (songMid.isBlank() && albumMid.isBlank() && coverUrl.isBlank())) {
            return@LaunchedEffect
        }
        firstFrameRendered = false
        val resolved = runCatching { resolveMediaUri(songMid, albumMid, coverUrl) }.getOrNull()
        activeMediaUri = resolved
    }

    // 仅在播放器可见且已拿到动态封面地址时持有 ExoPlayer；收起后彻底释放解码器不残留
    val shouldAttachPlayer = isVisible && !activeMediaUri.isNullOrBlank()

    val videoAlphaState = animateFloatAsState(
        targetValue = if (shouldAttachPlayer && firstFrameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 520),
        label = "DynamicCoverFadeAlpha",
    )

    val lyricsScrimAlphaState = animateFloatAsState(
        targetValue = if (behindLyrics) 0.46f else 0.22f,
        animationSpec = tween(durationMillis = 420),
        label = "DynamicCoverLyricsScrim",
    )

    val topVignette = remember {
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.42f),
            0.28f to Color.Transparent,
            0.62f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.72f),
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        // 底层：原生 CoverBlurBackground（自带 layerBackdrop，未就绪或无动态封面时自然托底）
        CoverBlurBackground(
            coverUrl = coverUrl,
            palette = palette,
            driftSpeed = driftSpeed,
            colorIntensity = colorIntensity,
            backdrop = backdrop,
            behindLyrics = behindLyrics,
        )

        if (shouldAttachPlayer) {
            val exoPlayer = remember(context) {
                ExoPlayer.Builder(context).build().apply {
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
                        android.util.Log.w("DynamicCover", "动态封面播放失败，自动回退封面虚化", error)
                        firstFrameRendered = false
                        activeMediaUri = null
                    }
                }
                exoPlayer.addListener(listener)
                onDispose {
                    exoPlayer.removeListener(listener)
                    exoPlayer.release()
                }
            }

            LaunchedEffect(exoPlayer, activeMediaUri) {
                val uri = activeMediaUri ?: return@LaunchedEffect
                firstFrameRendered = false
                exoPlayer.setMediaItem(MediaItem.fromUri(uri))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = isPlaying && isVisible
            }

            LaunchedEffect(exoPlayer, isPlaying, isVisible) {
                exoPlayer.playWhenReady = isPlaying && isVisible
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = videoAlphaState.value }
                    .layerBackdrop(backdrop),
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            isOpaque = false
                            exoPlayer.setVideoTextureView(this)
                        }
                    },
                    update = { tv ->
                        applyCenterCropMatrix(tv, videoWidth, videoHeight)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                // Apple Music 标志性上下电影暗角 + 歌词态深色压暗层（零组合期重组）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(topVignette),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = lyricsScrimAlphaState.value }
                        .background(Color.Black),
                )
            }
        }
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
