package com.ianmusica.android.ui.components

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ianmusica.android.playback.AlbumPalette
import com.ianmusica.android.ui.main.mesh.DefaultMeshFlowSpeed
import com.ianmusica.android.ui.main.mesh.MeshAlbum
import com.ianmusica.android.ui.main.mesh.MeshGradientRenderer
import com.ianmusica.android.ui.main.mesh.PlayerMeshGeometry
import com.ianmusica.android.ui.main.mesh.meshOrbitPhaseOffsetForSeed
import com.ianmusica.android.ui.main.mesh.meshVariantForSeed
import com.ianmusica.android.ui.main.mesh.runMeshFrames
import io.github.neoruaa.glasmio.glass.render.backdrops.LayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.layerBackdrop
import io.github.neoruaa.glasmio.glass.render.isRuntimeShaderSupported
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 播放页自适应流光网格背景（AGSL RuntimeShader + 50×50 折皱变形场 + 三级设备适配）：
 * - API 33+（支持 RuntimeShader）：基于歌曲标识自动分配多套竖屏/横屏折皱几何变体与轨道相位，
 *   配合 AMLL 32×32 双档色彩预处理与 GPU 驻留网格（Android 14+），让每首歌都呈现自适应的流体光影；
 * - API 31–32：采用 `RenderEffect.createBlurEffect(100.dp)` 四色块流体模糊；
 * - API <31：多色斑柔和径向渐变兜底。
 */
internal fun adaptiveMeshSubdivision(context: Context): Int {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val tier = resolveGlassQualityTier(Build.VERSION.SDK_INT, am?.isLowRamDevice == true)
    return if (tier == GlassQualityTier.Full) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) 50 else 36
    } else {
        32
    }
}

private fun adaptiveMeshRenderScale(tier: GlassQualityTier): Float =
    if (tier == GlassQualityTier.Full) 0.75f else 0.50f

@Composable
fun MeshGradientBackground(
    coverUrl: String,
    palette: AlbumPalette?,
    flowSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop? = null,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    behindLyrics: Boolean = false,
    songKey: String = coverUrl,
    isVisible: Boolean = true,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isRuntimeShaderSupported()) {
        AgslSculptedMeshBackground(
            coverUrl = coverUrl,
            songKey = songKey.ifBlank { coverUrl },
            palette = palette,
            flowSpeed = flowSpeed,
            colorIntensity = colorIntensity,
            backdrop = backdrop,
            isPlaying = isPlaying,
            behindLyrics = behindLyrics,
            isVisible = isVisible,
            modifier = modifier,
        )
    } else {
        AmbientBlurMeshFallback(
            palette = palette,
            flowSpeed = flowSpeed,
            colorIntensity = colorIntensity,
            backdrop = backdrop,
            isPlaying = isPlaying,
            isVisible = isVisible,
            behindLyrics = behindLyrics,
            modifier = modifier,
        )
    }
}

private const val COVER_MODE_PINCH = 0.36f
private const val LYRICS_MODE_PINCH = 1.0f

internal object MeshAlbumMemoryCache {
    private const val MAX_ENTRIES = 6
    private val entries = object : LinkedHashMap<String, MeshAlbum>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MeshAlbum>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(key: String): MeshAlbum? = entries[key]

    @Synchronized
    fun put(key: String, album: MeshAlbum) {
        entries[key] = album
    }
}

/**
 * 预热当前曲目的 AGSL 折皱流光纹理缓存：
 * 玩家还在听 MiniPlayer 时后台提前完成 256px 软位图解码与 32×32 双档色表生成，
 * 确保点开全屏播放器第一帧即可直接渲染流光网格，彻底消除黑屏/纯色闪帧。
 */
