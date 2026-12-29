package com.ianmusica.android.ui.main

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.playback.AlbumPalette
import com.ianmusica.android.ui.main.mesh.runMeshFrames
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

private val DefaultNeutralPalette = AlbumPalette(
    primary = Color(0xFF33274D),
    secondary = Color(0xFF1F1B33),
    tertiary = Color(0xFF472F5E),
    base = Color(0xFF111018),
)

/** 受控 30fps 背景时钟：暂停或播放页隐藏时彻底休眠 0fps，避免低端机后台/暂停仍 120Hz 空转。 */
@Composable
private fun rememberControlledBackgroundSeconds(
    isVisible: Boolean,
    isPlaying: Boolean,
    driftSpeed: Float,
): State<Float> {
    val elapsed = remember { mutableFloatStateOf(0f) }
    val active = isVisible && isPlaying && driftSpeed > 0.01f
    LaunchedEffect(active, driftSpeed) {
        if (!active) return@LaunchedEffect
        var lastNanos = 0L
        runMeshFrames(
            intervalNanos = 33_333_333L,
            needsAnimation = { true },
        ) { now ->
            if (lastNanos != 0L) {
                val dt = ((now - lastNanos).coerceIn(0L, 100_000_000L) / 1_000_000_000f) * driftSpeed
                elapsed.floatValue = (elapsed.floatValue + dt) % 3600f
            }
            lastNanos = now
        }
    }
    return elapsed
}

/**
 * 播放页「流体光晕」氛围背景：
 * - API 31+ 在 `0.25x` 降采样离屏层执行 100dp 等效镜像模糊（视觉完全一致，模糊像素降至 1/16）；
 * - 统一接入受控 30fps 时钟，暂停或不可见时 0fps 休眠；
 * - 全部色彩与暗角过渡下沉至绘制期，零组合期重组。
 */
@Composable
fun PlayerBackgroundLayer(
    backdrop: LayerBackdrop? = null,
    palette: AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    isVisible: Boolean = true,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette
    val primaryState = animateColorAsState(current.primary, tween(900), label = "ambientPrimary")
    val secondaryState = animateColorAsState(current.secondary, tween(900), label = "ambientSecondary")
    val tertiaryState = animateColorAsState(current.tertiary, tween(900), label = "ambientTertiary")
    val baseState = animateColorAsState(current.base, tween(900), label = "ambientBase")
    val lyricsDarkenState = animateFloatAsState(
        targetValue = if (behindLyrics) 0.22f else 0.06f,
        animationSpec = tween(420),
        label = "ambientLyricsDarken",
    )
    val elapsedState = rememberControlledBackgroundSeconds(isVisible, isPlaying, driftSpeed)
    val blurLayer = rememberGraphicsLayer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val ambientBlurRadiusPx = with(density) { (100.dp.toPx() * 0.25f).coerceAtLeast(1f) }
    val cachedAmbientBlur = remember(ambientBlurRadiusPx) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderEffect.createBlurEffect(
                ambientBlurRadiusPx,
                ambientBlurRadiusPx,
                Shader.TileMode.MIRROR,
            ).asComposeRenderEffect()
        } else null
    }
    androidx.compose.runtime.SideEffect {
        if (blurLayer.renderEffect !== cachedAmbientBlur) {
            blurLayer.renderEffect = cachedAmbientBlur
        }
    }
    val intensity = colorIntensity.coerceIn(0f, 1.35f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
            .drawBehind {
                val w = size.width
                val h = size.height
                val base = baseState.value
                drawRect(base)

                val elapsed = elapsedState.value
                val p1 = (elapsed * (2.0 * PI / 15.0)).toFloat()
                val p2 = (elapsed * (2.0 * PI / 21.0)).toFloat()
                val p3 = (elapsed * (2.0 * PI / 26.0)).toFloat()
                val a1 = (0.80f * intensity).coerceIn(0f, 1f)
                val a2 = (0.72f * intensity).coerceIn(0f, 1f)
                val a3 = (0.62f * intensity).coerceIn(0f, 1f)
                val primary = primaryState.value
                val secondary = secondaryState.value
                val tertiary = tertiaryState.value

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && w > 1f && h > 1f) {
                    val dsW = ceil(w * 0.25f).toInt().coerceAtLeast(1)
                    val dsH = ceil(h * 0.25f).toInt().coerceAtLeast(1)
                    blurLayer.record(this, layoutDirection, IntSize(dsW, dsH)) {
                        val dw = dsW.toFloat()
                        val dh = dsH.toFloat()
                        drawRect(base)
                        val c1 = Offset(dw * (0.28f + 0.30f * cos(p1.toDouble()).toFloat()), dh * (0.28f + 0.24f * sin(p1.toDouble()).toFloat()))
                        val c2 = Offset(dw * (0.72f + 0.30f * cos(p2 + PI).toFloat()), dh * (0.45f + 0.26f * sin(p2 + PI).toFloat()))
                        val c3 = Offset(dw * (0.48f + 0.34f * cos(p3 + PI / 2).toFloat()), dh * (0.74f + 0.24f * sin(p3 + PI / 2).toFloat()))
                        val c4 = Offset(dw * (0.78f + 0.18f * sin(p1.toDouble()).toFloat()), dh * (0.22f + 0.28f * cos(p3.toDouble()).toFloat()))
                        drawCircle(primary.copy(alpha = a1), radius = dw * 0.72f, center = c1)
                        drawCircle(secondary.copy(alpha = a2), radius = dw * 0.78f, center = c2)
                        drawCircle(tertiary.copy(alpha = a3), radius = dw * 0.62f, center = c3)
                        drawCircle(primary.copy(alpha = a3 * 0.85f), radius = dw * 0.56f, center = c4)
                    }
                    scale(
                        scaleX = (w / dsW.toFloat()) * 1.15f,
                        scaleY = (h / dsH.toFloat()) * 1.15f,
                        pivot = Offset(w * 0.5f, h * 0.5f),
                    ) {
                        drawLayer(blurLayer)
                    }
                } else if (w > 1f && h > 1f) {
                    val c1 = Offset(w * (0.28f + 0.30f * cos(p1.toDouble()).toFloat()), h * (0.28f + 0.24f * sin(p1.toDouble()).toFloat()))
                    val c2 = Offset(w * (0.72f + 0.30f * cos(p2 + PI).toFloat()), h * (0.45f + 0.26f * sin(p2 + PI).toFloat()))
                    val c3 = Offset(w * (0.48f + 0.34f * cos(p3 + PI / 2).toFloat()), h * (0.74f + 0.24f * sin(p3 + PI / 2).toFloat()))
                    val radius = maxOf(w, h) * 0.58f
                    drawCircle(Brush.radialGradient(listOf(primary.copy(alpha = a1), Color.Transparent), c1, radius), radius, c1)
                    drawCircle(Brush.radialGradient(listOf(secondary.copy(alpha = a2), Color.Transparent), c2, radius), radius, c2)
                    drawCircle(Brush.radialGradient(listOf(tertiary.copy(alpha = a3), Color.Transparent), c3, radius), radius, c3)
                }

                val darken = lyricsDarkenState.value
                drawRect(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = darken * 0.75f),
                        0.45f to Color.Black.copy(alpha = 0.10f + darken),
                        1.0f to Color.Black.copy(alpha = (0.52f + darken).coerceAtMost(0.76f)),
                    ),
                )
            },
    )
}

