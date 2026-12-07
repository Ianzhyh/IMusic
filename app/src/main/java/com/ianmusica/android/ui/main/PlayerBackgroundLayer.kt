package com.ianmusica.android.ui.main

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ianmusica.android.playback.AlbumPalette
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val DefaultNeutralPalette = AlbumPalette(
    primary = Color(0xFF33274D),
    secondary = Color(0xFF1F1B33),
    tertiary = Color(0xFF472F5E),
    base = Color(0xFF111018),
)

/**
 * 播放页「流体光晕」氛围背景（对齐 MeiloX `AmbientBackground`）：
 * - API 31+ 通过 `RenderEffect.createBlurEffect(100.dp, MIRROR)` 将 4 颗封面主色光斑柔化成丝滑流体氛围；
 * - API <31 自动回退为多相位径向渐变；
 * - 歌词展开时（[behindLyrics] = true）柔和加深底衬，确保白字歌词通透可读。
 */
@Composable
fun PlayerBackgroundLayer(
    backdrop: LayerBackdrop,
    palette: AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    modifier: Modifier = Modifier,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette

    val primary by animateColorAsState(current.primary, tween(900), label = "ambientPrimary")
    val secondary by animateColorAsState(current.secondary, tween(900), label = "ambientSecondary")
    val tertiary by animateColorAsState(current.tertiary, tween(900), label = "ambientTertiary")
    val base by animateColorAsState(current.base, tween(900), label = "ambientBase")
    val lyricsDarken by animateFloatAsState(
        targetValue = if (behindLyrics) 0.22f else 0.06f,
        animationSpec = tween(420),
        label = "ambientLyricsDarken",
    )

    val speedFactor = if (driftSpeed <= 0.01f) 0f else 1f / driftSpeed
    val transition = rememberInfiniteTransition(label = "bg_drift")

    val phase1: State<Float> = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((15_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase1",
    )
    val phase2: State<Float> = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((21_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase2",
    )
    val phase3: State<Float> = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((26_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase3",
    )

    val density = LocalDensity.current
    val blurEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(density) {
            val radius = with(density) { 100.dp.toPx() }
            RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.MIRROR).asComposeRenderEffect()
        }
    } else null

    val intensity = colorIntensity.coerceIn(0f, 1.35f)

    Box(modifier = modifier.fillMaxSize().layerBackdrop(backdrop)) {
        Box(Modifier.fillMaxSize().background(base))

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (blurEffect != null) {
                        renderEffect = blurEffect
                        scaleX = 1.3f
                        scaleY = 1.3f
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val p1 = phase1.value
            val p2 = phase2.value
            val p3 = phase3.value
            val a1 = (0.80f * intensity).coerceIn(0f, 1f)
            val a2 = (0.72f * intensity).coerceIn(0f, 1f)
            val a3 = (0.62f * intensity).coerceIn(0f, 1f)

            val c1 = Offset(w * (0.28f + 0.30f * cos(p1.toDouble()).toFloat()), h * (0.28f + 0.24f * sin(p1.toDouble()).toFloat()))
            val c2 = Offset(w * (0.72f + 0.30f * cos(p2 + PI).toFloat()), h * (0.45f + 0.26f * sin(p2 + PI).toFloat()))
            val c3 = Offset(w * (0.48f + 0.34f * cos(p3 + PI / 2).toFloat()), h * (0.74f + 0.24f * sin(p3 + PI / 2).toFloat()))
            val c4 = Offset(w * (0.78f + 0.18f * sin(p1.toDouble()).toFloat()), h * (0.22f + 0.28f * cos(p3.toDouble()).toFloat()))

            if (blurEffect != null) {
                drawCircle(primary.copy(alpha = a1), radius = w * 0.72f, center = c1)
                drawCircle(secondary.copy(alpha = a2), radius = w * 0.78f, center = c2)
                drawCircle(tertiary.copy(alpha = a3), radius = w * 0.62f, center = c3)
                drawCircle(primary.copy(alpha = a3 * 0.85f), radius = w * 0.56f, center = c4)
            } else {
                val radius = maxOf(w, h) * 0.58f
                drawCircle(Brush.radialGradient(listOf(primary.copy(alpha = a1), Color.Transparent), c1, radius), radius, c1)
                drawCircle(Brush.radialGradient(listOf(secondary.copy(alpha = a2), Color.Transparent), c2, radius), radius, c2)
                drawCircle(Brush.radialGradient(listOf(tertiary.copy(alpha = a3), Color.Transparent), c3, radius), radius, c3)
            }
        }

        // 柔和纵向渐变暗角 + 歌词可读性衬底
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = lyricsDarken * 0.75f),
                        0.45f to Color.Black.copy(alpha = 0.10f + lyricsDarken),
                        1.0f to Color.Black.copy(alpha = (0.52f + lyricsDarken).coerceAtMost(0.76f)),
                    ),
                ),
        )
    }
}

