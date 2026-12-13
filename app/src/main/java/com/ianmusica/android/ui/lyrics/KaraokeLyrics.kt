package com.ianmusica.android.ui.lyrics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.layout.LookaheadScope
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
import com.ianmusica.android.domain.LyricSettings
import com.ianmusica.android.ui.components.AppToastManager
import com.ianmusica.android.ui.components.IanProgressIndicator
import com.ianmusica.android.ui.components.SpringPresets
import com.kyant.capsule.ContinuousRoundedRectangle
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.synced.SyncedLine
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeBreathingDots
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeBreathingDotsDefaults
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.SyllableLayout
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.measureSyllablesAndDetermineAnimation
import com.mocharealm.accompanist.lyrics.ui.utils.isRtl
import com.mocharealm.accompanist.lyrics.ui.utils.modifier.springPlacement
import io.github.neoruaa.glasmio.core.IosTypography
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
 * 1:1 对齐参考软件 `PlayerLyricsView` + `LyricScreen` 的逐字卡拉 OK 歌词引擎：
 * - 按需 60Hz `withFrameNanos` 独立渲染时钟（仅在可见逐字或呼吸等待球活动时高速运行，空闲自动降频省电）；
 * - 整屏 `keepAliveZone` 视口扩展 + 距离加权弹簧刚度（`240f - distance * 26f`）+ `shouldSnapLyricScroll` 动态行数波浪跟进；
 * - `runInterruptibleLyricJump` 跳行中断保护（手指介入立即恢复透明度，杜绝卡隐）；
 * - 首像素 `NestedScrollConnection` 即时进入浏览态（瞬清模糊提亮非焦点行 + 联动控制区自动收显）；
 * - 底部基线 `TransformOrigin(x, 1f)` 焦点呼吸缩放 + 长按复制单句歌词（含译文）+ 顶部/底部丝滑渐变淡出。
 */
