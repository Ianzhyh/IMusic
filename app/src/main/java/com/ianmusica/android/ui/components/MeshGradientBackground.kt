package com.ianmusica.android.ui.components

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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import kotlin.math.roundToInt

/**
 * 播放页自适应流光网格背景（AGSL RuntimeShader + 50×50 折皱变形场 + 三级设备适配）：
 * - API 33+（支持 RuntimeShader）：基于歌曲标识自动分配多套竖屏/横屏折皱几何变体与轨道相位，
 *   配合 AMLL 32×32 双档色彩预处理与 GPU 驻留网格（Android 14+），让每首歌都呈现自适应的流体光影；
 * - API 31–32：采用 `RenderEffect.createBlurEffect(100.dp)` 四色块流体模糊；
 * - API <31：多色斑柔和径向渐变兜底。
 */
@Composable
fun MeshGradientBackground(
    coverUrl: String,
    palette: AlbumPalette?,
    flowSpeed: Float,
    colorIntensity: Float,
    backdrop: LayerBackdrop,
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
    val subdivision = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) 50 else 36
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
    backdrop: LayerBackdrop,
    isPlaying: Boolean,
    behindLyrics: Boolean,
    isVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hardwareAccelerated = LocalView.current.isHardwareAccelerated
    val subdivision = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) 50 else 36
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
            .layerBackdrop(backdrop)
            .trackBackdropPosition(backdrop, frameVersion)
            .drawBehind {
                frameVersion.intValue
                if (renderer.hasAlbum) {
                    renderer.draw(this, meshLayer, renderScale = 0.75f)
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
    backdrop: LayerBackdrop,
    behindLyrics: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val baseTarget = palette?.base ?: Color(0xFF141222)
    val c1Target = palette?.primary ?: Color(0xFF3E2C66)
    val c2Target = palette?.secondary ?: Color(0xFF281F4A)
    val c3Target = palette?.tertiary ?: Color(0xFF533368)

    val base by animateColorAsState(baseTarget, tween(900), label = "meshBase")
    val c1 by animateColorAsState(c1Target, tween(900), label = "meshC1")
    val c2 by animateColorAsState(c2Target, tween(900), label = "meshC2")
    val c3 by animateColorAsState(c3Target, tween(900), label = "meshC3")
    val lyricsDarken by animateFloatAsState(
        targetValue = if (behindLyrics) 0.20f else 0.08f,
        animationSpec = tween(400),
        label = "fallbackLyricsDarken",
    )

    val speedFactor = if (flowSpeed <= 0.01f) 0f else 1f / flowSpeed
    val transition = rememberInfiniteTransition(label = "ambient_mesh")
    val t1 = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween((15_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "t1",
    )
    val t2 = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween((23_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "t2",
    )
    val t3 = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween((18_000 * speedFactor).toInt().coerceIn(1, Int.MAX_VALUE), easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "t3",
    )

    val blurEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        remember(density) {
            val radius = with(density) { 100.dp.toPx() }
            RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.MIRROR).asComposeRenderEffect()
        }
    } else null

    val intensity = colorIntensity.coerceIn(0.3f, 1.4f)

    Box(modifier.fillMaxSize().layerBackdrop(backdrop)) {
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
            val p1 = t1.value
            val p2 = t2.value
            val p3 = t3.value
            val a1 = (0.78f * intensity).coerceIn(0f, 1f)
            val a2 = (0.72f * intensity).coerceIn(0f, 1f)
            val a3 = (0.62f * intensity).coerceIn(0f, 1f)

            if (blurEffect != null) {
                drawCircle(c1.copy(alpha = a1), radius = w * 0.72f, center = Offset(w * (0.2f + 0.3f * p1), h * (0.3f - 0.1f * p2)))
                drawCircle(c2.copy(alpha = a2), radius = w * 0.80f, center = Offset(w * (0.9f - 0.3f * p2), h * (0.8f - 0.2f * p1)))
                drawCircle(c3.copy(alpha = a3), radius = w * (0.48f + 0.16f * p3), center = Offset(w * 0.3f, h * (0.5f + 0.2f * p2)))
                drawCircle(c1.copy(alpha = a3), radius = w * 0.60f, center = Offset(w * 0.8f, h * (0.2f + 0.4f * p3)))
            } else {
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
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = lyricsDarken * 0.7f),
                        0.45f to Color.Black.copy(alpha = lyricsDarken),
                        1.0f to Color.Black.copy(alpha = (0.48f + lyricsDarken).coerceAtMost(0.72f)),
                    ),
                ),
        )
    }
}

private fun Color.toAndroidColor(): Int = AndroidColor.argb(
    (alpha * 255f).toInt().coerceIn(0, 255),
    (red * 255f).toInt().coerceIn(0, 255),
    (green * 255f).toInt().coerceIn(0, 255),
    (blue * 255f).toInt().coerceIn(0, 255),
)
