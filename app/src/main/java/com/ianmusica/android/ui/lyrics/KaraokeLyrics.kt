package com.ianmusica.android.ui.lyrics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ianmusica.android.R
import com.ianmusica.android.domain.LyricPhoneticPosition
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.playback.AlbumPalette
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SpringPresets
import com.kyant.shapes.Capsule
import com.kyant.capsule.ContinuousRoundedRectangle
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.SyllableLayout
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.measureSyllablesAndDetermineAnimation
import com.mocharealm.accompanist.lyrics.ui.utils.isRtl
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.glass.BottomNavigationContact
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.glass.GlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalGlassSurfaceStyle
import io.github.neoruaa.glasmio.glass.LocalIosToolbarActionGroup
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/**
 * 逐字卡拉 OK 歌词渲染引擎：
 * - 单一外层 `BlendMode.Plus` + `CompositingStrategy.Offscreen` 合成层，行内未唱字 0.20 × 非焦点行纯净 Alpha（默认 0.40）
 *   产出 0.08 柔和层次、焦点已唱字 1.0 纯白高光，亮/暗封面均层次分明且零深灰闪帧；
 * - 逐行级联 50ms 波浪弹簧位移 [LyricRowsMotion] + [timedWordFollowCue] 提前预滚 + UIKit 0.998 [LyricFlingBehavior]；
 * - 4 级精致景深模糊（默认 1.0dp ≈ 3px/级，最高 12px）与 120ms Apple 原生焦点曲线；
 * - 时间轴无状态间奏三点呼吸等待球 [LyricWaitingDots]，按需 60Hz 逐字刷新空闲自动休眠。
 */
private const val BROWSING_LYRIC_BRIGHTNESS = 0.72f
private const val MANUAL_SCROLL_RETURN_DELAY_MS = 4_500L
private const val MIN_QUIET_INTERVAL_MS = 5_000L
private const val MAX_LYRIC_BLUR_DISTANCE = 4
private const val LYRIC_BLUR_STEPS_PER_PX = 2
private const val MAX_CACHED_LYRIC_BLUR_PX = 32
private const val RENDER_FRAME_INTERVAL_NANOS = 16_666_667L
private val LyricRowSeparation = 1.dp
private val LyricInterludeSpacing = 25.dp
private val LyricFocusTransition = tween<Float>(120, easing = CubicBezierEasing(0.33f, 0f, 0.20f, 0.10f))
private val LyricFocusScaleIn = tween<Float>(600, easing = LinearOutSlowInEasing)
private val LyricFocusScaleOut = tween<Float>(300, easing = EaseInOut)
private val LyricRowShape = ContinuousRoundedRectangle(8.dp)

private val lyricBlurEffects: Array<BlurEffect> by lazy {
    Array(MAX_CACHED_LYRIC_BLUR_PX * LYRIC_BLUR_STEPS_PER_PX) { index ->
        val radius = (index + 1).toFloat() / LYRIC_BLUR_STEPS_PER_PX
        BlurEffect(radius, radius, TileMode.Clamp)
    }
}

private fun cachedLyricBlurEffect(radius: Float): BlurEffect? {
    if (radius <= 0f) return null
    val step = (radius * LYRIC_BLUR_STEPS_PER_PX).roundToInt()
    if (step <= 0) return null
    return if (step <= lyricBlurEffects.size) {
        lyricBlurEffects[step - 1]
    } else {
        val quantized = step.toFloat() / LYRIC_BLUR_STEPS_PER_PX
        BlurEffect(quantized, quantized, TileMode.Clamp)
    }
}

private data class LyricFocusState(
    val firstIndex: Int,
    val allIndices: List<Int>,
    val quietInterval: IntRange?,
)

private class LyricManualScrollState {
    var isBrowsing by mutableStateOf(false)
        private set
    var isDragging by mutableStateOf(false)
        private set
    var returnToPlaybackPending = false
        private set
    var lineSelectionPending = false
        private set
    private val followRequest = MutableStateFlow<Any?>(null)

    fun onDragStarted() {
        followRequest.value = null
        isDragging = true
        lineSelectionPending = false
        onUserScroll()
    }

    fun onUserScroll() {
        isBrowsing = true
        returnToPlaybackPending = true
        lineSelectionPending = false
        if (!isDragging) followRequest.value = Any()
    }

    fun onDragStopped() {
        if (!isDragging) return
        isDragging = false
        onUserScroll()
    }

    suspend fun followAfterManualScroll(waitForScrollToSettle: suspend () -> Unit) {
        followRequest.collectLatest { request ->
            if (request == null) return@collectLatest
            delay(MANUAL_SCROLL_RETURN_DELAY_MS)
            waitForScrollToSettle()
            if (!isDragging && followRequest.value === request) {
                isBrowsing = false
                followRequest.value = null
            }
        }
    }

    fun onLineSelected() {
        followRequest.value = null
        isBrowsing = false
        returnToPlaybackPending = true
        lineSelectionPending = true
    }

    fun onHidden() {
        followRequest.value = null
        isBrowsing = false
        isDragging = false
        returnToPlaybackPending = true
        lineSelectionPending = false
    }

    fun onPlaybackPositioned() {
        if (!isBrowsing) {
            returnToPlaybackPending = false
            lineSelectionPending = false
        }
    }
}