suspend fun prewarmMeshAlbum(
    context: Context,
    coverUrl: String,
    songKey: String = coverUrl,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !isRuntimeShaderSupported()) return
    if (coverUrl.isBlank()) return
    val subdivision = adaptiveMeshSubdivision(context)
    val resolvedKey = songKey.ifBlank { coverUrl }
    val cacheKey = "$resolvedKey|$subdivision"
    if (MeshAlbumMemoryCache.get(cacheKey) != null) return

    val (compactVariant, wideVariant) = meshVariantForSeed(resolvedKey)
    val phaseOffset = meshOrbitPhaseOffsetForSeed(resolvedKey)
    val geometry = PlayerMeshGeometry(subdivision, compactVariant, wideVariant)

    val result = runCatching {
        context.imageLoader.execute(
            ImageRequest.Builder(context)
                .data(coverUrl)
                .size(256)
                .allowHardware(false)
                .build(),
        )
    }.getOrNull()
    val srcBitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    if (srcBitmap != null && !srcBitmap.isRecycled) {
        val prepared = withContext(Dispatchers.Default) {
            MeshGradientRenderer.prepareAlbum(srcBitmap, geometry, phaseOffset)
        }
        MeshAlbumMemoryCache.put(cacheKey, prepared)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslSculptedMeshBackground(
    coverUrl: String,
    songKey: String,
    palette: AlbumPalette?,
    flowSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop?,
    isPlaying: Boolean,
    behindLyrics: Boolean,
    isVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hardwareAccelerated = LocalView.current.isHardwareAccelerated
    val qualityTier = rememberGlassQualityTier()
    val subdivision = remember(context) { adaptiveMeshSubdivision(context) }
    val renderScale = remember(qualityTier) { adaptiveMeshRenderScale(qualityTier) }
    val resolvedSongKey = songKey.ifBlank { coverUrl }
    val cacheKey = "$resolvedSongKey|$subdivision"
    val cachedAlbum = remember(cacheKey) { MeshAlbumMemoryCache.get(cacheKey) }

    val (compactVariant, wideVariant) = remember(resolvedSongKey) { meshVariantForSeed(resolvedSongKey) }
    val phaseOffset = remember(resolvedSongKey) { meshOrbitPhaseOffsetForSeed(resolvedSongKey) }
    val geometry = remember(subdivision, compactVariant, wideVariant) {
        PlayerMeshGeometry(subdivision, compactVariant, wideVariant)
    }

    val initialPinch = if (behindLyrics) LYRICS_MODE_PINCH else COVER_MODE_PINCH
    val lyricsPinch = remember { Animatable(initialPinch) }
    val renderer = remember {
        MeshGradientRenderer().apply {
            lyricsPinchProgress = initialPinch
            cachedAlbum?.let { setAlbum(it) }
        }
    }
    val meshLayer = rememberGraphicsLayer()
    val frameVersion = remember { mutableIntStateOf(0) }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && hardwareAccelerated) {
        LaunchedEffect(renderer) {
            renderer.prepareRetainedMeshes { frameVersion.intValue++ }
        }
    }

    // 调色板合成兜底纹理（无封面或加载中期间保持同一条 AGSL 折皱流光管线）
    val baseFallback = palette?.base ?: Color(0xFF181624)
    val c1 = palette?.primary ?: Color(0xFF4A3D6E)
    val c2 = palette?.secondary ?: Color(0xFF2B2844)
    val c3 = palette?.tertiary ?: Color(0xFF63405E)
    val placeholderAlbum by produceState<MeshAlbum?>(null, baseFallback, c1, c2, c3, geometry, phaseOffset) {
        value = withContext(Dispatchers.Default) {
            val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(baseFallback.toAndroidColor())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = c1.toAndroidColor()
            canvas.drawCircle(9f, 9f, 16f, paint)
            paint.color = c2.toAndroidColor()
            canvas.drawCircle(24f, 22f, 16f, paint)
            paint.color = c3.toAndroidColor()
            canvas.drawCircle(22f, 8f, 12f, paint)
            try {
                MeshGradientRenderer.prepareAlbum(bmp, geometry, phaseOffset)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    // 异步拉取封面并构建带歌曲专属折皱几何的 MeshAlbum
    val loadedAlbum by produceState<MeshAlbum?>(cachedAlbum, coverUrl, cacheKey, geometry, phaseOffset) {
        if (coverUrl.isBlank()) {
            value = null
            return@produceState
        }
        MeshAlbumMemoryCache.get(cacheKey)?.let {
            value = it
            return@produceState
        }
        val result = runCatching {
            context.imageLoader.execute(
                ImageRequest.Builder(context)
                    .data(coverUrl)
                    .size(256)
                    .allowHardware(false)
                    .build(),
            )
        }.getOrNull()
        val srcBitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        value = if (srcBitmap != null && !srcBitmap.isRecycled) {
            withContext(Dispatchers.Default) {
                MeshGradientRenderer.prepareAlbum(srcBitmap, geometry, phaseOffset)
            }.also { prepared ->
                MeshAlbumMemoryCache.put(cacheKey, prepared)
            }
        } else {
            null
        }
    }

    val effectiveAlbum = loadedAlbum ?: cachedAlbum ?: placeholderAlbum

    LaunchedEffect(renderer, effectiveAlbum) {
        effectiveAlbum?.let {
            renderer.setAlbum(it)
            frameVersion.intValue++
        }
    }

    val mappedFlowSpeed = flowSpeed.coerceIn(0f, 2.5f) * DefaultMeshFlowSpeed
    val staticMode = flowSpeed <= 0.01f
    LaunchedEffect(renderer, mappedFlowSpeed, colorIntensity, staticMode, isPlaying) {
        renderer.flowSpeed = mappedFlowSpeed
        renderer.colorIntensity = colorIntensity
        renderer.staticMode = staticMode
        renderer.isPlaying = isPlaying
        frameVersion.intValue++
    }

    // 封面态 <-> 歌词态折皱深度与柔化纹理平滑过渡
    LaunchedEffect(renderer, behindLyrics, isVisible) {
        val target = if (behindLyrics) LYRICS_MODE_PINCH else COVER_MODE_PINCH
        if (!isVisible) {
            if (lyricsPinch.value != target || renderer.lyricsPinchProgress != target) {
                lyricsPinch.snapTo(target)
                renderer.lyricsPinchProgress = target
                frameVersion.intValue++
            }
            return@LaunchedEffect
        }
        val distance = abs(target - lyricsPinch.value)
        if (distance > 0.001f) {
            val duration = (420 * (distance / (LYRICS_MODE_PINCH - COVER_MODE_PINCH))).roundToInt().coerceIn(120, 440)
            var lastEmitNanos = Long.MIN_VALUE
            lyricsPinch.animateTo(target, tween(durationMillis = duration, easing = LinearEasing)) {
                val now = System.nanoTime()
                if (value == target || lastEmitNanos == Long.MIN_VALUE || now - lastEmitNanos >= 15_000_000L) {
                    lastEmitNanos = now
                    val t = ((value - COVER_MODE_PINCH) / (LYRICS_MODE_PINCH - COVER_MODE_PINCH)).coerceIn(0f, 1f)
                    renderer.lyricsPinchProgress = COVER_MODE_PINCH + (LYRICS_MODE_PINCH - COVER_MODE_PINCH) * EaseInOut.transform(t)
                    frameVersion.intValue++
                }
            }
        }
    }

    // 30fps 节拍流光动画（折叠或暂停时自动休眠，零空转耗电）
    LaunchedEffect(renderer, isVisible, effectiveAlbum, staticMode, isPlaying, mappedFlowSpeed) {
        renderer.resetFrameClock()
        if (!isVisible) return@LaunchedEffect
        runMeshFrames(
            intervalNanos = 33_333_333L,
            needsAnimation = { renderer.needsAnimation },
        ) { now ->
            renderer.advanceFrame(now)
            frameVersion.intValue++
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (backdrop != null) {
                    Modifier
                        .layerBackdrop(backdrop)
                        .trackBackdropPosition(backdrop, frameVersion)
                } else {
                    Modifier
                },
            )
            .drawBehind {
                frameVersion.intValue
                if (renderer.hasAlbum) {
                    renderer.draw(this, meshLayer, renderScale = renderScale)
                } else {
                    // 未命中缓存的首帧立即以专辑调色板渐变铺底，绝不闪现死黑/纯灰背景
                    drawRect(baseFallback)
                    val intensity = colorIntensity.coerceIn(0.35f, 1.4f)
                    val w = size.width
                    val h = size.height
                    val r1 = maxOf(w, h) * 0.72f
                    val r2 = maxOf(w, h) * 0.78f
                    val r3 = maxOf(w, h) * 0.62f
                    if (r1 > 1f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(c1.copy(alpha = (0.72f * intensity).coerceIn(0f, 1f)), Color.Transparent),
                                center = Offset(w * 0.28f, h * 0.30f),
                                radius = r1,
                            ),
                            radius = r1,
                            center = Offset(w * 0.28f, h * 0.30f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(c2.copy(alpha = (0.68f * intensity).coerceIn(0f, 1f)), Color.Transparent),
                                center = Offset(w * 0.76f, h * 0.72f),
                                radius = r2,
                            ),
                            radius = r2,
                            center = Offset(w * 0.76f, h * 0.72f),
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(c3.copy(alpha = (0.56f * intensity).coerceIn(0f, 1f)), Color.Transparent),
                                center = Offset(w * 0.45f, h * 0.56f),
                                radius = r3,
                            ),
                            radius = r3,
                            center = Offset(w * 0.45f, h * 0.56f),
                        )
                    }
                }
            },
    )
}