/**
 * 播放页「封面虚化」背景：
 * - 将当前专辑封面全屏铺满并通过硬件 56dp 镜像高斯模糊虚化；
 * - 轻微呼吸缩放与缓慢漂移，配合色彩饱和度调节与深邃暗角，呈现经典音乐播放器的沉浸氛围。
 */
@Composable
fun CoverBlurBackground(
    coverUrl: String,
    palette: AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette
    val base by animateColorAsState(current.base, tween(800), label = "coverBlurBase")
    val primary by animateColorAsState(current.primary, tween(800), label = "coverBlurPrimary")
    val lyricsDarken by animateFloatAsState(
        targetValue = if (behindLyrics) 0.28f else 0.14f,
        animationSpec = tween(420),
        label = "coverBlurLyricsDarken",
    )

    val density = LocalDensity.current
    val blurEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(density) {
            val radius = with(density) { 56.dp.toPx() }
            RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.MIRROR).asComposeRenderEffect()
        }
    } else null

    val animateMotion = driftSpeed > 0.01f
    val speedFactor = if (!animateMotion) 1f else (1f / driftSpeed).coerceIn(0.35f, 3f)
    val transition = if (animateMotion) rememberInfiniteTransition(label = "cover_blur_motion") else null
    val breath = transition?.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((22_000 * speedFactor).toInt().coerceIn(4_000, 60_000), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "coverBreath",
    )

    val saturation = (0.75f + 0.55f * colorIntensity.coerceIn(0f, 1.5f)).coerceIn(0.25f, 1.65f)
    val saturationFilter = remember(saturation) {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) })
    }

    Box(modifier = modifier.fillMaxSize().layerBackdrop(backdrop)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(primary.copy(alpha = 0.55f), base)),
                ),
        )

        if (coverUrl.isNotBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = saturationFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val theta = breath?.value ?: 0f
                        val breatheScale = 1.24f + 0.04f * sin(theta.toDouble()).toFloat()
                        scaleX = breatheScale
                        scaleY = breatheScale
                        translationX = size.width * 0.025f * cos(theta.toDouble()).toFloat()
                        translationY = size.height * 0.02f * sin(theta.toDouble()).toFloat()
                        if (blurEffect != null) {
                            renderEffect = blurEffect
                        }
                    },
            )
        }

        // 柔和深层暗角，保障白色歌词与毛玻璃控件的高对比可读性
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.22f + lyricsDarken * 0.6f),
                        0.45f to Color.Black.copy(alpha = 0.24f + lyricsDarken),
                        1.0f to Color.Black.copy(alpha = (0.58f + lyricsDarken).coerceAtMost(0.84f)),
                    ),
                ),
        )
    }
}

/**
 * 播放页「极光丝带」背景：
 * - 多层半透明径向光带异步漂移，无重型 RenderEffect 模糊开销，全机型满帧丝滑；
 * - 色彩清透富有流动极光感，视觉上与流光网格和流体光晕形成鲜明层次。
 */