/**
 * 播放页「封面虚化」背景：
 * - 以轻量 `256×256` 尺寸加载并套用硬件 56dp 镜像高斯模糊，显存降至原图 1/10；
 * - 受控 30fps 呼吸漂移，暂停/隐藏时自动休眠 0fps。
 */
@Composable
fun CoverBlurBackground(
    coverUrl: String,
    palette: AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop? = null,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    isVisible: Boolean = true,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette
    val context = LocalContext.current
    val baseState = animateColorAsState(current.base, tween(800), label = "coverBlurBase")
    val primaryState = animateColorAsState(current.primary, tween(800), label = "coverBlurPrimary")
    val lyricsDarkenState = animateFloatAsState(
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

    val elapsedState = rememberControlledBackgroundSeconds(isVisible, isPlaying, driftSpeed)
    val saturation = (0.75f + 0.55f * colorIntensity.coerceIn(0f, 1.5f)).coerceIn(0.25f, 1.65f)
    val saturationFilter = remember(saturation) {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) })
    }
    val coverRequest = remember(coverUrl, context) {
        if (coverUrl.isBlank()) null
        else ImageRequest.Builder(context)
            .data(coverUrl)
            .size(256, 256)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(
                        Brush.verticalGradient(listOf(primaryState.value.copy(alpha = 0.55f), baseState.value)),
                    )
                },
        )

        if (coverRequest != null) {
            AsyncImage(
                model = coverRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = saturationFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val theta = (elapsedState.value * (2.0 * PI / 22.0)).toFloat()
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

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val darken = lyricsDarkenState.value
                    drawRect(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.22f + darken * 0.6f),
                            0.45f to Color.Black.copy(alpha = 0.24f + darken),
                            1.0f to Color.Black.copy(alpha = (0.58f + darken).coerceAtMost(0.84f)),
                        ),
                    )
                },
        )
    }
}

