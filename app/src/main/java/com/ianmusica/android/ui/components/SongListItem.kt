package com.ianmusica.android.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ianmusica.android.domain.Song
import com.ianmusica.android.domain.toPlaylistItem
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.launch
import kotlin.math.abs

private val SongArtworkShape = ContinuousRoundedRectangle(6.dp)

/**
 * 统一歌曲列表行（对照 MeiloX `DetailTrackRow` / `HomeSongListRow`）：
 * 48dp 连续圆角封面 + 0.5dp 发丝边框、清晰双行排版、0.5dp 缩进底分割线，
 * 以及点击原地展开液态玻璃上下文菜单的 `...`（[SongMoreMenuButton]）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongListItem(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int? = null,
    @Suppress("UNUSED_PARAMETER") staggerIndex: Int = 0,
    onLongClick: (() -> Unit)? = null,
    onAddToPlaylistClick: (() -> Unit)? = null,
    onArtistClick: (() -> Unit)? = null,
    onRemoveClick: (() -> Unit)? = null,
    showMoreMenu: Boolean = true,
    titleColor: Color = LocalGlassColors.current.content,
    subtitleColor: Color = LocalGlassColors.current.secondaryContent,
    indexColor: Color = LocalGlassColors.current.secondaryContent,
    trailingIconColor: Color = LocalGlassColors.current.secondaryContent,
    showDivider: Boolean = true,
    showArtwork: Boolean = true,
    isPlaying: Boolean = false,
    swipeEnabled: Boolean = false,
    isFavorite: Boolean? = null,
    onSwipeFavorite: (() -> Unit)? = null,
    onSwipePlayNext: (() -> Unit)? = null,
) {
    val colors = LocalGlassColors.current
    val songActions = LocalSongActions.current
    val resolvedFavorite = isFavorite ?: (songActions?.favoriteSongmids?.contains(song.id) == true)
    val favoriteCallback = if (swipeEnabled) {
        onSwipeFavorite ?: songActions?.onToggleFavorite?.let { cb -> { cb(song) } }
    } else null
    val playNextCallback = if (swipeEnabled) {
        onSwipePlayNext ?: songActions?.let { host -> { host.onPlayNext(song.toPlaylistItem()) } }
    } else null
    val canSwipe = swipeEnabled && (favoriteCallback != null || playNextCallback != null)
    val swipeDragAnim = remember { Animatable(0f) }
    val pinchAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val edgeGuardPx = with(density) { 32.dp.toPx() }
    val triggerPx = with(density) { 72.dp.toPx() }
    val maxDampPx = with(density) { 104.dp.toPx() }
    val favoriteDropletColor = Color(0xFFFF375F)
    val playNextDropletColor = colors.accent

    val artworkSize = 48.dp
    val artworkShape = SongArtworkShape
    val swipeActive by remember(canSwipe) {
        derivedStateOf { canSwipe && abs(swipeDragAnim.value) > 0.5f }
    }
    val rowInteractionSource = remember { MutableInteractionSource() }
    val rowPressed by rowInteractionSource.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (rowPressed) 0.984f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "SongRowPressScale",
    )
    val dividerInset = if (showArtwork) {
        (if (index != null) 42.dp else 0.dp) + artworkSize + 12.dp + 16.dp
    } else {
        (if (index != null) 42.dp else 0.dp) + 12.dp + 16.dp
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (canSwipe) {
                        Modifier.pointerInput(song.id, favoriteCallback != null, playNextCallback != null) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                // 严格保护左侧 32dp 边缘，绝不抢占 iosSwipeBack 返回手势
                                if (down.position.x < edgeGuardPx) return@awaitEachGesture
                                var totalX = 0f
                                var totalY = 0f
                                var lockedHorizontal = false
                                var crossedThreshold = false
                                var fired = false
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            if (lockedHorizontal) {
                                                val firedFavorite = totalX >= triggerPx && favoriteCallback != null
                                                val firedPlayNext = totalX <= -triggerPx && playNextCallback != null
                                                if (firedFavorite) {
                                                    fired = true
                                                    favoriteCallback.invoke()
                                                } else if (firedPlayNext) {
                                                    fired = true
                                                    playNextCallback.invoke()
                                                }
                                            }
                                            break
                                        }
                                        val delta = change.positionChange()
                                        totalX += delta.x
                                        totalY += delta.y
                                        if (!lockedHorizontal) {
                                            val absX = abs(totalX)
                                            val absY = abs(totalY)
                                            if (absY > viewConfig.touchSlop && absY > absX) return@awaitEachGesture
                                            if (absX > viewConfig.touchSlop && absX > absY * 1.15f) {
                                                lockedHorizontal = true
                                            }
                                        }
                                        if (lockedHorizontal) {
                                            val allowRight = favoriteCallback != null
                                            val allowLeft = playNextCallback != null
                                            val clampedRaw = when {
                                                totalX > 0f && !allowRight -> 0f
                                                totalX < 0f && !allowLeft -> 0f
                                                else -> totalX
                                            }
                                            change.consume()
                                            val thresholdHit = abs(clampedRaw) >= triggerPx
                                            if (thresholdHit != crossedThreshold) {
                                                if (thresholdHit) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                }
                                                scope.launch {
                                                    pinchAnim.animateTo(
                                                        targetValue = if (thresholdHit) 1f else 0f,
                                                        animationSpec = SpringPresets.liquidDroplet(),
                                                    )
                                                }
                                            }
                                            crossedThreshold = thresholdHit
                                            scope.launch { swipeDragAnim.snapTo(clampedRaw) }
                                        }
                                    }
                                } finally {
                                    // 无论正常抬手还是被父容器取消，绝不半挂着，干脆 Q 弹回位
                                    if (lockedHorizontal || swipeDragAnim.value != 0f) {
                                        scope.launch {
                                            swipeDragAnim.animateTo(
                                                targetValue = 0f,
                                                animationSpec = if (fired) SpringPresets.liquidDroplet() else SpringPresets.snappy(),
                                            )
                                        }
                                    }
                                    if (pinchAnim.value != 0f) {
                                        scope.launch { pinchAnim.animateTo(0f, SpringPresets.snappy()) }
                                    }
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .drawBehind {
                    if (!canSwipe) return@drawBehind
                    val raw = swipeDragAnim.value
                    if (abs(raw) < 1f) return@drawBehind
                    val isRight = raw > 0f
                    val slotW = ColoredLiquidContactMath.dampedDragOffset(abs(raw), maxDampPx, sensitivity = 1.0f)
                    if (slotW < 2f) return@drawBehind
                    val progress = (abs(raw) / triggerPx).coerceIn(0f, 1.35f)
                    val pinch = pinchAnim.value.coerceIn(0f, 1.25f)
                    val tether = (1f - pinch).coerceIn(0f, 1f)
                    val baseColor = if (isRight) favoriteDropletColor else playNextDropletColor
                    val edgePad = 10.dp.toPx()
                    val fullR = (size.height * 0.31f).coerceAtMost(19.dp.toPx())
                    val availHalf = ((slotW - edgePad * 2f) * 0.5f).coerceAtLeast(0f)
                    val r = minOf(fullR, availHalf)
                    val centerY = size.height * 0.5f
                    val dropCenterX = if (isRight) slotW * 0.5f else size.width - slotW * 0.5f

                    // 严格裁切在滑开后露出的边缘空槽内，绝不穿帮露到行内容后面，也绝不被屏幕边缘切半
                    clipRect(
                        left = if (isRight) 0f else (size.width - slotW).coerceAtLeast(0f),
                        top = 0f,
                        right = if (isRight) slotW.coerceAtMost(size.width) else size.width,
                        bottom = size.height,
                    ) {
                        if (r <= 1f) return@clipRect
                        val pillStretch = 1f + 0.24f * pinch
                        val pillHalfW = minOf(r * pillStretch, availHalf)
                        val pillAlpha = (0.62f + 0.38f * progress).coerceIn(0f, 1f)
                        val tetherK = if (tether > 0.03f && progress > 0.14f && r > 4.dp.toPx()) {
                            r * 1.15f * tether * progress.coerceAtMost(1f)
                        } else 0f
                        drawOpticalGelSwipeDroplet(
                            isRight = isRight,
                            slotW = slotW,
                            dropCenterX = dropCenterX,
                            centerY = centerY,
                            pillHalfW = pillHalfW,
                            radius = r,
                            tether = tether,
                            tetherK = tetherK,
                            baseColor = baseColor,
                            alphaScale = pillAlpha,
                            isDark = colors.isDark,
                        )
                    }
                },
        ) {
            // 仅在实际水平滑动期间挂载双侧液滴图标子树，常规纵向滚屏零额外布局/绘制节点开销
            if (swipeActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(38.dp)
                        .graphicsLayer {
                            val raw = swipeDragAnim.value
                            if (raw <= 1f) {
                                alpha = 0f
                                return@graphicsLayer
                            }
                            val slotW = ColoredLiquidContactMath.dampedDragOffset(raw, maxDampPx, sensitivity = 1.0f)
                            val reveal = ((slotW - 28.dp.toPx()) / 26.dp.toPx()).coerceIn(0f, 1f)
                            alpha = reveal
                            val s = (0.62f + 0.38f * reveal) * (1f + 0.10f * pinchAnim.value.coerceIn(0f, 1.3f))
                            scaleX = s
                            scaleY = s
                            // 图标几何中心严格锁死在液滴中心 dropCenterX = slotW / 2
                            translationX = slotW * 0.5f - size.width * 0.5f
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        systemName = if (resolvedFavorite) "heart" else "heart.fill",
                        contentDescription = null,
                        tint = favoriteDropletColor,
                        size = 18.dp,
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(38.dp)
                        .graphicsLayer {
                            val raw = -swipeDragAnim.value
                            if (raw <= 1f) {
                                alpha = 0f
                                return@graphicsLayer
                            }
                            val slotW = ColoredLiquidContactMath.dampedDragOffset(raw, maxDampPx, sensitivity = 1.0f)
                            val reveal = ((slotW - 28.dp.toPx()) / 26.dp.toPx()).coerceIn(0f, 1f)
                            alpha = reveal
                            val s = (0.62f + 0.38f * reveal) * (1f + 0.10f * pinchAnim.value.coerceIn(0f, 1.3f))
                            scaleX = s
                            scaleY = s
                            // 图标几何中心严格锁死在右侧液滴中心 width - slotW / 2
                            translationX = -(slotW * 0.5f - size.width * 0.5f)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        systemName = "text.line.first.and.arrowtriangle.forward",
                        contentDescription = null,
                        tint = playNextDropletColor,
                        size = 18.dp,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .graphicsLayer {
                        val raw = if (canSwipe) swipeDragAnim.value else 0f
                        val isSwiping = abs(raw) > 0.5f
                        // 滑行期间锁定整行纯水平刚性平移，绝不歪斜缩放变形
                        val s = if (isSwiping) 1f else pressScaleState.value
                        scaleX = s
                        scaleY = s
                        translationX = if (raw >= 0f) {
                            ColoredLiquidContactMath.dampedDragOffset(raw, maxDampPx, sensitivity = 1.0f)
                        } else {
                            -ColoredLiquidContactMath.dampedDragOffset(-raw, maxDampPx, sensitivity = 1.0f)
                        }
                    }
                    .combinedClickable(
                        interactionSource = rowInteractionSource,
                        indication = null,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            if (index != null) {
                Text(
                    text = "${index + 1}",
                    fontSize = 15.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPlaying) colors.accent else indexColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.widthIn(min = 34.dp),
                )
                Spacer(Modifier.width(8.dp))
            }

            if (showArtwork) {
                Box(
                    modifier = Modifier
                        .size(artworkSize)
                        .clip(artworkShape)
                        .background(colors.secondaryContent.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                        .homeArtworkBorder(artworkShape),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(
                        symbol = SfSymbol.MusicNote,
                        contentDescription = null,
                        tint = colors.secondaryContent.copy(alpha = 0.45f),
                        size = 20.dp,
                    )
                    if (song.albumUrl.isNotBlank()) {
                        IanAsyncImage(
                            loadingSize = IanSmallArtworkLoadingSize,
                            model = song.albumUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPlaying) colors.accent else titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = if (onArtistClick != null) colors.accent else subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (onArtistClick != null) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            role = Role.Button,
                            onClick = onArtistClick,
                        )
                    } else {
                        Modifier
                    },
                )
            }

            if (showMoreMenu) {
                Spacer(Modifier.width(4.dp))
                SongMoreMenuButton(
                    song = song,
                    tint = trailingIconColor,
                    onPlayNow = onClick,
                    onAddToPlaylistClick = onAddToPlaylistClick,
                    onArtistClick = onArtistClick,
                    onRemoveClick = onRemoveClick,
                )
            }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = dividerInset, end = 16.dp),
                thickness = 0.5.dp,
                color = songListDividerColor(),
            )
        }
    }
}

/**
 * 进程级单例 AGSL 光学凝胶液滴着色器（API 33+）：
 * - 零逐行分配、零 `rememberLayerBackdrop()`（严守 LazyColumn 120fps 红线）；
 * - 解析 SDF 平滑并集绘制液滴本体 + Rayleigh–Plateau 边缘拉颈；
 * - Beer–Lambert 厚度透光 + 底部内部焦散回弹光 + 上拱面月牙高光 + 方向性 Fresnel 玻璃锐边 + 底部柔影。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object SwipeDropletGelShaderCache {
    val shader: RuntimeShader by lazy { RuntimeShader(SWIPE_OPTICAL_GEL_AGSL) }
    val brush: ShaderBrush by lazy { ShaderBrush(shader) }
}

private const val SWIPE_OPTICAL_GEL_AGSL = """
uniform float2 pillCenter;
uniform float2 pillHalf;
uniform float pillRadius;
uniform float2 anchorCenter;
uniform float2 anchorHalf;
uniform float tetherK;
uniform float4 baseColor;
uniform float alphaScale;
uniform float isDark;
uniform float densityPx;

float sdBox(float2 p, float2 c, float2 halfSz, float r) {
    float cr = clamp(r, 0.0, min(halfSz.x, halfSz.y));
    float2 q = abs(p - c) - halfSz + float2(cr);
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - cr;
}

float2 evalGel(float2 p) {
    float dPill = sdBox(p, pillCenter, pillHalf, pillRadius);
    if (tetherK <= 0.5) {
        return float2(dPill, 1.0);
    }
    float dAnchor = sdBox(p, anchorCenter, anchorHalf, min(anchorHalf.x, anchorHalf.y));
    float h = clamp(0.5 + 0.5 * (dAnchor - dPill) / tetherK, 0.0, 1.0);
    float d = mix(dAnchor, dPill, h) - tetherK * h * (1.0 - h);
    return float2(d, h);
}

half4 main(float2 coord) {
    float2 res = evalGel(coord);
    float d = res.x;
    float h = res.y;

    float inside = clamp(0.5 - d, 0.0, 1.0);
    if (inside <= 0.002) {
        return half4(0.0);
    }

    // 解析法线（1px 中心差分）用于绘制与 Glasmio GlassSurface 一致的发丝高光边
    float gx = evalGel(coord + float2(1.0, 0.0)).x - evalGel(coord - float2(1.0, 0.0)).x;
    float gy = evalGel(coord + float2(0.0, 1.0)).x - evalGel(coord - float2(0.0, 1.0)).x;
    float2 grad = float2(gx, gy) / max(length(float2(gx, gy)), 0.0001);

    float bridge = (tetherK > 0.5) ? (4.0 * h * (1.0 - h)) : 0.0;
    float yi = clamp((coord.y - (pillCenter.y - pillHalf.y)) / max(pillHalf.y * 2.0, 1.0), 0.0, 1.0);

    // 严格对齐 Glasmio GlassSurfaceStyle.Navigation 材质：
    // 清爽半透磨砂底 + 22% 空气感着色（绝无厚重糖果色/黑边），与全应用其余按钮如出一辙
    float3 frostBase = (isDark > 0.5) ? float3(0.19, 0.20, 0.23) : float3(0.95, 0.96, 0.98);
    float tintMix = (isDark > 0.5) ? 0.34 : 0.22;
    float3 glassBody = mix(frostBase, baseColor.rgb, tintMix);
    float topGrad = mix(1.06, 0.97, yi);
    glassBody = clamp(glassBody * topGrad, 0.0, 1.0);

    // 纤细 0.9dp 方向性白发丝 Fresnel 边缘高光（对称 Glasmio Highlight.Default）
    float rimW = 1.15 * densityPx;
    float rimBand = smoothstep(-rimW, -0.05, d) * smoothstep(0.75, -0.1, d);
    float topLight = clamp(dot(grad, normalize(float2(-0.32, -0.95))) * 0.5 + 0.5, 0.0, 1.0);
    float bottomLight = clamp(dot(grad, normalize(float2(0.28, 0.96))) * 0.5 + 0.5, 0.0, 1.0);
    float hairRim = rimBand * (pow(topLight, 2.0) * mix(0.62, 0.42, isDark) + pow(bottomLight, 2.4) * mix(0.24, 0.16, isDark));

    // 拉伸液颈处保持更清透的浅微光（无刺眼亮脊）
    float bodyAlpha = clamp(mix(0.76, 0.62, isDark) * (1.0 - 0.22 * bridge) * alphaScale, 0.0, 1.0);
    float3 outRgb = clamp(glassBody + float3(hairRim * 0.72), 0.0, 1.0);
    float finalA = clamp(max(bodyAlpha, hairRim * 0.85) * inside, 0.0, 1.0);
    return half4(half3(outRgb * finalA), half(finalA));
}
"""

private fun DrawScope.drawOpticalGelSwipeDroplet(
    isRight: Boolean,
    slotW: Float,
    dropCenterX: Float,
    centerY: Float,
    pillHalfW: Float,
    radius: Float,
    tether: Float,
    tetherK: Float,
    baseColor: Color,
    alphaScale: Float,
    isDark: Boolean,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = SwipeDropletGelShaderCache.shader
        val anchorX = if (isRight) 0f else size.width
        shader.setFloatUniform("pillCenter", dropCenterX, centerY)
        shader.setFloatUniform("pillHalf", pillHalfW, radius)
        shader.setFloatUniform("pillRadius", radius)
        shader.setFloatUniform("anchorCenter", anchorX, centerY)
        shader.setFloatUniform("anchorHalf", 2.5.dp.toPx(), radius * 0.72f * tether.coerceAtLeast(0.1f))
        shader.setFloatUniform("tetherK", tetherK)
        shader.setFloatUniform("baseColor", baseColor.red, baseColor.green, baseColor.blue, 1f)
        shader.setFloatUniform("alphaScale", alphaScale)
        shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
        shader.setFloatUniform("densityPx", density)
        drawRect(
            brush = SwipeDropletGelShaderCache.brush,
            topLeft = Offset(if (isRight) 0f else (size.width - slotW).coerceAtLeast(0f), 0f),
            size = Size(slotW.coerceAtMost(size.width), size.height),
        )
    } else {
        if (tetherK > 0.5f) {
            val anchorX = if (isRight) 0f else size.width
            val neckHalfH = radius * (0.46f * tether).coerceAtLeast(0.12f)
            val midX = (anchorX + dropCenterX) * 0.5f
            val neckPath = Path().apply {
                moveTo(anchorX, centerY - radius * 0.62f * tether)
                cubicTo(midX, centerY - neckHalfH, midX, centerY - neckHalfH, dropCenterX, centerY - radius * 0.94f)
                lineTo(dropCenterX, centerY + radius * 0.94f)
                cubicTo(midX, centerY + neckHalfH, midX, centerY + neckHalfH, anchorX, centerY + radius * 0.62f * tether)
                close()
            }
            drawPath(neckPath, color = baseColor.copy(alpha = 0.62f * tether * alphaScale))
        }
        val topL = Offset(dropCenterX - pillHalfW, centerY - radius)
        val pillSz = Size(pillHalfW * 2f, radius * 2f)
        val cr = CornerRadius(radius, radius)
        val frostBase = if (isDark) Color(0xFF303238) else Color(0xFFF2F4F8)
        val tintMix = if (isDark) 0.30f else 0.20f
        val glassTint = Color(
            red = frostBase.red + (baseColor.red - frostBase.red) * tintMix,
            green = frostBase.green + (baseColor.green - frostBase.green) * tintMix,
            blue = frostBase.blue + (baseColor.blue - frostBase.blue) * tintMix,
            alpha = (if (isDark) 0.62f else 0.76f) * alphaScale,
        )
        drawRoundRect(color = glassTint, topLeft = topL, size = pillSz, cornerRadius = cr)
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = (if (isDark) 0.36f else 0.62f) * alphaScale),
                    Color.White.copy(alpha = 0.08f * alphaScale),
                    Color.White.copy(alpha = (if (isDark) 0.16f else 0.28f) * alphaScale),
                ),
                startY = topL.y,
                endY = topL.y + pillSz.height,
            ),
            topLeft = topL,
            size = pillSz,
            cornerRadius = cr,
            style = Stroke(width = 0.9.dp.toPx()),
        )
    }
}