@Composable
fun AuroraRibbonBackground(
    palette: AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette
    val primary by animateColorAsState(current.primary, tween(900), label = "auroraPrimary")
    val secondary by animateColorAsState(current.secondary, tween(900), label = "auroraSecondary")
    val tertiary by animateColorAsState(current.tertiary, tween(900), label = "auroraTertiary")
    val base by animateColorAsState(current.base, tween(900), label = "auroraBase")
    val lyricsDarken by animateFloatAsState(
        targetValue = if (behindLyrics) 0.24f else 0.08f,
        animationSpec = tween(420),
        label = "auroraLyricsDarken",
    )

    val speedFactor = if (driftSpeed <= 0.01f) 0f else (1f / driftSpeed).coerceIn(0.3f, 4f)
    val transition = rememberInfiniteTransition(label = "aurora_drift")
    val wave1 = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((14_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "auroraWave1",
    )
    val wave2 = transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((20_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "auroraWave2",
    )
    val intensity = colorIntensity.coerceIn(0f, 1.45f)

    Box(modifier = modifier.fillMaxSize().layerBackdrop(backdrop)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val t1 = if (speedFactor == 0f) 0.4f else wave1.value
            val t2 = if (speedFactor == 0f) 1.2f else wave2.value

            drawRect(
                Brush.verticalGradient(
                    0f to base.copy(alpha = 1f),
                    0.5f to Color(0xFF0A0B12),
                    1f to Color(0xFF060609),
                ),
            )

            // 顶部极光幕
            val topCenter = Offset(
                w * (0.25f + 0.45f * (0.5f + 0.5f * cos(t1.toDouble()).toFloat())),
                h * (0.14f + 0.08f * sin(t2.toDouble()).toFloat()),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = (0.72f * intensity).coerceIn(0f, 0.95f)),
                        tertiary.copy(alpha = (0.34f * intensity).coerceIn(0f, 0.65f)),
                        Color.Transparent,
                    ),
                    center = topCenter,
                    radius = maxOf(w, h) * 0.62f,
                ),
                radius = maxOf(w, h) * 0.62f,
                center = topCenter,
            )

            // 中段对角流光带
            val midCenter = Offset(
                w * (0.75f - 0.42f * (0.5f + 0.5f * sin(t2.toDouble()).toFloat())),
                h * (0.48f + 0.14f * cos(t1.toDouble()).toFloat()),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        tertiary.copy(alpha = (0.62f * intensity).coerceIn(0f, 0.9f)),
                        secondary.copy(alpha = (0.28f * intensity).coerceIn(0f, 0.55f)),
                        Color.Transparent,
                    ),
                    center = midCenter,
                    radius = maxOf(w, h) * 0.58f,
                ),
                radius = maxOf(w, h) * 0.58f,
                center = midCenter,
            )

            // 底部沉稳余韵光晕
            val lowCenter = Offset(
                w * (0.38f + 0.28f * sin((t1 + t2).toDouble()).toFloat()),
                h * (0.82f - 0.08f * cos(t2.toDouble()).toFloat()),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        secondary.copy(alpha = (0.58f * intensity).coerceIn(0f, 0.85f)),
                        Color.Transparent,
                    ),
                    center = lowCenter,
                    radius = maxOf(w, h) * 0.55f,
                ),
                radius = maxOf(w, h) * 0.55f,
                center = lowCenter,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = lyricsDarken * 0.7f),
                        0.5f to Color.Black.copy(alpha = lyricsDarken),
                        1.0f to Color.Black.copy(alpha = (0.45f + lyricsDarken).coerceAtMost(0.78f)),
                    ),
                ),
        )
    }
}

/**
 * 播放页「经典深邃」静态封面微光背景（对应 MeiloX 静态节能模式）：
 * - 零持续动画开销，用封面提取的主色在纯黑基底上铺一层柔和的顶部辉光，
 *   适合专注阅读歌词与 OLED 屏幕极致省电。
 */
@Composable
fun StaticDeepBackground(
    palette: AlbumPalette?,
    colorIntensity: Float,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette
    val primary by animateColorAsState(current.primary, tween(800), label = "staticPrimary")
    val secondary by animateColorAsState(current.secondary, tween(800), label = "staticSecondary")
    val base by animateColorAsState(current.base, tween(800), label = "staticBase")
    val lyricsDarken by animateFloatAsState(
        targetValue = if (behindLyrics) 0.18f else 0.04f,
        animationSpec = tween(420),
        label = "staticLyricsDarken",
    )
    val intensity = colorIntensity.coerceIn(0f, 1.4f)

    Box(modifier = modifier.fillMaxSize().layerBackdrop(backdrop)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(
                Brush.verticalGradient(
                    0.0f to base,
                    0.55f to Color(0xFF0C0C10),
                    1.0f to Color(0xFF050507),
                ),
            )
            if (intensity > 0.01f) {
                val topGlow = Offset(w * 0.5f, h * 0.22f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = (0.46f * intensity).coerceIn(0f, 0.72f)),
                            secondary.copy(alpha = (0.18f * intensity).coerceIn(0f, 0.35f)),
                            Color.Transparent,
                        ),
                        center = topGlow,
                        radius = maxOf(w, h) * 0.68f,
                    ),
                    radius = maxOf(w, h) * 0.68f,
                    center = topGlow,
                )
            }
        }
        if (lyricsDarken > 0.01f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = lyricsDarken)))
        }
    }
}