/**
 * 播放页「极光丝带」背景：
 * - 多层半透明径向光带以受控 30fps 时钟异步漂移，暂停/不可见时 0fps 休眠；
 * - 全部动画读值下沉至绘制期，零组合期重组。
 */
@Composable
fun AuroraRibbonBackground(
    palette: AlbumPalette?,
    driftSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop? = null,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    isVisible: Boolean = true,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette
    val primaryState = animateColorAsState(current.primary, tween(900), label = "auroraPrimary")
    val secondaryState = animateColorAsState(current.secondary, tween(900), label = "auroraSecondary")
    val tertiaryState = animateColorAsState(current.tertiary, tween(900), label = "auroraTertiary")
    val baseState = animateColorAsState(current.base, tween(900), label = "auroraBase")
    val lyricsDarkenState = animateFloatAsState(
        targetValue = if (behindLyrics) 0.24f else 0.08f,
        animationSpec = tween(420),
        label = "auroraLyricsDarken",
    )
    val elapsedState = rememberControlledBackgroundSeconds(isVisible, isPlaying, driftSpeed)
    val intensity = colorIntensity.coerceIn(0f, 1.45f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
            .drawBehind {
                val w = size.width
                val h = size.height
                val elapsed = elapsedState.value
                val t1 = if (driftSpeed <= 0.01f) 0.4f else (elapsed * (2.0 * PI / 14.0)).toFloat()
                val t2 = if (driftSpeed <= 0.01f) 1.2f else (elapsed * (2.0 * PI / 20.0)).toFloat()
                val primary = primaryState.value
                val secondary = secondaryState.value
                val tertiary = tertiaryState.value

                drawRect(
                    Brush.verticalGradient(
                        0f to baseState.value.copy(alpha = 1f),
                        0.5f to Color(0xFF0A0B12),
                        1f to Color(0xFF060609),
                    ),
                )

                val maxDim = maxOf(w, h)
                if (maxDim > 1f) {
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
                            radius = maxDim * 0.62f,
                        ),
                        radius = maxDim * 0.62f,
                        center = topCenter,
                    )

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
                            radius = maxDim * 0.58f,
                        ),
                        radius = maxDim * 0.58f,
                        center = midCenter,
                    )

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
                            radius = maxDim * 0.55f,
                        ),
                        radius = maxDim * 0.55f,
                        center = lowCenter,
                    )
                }

                val darken = lyricsDarkenState.value
                drawRect(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = darken * 0.7f),
                        0.5f to Color.Black.copy(alpha = darken),
                        1.0f to Color.Black.copy(alpha = (0.45f + darken).coerceAtMost(0.78f)),
                    ),
                )
            },
    )
}

/**
 * 播放页「经典深邃」静态封面微光背景（零持续动画开销，极致省电）。
 */
@Composable
fun StaticDeepBackground(
    palette: AlbumPalette?,
    colorIntensity: Float,
    backdrop: LayerBackdrop? = null,
    modifier: Modifier = Modifier,
    behindLyrics: Boolean = false,
) {
    val current = palette ?: DefaultNeutralPalette
    val primaryState = animateColorAsState(current.primary, tween(800), label = "staticPrimary")
    val secondaryState = animateColorAsState(current.secondary, tween(800), label = "staticSecondary")
    val baseState = animateColorAsState(current.base, tween(800), label = "staticBase")
    val lyricsDarkenState = animateFloatAsState(
        targetValue = if (behindLyrics) 0.18f else 0.04f,
        animationSpec = tween(420),
        label = "staticLyricsDarken",
    )
    val intensity = colorIntensity.coerceIn(0f, 1.4f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
            .drawBehind {
                val w = size.width
                val h = size.height
                drawRect(
                    Brush.verticalGradient(
                        0.0f to baseState.value,
                        0.55f to Color(0xFF0C0C10),
                        1.0f to Color(0xFF050507),
                    ),
                )
                if (intensity > 0.01f && maxOf(w, h) > 1f) {
                    val topGlow = Offset(w * 0.5f, h * 0.22f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primaryState.value.copy(alpha = (0.46f * intensity).coerceIn(0f, 0.72f)),
                                secondaryState.value.copy(alpha = (0.18f * intensity).coerceIn(0f, 0.35f)),
                                Color.Transparent,
                            ),
                            center = topGlow,
                            radius = maxOf(w, h) * 0.62f,
                        ),
                        radius = maxOf(w, h) * 0.62f,
                        center = topGlow,
                    )
                }
                val darken = lyricsDarkenState.value
                drawRect(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = darken * 0.6f),
                        1.0f to Color.Black.copy(alpha = (0.28f + darken).coerceAtMost(0.60f)),
                    ),
                )
            },
    )
}
