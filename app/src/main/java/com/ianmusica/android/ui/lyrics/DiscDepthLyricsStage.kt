package com.ianmusica.android.ui.lyrics

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricFontPreset
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.network.QqCoverUrlUtils
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.playback.RepeatMode
import com.ianmusica.android.theme.MelodixColors
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SpringPresets
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private val CreditPrefixes = listOf(
    "作曲", "作词", "词：", "曲：", "词:", "曲:", "编曲", "制作人", "Composer", "Lyricist", "Composed",
)

/**
 * 从歌词前几行元数据中提取词曲作者署名（无歌词或前奏尚未入歌时的优雅回退）；
 * 若歌词不含词曲行则温和回退至专辑名。
 */
internal fun extractSongCreditLine(
    lyrics: List<LyricLine>,
    albumName: String,
): String {
    val head = lyrics.take(8)
    for (line in head) {
        val t = line.text.trim()
        if (t.length in 4..64 && CreditPrefixes.any { prefix -> t.startsWith(prefix, ignoreCase = true) }) {
            return t
        }
    }
    return albumName.trim()
}

/**
 * 解析极简唱片控台左下角实时歌词预览文案：
 * 随 [positionMs] 实时同步当前演唱句（二分查找 `O(log N)`）；前奏未入歌或无歌词时平滑回退至 [fallbackCredit]。
 */
internal fun resolveLiveConsoleLyricCaption(
    lyrics: List<LyricLine>,
    positionMs: Long,
    fallbackCredit: String,
): String {
    if (lyrics.isEmpty()) return fallbackCredit
    var lo = 0
    var hi = lyrics.lastIndex
    var activeIdx = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lyrics[mid].timeMs <= positionMs) {
            activeIdx = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    if (activeIdx < 0) return fallbackCredit
    val liveText = lyrics[activeIdx].text.trim()
    return liveText.ifBlank { fallbackCredit }
}

/** 根据当前曲目歌词判断简短歌词源标签（逐字 QRC / LRC）。 */
internal fun resolveLyricSourceBadge(lyrics: List<LyricLine>): String? {
    if (lyrics.isEmpty()) return null
    val hasKaraoke = lyrics.any { !it.chars.isNullOrEmpty() }
    return if (hasKaraoke) "QRC" else "LRC"
}

/**
 * 120fps 共享唱片/方封面组件（集参考图 1、图 2、图 5 之长）：
 * - 圆盘模式（`useDiscCover == true`）：纯圆 `CircleShape` + 120fps 顺滑黑胶旋转（暂停无缝停驻，零组合期重组）+ 3D 陀螺仪视差；
 * - 方形模式（`useDiscCover == false`）：大圆角 `ContinuousRoundedRectangle` 编辑风封面 + 播放/暂停呼吸缩放 + 3D 陀螺仪视差。
 */