/**
 * API 31–32 使用 `RenderEffect.createBlurEffect(100.dp)` 四球流光，
 * API <31 自动降级为柔和径向色斑渐变。
 */
@Composable
private fun AmbientBlurMeshFallback(
    palette: AlbumPalette?,
    flowSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop?,
    isPlaying: Boolean,
    isVisible: Boolean,
    behindLyrics: Boolean,
    modifier: Modifier = Modifier,
) {
    val baseTarget = palette?.base ?: Color(0xFF141222)
    val c1Target = palette?.primary ?: Color(0xFF3E2C66)
    val c2Target = palette?.secondary ?: Color(0xFF281F4A)
    val c3Target = palette?.tertiary ?: Color(0xFF533368)

    val baseState = animateColorAsState(baseTarget, tween(900), label = "meshBase")
    val c1State = animateColorAsState(c1Target, tween(900), label = "meshC1")
    val c2State = animateColorAsState(c2Target, tween(900), label = "meshC2")
    val c3State = animateColorAsState(c3Target, tween(900), label = "meshC3")
    val lyricsDarkenState = animateFloatAsState(
        targetValue = if (behindLyrics) 0.20f else 0.08f,
        animationSpec = tween(400),
        label = "fallbackLyricsDarken",
    )

    // 统一受控 30fps 时钟：暂停或页面隐藏时彻底休眠 0fps（不再 120Hz 空转）
    val elapsedSecState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val shouldAnimate = isVisible && isPlaying && flowSpeed > 0.01f
    LaunchedEffect(shouldAnimate, flowSpeed) {
        if (!shouldAnimate) return@LaunchedEffect
        var lastNanos = 0L
        runMeshFrames(
            intervalNanos = 33_333_333L,
            needsAnimation = { true },
        ) { now ->
            if (lastNanos != 0L) {
                val dtSec = ((now - lastNanos).coerceIn(0L, 100_000_000L) / 1_000_000_000f) * flowSpeed
                elapsedSecState.floatValue = (elapsedSecState.floatValue + dtSec) % 3600f
            }
            lastNanos = now
        }
    }

    val blurLayer = rememberGraphicsLayer()
    val intensity = colorIntensity.coerceIn(0.3f, 1.4f)

    Box(
        modifier
            .fillMaxSize()
            .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
            .drawBehind {
                val w = size.width
                val h = size.height
                drawRect(baseState.value)

                val elapsed = elapsedSecState.floatValue
                val p1 = 0.5f + 0.5f * sin(elapsed * (Math.PI * 2.0 / 30.0)).toFloat()
                val p2 = 0.5f + 0.5f * sin(elapsed * (Math.PI * 2.0 / 46.0) + 1.1).toFloat()
                val p3 = 0.5f + 0.5f * sin(elapsed * (Math.PI * 2.0 / 36.0) + 2.3).toFloat()
                val a1 = (0.78f * intensity).coerceIn(0f, 1f)
                val a2 = (0.72f * intensity).coerceIn(0f, 1f)
                val a3 = (0.62f * intensity).coerceIn(0f, 1f)
                val c1 = c1State.value
                val c2 = c2State.value
                val c3 = c3State.value

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && w > 1f && h > 1f) {
                    // 0.25x 降采样光斑离屏模糊：100dp 超大半径模糊视觉完全一致，模糊像素降至 1/16
                    val dsW = ceil(w * 0.25f).toInt().coerceAtLeast(1)
                    val dsH = ceil(h * 0.25f).toInt().coerceAtLeast(1)
                    if (blurLayer.renderEffect == null) {
                        val blurRadiusPx = (100.dp.toPx() * 0.25f).coerceAtLeast(1f)
                        blurLayer.renderEffect = RenderEffect.createBlurEffect(
                            blurRadiusPx,
                            blurRadiusPx,
                            Shader.TileMode.MIRROR,
                        ).asComposeRenderEffect()
                    }
                    blurLayer.record(this, layoutDirection, IntSize(dsW, dsH)) {
                        val dw = dsW.toFloat()
                        val dh = dsH.toFloat()
                        drawRect(baseState.value)
                        drawCircle(c1.copy(alpha = a1), radius = dw * 0.72f, center = Offset(dw * (0.2f + 0.3f * p1), dh * (0.3f - 0.1f * p2)))
                        drawCircle(c2.copy(alpha = a2), radius = dw * 0.80f, center = Offset(dw * (0.9f - 0.3f * p2), dh * (0.8f - 0.2f * p1)))
                        drawCircle(c3.copy(alpha = a3), radius = dw * (0.48f + 0.16f * p3), center = Offset(dw * 0.3f, dh * (0.5f + 0.2f * p2)))
                        drawCircle(c1.copy(alpha = a3), radius = dw * 0.60f, center = Offset(dw * 0.8f, dh * (0.2f + 0.4f * p3)))
                    }
                    scale(
                        scaleX = (w / dsW.toFloat()) * 1.15f,
                        scaleY = (h / dsH.toFloat()) * 1.15f,
                        pivot = Offset(w * 0.5f, h * 0.5f),
                    ) {
                        drawLayer(blurLayer)
                    }
                } else if (w > 1f && h > 1f) {
                    val r = maxOf(w, h) * 0.65f
                    drawCircle(
                        brush = Brush.radialGradient(listOf(c1.copy(alpha = a1), Color.Transparent), Offset(w * (0.25f + 0.3f * p1), h * 0.3f), r),
                        radius = r,
                        center = Offset(w * (0.25f + 0.3f * p1), h * 0.3f),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(listOf(c2.copy(alpha = a2), Color.Transparent), Offset(w * (0.8f - 0.3f * p2), h * 0.72f), r),
                        radius = r,
                        center = Offset(w * (0.8f - 0.3f * p2), h * 0.72f),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(listOf(c3.copy(alpha = a3), Color.Transparent), Offset(w * 0.5f, h * (0.45f + 0.25f * p3)), r),
                        radius = r,
                        center = Offset(w * 0.5f, h * (0.45f + 0.25f * p3)),
                    )
                }

                val darken = lyricsDarkenState.value
                drawRect(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = darken * 0.7f),
                        0.45f to Color.Black.copy(alpha = darken),
                        1.0f to Color.Black.copy(alpha = (0.48f + darken).coerceAtMost(0.72f)),
                    ),
                )
            },
    )
}

private fun Color.toAndroidColor(): Int = AndroidColor.argb(
    (alpha * 255f).toInt().coerceIn(0, 255),
    (red * 255f).toInt().coerceIn(0, 255),
    (green * 255f).toInt().coerceIn(0, 255),
    (blue * 255f).toInt().coerceIn(0, 255),
)