@Composable
fun KaraokeLyrics(
    lyrics: List<com.ianmusica.android.domain.LyricLine>,
    positionMs: () -> Long,
    onSeekTo: (Long) -> Unit,
    settings: LyricSettings,
    isLoading: Boolean = false,
    isPlaying: Boolean = true,
    isVisible: Boolean = true,
    bottomPadding: Dp = 40.dp,
    entryAlphaProvider: () -> Float = { 1f },
    onControlsVisibilityChange: ((Boolean) -> Unit)? = null,
    songTitle: String = "",
    songArtist: String = "",
    coverUrl: String = "",
    albumPalette: AlbumPalette? = null,
    barBackdrop: Backdrop? = null,
    onOpenLyricPoster: ((List<LyricPosterLine>) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (lyrics.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer { alpha = entryAlphaProvider().coerceIn(0f, 1f) },
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IanProgressIndicator(color = Color.White.copy(alpha = 0.85f), size = 28.dp)
                    Text(
                        text = stringResource(R.string.player_lyrics_loading),
                        style = IosTypography.subheadline,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SfIcon(
                        systemName = "quote.bubble",
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.36f),
                        size = 36.dp,
                    )
                    Text(
                        text = stringResource(R.string.player_no_lyrics),
                        style = TextStyle(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White.copy(alpha = 0.56f),
                    )
                }
            }
        }
        return
    }

    val effectivePhoneticPosition = remember(lyrics, settings.phoneticPosition, settings.showTranslation) {
        LyricMapping.resolveEffectivePhoneticPosition(
            lines = lyrics,
            preference = settings.phoneticPosition,
            showTranslation = settings.showTranslation,
        )
    }
    val synced: SyncedLyrics = remember(lyrics, effectivePhoneticPosition) {
        LyricMapping.toSyncedLyrics(lyrics, effectivePhoneticPosition, settings.showTranslation)
    }
    val latestPosition by rememberUpdatedState(positionMs)
    val latestControlsCallback by rememberUpdatedState(onControlsVisibilityChange)
    val context = LocalContext.current
    val copiedToastText = stringResource(R.string.lyric_copied_toast)
    val maxSelectHint = stringResource(R.string.lyric_select_max_hint)
    val copyLabel = stringResource(R.string.lyric_select_copy)
    val posterLabel = stringResource(R.string.lyric_select_poster)
    val cancelLabel = stringResource(R.string.action_cancel)
    val colors = LocalGlassColors.current
    val barAccentColor = albumPalette?.themeColor ?: colors.accent
    val fallbackBarBackdrop = rememberCanvasBackdrop {
        drawRect(albumPalette?.base ?: Color(0xFF1A1826))
    }
    val resolvedBarBackdrop = barBackdrop ?: fallbackBarBackdrop

    fun copyLinesToClipboard(selectedLines: List<ISyncedLine>) {
        val text = selectedLines
            .map { formatCopyableLyricText(it, includeTranslation = settings.showTranslation) }
            .filter { it.isNotBlank() }
            .joinToString("\n")
        if (text.isBlank()) return
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("lyric", text))
            AppToastManager.show(copiedToastText)
        }
    }

    key(System.identityHashCode(synced)) {
        val lines = synced.lines
        var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
        val isSelecting = selectedIndices.isNotEmpty()
        BackHandler(enabled = isSelecting) {
            selectedIndices = emptySet()
        }
        fun handleLineLongPress(index: Int) {
            selectedIndices = setOf(index)
        }
        fun handleSelectionTap(index: Int) {
            val res = LyricPosterMath.toggleConsecutiveLine(selectedIndices, index, maxCount = 6)
            selectedIndices = res.indices
            if (res.status == LyricPosterMath.SelectionUpdateStatus.MAX_REACHED) {
                AppToastManager.show(maxSelectHint)
            }
        }
        val timelineIndex = remember(lines) { LyricTimelineIndex(lines) }
    val accompanimentToMainMap = timelineIndex.accompanimentToMainMap
        val quietIntervals = remember(lines) { lyricQuietIntervals(lines, accompanimentToMainMap) }
        val motionBoundaries = remember(lines) { lyricMotionBoundaries(lines) }
        val hasKaraoke = remember(lines) { lines.any { it.hasTimedVocals() } }
        val viewportCues = remember(lines, hasKaraoke) {
            if (hasKaraoke) {
                lines.indices.map { timedWordFollowCue(lines, it) }
                    .takeIf { cues -> cues.any { it != null } }
                    .orEmpty()
            } else {
                emptyList()
            }
        }
        val renderWindows = remember(lines, hasKaraoke) {
            if (hasKaraoke) lines.map { (it as? KaraokeLine.MainKaraokeLine)?.let(::karaokeRenderTimeWindow) }
            else emptyList()
        }
        val hasFrameMotion = hasKaraoke || quietIntervals.isNotEmpty()

        val initialPos = remember { latestPosition().toSafeInt() }
        val listState = remember {
            val initialIndex = timelineIndex.focusLineIndex(initialPos)
            LazyListState(firstVisibleItemIndex = initialIndex)
        }
        val manualScroll = remember { LyricManualScrollState() }
        var focusPosition by remember { mutableIntStateOf(initialPos) }
        var renderPosition by remember { mutableIntStateOf(initialPos) }
        var placementGeneration by remember { mutableIntStateOf(0) }
        var rowStagger by remember { mutableStateOf<LyricRowStagger?>(null) }
        var tappedLineIndex by remember { mutableStateOf<Int?>(null) }
        val fadeInOnSongSwitch = remember { isVisible }
        val lyricAlpha = remember { Animatable(if (fadeInOnSongSwitch) 0f else 1f) }
        LaunchedEffect(fadeInOnSongSwitch) {
            if (fadeInOnSongSwitch) {
                withFrameNanos { }
                lyricAlpha.animateTo(1f, tween(200))
            }
        }

        val displayFontFamily = rememberResolvedLyricFontFamily(
            preset = settings.fontPreset,
            customFontPath = settings.customFontPath,
            isDisplay = true,
        )
        val textFontFamily = rememberResolvedLyricFontFamily(
            preset = settings.fontPreset,
            customFontPath = settings.customFontPath,
            isDisplay = false,
        )
        val mainTracking = LyricTypography.mainLetterSpacing(settings.fontPreset)
        val subTracking = LyricTypography.secondaryLetterSpacing(settings.fontPreset)
        val fontFeatures = LyricTypography.fontFeatureSettings(settings.fontPreset)

        val activeStyle = remember(settings, displayFontFamily, mainTracking, fontFeatures) {
            TextStyle(
                fontFamily = displayFontFamily,
                fontSize = settings.activeSp.sp,
                fontWeight = settings.activeFontWeight,
                lineHeight = settings.lineHeightEm.em,
                letterSpacing = mainTracking,
                fontFeatureSettings = fontFeatures,
                textMotion = TextMotion.Animated,
            )
        }
        val accompanimentStyle = remember(settings, textFontFamily, subTracking, fontFeatures) {
            TextStyle(
                fontFamily = textFontFamily,
                fontSize = settings.translationSp.coerceAtLeast(16f).sp,
                fontWeight = settings.inactiveFontWeight,
                lineHeight = settings.lineHeightEm.em,
                letterSpacing = subTracking,
                fontFeatureSettings = fontFeatures,
                textMotion = TextMotion.Animated,
            )
        }
        val translationStyle = remember(settings, textFontFamily, subTracking, fontFeatures) {
            TextStyle(
                fontFamily = textFontFamily,
                fontSize = settings.translationSp.sp,
                fontWeight = settings.translationFontWeight,
                lineHeight = 1.20.em,
                letterSpacing = subTracking,
                fontFeatureSettings = fontFeatures,
                textMotion = TextMotion.Animated,
            )
        }
        val phoneticStyle = remember(settings, effectivePhoneticPosition, textFontFamily, fontFeatures) {
            if (effectivePhoneticPosition == LyricPhoneticPosition.BELOW_LINE) {
                TextStyle(
                    fontFamily = textFontFamily,
                    fontSize = (settings.translationSp * 0.94f).coerceIn(13f, 22f).sp,
                    fontWeight = settings.translationFontWeight,
                    lineHeight = 1.20.em,
                    fontFeatureSettings = fontFeatures,
                    textMotion = TextMotion.Animated,
                )
            } else {
                TextStyle(
                    fontFamily = textFontFamily,
                    fontSize = (settings.activeSp * 0.42f).coerceIn(11f, 15f).sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.01.em,
                    fontFeatureSettings = fontFeatures,
                    textMotion = TextMotion.Animated,
                )
            }
        }

        // 后台预计算逐字测量缓存，滚动零掉帧
        val textMeasurer = rememberTextMeasurer()
        val layoutCache = remember(synced, activeStyle, phoneticStyle, settings.showPhonetic, textMeasurer) {
            mutableStateOf(emptyMap<Int, List<SyllableLayout>>())
        }
        LaunchedEffect(layoutCache, settings.showPhonetic) {
            if (!hasKaraoke) return@LaunchedEffect
            layoutCache.value = withContext(Dispatchers.Default) {
                val normalStyle = activeStyle.copy(textDirection = TextDirection.Content)
                val pStyle = phoneticStyle.copy(textDirection = TextDirection.Content)
                val spaceWidth = textMeasurer.measure(" ", normalStyle).size.width.toFloat()
                buildMap {
                    lines.forEachIndexed { index, line ->
                        ensureActive()
                        if (line !is KaraokeLine.MainKaraokeLine) return@forEachIndexed
                        val syllables = if (line.alignment == KaraokeAlignment.End) {
                            line.syllables.dropLastWhile { it.content.isBlank() }
                        } else line.syllables
                        put(
                            index,
                            measureSyllablesAndDetermineAnimation(
                                syllables = syllables,
                                textMeasurer = textMeasurer,
                                style = normalStyle,
                                phoneticStyle = pStyle,
                                isAccompanimentLine = false,
                                spaceWidth = spaceWidth,
                                showPhonetic = settings.showPhonetic,
                            ),
                        )
                    }
                }
            }
        }

        // 手势拖拽监听
        LaunchedEffect(listState, manualScroll, isVisible) {
            if (!isVisible) {
                manualScroll.onHidden()
                return@LaunchedEffect
            }
            try {
                coroutineScope {
                    launch {
                        listState.interactionSource.interactions.collect { interaction ->
                            when (interaction) {
                                is DragInteraction.Start -> {
                                    tappedLineIndex = null
                                    manualScroll.onDragStarted()
                                }
                                is DragInteraction.Stop, is DragInteraction.Cancel -> manualScroll.onDragStopped()
                            }
                        }
                    }
                    manualScroll.followAfterManualScroll {
                        snapshotFlow { listState.isScrollInProgress }.first { !it }
                    }
                }
            } finally {
                tappedLineIndex = null
                manualScroll.onHidden()
            }
        }

        // 首像素跟手滚动拦截：第一像素即解除模糊并提亮非焦点行，同时联动播控区收显
        val nestedScrollConnection = remember(manualScroll) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput) {
                        val delta = available.y
                        if (delta != 0f) {
                            tappedLineIndex = null
                            manualScroll.onUserScroll()
                        }
                        if (delta < -10f) {
                            latestControlsCallback?.invoke(false)
                        } else if (delta > 10f) {
                            latestControlsCallback?.invoke(true)
                        }
                    }
                    return Offset.Zero
                }
            }
        }

        val lyricsFocusState = remember(synced, timelineIndex, quietIntervals) {
            derivedStateOf {
                val time = focusPosition
                val activeIndices = timelineIndex.activeMainIndices(time)
                val first = activeIndices.firstOrNull() ?: timelineIndex.upcomingMainIndex(time)
                LyricFocusState(first, activeIndices, lyricQuietIntervalAt(quietIntervals, time))
            }
        }

        val inactiveRowBrightness = if (manualScroll.isBrowsing) {
            maxOf(settings.inactiveBrightness, BROWSING_LYRIC_BRIGHTNESS)
        } else {
            settings.inactiveBrightness
        }

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .clipToBounds()
                .nestedScroll(nestedScrollConnection),
        ) {
            val density = LocalDensity.current
            val lyricViewportWidthDp = maxWidth
            val flingBehavior = remember(density) { LyricFlingBehavior(with(density) { 5.dp.toPx() }) }
            val keepAliveZone = (maxHeight * 0.30f).coerceAtLeast(160.dp)
            val keepAliveZonePx = with(density) { keepAliveZone.roundToPx() }
            val topAnchorOffset = maxOf(settings.offsetDp.dp, maxHeight * settings.readingPosition)
            val topAnchorOffsetPx = with(density) { topAnchorOffset.roundToPx() }

            // 按需 60Hz 平滑渲染时钟（仅在可见逐字扫光或呼吸等待球活动时运行，空闲期自动休眠省电）
            LaunchedEffect(isVisible, isPlaying, hasFrameMotion, keepAliveZonePx) {
                if (!isVisible) return@LaunchedEffect
                val entryPos = latestPosition().toSafeInt()
                focusPosition = entryPos
                renderPosition = entryPos
                var publishedBoundary = lyricMotionBoundaryIndex(motionBoundaries, entryPos)
                fun syncTime(pos: Int) {
                    val boundary = lyricMotionBoundaryIndex(motionBoundaries, pos)
                    if (boundary != publishedBoundary) {
                        publishedBoundary = boundary
                        focusPosition = pos
                    }
                    renderPosition = pos
                }

                if (isPlaying && hasFrameMotion) {
                    var lastTickNanos = 0L
                    while (isActive) {
                        val pos = latestPosition().toSafeInt()
                        syncTime(pos)
                        val activeMotion = lyricQuietIntervalAt(quietIntervals, pos) != null ||
                            (hasKaraoke && hasVisibleTimedVocals(
                                lines = lines,
                                listState = listState,
                                keepAliveZonePx = keepAliveZonePx,
                                renderWindows = renderWindows,
                                positionMs = pos,
                            ))
                        if (activeMotion) {
                            withFrameNanos { frameNanos ->
                                if (lastTickNanos == 0L || frameNanos - lastTickNanos >= RENDER_FRAME_INTERVAL_NANOS) {
                                    lastTickNanos = frameNanos
                                    syncTime(latestPosition().toSafeInt())
                                }
                            }
                        } else {
                            lastTickNanos = 0L
                            delay(42L)
                        }
                    }
                } else {
                    snapshotFlow { latestPosition().toSafeInt() }.collect { pos ->
                        syncTime(pos)
                    }
                }
            }

            // 50ms 级联波浪跟进 + 逐字提前预滚 + 中断安全淡入淡出
            LaunchedEffect(
                settings.autoFollowEnabled,
                isVisible,
                topAnchorOffsetPx,
                keepAliveZonePx,
                hasKaraoke,
            ) {
                if (!settings.autoFollowEnabled || !isVisible) return@LaunchedEffect
                rowStagger = null
                var positionedIndex: Int? = null
                var positionedByCue = false
                var previousPosition = latestPosition().toSafeInt()
                var initialPositionPending = true

                try {
                    snapshotFlow {
                        val pos = if (hasKaraoke) renderPosition else focusPosition
                        val focus = lyricsFocusState.value
                        val focusIdx = focus.firstIndex
                        val tapped = tappedLineIndex
                        val targetIdx = when {
                            tapped != null && !manualScroll.isBrowsing &&
                                (manualScroll.lineSelectionPending || (tapped != focusIdx && tapped in focus.allIndices)) -> tapped
                            positionedIndex != null && viewportCues.isNotEmpty() &&
                                !manualScroll.isBrowsing && !manualScroll.returnToPlaybackPending &&
                                pos >= previousPosition -> {
                                val currentPositioned = positionedIndex!!
                                if (focusIdx >= currentPositioned) positionedByCue = false
                                val cueTarget = timedWordViewportTarget(
                                    focusedIndex = focusIdx,
                                    positionedIndex = currentPositioned,
                                    cueMillis = viewportCues.getOrNull(currentPositioned),
                                    previousPosition = if (isPlaying) previousPosition else pos,
                                    position = pos,
                                    positionedByCue = positionedByCue,
                                )
                                if (cueTarget > maxOf(currentPositioned, focusIdx) && focus.allIndices.size > 1) {
                                    if (positionedByCue) currentPositioned else focusIdx
                                } else {
                                    cueTarget
                                }
                            }
                            else -> focusIdx
                        }
                        // 压缩为单个原始 Long，避免 60Hz 逐帧分配 ArrayList + 装箱
                        val flags = (if (manualScroll.isBrowsing || isSelecting) 1L else 0L) or
                            (if (manualScroll.returnToPlaybackPending) 2L else 0L) or
                            (if (listState.isScrollInProgress) 4L else 0L)
                        ((targetIdx.toLong() + 1L) shl 32) or ((focusIdx.toLong() + 1L) shl 4) or flags
                    }.collect { packed ->
                        val targetIndex = ((packed ushr 32) - 1L).toInt()
                        val focusIndex = (((packed ushr 4) and 0x0FFF_FFFFL) - 1L).toInt()
                        val isBrowsing = (packed and 1L) != 0L
                        val returnPending = (packed and 2L) != 0L
                        val scrolling = (packed and 4L) != 0L
                        val nowPos = latestPosition().toSafeInt()
                        if (nowPos < previousPosition) positionedByCue = false
                        previousPosition = nowPos

                        if (isBrowsing || (scrolling && !returnPending)) return@collect
                        if (targetIndex == positionedIndex && !returnPending) return@collect
                        if (lines.isEmpty()) return@collect

                        val layout = listState.layoutInfo
                        val viewportStart = layout.viewportStartOffset + keepAliveZonePx
                        val viewportEnd = layout.viewportEndOffset - keepAliveZonePx
                        var firstVisibleIndex: Int? = null
                        var firstFullIndex: Int? = null
                        var fullLineCount = 0
                        for (item in layout.visibleItemsInfo) {
                            if (item.index >= lines.size || !isLyricLineVisible(
                                    item.offset,
                                    item.size,
                                    layout.viewportStartOffset,
                                    layout.viewportEndOffset,
                                    keepAliveZonePx,
                                )
                            ) continue
                            if (firstVisibleIndex == null) firstVisibleIndex = item.index
                            if (item.offset >= viewportStart && item.offset + item.size <= viewportEnd) {
                                if (firstFullIndex == null) firstFullIndex = item.index
                                fullLineCount++
                            }
                        }
                        val firstIndex = firstFullIndex ?: firstVisibleIndex
                        val shouldSnap = firstIndex == null || shouldSnapLyricScroll(
                            lines = lines,
                            fromIndex = firstIndex,
                            toIndex = targetIndex,
                            visibleLineCount = fullLineCount.coerceAtLeast(1),
                        )

                        var requestedStagger: LyricRowStagger? = null
                        val tappedAtScroll = tappedLineIndex
                        val positioned = runInterruptibleLyricJump(
                            restoreVisibility = {
                                if (rowStagger === requestedStagger) rowStagger = null
                                lyricAlpha.snapTo(1f)
                            },
                        ) {
                            if (shouldSnap && !initialPositionPending && lyricAlpha.value > 0f) {
                                lyricAlpha.animateTo(0f, tween(120))
                            }
                            if (manualScroll.isBrowsing) {
                                return@runInterruptibleLyricJump false
                            }
                            val prevIdx = positionedIndex
                            val timingGap = if (hasKaraoke && !returnPending && prevIdx != null && targetIndex > prevIdx) {
                                lines[targetIndex].start.toLong() - lines[prevIdx].end
                            } else null
                            requestedStagger = if (shouldSnap || initialPositionPending) null else lyricRowStagger(
                                layout = listState.layoutInfo,
                                keepAlivePx = keepAliveZonePx,
                                targetIndex = targetIndex,
                                anchorPx = topAnchorOffsetPx,
                                lineCount = lines.size,
                                isLineSelection = manualScroll.lineSelectionPending,
                                timedWordGapMillis = timingGap,
                            )
                            rowStagger = requestedStagger
                            listState.scrollToItem(targetIndex.coerceIn(0, lines.lastIndex), 0)
                            if (shouldSnap || initialPositionPending) {
                                placementGeneration++
                                withFrameNanos { }
                                if (lyricAlpha.value < 1f) {
                                    launch { lyricAlpha.animateTo(1f, tween(180)) }
                                }
                            }
                            true
                        }
                        if (positioned) {
                            initialPositionPending = false
                            positionedIndex = targetIndex
                            positionedByCue = targetIndex > focusIndex && targetIndex != tappedAtScroll
                            if (tappedAtScroll == tappedLineIndex) {
                                if (tappedAtScroll != null && tappedAtScroll == focusIndex) {
                                    tappedLineIndex = null
                                }
                                manualScroll.onPlaybackPositioned()
                            }
                        }
                    }
                } finally {
                    withContext(NonCancellable) { lyricAlpha.snapTo(1f) }
                }
            }

            val motionScope = key(placementGeneration) { rememberCoroutineScope() }
            val rowMotion = remember(motionScope) { LyricRowsMotion(motionScope) }

            Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                flingBehavior = flingBehavior,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 将外层切入淡入直接并入单一 BlendMode.Plus 离屏层，杜绝外层 alpha<1f 破坏加法混色致首帧变暗
                        alpha = (lyricAlpha.value * entryAlphaProvider()).coerceIn(0f, 1f)
                        blendMode = BlendMode.Plus
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithCache {
                        val topFadePx = 48.dp.toPx()
                        val bottomFadePx = 100.dp.toPx()
                        val edgeBrush = lyricEdgeFadeBrush(size.height, topFadePx, bottomFadePx)
                        onDrawWithContent {
                            if (size.width <= 0f || size.height <= 0f) return@onDrawWithContent
                            clipRect {
                                this@onDrawWithContent.drawContent()
                                if (edgeBrush != null) {
                                    drawRect(brush = edgeBrush, blendMode = BlendMode.DstIn)
                                }
                            }
                        }
                    }
                    .layout { measurable, constraints ->
                        val extraHeightPx = keepAliveZonePx * 2
                        val placeable = measurable.measure(
                            constraints.copy(maxHeight = constraints.maxHeight + extraHeightPx),
                        )
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.place(0, -keepAliveZonePx)
                        }
                    },
                contentPadding = PaddingValues(
                    top = topAnchorOffset + keepAliveZone,
                    bottom = bottomPadding + keepAliveZone,
                ),
            ) {
                itemsIndexed(
                    items = lines,
                    key = { index, line -> "${line.start}-${line.end}-$index" },
                    contentType = { _, _ -> "lyric_line" },
                ) { index, line ->
                    val isCurrentFocusLine by remember(lyricsFocusState, index) {
                        derivedStateOf { index in lyricsFocusState.value.allIndices }
                    }
                    val isLineRtl = when (line) {
                        is KaraokeLine -> remember(line.syllables) { line.syllables.any { it.content.isRtl() } }
                        is SyncedLine -> remember(line.content) { line.content.isRtl() }
                        else -> false
                    }
                    val isLineRightAligned = when (line) {
                        is KaraokeLine -> remember(line.alignment) { line.alignment == KaraokeAlignment.End }
                        else -> false
                    }
                    val isVisualRightAligned = remember(isLineRightAligned, isLineRtl) {
                        if (isLineRightAligned) !isLineRtl else isLineRtl
                    }

                    val distanceWeightState = remember(lyricsFocusState, index) {
                        derivedStateOf {
                            val focus = lyricsFocusState.value
                            val start = focus.allIndices.firstOrNull() ?: focus.firstIndex
                            val end = focus.allIndices.lastOrNull() ?: focus.firstIndex
                            maxOf(0, start - index, index - end)
                        }
                    }
                    val blurDistance by remember(distanceWeightState) {
                        derivedStateOf {
                            distanceWeightState.value.coerceAtMost(MAX_LYRIC_BLUR_DISTANCE)
                        }
                    }

                    val quietInterval by remember(lyricsFocusState, index) {
                        derivedStateOf {
                            val focus = lyricsFocusState.value
                            focus.quietInterval.takeIf { index == focus.firstIndex }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .layout { measurable, constraints ->
                                val row = measurable.measure(constraints)
                                layout(row.width, row.height) {
                                    val y = rowMotion.offset(
                                        index = index,
                                        layout = listState.layoutInfo,
                                        lineCount = lines.size,
                                        browsing = manualScroll.isBrowsing && listState.isScrollInProgress,
                                        stagger = rowStagger,
                                    )
                                    row.place(0, y)
                                }
                            }
                            .padding(
                                bottom = if (line is KaraokeLine.AccompanimentKaraokeLine) 0.dp else LyricRowSeparation,
                            ),
                        horizontalAlignment = if (isVisualRightAligned) Alignment.End else Alignment.Start,
                    ) {
                        quietInterval?.let { interval ->
                            val previousTextLine = remember(lines, index) {
                                (index - 1 downTo 0).firstNotNullOfOrNull { prevIdx ->
                                    lines[prevIdx].takeUnless { it is KaraokeLine.AccompanimentKaraokeLine }
                                }
                            }
                            val trailingTextPadding = 8.dp + LyricRowSeparation
                            val leadingTextPadding = 8.dp
                            val centerOffset = if (previousTextLine == null) {
                                0.dp
                            } else {
                                (leadingTextPadding - trailingTextPadding) / 2
                            }
                            val dotsAlign = when (val prev = previousTextLine ?: line) {
                                is KaraokeLine -> prev.alignment
                                is SyncedLine -> if (prev.content.isRtl()) KaraokeAlignment.End else KaraokeAlignment.Start
                                else -> KaraokeAlignment.Start
                            }
                            LyricWaitingDots(
                                interval = interval,
                                currentTime = { renderPosition },
                                alignment = dotsAlign,
                                centerOffset = centerOffset,
                                horizontalInset = 4.dp,
                                lineSpacing = LyricInterludeSpacing,
                            )
                        }

                        val isLineSelected = index in selectedIndices
                        val targetBlurRadius = if (
                            settings.blurEnabled &&
                            !manualScroll.isBrowsing &&
                            !listState.isScrollInProgress &&
                            !isSelecting
                        ) {
                            with(density) { (blurDistance * settings.blurDelta).dp.toPx() }
                        } else 0f

                        when (line) {
                            is KaraokeLine.MainKaraokeLine -> {
                                PlayerLyricsLineItem(
                                    isFocused = if (isSelecting) isLineSelected else isCurrentFocusLine,
                                    isSelected = isLineSelected,
                                    isRightAligned = isVisualRightAligned,
                                    onLineClicked = {
                                        if (isSelecting) {
                                            handleSelectionTap(index)
                                        } else {
                                            tappedLineIndex = index
                                            manualScroll.onLineSelected()
                                            onSeekTo(line.start.toLong())
                                        }
                                    },
                                    onLinePressed = {
                                        handleLineLongPress(index)
                                    },
                                    blurRadius = targetBlurRadius,
                                    inactiveBrightness = if (isSelecting) 0.34f else inactiveRowBrightness,
                                    inactiveScale = if (isSelecting) 0.985f else settings.inactiveScale,
                                    blendMode = BlendMode.SrcOver,
                                ) {
                                    val window = remember(line, renderWindows, index) {
                                        renderWindows.getOrNull(index) ?: karaokeRenderTimeWindow(line)
                                    }
                                    val lineTimeProvider = remember(window) {
                                        if (window == null) {
                                            { renderPosition }
                                        } else {
                                            val sampled = derivedStateOf { window.sample(renderPosition) }
                                            val provider: () -> Int = { sampled.value }
                                            provider
                                        }
                                    }
                                    val precalculatedLayouts = remember(layoutCache, index) {
                                        Snapshot.withoutReadObservation { layoutCache.value[index] }
                                    }
                                    CompositionLocalProvider(LocalTextStyle provides translationStyle) {
                                        PlayerKaraokeLineText(
                                            line = line,
                                            currentTimeProvider = lineTimeProvider,
                                            isFocused = isCurrentFocusLine,
                                            inactiveBrightness = inactiveRowBrightness,
                                            normalLineTextStyle = activeStyle,
                                            accompanimentLineTextStyle = accompanimentStyle,
                                            phoneticTextStyle = phoneticStyle,
                                            activeColor = Color.White,
                                            blendMode = BlendMode.SrcOver,
                                            showTranslation = settings.showTranslation,
                                            showPhonetic = settings.showPhonetic,
                                            glowEnabled = settings.glowEnabled,
                                            liftEnabled = settings.liftEnabled,
                                            longToneEnabled = settings.longToneEnabled,
                                            precalculatedLayouts = precalculatedLayouts,
                                            textMeasurer = textMeasurer,
                                            horizontalPadding = 4.dp,
                                            availableWidthDp = lyricViewportWidthDp,
                                        )
                                    }
                                }
                            }

                            is SyncedLine -> {
                                // 纯逐行 LRC 无行内 0.20 未唱字遮罩，未聚焦时补上 0.24 基底透明度，
                                // 与外层 inactiveBrightness(0.40) 相乘得到 ~0.10 柔暗效果，保证和逐字歌词同等级立体对比。
                                val syncedLineInternalAlpha = animateFloatAsState(
                                    targetValue = if (isCurrentFocusLine || manualScroll.isBrowsing || isSelecting) 1f else 0.28f,
                                    animationSpec = LyricFocusTransition,
                                    label = "SyncedLineInternalAlpha",
                                )
                                PlayerLyricsLineItem(
                                    isFocused = if (isSelecting) isLineSelected else isCurrentFocusLine,
                                    isSelected = isLineSelected,
                                    isRightAligned = isLineRtl,
                                    onLineClicked = {
                                        if (isSelecting) {
                                            handleSelectionTap(index)
                                        } else {
                                            tappedLineIndex = index
                                            manualScroll.onLineSelected()
                                            onSeekTo(line.start.toLong())
                                        }
                                    },
                                    onLinePressed = {
                                        handleLineLongPress(index)
                                    },
                                    blurRadius = targetBlurRadius,
                                    inactiveBrightness = if (isSelecting) 0.34f else inactiveRowBrightness,
                                    inactiveScale = if (isSelecting) 0.985f else settings.inactiveScale,
                                    blendMode = BlendMode.SrcOver,
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp, horizontal = 4.dp)
                                            .graphicsLayer { alpha = syncedLineInternalAlpha.value },
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        horizontalAlignment = if (isLineRtl) Alignment.End else Alignment.Start,
                                    ) {
                                        val showPhoneticAbove = settings.showPhonetic &&
                                            effectivePhoneticPosition == LyricPhoneticPosition.ABOVE_SYLLABLE
                                        if (showPhoneticAbove) {
                                            line.phonetic?.let { phonetic ->
                                                Text(
                                                    text = phonetic,
                                                    style = phoneticStyle,
                                                    color = Color.White.copy(alpha = 0.62f),
                                                    textAlign = if (isLineRtl) TextAlign.End else TextAlign.Start,
                                                )
                                            }
                                        }
                                        Text(
                                            text = line.content,
                                            style = activeStyle,
                                            color = Color.White,
                                            textAlign = if (isLineRtl) TextAlign.End else TextAlign.Start,
                                        )
                                        if (settings.showTranslation) {
                                            line.translation?.let { trans ->
                                                Text(
                                                    text = trans,
                                                    style = translationStyle,
                                                    color = Color.White.copy(alpha = 0.40f),
                                                    textAlign = if (isLineRtl) TextAlign.End else TextAlign.Start,
                                                )
                                            }
                                        }
                                        if (settings.showPhonetic && !showPhoneticAbove) {
                                            line.phonetic?.let { phonetic ->
                                                Text(
                                                    text = phonetic,
                                                    style = phoneticStyle,
                                                    color = Color.White.copy(alpha = 0.44f),
                                                    textAlign = if (isLineRtl) TextAlign.End else TextAlign.Start,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            else -> Unit
                        }
                    }
                }
                item("BottomSpacing") {
                    Spacer(modifier = Modifier.fillMaxWidth().height(2000.dp))
                }
            }

            // 统一歌词多选浮条（原生真折射 BottomNavigationContact：× / 复制 / 有色海报）
            AnimatedVisibility(
                visible = isSelecting,
                enter = slideInVertically(SpringPresets.bouncy()) { it } + fadeIn(SpringPresets.bouncy()),
                exit = slideOutVertically(SpringPresets.standard()) { it } + fadeOut(SpringPresets.standard()),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = (bottomPadding - 16.dp).coerceAtLeast(12.dp)),
            ) {
                val haptics = LocalHapticFeedback.current
                val sortedLines = remember(selectedIndices, lines) {
                    selectedIndices.sorted().mapNotNull { lines.getOrNull(it) }
                }
                CompositionLocalProvider(
                    LocalIosToolbarActionGroup provides null,
                    LocalGlassSurfaceStyle provides GlassSurfaceStyle.Navigation,
                ) {
                    BottomNavigationContact(
                        backdrop = resolvedBarBackdrop,
                        fillMaxWidth = false,
                    ) {
                        GlassSurface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedIndices = emptySet()
                            },
                            emphasis = GlassEmphasis.Regular,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            backdrop = resolvedBarBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                SfIcon("xmark", cancelLabel, tint = Color.White, size = 14.dp, weight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                        GlassSurface(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                copyLinesToClipboard(sortedLines)
                                selectedIndices = emptySet()
                            },
                            emphasis = GlassEmphasis.Regular,
                            style = GlassSurfaceStyle.Navigation,
                            shape = Capsule(),
                            backdrop = resolvedBarBackdrop,
                            nativeNavigationFlex = true,
                            modifier = Modifier.height(44.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SfIcon("doc.on.doc", null, tint = Color.White, size = 15.dp)
                                Text(
                                    text = copyLabel,
                                    style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }

                        if (onOpenLyricPoster != null) {
                            Spacer(Modifier.width(SpringPresets.LiquidContactRestingGap))

                            GlassSurface(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val posterLines = sortedLines.mapNotNull { line ->
                                        val mainText = formatCopyableLyricText(line, includeTranslation = false)
                                        if (mainText.isBlank()) return@mapNotNull null
                                        val transText = if (settings.showTranslation) {
                                            when (line) {
                                                is KaraokeLine.MainKaraokeLine -> line.translation
                                                is SyncedLine -> line.translation
                                                else -> null
                                            }?.takeIf { it.isNotBlank() }
                                        } else null
                                        LyricPosterLine(text = mainText, translation = transText)
                                    }
                                    selectedIndices = emptySet()
                                    if (posterLines.isNotEmpty()) {
                                        onOpenLyricPoster(posterLines)
                                    }
                                },
                                emphasis = GlassEmphasis.Prominent,
                                style = GlassSurfaceStyle.Navigation,
                                shape = Capsule(),
                                navigationSurfaceColor = barAccentColor,
                                backdrop = resolvedBarBackdrop,
                                nativeNavigationFlex = true,
                                modifier = Modifier.height(44.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SfIcon("photo", null, tint = Color.White, size = 15.dp)
                                    Text(
                                        text = posterLabel,
                                        style = IosTypography.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun PlayerLyricsLineItem(
    isFocused: Boolean,
    isRightAligned: Boolean,
    onLineClicked: () -> Unit,
    onLinePressed: () -> Unit,
    blurRadius: Float,
    inactiveBrightness: Float,
    inactiveScale: Float,
    blendMode: BlendMode,
    isSelected: Boolean = false,
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1f else inactiveScale,
        animationSpec = if (isFocused) LyricFocusScaleIn else LyricFocusScaleOut,
        label = "LyricRowScale",
    )
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.965f else 1f,
        animationSpec = SpringPresets.liquidPress(),
        label = "LyricRowPressScale",
    )
    val brightnessState = animateFloatAsState(
        targetValue = if (isFocused) 1f else inactiveBrightness,
        animationSpec = LyricFocusTransition,
        label = "LyricRowBrightness",
    )
    val blurState = animateFloatAsState(
        targetValue = blurRadius,
        animationSpec = LyricFocusTransition,
        label = "LyricRowBlur",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = scaleState.value * pressScaleState.value
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(if (isRightAligned) 1f else 0f, 1f)
                this.blendMode = blendMode
                val resolvedAlpha = brightnessState.value.coerceIn(0.08f, 1f)
                val resolvedBlur = blurState.value
                // 聚焦高亮行（alpha=1, blur=0, SrcOver）直出 Auto 省去大尺寸离屏 FBO，其余行保持 Offscreen 防深灰闪帧
                compositingStrategy = if (blendMode != BlendMode.SrcOver || resolvedAlpha < 0.999f || resolvedBlur >= 0.01f) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
                alpha = resolvedAlpha
                renderEffect = cachedLyricBlurEffect(resolvedBlur)
            }
            .clip(LyricRowShape)
            .then(
                if (isSelected) {
                    Modifier.background(Color.White.copy(alpha = 0.13f), LyricRowShape)
                } else {
                    Modifier
                },
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onLineClicked()
                },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLinePressed()
                },
            ),
    ) {
        content()
    }
}

private fun lyricEdgeFadeBrush(height: Float, top: Float, bottom: Float): Brush? {
    if (height <= 0f || (top <= 0f && bottom <= 0f)) return null
    val topFraction = (top / height).coerceIn(0f, 1f)
    val bottomFraction = (bottom / height).coerceIn(0f, 1f - topFraction)
    return Brush.verticalGradient(
        0f to if (topFraction > 0f) Color.Transparent else Color.Black,
        topFraction to Color.Black,
        1f - bottomFraction to Color.Black,
        1f to if (bottomFraction > 0f) Color.Transparent else Color.Black,
        endY = height,
    )
}

private fun ISyncedLine.hasTimedVocals(): Boolean = this is KaraokeLine.MainKaraokeLine &&
    (syllables.isNotEmpty() || accompanimentLines?.any { it.syllables.isNotEmpty() } == true)

private fun ISyncedLine.effectiveMainEnd(): Int = if (this is KaraokeLine.MainKaraokeLine) {
    maxOf(end, accompanimentLines?.maxOfOrNull { it.end } ?: end)
} else {
    end
}

private fun Long.toSafeInt(): Int =
    coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

// -----------------------------------------------------------------------------
// 歌词时间轴算法（O(N) 预建索引 + O(log N) 二分查询 + O(1) 和声反查）
// -----------------------------------------------------------------------------

internal class LyricTimelineIndex(private val lines: List<ISyncedLine>) {
    val accompanimentToMainMap: Map<Int, Int> = lyricAccompanimentOwners(lines)
    private val ownerToAccompaniments: Map<Int, IntArray>
    private val leftIndices: IntArray
    private val leftStarts: IntArray
    private val rightIndices: IntArray
    private val rightStarts: IntArray
    private val allMainIndices: IntArray
    private val allMainStarts: IntArray

    init {
        val leftIdxList = ArrayList<Int>(lines.size)
        val rightIdxList = ArrayList<Int>(lines.size / 4 + 1)
        val allIdxList = ArrayList<Int>(lines.size)
        for (i in lines.indices) {
            val line = lines[i]
            if (line is KaraokeLine.AccompanimentKaraokeLine) continue
            allIdxList.add(i)
            if ((line as? KaraokeLine)?.alignment == KaraokeAlignment.End) {
                rightIdxList.add(i)
            } else {
                leftIdxList.add(i)
            }
        }
        leftIndices = IntArray(leftIdxList.size) { leftIdxList[it] }
        leftStarts = IntArray(leftIdxList.size) { lines[leftIdxList[it]].start }
        rightIndices = IntArray(rightIdxList.size) { rightIdxList[it] }
        rightStarts = IntArray(rightIdxList.size) { lines[rightIdxList[it]].start }
        allMainIndices = IntArray(allIdxList.size) { allIdxList[it] }
        allMainStarts = IntArray(allIdxList.size) { lines[allIdxList[it]].start }

        val grouped = HashMap<Int, MutableList<Int>>()
        for ((accIdx, owner) in accompanimentToMainMap) {
            grouped.getOrPut(owner) { ArrayList(2) }.add(accIdx)
        }
        ownerToAccompaniments = grouped.mapValues { (_, list) -> IntArray(list.size) { list[it] } }
    }

    private fun latestAtOrBefore(indices: IntArray, starts: IntArray, positionMs: Int): Int {
        if (starts.isEmpty() || positionMs < starts[0]) return -1
        var lo = 0
        var hi = starts.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (starts[mid] <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return if (ans >= 0) indices[ans] else -1
    }

    fun latestMainIndices(positionMs: Int): List<Int> {
        val left = latestAtOrBefore(leftIndices, leftStarts, positionMs)
        val right = latestAtOrBefore(rightIndices, rightStarts, positionMs)
        return when {
            left < 0 && right < 0 -> emptyList()
            left < 0 -> listOf(right)
            right < 0 -> listOf(left)
            left <= right -> listOf(left, right)
            else -> listOf(right, left)
        }
    }

    fun activeMainIndices(positionMs: Int): List<Int> {
        val latest = latestMainIndices(positionMs)
        if (latest.isEmpty()) return emptyList()
        return latest.filter { index ->
            if (positionMs < lines[index].effectiveMainEnd()) return@filter true
            val accs = ownerToAccompaniments[index] ?: return@filter false
            for (accIdx in accs) {
                val acc = lines[accIdx]
                if (positionMs >= acc.start && positionMs < acc.end) return@filter true
            }
            false
        }
    }

    fun upcomingMainIndex(positionMs: Int): Int {
        if (allMainStarts.isEmpty()) return 0
        var lo = 0
        var hi = allMainStarts.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (allMainStarts[mid] > positionMs) {
                ans = mid
                hi = mid - 1
            } else {
                lo = mid + 1
            }
        }
        return if (ans >= 0) allMainIndices[ans] else allMainIndices.last()
    }

    fun focusLineIndex(positionMs: Int): Int =
        activeMainIndices(positionMs).firstOrNull() ?: upcomingMainIndex(positionMs)
}

/** O(N) 双趟前向/后向扫描建立和声归属（替代旧 O(N × A) 重复扫描）。 */
internal fun lyricAccompanimentOwners(lines: List<ISyncedLine>): Map<Int, Int> {
    if (lines.isEmpty()) return emptyMap()
    val n = lines.size
    val prevMain = IntArray(n) { -1 }
    var lastMain = -1
    for (i in 0 until n) {
        if (lines[i] !is KaraokeLine.AccompanimentKaraokeLine) {
            lastMain = i
        } else {
            prevMain[i] = lastMain
        }
    }
    var nextMain = -1
    val result = HashMap<Int, Int>()
    for (i in n - 1 downTo 0) {
        val line = lines[i]
        if (line !is KaraokeLine.AccompanimentKaraokeLine) {
            nextMain = i
        } else {
            val before = prevMain[i]
            val after = nextMain
            val owner = when {
                before < 0 -> after
                after < 0 -> before
                (line.start - lines[before].start).absoluteValue <=
                    (lines[after].start - line.start).absoluteValue -> before
                else -> after
            }
            if (owner >= 0) result[i] = owner
        }
    }
    return result
}

internal fun latestMainLyricLineIndices(lines: List<ISyncedLine>, positionMs: Int): List<Int> {
    var leftIndex = -1
    var rightIndex = -1
    for (index in lines.indices) {
        val line = lines[index]
        if (line.start > positionMs) break
        if (line !is KaraokeLine.AccompanimentKaraokeLine) {
            if ((line as? KaraokeLine)?.alignment == KaraokeAlignment.End) {
                rightIndex = index
            } else {
                leftIndex = index
            }
        }
    }
    return when {
        leftIndex < 0 && rightIndex < 0 -> emptyList()
        leftIndex < 0 -> listOf(rightIndex)
        rightIndex < 0 -> listOf(leftIndex)
        leftIndex <= rightIndex -> listOf(leftIndex, rightIndex)
        else -> listOf(rightIndex, leftIndex)
    }
}

internal fun activeMainLyricLineIndices(
    lines: List<ISyncedLine>,
    positionMs: Int,
    accompanimentToMainMap: Map<Int, Int> = lyricAccompanimentOwners(lines),
): List<Int> = latestMainLyricLineIndices(lines, positionMs).filter { index ->
    positionMs < lines[index].effectiveMainEnd() || accompanimentToMainMap.any { (accompanimentIndex, owner) ->
        val accompaniment = lines[accompanimentIndex]
        owner == index && positionMs >= accompaniment.start && positionMs < accompaniment.end
    }
}

internal fun upcomingMainLyricLineIndex(lines: List<ISyncedLine>, positionMs: Int): Int {
    if (lines.isEmpty()) return 0
    var lo = 0
    var hi = lines.lastIndex
    var firstAfter = lines.size
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lines[mid].start > positionMs) {
            firstAfter = mid
            hi = mid - 1
        } else {
            lo = mid + 1
        }
    }
    for (i in firstAfter until lines.size) {
        if (lines[i] !is KaraokeLine.AccompanimentKaraokeLine) return i
    }
    for (i in lines.lastIndex downTo 0) {
        if (lines[i] !is KaraokeLine.AccompanimentKaraokeLine) return i
    }
    return 0
}

internal fun lyricFocusLineIndex(
    lines: List<ISyncedLine>,
    positionMs: Int,
    accompanimentToMainMap: Map<Int, Int> = lyricAccompanimentOwners(lines),
): Int = activeMainLyricLineIndices(lines, positionMs, accompanimentToMainMap).firstOrNull()
    ?: upcomingMainLyricLineIndex(lines, positionMs)

internal fun lyricQuietIntervals(
    lines: List<ISyncedLine>,
    accompanimentToMainMap: Map<Int, Int> = lyricAccompanimentOwners(lines),
): List<IntRange> {
    val vocals = ArrayList<IntRange>(lines.size)
    val replacedAt = IntArray(lines.size)
    var nextLeft = Int.MAX_VALUE
    var nextRight = Int.MAX_VALUE
    for (index in lines.indices.reversed()) {
        val line = lines[index]
        if (line is KaraokeLine.AccompanimentKaraokeLine) continue
        val rightAligned = (line as? KaraokeLine)?.alignment == KaraokeAlignment.End
        val replaced = if (rightAligned) nextRight else nextLeft
        replacedAt[index] = replaced
        if (rightAligned) nextRight = minOf(nextRight, line.start)
        else nextLeft = minOf(nextLeft, line.start)
        val end = minOf(line.end, replaced)
        if (line.start < end) vocals += (line.start until end)
        if (line is KaraokeLine.MainKaraokeLine) {
            for (accompaniment in line.accompanimentLines.orEmpty()) {
                val accompanimentEnd = minOf(accompaniment.end, replaced)
                if (accompaniment.start < accompanimentEnd) {
                    vocals += (accompaniment.start until accompanimentEnd)
                }
            }
        }
    }
    for ((index, owner) in accompanimentToMainMap) {
        val start = maxOf(lines[index].start, lines[owner].start)
        val end = minOf(lines[index].end, replacedAt[owner])
        if (start < end) vocals += (start until end)
    }
    vocals.sortBy { it.first }
    return buildList {
        var vocalEnd = 0
        for (voice in vocals) {
            if (voice.first.toLong() - vocalEnd > MIN_QUIET_INTERVAL_MS) {
                add(vocalEnd until voice.first)
            }
            vocalEnd = maxOf(vocalEnd, voice.last + 1)
        }
    }
}

internal fun lyricQuietIntervalAt(quietIntervals: List<IntRange>, positionMs: Int): IntRange? {
    val index = quietIntervals.binarySearch { interval ->
        when {
            positionMs < interval.first -> 1
            positionMs > interval.last -> -1
            else -> 0
        }
    }
    return quietIntervals.getOrNull(index)
}

internal fun lyricMotionBoundaries(lines: List<ISyncedLine>): List<Int> = buildSet {
    for (line in lines) {
        add(line.start)
        add(line.end)
        if (line is KaraokeLine.MainKaraokeLine) {
            for (accompaniment in line.accompanimentLines.orEmpty()) {
                add(accompaniment.start)
                add(accompaniment.end)
            }
        }
    }
}.sorted()

internal fun lyricMotionBoundaryIndex(boundaries: List<Int>, positionMs: Int): Int {
    val index = boundaries.binarySearch(positionMs)
    return if (index >= 0) index else -index - 2
}

internal fun isLyricLineVisible(
    itemOffset: Int,
    itemSize: Int,
    viewportStart: Int,
    viewportEnd: Int,
    keepAliveZonePx: Int,
): Boolean = itemSize > 0 &&
    itemOffset + itemSize > viewportStart + keepAliveZonePx &&
    itemOffset < viewportEnd - keepAliveZonePx

internal fun shouldSnapLyricScroll(
    lines: List<ISyncedLine>,
    fromIndex: Int,
    toIndex: Int,
    visibleLineCount: Int,
): Boolean {
    if (visibleLineCount <= 0 || lines.isEmpty()) return false
    val low = minOf(fromIndex, toIndex).coerceIn(0, lines.lastIndex)
    val high = maxOf(fromIndex, toIndex).coerceIn(0, lines.lastIndex)
    var remaining = visibleLineCount + 2
    for (index in low until high) {
        if (lines[index] !is KaraokeLine.AccompanimentKaraokeLine && --remaining == 0) return true
    }
    return false
}

internal suspend fun runInterruptibleLyricJump(
    restoreVisibility: suspend () -> Unit,
    jump: suspend () -> Boolean,
): Boolean = coroutineScope {
    var completed = false
    launch {
        try {
            completed = jump()
        } finally {
            if (!completed) {
                withContext(NonCancellable) { restoreVisibility() }
            }
        }
    }.join()
    completed
}

private fun hasVisibleTimedVocals(
    lines: List<ISyncedLine>,
    listState: LazyListState,
    keepAliveZonePx: Int,
    renderWindows: List<KaraokeRenderTimeWindow?>,
    positionMs: Int,
): Boolean {
    val layout = listState.layoutInfo
    return layout.visibleItemsInfo.any { item ->
        isLyricLineVisible(
            item.offset,
            item.size,
            layout.viewportStartOffset,
            layout.viewportEndOffset,
            keepAliveZonePx,
        ) && (renderWindows.getOrNull(item.index)?.canChangeAt(positionMs)
            ?: (lines.getOrNull(item.index)?.hasTimedVocals() == true))
    }
}

internal fun formatCopyableLyricText(
    line: ISyncedLine,
    includeTranslation: Boolean,
): String = when (line) {
    is KaraokeLine -> buildString {
        append(line.syllables.joinToString("") { it.content }.trim())
        if (includeTranslation) {
            line.translation?.trim()?.takeIf { it.isNotEmpty() }?.let {
                if (isNotEmpty()) append('\n')
                append(it)
            }
        }
    }

    is SyncedLine -> buildString {
        append(line.content.trim())
        if (includeTranslation) {
            line.translation?.trim()?.takeIf { it.isNotEmpty() }?.let {
                if (isNotEmpty()) append('\n')
                append(it)
            }
        }
    }

    else -> ""
}