@Composable
internal fun FullscreenVinylOrSquareCover(
    coverUrl: String,
    isPlaying: Boolean,
    isVisible: Boolean,
    useDiscCover: Boolean,
    coverSize: Dp,
    isCompactLandscape: Boolean,
    primaryInk: Color,
    gyroTiltState: State<Offset>,
    onTap: () -> Unit,
    playerRootCoordsProvider: (() -> LayoutCoordinates?)? = null,
    onArtworkBoundsChanged: ((Rect) -> Unit)? = null,
    artworkHiddenProvider: () -> Boolean = { false },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val hdCoverUrl = remember(coverUrl) {
        if (coverUrl.isNotBlank()) QqCoverUrlUtils.upgradeCoverUrl(coverUrl, 800) else ""
    }
    val shape = remember(useDiscCover, isCompactLandscape) {
        if (useDiscCover) CircleShape
        else ContinuousRoundedRectangle(if (isCompactLandscape) 14.dp else 20.dp)
    }
    val playScaleState = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
        label = "FullscreenCoverPlayScale",
    )

    // 圆盘旋转角（纯绘制期读取，播放中约 26 秒一圈，暂停原地平稳停驻）
    val discAngleState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(useDiscCover, isPlaying, isVisible) {
        if (!useDiscCover || !isPlaying || !isVisible) return@LaunchedEffect
        var prevNs = 0L
        while (isActive) {
            withFrameNanos { ns ->
                if (prevNs != 0L) {
                    val dt = ((ns - prevNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
                    discAngleState.floatValue = (discAngleState.floatValue + dt * 13.8f) % 360f
                }
                prevNs = ns
            }
        }
    }

    Box(
        modifier = modifier
            .size(coverSize)
            .onGloballyPositioned { coords ->
                val root = playerRootCoordsProvider?.invoke()
                val callback = onArtworkBoundsChanged
                if (root != null && callback != null && coords.isAttached && root.isAttached) {
                    val topLeft = root.localPositionOf(coords, Offset.Zero)
                    val w = coords.size.width.toFloat()
                    val h = coords.size.height.toFloat()
                    if (w > 0.5f && h > 0.5f) {
                        callback(Rect(topLeft.x, topLeft.y, topLeft.x + w, topLeft.y + h))
                    }
                }
            }
            .graphicsLayer {
                val s = playScaleState.value
                val tilt = gyroTiltState.value
                scaleX = s
                scaleY = s
                alpha = if (artworkHiddenProvider()) 0f else 1f
                rotationY = tilt.x * 6.5f
                rotationX = -tilt.y * 5.5f
                translationX = tilt.x * 7.dp.toPx()
                translationY = tilt.y * 5.dp.toPx()
                cameraDistance = 14f * density
            }
            .dropShadow(
                shape = shape,
                shadow = Shadow(
                    radius = if (isCompactLandscape) 20.dp else 32.dp,
                    color = Color.Black.copy(alpha = if (isPlaying) 0.34f else 0.18f),
                    offset = DpOffset(0.dp, if (isCompactLandscape) 8.dp else 14.dp),
                ),
            )
            .clip(shape)
            .background(primaryInk.copy(alpha = 0.08f))
            .border(0.75.dp, primaryInk.copy(alpha = 0.18f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = hdCoverUrl,
            transitionSpec = {
                ((fadeIn(tween(260)) + scaleIn(SpringPresets.liquidSheet(), initialScale = 0.94f))
                    .togetherWith(fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 1.03f)))
                    .using(SizeTransform(clip = false))
            },
            label = "FullscreenCoverTrackSwap",
        ) { url ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = if (useDiscCover) discAngleState.floatValue else 0f
                    },
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(SfSymbol.MusicNote, null, tint = primaryInk.copy(alpha = 0.32f), size = 44.dp)
                if (url.isNotBlank()) {
                    val req = remember(url, context) {
                        ImageRequest.Builder(context)
                            .data(url)
                            .size(800, 800)
                            .precision(Precision.INEXACT)
                            .memoryCacheKey("${url}_800")
                            .crossfade(false)
                            .build()
                    }
                    IanAsyncImage(
                        model = req,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * 共享原位大唱片双态分栏舞台（无缝合并「景深唱片歌词」与「极简唱片控台」）：
 * - 左侧大唱片/方封面**在两个形态间 100% 锁定同一坐标、同一超大直径（占屏高 ~76%）与连续黑胶旋转角**，
 *   从「极简控台」点歌词切到「景深唱片」（或点左唱片切回「极简控台」）时唱片纹丝不动、零缩水、零重置角度；
 * - 彻底取消底部 52dp 死区，纵向 100% 全高利用：右侧饱满呈现 5–7 行光学渐进景深逐字歌词，
 *   下方音质标 / 词曲署名与 `词 QRC/LRC` 处于同一清爽基线。
 */
@Composable
internal fun SharedDiscSplitStage(
    showLyricsPane: Boolean,
    uiState: PlaybackUiState,
    positionState: State<Long>,
    fontScale: Float,
    useDiscCover: Boolean,
    useSerifFont: Boolean,
    lyricFontPreset: LyricFontPreset = LyricFontPreset.APPLE,
    customFontPath: String = "",
    showTranslation: Boolean,
    showPhonetic: Boolean,
    primaryInk: Color,
    secondaryInk: Color,
    accentColor: Color,
    isLightStage: Boolean,
    gyroTiltState: State<Offset>,
    isCompactLandscape: Boolean,
    isVisible: Boolean,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleLyricsPane: (Boolean) -> Unit,
    onOpenDrawer: () -> Unit,
    onToggleHud: () -> Unit,
    playerRootCoordsProvider: (() -> LayoutCoordinates?)? = null,
    onArtworkBoundsChanged: ((Rect) -> Unit)? = null,
    artworkHiddenProvider: () -> Boolean = { false },
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val creditLine = remember(uiState.lyrics, uiState.currentAlbumName) {
        extractSongCreditLine(uiState.lyrics, uiState.currentAlbumName)
    }
    // 经 derivedStateOf 仅在整句歌词切换时触发 1 次重组，0 逐帧开销；前奏/无歌词回退词曲署名
    val liveConsoleCaption by remember(uiState.lyrics, creditLine) {
        derivedStateOf {
            resolveLiveConsoleLyricCaption(uiState.lyrics, positionState.value, creditLine)
        }
    }
    val qualityLabel = uiState.audioQualityLabel.trim()

    BoxWithConstraints(modifier = modifier) {
        val paneGap = if (isCompactLandscape) 28.dp else 56.dp
        val leftPaneW = if (isCompactLandscape) {
            (maxWidth * 0.43f).coerceIn(196.dp, 320.dp)
        } else {
            (maxWidth * 0.44f).coerceIn(280.dp, 450.dp)
        }
        val captionReserve = if (isCompactLandscape) 26f else 40f
        val coverSize = min(
            leftPaneW.value * 0.94f,
            (maxHeight.value - captionReserve).coerceAtLeast(156f),
        ).dp

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(paneGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ── 左侧：全态共享、原位等大持续旋转大唱片（点唱片在歌词态直返控台，控台态切播放/暂停）──
            Box(
                modifier = Modifier
                    .width(leftPaneW)
                    .fillMaxHeight(),
            ) {
                FullscreenVinylOrSquareCover(
                    coverUrl = uiState.currentAlbumUrl,
                    isPlaying = uiState.isPlaying,
                    isVisible = isVisible,
                    useDiscCover = useDiscCover,
                    coverSize = coverSize,
                    isCompactLandscape = isCompactLandscape,
                    primaryInk = primaryInk,
                    gyroTiltState = gyroTiltState,
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        if (showLyricsPane) onToggleLyricsPane(false) else onPlayPause()
                    },
                    playerRootCoordsProvider = playerRootCoordsProvider,
                    onArtworkBoundsChanged = onArtworkBoundsChanged,
                    artworkHiddenProvider = artworkHiddenProvider,
                    modifier = Modifier.align(Alignment.Center),
                )

                // 左下/正下柔和基线信息（控台态实时随当前演唱句滚动，点击直达多行歌词；歌词态显示真实音质铭牌）
                AnimatedContent(
                    targetState = showLyricsPane,
                    transitionSpec = { fadeIn(tween(220)).togetherWith(fadeOut(tween(150))) },
                    label = "SharedDiscCaptionSwitch",
                    modifier = Modifier
                        .align(if (showLyricsPane) Alignment.BottomCenter else Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                ) { inLyrics ->
                    if (inLyrics) {
                        val caption = qualityLabel.ifBlank { uiState.currentTitle }
                        if (caption.isNotBlank()) {
                            Text(
                                text = caption,
                                fontFamily = FontFamily.SansSerif,
                                fontSize = if (isCompactLandscape) 11.5.sp else 13.5.sp,
                                lineHeight = if (isCompactLandscape) 15.sp else 18.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.6.sp,
                                color = secondaryInk.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        AnimatedContent(
                            targetState = liveConsoleCaption,
                            transitionSpec = {
                                (fadeIn(tween(260)) + slideInVertically(tween(260)) { it / 3 })
                                    .togetherWith(fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 3 })
                            },
                            label = "MinimalConsoleLiveLyricCaption",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    enabled = uiState.lyrics.isNotEmpty(),
                                ) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleLyricsPane(true)
                                },
                        ) { caption ->
                            if (caption.isNotBlank()) {
                                Text(
                                    text = caption,
                                    fontFamily = FontFamily.Serif,
                                    fontSize = if (isCompactLandscape) 12.sp else 14.sp,
                                    lineHeight = if (isCompactLandscape) 16.sp else 19.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = secondaryInk.copy(alpha = 0.84f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            // ── 右侧：仅此半屏在「景深多行歌词」与「极简唱片控台」间无感丝滑互切 ──
            AnimatedContent(
                targetState = showLyricsPane,
                transitionSpec = {
                    (fadeIn(tween(260)) + scaleIn(SpringPresets.liquidSheet(), initialScale = 0.97f))
                        .togetherWith(fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 1.02f))
                },
                label = "SharedDiscRightPaneSwitch",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) { inLyrics ->
                if (inLyrics) {
                    DiscDepthLyricsRightPane(
                        uiState = uiState,
                        positionState = positionState,
                        fontScale = fontScale,
                        useSerifFont = useSerifFont,
                        lyricFontPreset = lyricFontPreset,
                        customFontPath = customFontPath,
                        showTranslation = showTranslation,
                        showPhonetic = showPhonetic,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        accentColor = accentColor,
                        isLightStage = isLightStage,
                        gyroTiltState = gyroTiltState,
                        isCompactLandscape = isCompactLandscape,
                        isVisible = isVisible,
                        onSeekTo = onSeekTo,
                        onToggleHud = onToggleHud,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    MinimalConsoleRightPane(
                        uiState = uiState,
                        positionState = positionState,
                        fontScale = fontScale,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        accentColor = accentColor,
                        isCompactLandscape = isCompactLandscape,
                        onPlayPause = onPlayPause,
                        onSkipPrevious = onSkipPrevious,
                        onSkipNext = onSkipNext,
                        onSeekTo = onSeekTo,
                        onToggleFavorite = onToggleFavorite,
                        onToggleRepeat = onToggleRepeat,
                        onToggleShuffle = onToggleShuffle,
                        onSwitchToLyrics = { onToggleLyricsPane(true) },
                        onOpenDrawer = onOpenDrawer,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscDepthLyricsRightPane(
    uiState: PlaybackUiState,
    positionState: State<Long>,
    fontScale: Float,
    useSerifFont: Boolean,
    lyricFontPreset: LyricFontPreset,
    customFontPath: String,
    showTranslation: Boolean,
    showPhonetic: Boolean,
    primaryInk: Color,
    secondaryInk: Color,
    accentColor: Color,
    isLightStage: Boolean,
    gyroTiltState: State<Offset>,
    isCompactLandscape: Boolean,
    isVisible: Boolean,
    onSeekTo: (Long) -> Unit,
    onToggleHud: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val lyrics = uiState.lyrics
    val lyricBadge = remember(lyrics) { resolveLyricSourceBadge(lyrics) }
    val clampedScale = fontScale.coerceIn(0.75f, 1.60f)
    val resolvedDisplayFont = rememberResolvedLyricFontFamily(lyricFontPreset, customFontPath, isDisplay = true)
    val resolvedBodyFont = rememberResolvedLyricFontFamily(lyricFontPreset, customFontPath, isDisplay = false)
    val activeMainFont = if (useSerifFont) FontFamily.Serif else resolvedDisplayFont
    val activeSubFont = if (useSerifFont) FontFamily.Serif else resolvedBodyFont
    val mainTracking = if (useSerifFont) androidx.compose.ui.unit.TextUnit.Unspecified else LyricTypography.mainLetterSpacing(lyricFontPreset)
    val fontFeatures = if (useSerifFont) null else LyricTypography.fontFeatureSettings(lyricFontPreset)

    val focusIndex by remember(lyrics) {
        derivedStateOf {
            if (lyrics.isEmpty()) -1
            else {
                val pos = positionState.value
                var lo = 0
                var hi = lyrics.lastIndex
                var ans = 0
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    if (lyrics[mid].timeMs <= pos) {
                        ans = mid
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }
                ans
            }
        }
    }

    val listState = rememberLazyListState()
    var isBrowsing by remember { mutableStateOf(false) }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                isBrowsing = true
            }
        }
    }
    LaunchedEffect(isBrowsing, listState.isScrollInProgress) {
        if (isBrowsing && !listState.isScrollInProgress) {
            delay(3_600L)
            isBrowsing = false
        }
    }

    BoxWithConstraints(
        modifier = modifier.graphicsLayer {
            val tilt = gyroTiltState.value
            translationX = tilt.x * 4.dp.toPx()
            translationY = tilt.y * 3.dp.toPx()
        },
    ) {
        val viewportCenterPadding = (maxHeight * 0.37f).coerceAtLeast(52.dp)

        LaunchedEffect(focusIndex, isBrowsing, isVisible, uiState.currentSongmid) {
            if (!isVisible || isBrowsing || focusIndex < 0 || lyrics.isEmpty()) return@LaunchedEffect
            val targetIdx = focusIndex.coerceIn(0, lyrics.lastIndex)
            runCatching {
                listState.animateScrollToItem(index = targetIdx, scrollOffset = 0)
            }
        }

        if (lyrics.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleHud,
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = uiState.currentTitle,
                    fontFamily = activeMainFont,
                    fontSize = ((if (isCompactLandscape) 24f else 32f) * clampedScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (uiState.currentArtist.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = uiState.currentArtist,
                        fontSize = ((if (isCompactLandscape) 14f else 17f) * clampedScale).sp,
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { onToggleHud() })
                    }
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithCache {
                        val topFade = 42.dp.toPx()
                        val bottomFade = 52.dp.toPx()
                        val safeH = size.height.coerceAtLeast(1f)
                        val topFrac = (topFade / safeH).coerceIn(0f, 0.32f)
                        val bottomFrac = (bottomFade / safeH).coerceIn(0f, 0.32f)
                        val brush = Brush.verticalGradient(
                            0f to Color.Transparent,
                            topFrac to Color.Black,
                            1f - bottomFrac to Color.Black,
                            1f to Color.Transparent,
                            endY = safeH,
                        )
                        onDrawWithContent {
                            clipRect {
                                this@onDrawWithContent.drawContent()
                                drawRect(brush = brush, blendMode = BlendMode.DstIn)
                            }
                        }
                    },
                contentPadding = PaddingValues(
                    top = viewportCenterPadding,
                    bottom = viewportCenterPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(if (isCompactLandscape) 16.dp else 22.dp),
            ) {
                itemsIndexed(
                    items = lyrics,
                    key = { idx, line -> "dof_${idx}_${line.timeMs}" },
                    contentType = { _, _ -> "dof_lyric_line" },
                ) { index, line ->
                    val distance = if (focusIndex < 0) 0 else abs(index - focusIndex)
                    val isFocused = index == focusIndex
                    DiscDepthLyricRow(
                        line = line,
                        distance = distance,
                        isFocused = isFocused,
                        isBrowsing = isBrowsing,
                        positionState = positionState,
                        fontScale = clampedScale,
                        mainFontFamily = activeMainFont,
                        subFontFamily = activeSubFont,
                        mainLetterSpacing = mainTracking,
                        fontFeatureSettings = fontFeatures,
                        showTranslation = showTranslation,
                        showPhonetic = showPhonetic,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        accentColor = accentColor,
                        isLightStage = isLightStage,
                        isCompactLandscape = isCompactLandscape,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isBrowsing = false
                            onSeekTo(line.timeMs)
                        },
                    )
                }
            }

            if (lyricBadge != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .border(0.8.dp, secondaryInk.copy(alpha = 0.55f), ContinuousRoundedRectangle(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.fullscreen_lyric_badge_char),
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryInk.copy(alpha = 0.72f),
                        )
                    }
                    Text(
                        text = lyricBadge,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.8.sp,
                        color = secondaryInk.copy(alpha = 0.64f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscDepthLyricRow(
    line: LyricLine,
    distance: Int,
    isFocused: Boolean,
    isBrowsing: Boolean,
    positionState: State<Long>,
    fontScale: Float,
    mainFontFamily: FontFamily,
    subFontFamily: FontFamily,
    mainLetterSpacing: androidx.compose.ui.unit.TextUnit,
    fontFeatureSettings: String?,
    showTranslation: Boolean,
    showPhonetic: Boolean,
    primaryInk: Color,
    secondaryInk: Color,
    accentColor: Color,
    isLightStage: Boolean,
    isCompactLandscape: Boolean,
    onClick: () -> Unit,
) {
    val density = LocalDensity.current
    val targetAlpha = when {
        isFocused -> 1f
        isBrowsing -> 0.72f
        distance == 1 -> if (isLightStage) 0.44f else 0.40f
        distance == 2 -> if (isLightStage) 0.28f else 0.24f
        else -> 0.14f
    }
    val targetScale = when {
        isFocused -> 1f
        isBrowsing -> 0.96f
        distance == 1 -> 0.93f
        else -> 0.89f
    }
    val targetBlurDp = when {
        isFocused || isBrowsing -> 0f
        distance == 1 -> 2.6f
        distance == 2 -> 5.4f
        else -> 7.6f
    }

    val alphaState = animateFloatAsState(targetAlpha, tween(260), label = "DofAlpha")
    val scaleState = animateFloatAsState(targetScale, SpringPresets.liquidSheet(), label = "DofScale")
    val blurDpState = animateFloatAsState(targetBlurDp, tween(280), label = "DofBlur")

    val mainSp = ((if (isCompactLandscape) 23f else 30f) * fontScale).coerceIn(16f, 52f).sp
    val transSp = ((if (isCompactLandscape) 14.5f else 18f) * fontScale).coerceIn(11f, 32f).sp
    val phoneticSp = ((if (isCompactLandscape) 11.5f else 14f) * fontScale).coerceIn(9.5f, 22f).sp

    val chars = line.chars
    val hasKaraoke = isFocused && !chars.isNullOrEmpty()
    // 仅当前焦点行且有逐字时间戳时，计算高亮字扫光进度（非焦点行 0 订阅）
    val karaokeText: AnnotatedString? = if (hasKaraoke) {
        val posMs = positionState.value
        val activeColor = primaryInk
        val pendingColor = primaryInk.copy(alpha = if (isLightStage) 0.38f else 0.42f)
        remember(chars, posMs / 40L, activeColor, pendingColor) {
            buildAnnotatedString {
                for (ch in chars) {
                    val endMs = ch.startMs + ch.durationMs.coerceAtLeast(1L)
                    val color = when {
                        posMs >= endMs -> activeColor
                        posMs <= ch.startMs -> pendingColor
                        else -> {
                            val frac = ((posMs - ch.startMs).toFloat() / ch.durationMs.coerceAtLeast(1L).toFloat())
                                .coerceIn(0f, 1f)
                            androidx.compose.ui.graphics.lerp(pendingColor, activeColor, frac)
                        }
                    }
                    pushStyle(SpanStyle(color = color))
                    append(ch.text)
                    pop()
                }
            }
        }
    } else null

    val phoneticText = remember(line, showPhonetic) {
        if (!showPhonetic) null
        else line.roma?.trim()?.takeIf { it.isNotBlank() }
            ?: line.chars.orEmpty()
                .mapNotNull { it.phonetic?.trim()?.takeIf(String::isNotBlank) }
                .takeIf { it.isNotEmpty() }
                ?.joinToString(" ")
    }
    val translationText = line.trans?.trim().takeIf { showTranslation && !it.isNullOrBlank() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0f, 0.5f)
                alpha = alphaState.value
                val blurPx = with(density) { blurDpState.value.dp.toPx() }
                renderEffect = createOptionalBlurEffect(blurPx)
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        if (!phoneticText.isNullOrBlank()) {
            Text(
                text = phoneticText,
                style = TextStyle(
                    fontFamily = subFontFamily,
                    fontSize = phoneticSp,
                    lineHeight = phoneticSp * 1.35f,
                    fontFeatureSettings = fontFeatureSettings,
                    color = secondaryInk.copy(alpha = 0.80f),
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
        if (karaokeText != null) {
            Text(
                text = karaokeText,
                style = TextStyle(
                    fontFamily = mainFontFamily,
                    fontSize = mainSp,
                    lineHeight = mainSp * 1.28f,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = mainLetterSpacing,
                    fontFeatureSettings = fontFeatureSettings,
                ),
            )
        } else {
            Text(
                text = line.text.trim(),
                style = TextStyle(
                    fontFamily = mainFontFamily,
                    fontSize = mainSp,
                    lineHeight = mainSp * 1.28f,
                    fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                    letterSpacing = mainLetterSpacing,
                    fontFeatureSettings = fontFeatureSettings,
                    color = primaryInk,
                ),
            )
        }
        if (!translationText.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = translationText,
                style = TextStyle(
                    fontFamily = subFontFamily,
                    fontSize = transSp,
                    lineHeight = transSp * 1.36f,
                    fontWeight = FontWeight.Normal,
                    fontFeatureSettings = fontFeatureSettings,
                    color = secondaryInk,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MinimalConsoleRightPane(
    uiState: PlaybackUiState,
    positionState: State<Long>,
    fontScale: Float,
    primaryInk: Color,
    secondaryInk: Color,
    accentColor: Color,
    isCompactLandscape: Boolean,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onSwitchToLyrics: () -> Unit,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val clampedScale = fontScale.coerceIn(0.80f, 1.35f)
    val durationMs = uiState.durationMs.coerceAtLeast(1L)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.currentTitle,
                    fontFamily = FontFamily.Serif,
                    fontSize = ((if (isCompactLandscape) 24f else 31f) * clampedScale).sp,
                    lineHeight = ((if (isCompactLandscape) 29f else 38f) * clampedScale).sp,
                    fontWeight = FontWeight.Medium,
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (uiState.currentArtist.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = uiState.currentArtist,
                        fontFamily = FontFamily.Serif,
                        fontSize = ((if (isCompactLandscape) 14f else 17f) * clampedScale).sp,
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            SfIcon(
                systemName = "dot.radiowaves.left.and.right",
                contentDescription = null,
                tint = secondaryInk.copy(alpha = 0.80f),
                size = if (isCompactLandscape) 18.dp else 21.dp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Spacer(Modifier.height(if (isCompactLandscape) 22.dp else 32.dp))

        MinimalConsoleSeekBar(
            positionState = positionState,
            durationMs = durationMs,
            primaryInk = primaryInk,
            secondaryInk = secondaryInk,
            onSeekTo = onSeekTo,
        )

        Spacer(Modifier.height(if (isCompactLandscape) 20.dp else 30.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ConsolePressIcon(
                systemName = "backward.end.fill",
                contentDescription = stringResource(R.string.player_previous),
                tint = primaryInk,
                iconSize = if (isCompactLandscape) 25.dp else 29.dp,
                hitSize = if (isCompactLandscape) 50.dp else 58.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSkipPrevious()
                },
            )
            ConsolePlayPauseButton(
                isPlaying = uiState.isPlaying,
                isBuffering = uiState.isBuffering,
                tint = primaryInk,
                iconSize = if (isCompactLandscape) 36.dp else 42.dp,
                hitSize = if (isCompactLandscape) 60.dp else 70.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPlayPause()
                },
            )
            ConsolePressIcon(
                systemName = "forward.end.fill",
                contentDescription = stringResource(R.string.player_next),
                tint = primaryInk,
                iconSize = if (isCompactLandscape) 25.dp else 29.dp,
                hitSize = if (isCompactLandscape) 50.dp else 58.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSkipNext()
                },
            )
        }

        Spacer(Modifier.height(if (isCompactLandscape) 18.dp else 30.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val repeatActive = uiState.repeatMode != RepeatMode.OFF
            ConsolePressIcon(
                systemName = if (uiState.repeatMode == RepeatMode.ONE) "repeat.1" else "repeat",
                contentDescription = stringResource(R.string.player_repeat_mode),
                tint = if (repeatActive) accentColor else secondaryInk,
                iconSize = if (isCompactLandscape) 18.dp else 20.dp,
                hitSize = 42.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleRepeat()
                },
            )
            ConsolePressIcon(
                systemName = "shuffle",
                contentDescription = stringResource(R.string.action_shuffle),
                tint = if (uiState.shuffleMode) accentColor else secondaryInk,
                iconSize = if (isCompactLandscape) 18.dp else 20.dp,
                hitSize = 42.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleShuffle()
                },
            )
            ConsolePressIcon(
                systemName = "quote.bubble",
                contentDescription = stringResource(R.string.fullscreen_layout_disc_depth),
                tint = primaryInk.copy(alpha = 0.90f),
                iconSize = if (isCompactLandscape) 18.dp else 20.dp,
                hitSize = 42.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSwitchToLyrics()
                },
            )
            ConsolePressIcon(
                systemName = if (uiState.isFavorite) "heart.fill" else "heart",
                contentDescription = null,
                tint = if (uiState.isFavorite) MelodixColors.Favorite else secondaryInk,
                iconSize = if (isCompactLandscape) 18.dp else 20.dp,
                hitSize = 42.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleFavorite()
                },
            )
            ConsolePressIcon(
                systemName = "ellipsis",
                contentDescription = stringResource(R.string.player_options),
                tint = secondaryInk,
                iconSize = if (isCompactLandscape) 18.dp else 20.dp,
                hitSize = 42.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenDrawer()
                },
            )
        }
    }
}

@Composable
private fun MinimalConsoleSeekBar(
    positionState: State<Long>,
    durationMs: Long,
    primaryInk: Color,
    secondaryInk: Color,
    onSeekTo: (Long) -> Unit,
) {
    val dragFractionState = remember { mutableStateOf<Float?>(null) }
    val durSec = (durationMs / 1000L).toInt()
    val shownSec by remember(durationMs, durSec) {
        derivedStateOf {
            dragFractionState.value?.let { (it * durSec).roundToInt() }
                ?: (positionState.value.coerceIn(0L, durationMs) / 1000L).toInt()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekTo((frac * durationMs).toLong())
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragFractionState.value = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFractionState.value = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            dragFractionState.value?.let { f -> onSeekTo((f * durationMs).toLong()) }
                            dragFractionState.value = null
                        },
                        onDragCancel = { dragFractionState.value = null },
                    )
                },
        ) {
            if (size.width <= 1f || size.height <= 1f) return@Canvas
            val trackH = 2.6.dp.toPx()
            val cy = size.height * 0.5f
            val r = CornerRadius(trackH * 0.5f, trackH * 0.5f)
            val frac = dragFractionState.value ?: (positionState.value.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            drawRoundRect(
                color = primaryInk.copy(alpha = 0.22f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(size.width, trackH),
                cornerRadius = r,
            )
            val fillW = (size.width * frac).coerceIn(trackH.coerceAtMost(size.width), size.width)
            drawRoundRect(
                color = primaryInk.copy(alpha = 0.92f),
                topLeft = Offset(0f, cy - trackH * 0.5f),
                size = Size(fillW, trackH),
                cornerRadius = r,
            )
            val thumbR = 4.2.dp.toPx()
            drawCircle(
                color = primaryInk,
                radius = thumbR,
                center = Offset(clampSliderThumbX(fillW, thumbR, size.width), cy),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "%02d:%02d".format((shownSec / 60).coerceAtLeast(0), (shownSec % 60).coerceAtLeast(0)),
                fontFamily = FontFamily.Serif,
                fontSize = 11.5.sp,
                color = secondaryInk.copy(alpha = 0.80f),
            )
            Text(
                text = "%02d:%02d".format((durSec / 60).coerceAtLeast(0), (durSec % 60).coerceAtLeast(0)),
                fontFamily = FontFamily.Serif,
                fontSize = 11.5.sp,
                color = secondaryInk.copy(alpha = 0.80f),
            )
        }
    }
}

@Composable
private fun ConsolePressIcon(
    systemName: String,
    contentDescription: String?,
    tint: Color,
    iconSize: Dp,
    hitSize: Dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "ConsoleIconScale",
    )
    Box(
        modifier = Modifier
            .size(hitSize)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = contentDescription,
            tint = tint,
            size = iconSize,
            weight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ConsolePlayPauseButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    tint: Color,
    iconSize: Dp,
    hitSize: Dp,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) 0.84f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "ConsolePlayScale",
    )
    Box(
        modifier = Modifier
            .size(hitSize)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isBuffering) {
            IanProgressIndicator(color = tint, size = iconSize * 0.72f)
        } else {
            SfIcon(
                systemName = if (isPlaying) "pause.fill" else "play.fill",
                contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                tint = tint,
                size = iconSize,
                modifier = if (!isPlaying) Modifier.offset(x = 2.dp) else Modifier,
            )
        }
    }
}