private const val BROWSING_LYRIC_BRIGHTNESS = 0.74f
private const val MANUAL_SCROLL_RETURN_DELAY_MS = 4_500L
private const val MIN_QUIET_INTERVAL_MS = 4_000L
private const val MAX_LYRIC_BLUR_DISTANCE = 4
private const val LYRIC_BLUR_STEPS_PER_PX = 2
private const val MAX_CACHED_LYRIC_BLUR_PX = 40
// 120Hz 高刷逐字时钟（仅在可见逐字或呼吸等待球活动时运行，空闲期自动 42ms 休眠省电）
private const val RENDER_FRAME_INTERVAL_NANOS = 8_000_000L
private val LyricFocusTransition = tween<Float>(320)
private val LyricFocusScaleInSpring = spring<Float>(dampingRatio = 0.80f, stiffness = 210f)
private val LyricFocusScaleOutSpring = spring<Float>(dampingRatio = 0.92f, stiffness = 320f)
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
    private val followRequest = MutableStateFlow<Any?>(null)

    fun onDragStarted() {
        followRequest.value = null
        isDragging = true
        onUserScroll()
    }

    fun onUserScroll() {
        isBrowsing = true
        returnToPlaybackPending = true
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
    }

    fun onHidden() {
        followRequest.value = null
        isBrowsing = false
        isDragging = false
        returnToPlaybackPending = true
    }

    fun onPlaybackPositioned() {
        if (!isBrowsing) returnToPlaybackPending = false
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

    val synced: SyncedLyrics = remember(lyrics) { LyricMapping.toSyncedLyrics(lyrics) }
    val latestPosition by rememberUpdatedState(positionMs)
    val latestControlsCallback by rememberUpdatedState(onControlsVisibilityChange)
    val context = LocalContext.current
    val copiedToastText = stringResource(R.string.lyric_copied_toast)

    fun copyLineToClipboard(line: ISyncedLine) {
        val text = formatCopyableLyricText(line, includeTranslation = settings.showTranslation)
        if (text.isBlank()) return
        runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("lyric", text))
            AppToastManager.show(copiedToastText)
        }
    }

    key(System.identityHashCode(synced)) {
        val lines = synced.lines
        val accompanimentToMainMap = remember(lines) { lyricAccompanimentOwners(lines) }
        val quietIntervals = remember(lines) { lyricQuietIntervals(lines, accompanimentToMainMap) }
        val motionBoundaries = remember(lines) { lyricMotionBoundaries(lines) }
        val hasKaraoke = remember(lines) { lines.any { it.hasTimedVocals() } }
        val renderWindows = remember(lines, hasKaraoke) {
            if (hasKaraoke) lines.map { (it as? KaraokeLine.MainKaraokeLine)?.let(::karaokeRenderTimeWindow) }
            else emptyList()
        }
        val hasFrameMotion = hasKaraoke || quietIntervals.isNotEmpty()

        val initialPos = remember { latestPosition().toSafeInt() }
        val listState = remember {
            val initialIndex = lyricFocusLineIndex(lines, initialPos, accompanimentToMainMap)
            LazyListState(firstVisibleItemIndex = initialIndex)
        }
        val manualScroll = remember { LyricManualScrollState() }
        var focusPosition by remember { mutableIntStateOf(initialPos) }
        var renderPosition by remember { mutableIntStateOf(initialPos) }
        var placementGeneration by remember { mutableIntStateOf(0) }
        val fadeInOnSongSwitch = remember { isVisible }
        val lyricAlpha = remember { Animatable(if (fadeInOnSongSwitch) 0f else 1f) }
        LaunchedEffect(fadeInOnSongSwitch) {
            if (fadeInOnSongSwitch) {
                withFrameNanos { }
                lyricAlpha.animateTo(1f, tween(200))
            }
        }

        val activeStyle = remember(settings) {
            TextStyle(
                fontSize = settings.activeSp.sp,
                fontWeight = settings.activeFontWeight,
                lineHeight = settings.lineHeightEm.em,
                letterSpacing = (-0.01).em,
                textMotion = TextMotion.Animated,
            )
        }
        val accompanimentStyle = remember(settings) {
            TextStyle(
                fontSize = settings.translationSp.coerceAtLeast(15f).sp,
                fontWeight = settings.inactiveFontWeight,
                lineHeight = settings.lineHeightEm.em,
                textMotion = TextMotion.Animated,
            )
        }
        val translationStyle = remember(settings) {
            TextStyle(
                fontSize = settings.translationSp.sp,
                fontWeight = settings.translationFontWeight,
                lineHeight = 1.32.em,
                textMotion = TextMotion.Animated,
            )
        }
        val phoneticStyle = remember(settings) {
            TextStyle(
                fontSize = (settings.activeSp * 0.5f).coerceAtLeast(12f).sp,
                fontWeight = FontWeight.Normal,
                textMotion = TextMotion.Animated,
            )
        }
        val breathingDotsDefaults = remember {
            KaraokeBreathingDotsDefaults(
                number = 3,
                size = 13.dp,
                margin = 10.dp,
                breathingDotsColor = Color.White,
            )
        }

        // 预计算逐字测量缓存（后台线程执行，零滑动卡顿）
        val textMeasurer = rememberTextMeasurer()
        val layoutCache = remember(synced, activeStyle, phoneticStyle, textMeasurer) {
            mutableStateOf(emptyMap<Int, List<SyllableLayout>>())
        }
        LaunchedEffect(layoutCache) {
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
                            ),
                        )
                    }
                }
            }
        }

        // 拖拽监听（区分手势拖拽与自动滚动；歌词隐藏时重置浏览态）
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
                                is DragInteraction.Start -> manualScroll.onDragStarted()
                                is DragInteraction.Stop, is DragInteraction.Cancel -> manualScroll.onDragStopped()
                            }
                        }
                    }
                    manualScroll.followAfterManualScroll {
                        snapshotFlow { listState.isScrollInProgress }.first { !it }
                    }
                }
            } finally {
                manualScroll.onHidden()
            }
        }

        // 首像素跟手滚动拦截（对照参考软件 LyricScreen：第一像素即解除模糊提亮非焦点行，并联动控制区收显）
        val nestedScrollConnection = remember(manualScroll) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (source == NestedScrollSource.UserInput) {
                        val delta = available.y
                        if (delta != 0f) {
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

        val lyricsFocusState = remember(synced, accompanimentToMainMap, quietIntervals) {
            derivedStateOf {
                val time = focusPosition
                val activeIndices = activeMainLyricLineIndices(lines, time, accompanimentToMainMap)
                val first = activeIndices.firstOrNull() ?: upcomingMainLyricLineIndex(lines, time)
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
            // 整屏 keepAliveZone（对照 LyricScreen）：屏幕外一整屏行提前进入 LookaheadScope，切行/点句底部新行零闪现
            val keepAliveZone = maxHeight.coerceAtLeast(320.dp)
            val keepAliveZonePx = with(density) { keepAliveZone.roundToPx() }
            val topAnchorOffset = (maxHeight * settings.readingPosition).coerceAtLeast(settings.offsetDp.dp)
            val topAnchorOffsetPx = with(density) { topAnchorOffset.roundToPx() }

            // 按需 60Hz 平滑渲染时钟（仅在可见逐字扫光或呼吸等待球活动时 60Hz 驱动，间隙低频等待省电不卡顿）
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

            // 丝滑波浪自动跟进：按真实可见完整行数判定 shouldSnapLyricScroll + 中断安全淡入淡出防卡隐
            LaunchedEffect(
                settings.autoFollowEnabled,
                isVisible,
                topAnchorOffsetPx,
                keepAliveZonePx,
            ) {
                if (!settings.autoFollowEnabled || !isVisible) return@LaunchedEffect
                var lastFocusIndex: Int? = null
                try {
                    snapshotFlow {
                        listOf(
                            lyricsFocusState.value.firstIndex,
                            manualScroll.isBrowsing,
                            manualScroll.returnToPlaybackPending,
                            listState.isScrollInProgress,
                        )
                    }.collect {
                        val focusIndex = lyricsFocusState.value.firstIndex
                        val isBrowsing = manualScroll.isBrowsing
                        val returnPending = manualScroll.returnToPlaybackPending
                        if (isBrowsing || listState.isScrollInProgress) return@collect
                        if (focusIndex == lastFocusIndex && !returnPending) return@collect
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
                        val target = layout.visibleItemsInfo.firstOrNull { it.index == focusIndex }
                        val shouldSnap = target == null || firstIndex == null || shouldSnapLyricScroll(
                            lines = lines,
                            fromIndex = firstIndex,
                            toIndex = focusIndex,
                            visibleLineCount = fullLineCount.coerceAtLeast(1),
                        )

                        val positioned = runInterruptibleLyricJump(
                            restoreVisibility = { lyricAlpha.snapTo(1f) },
                        ) {
                            if (shouldSnap && lastFocusIndex != null && lyricAlpha.value > 0f) {
                                lyricAlpha.animateTo(0f, tween(120))
                            }
                            if (manualScroll.isBrowsing || listState.isScrollInProgress) {
                                return@runInterruptibleLyricJump false
                            }
                            if (shouldSnap) {
                                listState.scrollToItem(focusIndex.coerceIn(0, lines.lastIndex), 0)
                                placementGeneration++
                                withFrameNanos { }
                                launch { lyricAlpha.animateTo(1f, tween(180)) }
                            } else {
                                val currentLayout = listState.layoutInfo
                                val currentTarget = currentLayout.visibleItemsInfo.firstOrNull { it.index == focusIndex }
                                if (currentTarget != null) {
                                    val anchor = currentLayout.viewportStartOffset + topAnchorOffsetPx + keepAliveZonePx
                                    val delta = (currentTarget.offset - anchor).toFloat()
                                    if (delta.absoluteValue > 1f) {
                                        listState.scrollBy(delta)
                                    }
                                } else {
                                    listState.scrollToItem(focusIndex.coerceIn(0, lines.lastIndex), 0)
                                }
                            }
                            true
                        }
                        if (positioned) {
                            lastFocusIndex = focusIndex
                            manualScroll.onPlaybackPositioned()
                        }
                    }
                } finally {
                    withContext(NonCancellable) { lyricAlpha.snapTo(1f) }
                }
            }

            LookaheadScope {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // 将外层歌词切入淡入直接并入单一 BlendMode.Plus 离屏层，杜绝外层 alpha<1f 破坏加法混色致首帧变暗
                            alpha = (lyricAlpha.value * entryAlphaProvider()).coerceIn(0f, 1f)
                            blendMode = BlendMode.Plus
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithCache {
                            val topFadePx = 28.dp.toPx()
                            val bottomFadePx = 112.dp.toPx()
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
                        val dynamicStiffness by remember(distanceWeightState) {
                            derivedStateOf {
                                (255f - (distanceWeightState.value * 24f)).coerceAtLeast(75f)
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
                                .springPlacement(
                                    lookaheadScope = this@LookaheadScope,
                                    itemKey = "${line.start}-${line.end}-$index-$placementGeneration",
                                    isManualScrolling = manualScroll.isBrowsing && listState.isScrollInProgress,
                                    stiffness = dynamicStiffness,
                                ),
                            horizontalAlignment = if (isVisualRightAligned) Alignment.End else Alignment.Start,
                        ) {
                            // MeiloX / Apple Music 同款前奏与间奏三点呼吸等待球
                            AnimatedVisibility(
                                visible = quietInterval != null,
                                enter = fadeIn(tween(320)) + expandVertically(tween(320)),
                                exit = fadeOut(tween(220)) + shrinkVertically(tween(220)),
                            ) {
                                val lastInterval = remember { mutableStateOf(quietInterval) }
                                SideEffect { if (quietInterval != null) lastInterval.value = quietInterval }
                                val interval = quietInterval ?: lastInterval.value ?: return@AnimatedVisibility
                                val dotsAlign = when (val prev = lines.getOrNull(index - 1) ?: line) {
                                    is KaraokeLine -> prev.alignment
                                    is SyncedLine -> if (prev.content.isRtl()) KaraokeAlignment.End else KaraokeAlignment.Start
                                    else -> KaraokeAlignment.Start
                                }
                                // KaraokeBreathingDots 内置 horizontal = 16.dp，抵消 12.dp 使与 4.dp 歌词文字左边缘精确对齐
                                val alignOffsetX = if (dotsAlign == KaraokeAlignment.End) 12.dp else (-12).dp
                                KaraokeBreathingDots(
                                    alignment = dotsAlign,
                                    startTimeMs = interval.first,
                                    endTimeMs = interval.last + 1,
                                    currentTimeProvider = { renderPosition },
                                    defaults = breathingDotsDefaults,
                                    modifier = Modifier
                                        .offset(x = alignOffsetX)
                                        .padding(vertical = 10.dp),
                                )
                            }

                            val targetBlurRadius = if (
                                settings.blurEnabled &&
                                !manualScroll.isBrowsing &&
                                !listState.isScrollInProgress
                            ) {
                                with(density) { (blurDistance * settings.blurDelta).dp.toPx() }
                            } else 0f

                            // 远行在景深模糊的同时轻微递减亮度，增强焦点行的层次感
                            val rowInactiveBrightness = if (manualScroll.isBrowsing) {
                                BROWSING_LYRIC_BRIGHTNESS
                            } else {
                                (inactiveRowBrightness * (1f - 0.08f * (blurDistance - 1).coerceAtLeast(0)))
                                    .coerceAtLeast(0.20f)
                            }

                            when (line) {
                                is KaraokeLine.MainKaraokeLine -> {
                                    PlayerLyricsLineItem(
                                        isFocused = isCurrentFocusLine,
                                        isRightAligned = isVisualRightAligned,
                                        onLineClicked = {
                                            manualScroll.onLineSelected()
                                            onSeekTo(line.start.toLong())
                                        },
                                        onLinePressed = {
                                            copyLineToClipboard(line)
                                        },
                                        blurRadius = targetBlurRadius,
                                        inactiveBrightness = rowInactiveBrightness,
                                        inactiveScale = settings.inactiveScale,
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
                                                inactiveBrightness = rowInactiveBrightness,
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
                                                horizontalPadding = 8.dp,
                                            )
                                        }
                                    }
                                }

                                is SyncedLine -> {
                                    PlayerLyricsLineItem(
                                        isFocused = isCurrentFocusLine,
                                        isRightAligned = isLineRtl,
                                        onLineClicked = {
                                            manualScroll.onLineSelected()
                                            onSeekTo(line.start.toLong())
                                        },
                                        onLinePressed = {
                                            copyLineToClipboard(line)
                                        },
                                        blurRadius = targetBlurRadius,
                                        inactiveBrightness = rowInactiveBrightness,
                                        inactiveScale = settings.inactiveScale,
                                        blendMode = BlendMode.SrcOver,
                                    ) {
                                        val syncedTransAlphaState = animateFloatAsState(
                                            targetValue = if (isCurrentFocusLine) 0.74f else 0.46f,
                                            animationSpec = tween(340),
                                            label = "SyncedTransAlpha",
                                        )
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 15.dp, horizontal = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            horizontalAlignment = if (isLineRtl) Alignment.End else Alignment.Start,
                                        ) {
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
                                                        color = Color.White,
                                                        textAlign = if (isLineRtl) TextAlign.End else TextAlign.Start,
                                                        modifier = Modifier.graphicsLayer {
                                                            alpha = syncedTransAlphaState.value
                                                        },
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
    content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1f else inactiveScale,
        animationSpec = if (isFocused) LyricFocusScaleInSpring else LyricFocusScaleOutSpring,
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
                // 底部基线锚点（对照参考软件）：聚焦放大像歌词从基线自然向上生长呼吸
                transformOrigin = TransformOrigin(if (isRightAligned) 1f else 0f, 1f)
                this.blendMode = blendMode
                // 直接通过纯净离屏 Alpha 表达远近明暗（纯白字叠加任意流光背景，0 深灰发黑帧且零 ColorMatrix 开销）
                compositingStrategy = CompositingStrategy.Offscreen
                alpha = brightnessState.value.coerceIn(0.08f, 1f)
                renderEffect = cachedLyricBlurEffect(blurState.value)
            }
            .clip(LyricRowShape)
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
// MeiloX 1:1 歌词时间轴算法（internal 导出供单元测试直接验证）
// -----------------------------------------------------------------------------

internal fun lyricAccompanimentOwners(lines: List<ISyncedLine>): Map<Int, Int> {
    val mainIndices = lines.indices.filter { lines[it] !is KaraokeLine.AccompanimentKaraokeLine }
    return buildMap {
        lines.forEachIndexed { index, line ->
            if (line !is KaraokeLine.AccompanimentKaraokeLine) return@forEachIndexed
            val before = mainIndices.lastOrNull { it < index }
            val after = mainIndices.firstOrNull { it > index }
            val owner = when {
                before == null -> after
                after == null -> before
                (line.start - lines[before].start).absoluteValue <=
                    (lines[after].start - line.start).absoluteValue -> before
                else -> after
            }
            if (owner != null) put(index, owner)
        }
    }
}

internal fun latestMainLyricLineIndices(lines: List<ISyncedLine>, positionMs: Int): List<Int> {
    var leftIndex = -1
    var rightIndex = -1
    lines.forEachIndexed { index, line ->
        if (line.start <= positionMs && line !is KaraokeLine.AccompanimentKaraokeLine) {
            if ((line as? KaraokeLine)?.alignment == KaraokeAlignment.End) {
                rightIndex = index
            } else {
                leftIndex = index
            }
        }
    }
    return listOf(leftIndex, rightIndex).filter { it >= 0 }.sorted()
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
    val nextIndex = lines.indexOfFirst {
        it !is KaraokeLine.AccompanimentKaraokeLine && it.start > positionMs
    }
    return if (nextIndex >= 0) nextIndex else lines.indexOfLast {
        it !is KaraokeLine.AccompanimentKaraokeLine
    }.coerceAtLeast(0)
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
            if (voice.first.toLong() - vocalEnd >= MIN_QUIET_INTERVAL_MS) {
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
