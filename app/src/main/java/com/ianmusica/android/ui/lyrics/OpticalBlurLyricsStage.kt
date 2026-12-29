package com.ianmusica.android.ui.lyrics

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.ImageRequest
import coil.size.Precision
import com.ianmusica.android.domain.LyricFontPreset
import com.ianmusica.android.domain.LyricLine
import com.ianmusica.android.network.QqCoverUrlUtils
import com.ianmusica.android.playback.PlaybackUiState
import com.ianmusica.android.ui.components.IanAsyncImage
import com.ianmusica.android.ui.components.SpringPresets
import com.kyant.capsule.ContinuousRoundedRectangle
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

private const val OPTICAL_INTERLUDE_MIN_GAP_MS = 4_500L
private const val OPTICAL_INTRO_MIN_MS = 1_500L
private const val OPTICAL_EXIT_HOLD_MS = 450L
private const val OPTICAL_NEXT_LEAD_IN_MS = 300L
private const val OPTICAL_DEFAULT_LINE_HOLD_MS = 6_500L

private val OpticalEnterEasing = CubicBezierEasing(0.16f, 1.0f, 0.30f, 1.0f)
private val OpticalExitEasing = CubicBezierEasing(0.32f, 0.0f, 0.67f, 1.0f)

/** 电影重影单句歌词舞台的离散呈现槽位（仅在切句或进出前奏/长间奏时变化）。 */
internal sealed interface OpticalLyricSlot {
    /** 稳定标识键，驱动重影回声与切句动效。 */
    val slotKey: String

    /** 当前单句歌词居中呈现。 */
    data class Line(
        val index: Int,
        val line: LyricLine,
    ) : OpticalLyricSlot {
        override val slotKey: String = "L:$index:${line.timeMs}"
    }

    /** 前奏、长间奏（>= 4.5s）或尾奏空档：柔焦呈现歌名歌手 + 呼吸三点。 */
    data class Interlude(
        val startMs: Long,
        val nextLineTimeMs: Long?,
        val previousLineIndex: Int,
        val nextLineIndex: Int,
    ) : OpticalLyricSlot {
        override val slotKey: String = "I:$previousLineIndex->$nextLineIndex"
    }

    /** 无歌词 / 纯音乐曲目稳态展示。 */
    data object Empty : OpticalLyricSlot {
        override val slotKey: String = "EMPTY"
    }
}

/** 计算单句歌词的有效结束时间戳（优先取 QRC 逐字尾部，其次取 `endTimeMs`，最后按安全上限估算）。 */
internal fun resolveOpticalLineEndMs(line: LyricLine, nextLineTimeMs: Long?): Long {
    val charsEnd = line.chars?.takeIf { it.isNotEmpty() }?.maxOfOrNull { ch ->
        ch.startMs + ch.durationMs.coerceAtLeast(120L)
    }
    val rawEnd = when {
        charsEnd != null && charsEnd > line.timeMs -> charsEnd
        line.endTimeMs > line.timeMs -> line.endTimeMs
        else -> line.timeMs + OPTICAL_DEFAULT_LINE_HOLD_MS
    }
    return if (nextLineTimeMs != null && nextLineTimeMs > line.timeMs) {
        min(rawEnd, nextLineTimeMs)
    } else {
        rawEnd
    }
}

/**
 * 纯函数解析当前播放时刻对应的 [OpticalLyricSlot]：
 * - 无歌词返回 [OpticalLyricSlot.Empty]；
 * - 首句前存在 `>= 1.5s` 前奏返回 [OpticalLyricSlot.Interlude]；
 * - 两句间存在 `>= 4.5s` 净空档且唱完留白 450ms 后、下句前 300ms 内返回 [OpticalLyricSlot.Interlude]；
 * - 尾句结束 4.5s 后平滑切入尾奏 [OpticalLyricSlot.Interlude]；
 * - 其余时间稳态返回当前焦点句 [OpticalLyricSlot.Line]。
 */
internal fun resolveOpticalLyricSlot(
    lyrics: List<LyricLine>,
    positionMs: Long,
): OpticalLyricSlot {
    if (lyrics.isEmpty()) return OpticalLyricSlot.Empty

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

    if (activeIdx < 0) {
        val first = lyrics[0]
        return if (first.timeMs >= OPTICAL_INTRO_MIN_MS && positionMs < first.timeMs - OPTICAL_NEXT_LEAD_IN_MS) {
            OpticalLyricSlot.Interlude(
                startMs = 0L,
                nextLineTimeMs = first.timeMs,
                previousLineIndex = -1,
                nextLineIndex = 0,
            )
        } else {
            OpticalLyricSlot.Line(index = 0, line = first)
        }
    }

    val current = lyrics[activeIdx]
    val nextLine = lyrics.getOrNull(activeIdx + 1)
    val effectiveEnd = resolveOpticalLineEndMs(current, nextLine?.timeMs)

    if (nextLine != null) {
        val gapMs = nextLine.timeMs - effectiveEnd
        if (gapMs >= OPTICAL_INTERLUDE_MIN_GAP_MS &&
            positionMs >= effectiveEnd + OPTICAL_EXIT_HOLD_MS &&
            positionMs < nextLine.timeMs - OPTICAL_NEXT_LEAD_IN_MS
        ) {
            return OpticalLyricSlot.Interlude(
                startMs = effectiveEnd,
                nextLineTimeMs = nextLine.timeMs,
                previousLineIndex = activeIdx,
                nextLineIndex = activeIdx + 1,
            )
        }
        return OpticalLyricSlot.Line(index = activeIdx, line = current)
    }

    return if (positionMs >= effectiveEnd + OPTICAL_INTERLUDE_MIN_GAP_MS) {
        OpticalLyricSlot.Interlude(
            startMs = effectiveEnd,
            nextLineTimeMs = null,
            previousLineIndex = activeIdx,
            nextLineIndex = -1,
        )
    } else {
        OpticalLyricSlot.Line(index = activeIdx, line = current)
    }
}

/**
 * 解析上下轻滑跳句目标时间戳：`direction > 0` 为下一句（上滑），`direction < 0` 为上一句（下滑）。
 */
internal fun resolveAdjacentOpticalSeekMs(
    lyrics: List<LyricLine>,
    slot: OpticalLyricSlot,
    direction: Int,
): Long? {
    if (lyrics.isEmpty() || direction == 0) return null
    val targetIdx = when (slot) {
        is OpticalLyricSlot.Line -> {
            if (direction > 0) slot.index + 1 else slot.index - 1
        }
        is OpticalLyricSlot.Interlude -> {
            if (direction > 0) slot.nextLineIndex else slot.previousLineIndex
        }
        OpticalLyricSlot.Empty -> return null
    }
    return lyrics.getOrNull(targetIdx)?.timeMs
}

/**
 * 提取电影重影背景层的焦点意象词（仿参考图 3/4）：
 * - 含空格/逗号分段的中文长句，取首段核心词或末尾 2~4 字意象（如「变得实际」→「实际」）；
 * - 英文/短句保留整句作巨幅柔焦回声（如 `"Once upon a time"`）。
 */
internal fun extractEchoFocalPhrase(rawText: String): String {
    val clean = rawText.trim()
    if (clean.isEmpty()) return ""
    val hasLatin = clean.any { it in 'A'..'Z' || it in 'a'..'z' }
    if (hasLatin) {
        return clean.take(26)
    }
    val segments = clean.split('\n', '\r', ' ', '　', '，', ',', '、', '·').filter { it.isNotBlank() }
    val core = if (segments.size >= 2) segments.first() else clean
    return if (core.length > 4) core.takeLast(min(4, core.length / 2 + 1)) else core
}

/**
 * 将一句歌词按自然语义切分为 1..4 段动态入场切片（用于告别平淡淡入淡出，实现电影级错峰涌现）。
 */
internal fun splitKineticEchoChunks(rawText: String): List<String> {
    val clean = rawText.trim()
    if (clean.isEmpty()) return emptyList()
    val spaceParts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
    if (spaceParts.size in 2..4) {
        return spaceParts.mapIndexed { idx, part -> if (idx < spaceParts.lastIndex) "$part " else part }
    }
    if (spaceParts.size > 4) {
        val groupSize = (spaceParts.size + 3) / 4
        return spaceParts.chunked(groupSize).mapIndexed { idx, group ->
            val joined = group.joinToString(" ")
            if (idx < (spaceParts.size - 1) / groupSize) "$joined " else joined
        }
    }
    val punctParts = clean.split(Regex("(?<=[，,、。！？；])")).filter { it.isNotBlank() }
    if (punctParts.size in 2..4) return punctParts
    if (clean.length <= 5) return listOf(clean)
    val chunkCount = if (clean.length <= 9) 2 else 3
    val baseSize = clean.length / chunkCount
    val rem = clean.length % chunkCount
    val out = ArrayList<String>(chunkCount)
    var cursor = 0
    for (i in 0 until chunkCount) {
        val len = baseSize + if (i < rem) 1 else 0
        out += clean.substring(cursor, (cursor + len).coerceAtMost(clean.length))
        cursor += len
    }
    return out
}

/**
 * 120fps 电影重影回声单句歌词舞台（集参考图 3 & 图 4 之长，彻底告别平淡淡入淡出）：
 * - **巨幅柔焦重影层**：背后 1.72× 放大且高斯模糊的电影回声大字，拥有更深一层的 3D 陀螺仪视差，随呼吸轻涌；
 * - **三拍编舞切句**：
 *   1. 旧句不再平淡消失，而是迎面向镜头扩张失焦（`1.0 → 1.24×`，`blur 0 → 13dp`，上浮 `-22dp`），背后重影同步拉大消散；
 *   2. 新句前景按自然语义分片错峰涌入（每片间隔 48ms 从 `+20dp`、`0.90×`、`blur 7dp` 弹射对焦 + 字距微收紧）；
 *   3. 译文与注音滞后 95ms 柔和拉焦浮现；
 * - 完整支持独立全屏字号倍率 [fontScale]（`0.75×..1.60×`）、亮底深墨 / 深底暖光自适应配色、无衬线/衬线切换、
 *   顶部轻封面常驻与上下轻滑跳句。
 */
@Composable
internal fun OpticalBlurLyricsStage(
    uiState: PlaybackUiState,
    positionState: State<Long>,
    fontScale: Float,
    showTranslation: Boolean,
    showPhonetic: Boolean,
    useSerifFont: Boolean,
    lyricFontPreset: LyricFontPreset = LyricFontPreset.APPLE,
    customFontPath: String = "",
    showCompanionCover: Boolean,
    primaryInk: Color,
    secondaryInk: Color,
    echoGhostColor: Color,
    isLightStage: Boolean,
    gyroTiltState: State<Offset>,
    isCompactLandscape: Boolean,
    isVisible: Boolean,
    topInset: Dp,
    bottomInset: Dp,
    horizontalInset: Dp,
    onToggleHud: () -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    val resolvedSansFont = rememberResolvedLyricFontFamily(lyricFontPreset, customFontPath, isDisplay = true)
    val resolvedStageFont = if (useSerifFont) FontFamily.Serif else resolvedSansFont

    val activeSlot by remember(uiState.lyrics) {
        derivedStateOf {
            resolveOpticalLyricSlot(uiState.lyrics, positionState.value)
        }
    }

    var currentSlot by remember(uiState.currentSongmid) { mutableStateOf(activeSlot) }
    var exitingSlot by remember(uiState.currentSongmid) { mutableStateOf<OpticalLyricSlot?>(null) }

    val enterProgress = remember(uiState.currentSongmid) { Animatable(1f) }
    val echoEnterProgress = remember(uiState.currentSongmid) { Animatable(1f) }
    val subEnterProgress = remember(uiState.currentSongmid) { Animatable(1f) }
    val exitProgress = remember(uiState.currentSongmid) { Animatable(1f) }

    LaunchedEffect(uiState.currentSongmid) {
        currentSlot = activeSlot
        exitingSlot = null
        enterProgress.snapTo(0f)
        echoEnterProgress.snapTo(0f)
        subEnterProgress.snapTo(0f)
        exitProgress.snapTo(1f)
        launch { echoEnterProgress.animateTo(1f, tween(durationMillis = 720, easing = OpticalEnterEasing)) }
        launch { enterProgress.animateTo(1f, tween(durationMillis = 640, easing = OpticalEnterEasing)) }
        launch {
            delay(95L)
            subEnterProgress.animateTo(1f, tween(durationMillis = 520, easing = OpticalEnterEasing))
        }
    }

    LaunchedEffect(activeSlot.slotKey, uiState.currentSongmid) {
        if (activeSlot.slotKey == currentSlot.slotKey) return@LaunchedEffect
        val outgoing = currentSlot
        exitingSlot = outgoing
        currentSlot = activeSlot

        enterProgress.snapTo(0f)
        echoEnterProgress.snapTo(0f)
        subEnterProgress.snapTo(0f)
        exitProgress.snapTo(0f)

        launch {
            exitProgress.animateTo(1f, tween(durationMillis = 500, easing = OpticalExitEasing))
            if (exitingSlot?.slotKey == outgoing.slotKey) {
                exitingSlot = null
            }
        }
        launch { echoEnterProgress.animateTo(1f, tween(durationMillis = 720, easing = OpticalEnterEasing)) }
        launch { enterProgress.animateTo(1f, tween(durationMillis = 640, easing = OpticalEnterEasing)) }
        launch {
            delay(95L)
            subEnterProgress.animateTo(1f, tween(durationMillis = 520, easing = OpticalEnterEasing))
        }
    }

    // 呼吸脉冲时钟（同时驱动间奏呼吸三点与重影回声层极柔和呼吸漂移，纯绘制期读取 0 重组）
    val ambientPhaseState = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isVisible, uiState.isPlaying) {
        if (!isVisible) return@LaunchedEffect
        var prevNs = 0L
        while (isActive) {
            withFrameNanos { ns ->
                if (prevNs != 0L) {
                    val dt = ((ns - prevNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
                    val mul = if (uiState.isPlaying) 1f else 0.18f
                    ambientPhaseState.floatValue += dt * mul * 1.6f
                }
                prevNs = ns
            }
        }
    }

    val swipeDragY = remember { Animatable(0f) }
    val verticalCommitThresholdPx = with(density) { 64.dp.toPx() }
    val maxBlurPx = with(density) { 12.dp.toPx() }
    val subMaxBlurPx = with(density) { 6.dp.toPx() }
    val driftDistPx = with(density) { 22.dp.toPx() }
    val subDriftPx = with(density) { 12.dp.toPx() }
    val clampedScale = fontScale.coerceIn(0.75f, 1.60f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onToggleHud() })
            }
            .pointerInput(uiState.lyrics, currentSlot.slotKey) {
                var accumY = 0f
                detectVerticalDragGestures(
                    onDragStart = { accumY = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        if (abs(dragAmount) > 2f) {
                            change.consume()
                            accumY += dragAmount
                            val damped = (tanh((accumY / 220f).toDouble()) * 44.dp.toPx()).toFloat()
                            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                swipeDragY.snapTo(damped)
                            }
                        }
                    },
                    onDragEnd = {
                        val total = accumY
                        accumY = 0f
                        coroutineScope.launch {
                            val dir = when {
                                total < -verticalCommitThresholdPx -> +1
                                total > verticalCommitThresholdPx -> -1
                                else -> 0
                            }
                            if (dir != 0) {
                                val targetMs = resolveAdjacentOpticalSeekMs(uiState.lyrics, currentSlot, dir)
                                if (targetMs != null) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSeekTo(targetMs)
                                }
                            }
                            swipeDragY.animateTo(0f, SpringPresets.liquidDroplet())
                        }
                    },
                    onDragCancel = {
                        accumY = 0f
                        coroutineScope.launch { swipeDragY.animateTo(0f, SpringPresets.liquidDroplet()) }
                    },
                )
            }
            .padding(
                start = horizontalInset + if (isCompactLandscape) 20.dp else 64.dp,
                end = horizontalInset + if (isCompactLandscape) 20.dp else 64.dp,
                top = topInset + if (isCompactLandscape) 20.dp else 32.dp,
                bottom = bottomInset + if (isCompactLandscape) 20.dp else 32.dp,
            ),
    ) {
        AnimatedVisibility(
            visible = showCompanionCover,
            enter = fadeIn(tween(260)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = if (isCompactLandscape) 18.dp else 10.dp)
                .graphicsLayer {
                    val tilt = gyroTiltState.value
                    translationX = tilt.x * 4.dp.toPx()
                    translationY = tilt.y * 3.dp.toPx()
                },
        ) {
            OpticalCompanionHeader(
                title = uiState.currentTitle,
                artist = uiState.currentArtist,
                coverUrl = uiState.currentAlbumUrl,
                primaryInk = primaryInk,
                secondaryInk = secondaryInk,
                fontFamily = resolvedStageFont,
                isCompactLandscape = isCompactLandscape,
            )
        }

        // 中央电影重影回声舞台
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = if (showCompanionCover) (if (isCompactLandscape) 40.dp else 56.dp) else 0.dp,
                )
                .graphicsLayer {
                    val tilt = gyroTiltState.value
                    translationX = tilt.x * 5.dp.toPx()
                    translationY = swipeDragY.value + tilt.y * 3.5.dp.toPx()
                },
            contentAlignment = Alignment.Center,
        ) {
            // ── 离场旧句：迎面扩张失焦 + 背后重影散开 ──
            val outSlot = exitingSlot
            if (outSlot != null) {
                if (outSlot is OpticalLyricSlot.Line) {
                    EchoGhostBackdropText(
                        phrase = remember(outSlot.line.text) { extractEchoFocalPhrase(outSlot.line.text) },
                        fontScale = clampedScale,
                        fontFamily = resolvedStageFont,
                        isCompactLandscape = isCompactLandscape,
                        ghostColor = echoGhostColor,
                        isLightStage = isLightStage,
                        modifier = Modifier.graphicsLayer {
                            val p = exitProgress.value.coerceIn(0f, 1f)
                            val tilt = gyroTiltState.value
                            val s = 1.72f + 0.44f * p
                            scaleX = s
                            scaleY = s
                            alpha = (1f - p).pow(1.4f) * (if (isLightStage) 0.14f else 0.30f)
                            translationX = tilt.x * 14.dp.toPx()
                            translationY = -driftDistPx * 1.15f * p + tilt.y * 9.dp.toPx()
                            renderEffect = createOptionalBlurEffect(with(density) { (7.dp + 9.dp * p).toPx() })
                        },
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 920.dp)
                        .graphicsLayer {
                            val p = exitProgress.value.coerceIn(0f, 1f)
                            alpha = (1f - p).pow(1.25f)
                            val s = 1f + 0.22f * p
                            scaleX = s
                            scaleY = s
                            translationY = -driftDistPx * p
                            renderEffect = createOptionalBlurEffect(maxBlurPx * p)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    OpticalSlotBody(
                        slot = outSlot,
                        title = uiState.currentTitle,
                        artist = uiState.currentArtist,
                        albumName = uiState.currentAlbumName,
                        fontScale = clampedScale,
                        showTranslation = showTranslation,
                        showPhonetic = showPhonetic,
                        fontFamily = resolvedStageFont,
                        showCompanionCover = showCompanionCover,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        isLightStage = isLightStage,
                        isCompactLandscape = isCompactLandscape,
                        enterProgressProvider = { 1f },
                        breathingPhaseProvider = { ambientPhaseState.floatValue },
                        subLayerModifier = Modifier,
                    )
                }
            }

            // ── 入场/稳态当前句：巨幅柔焦重影层 + 前景语义分片弹性涌现层 ──
            if (currentSlot is OpticalLyricSlot.Line) {
                val curLine = (currentSlot as OpticalLyricSlot.Line).line
                EchoGhostBackdropText(
                    phrase = remember(curLine.text) { extractEchoFocalPhrase(curLine.text) },
                    fontScale = clampedScale,
                    fontFamily = resolvedStageFont,
                    isCompactLandscape = isCompactLandscape,
                    ghostColor = echoGhostColor,
                    isLightStage = isLightStage,
                    modifier = Modifier.graphicsLayer {
                        val ep = echoEnterProgress.value.coerceIn(0f, 1f)
                        val inv = 1f - ep
                        val breath = sin(ambientPhaseState.floatValue * 0.55f)
                        val tilt = gyroTiltState.value
                        val s = 1.72f + 0.36f * inv + 0.035f * breath
                        scaleX = s
                        scaleY = s
                        alpha = ep.pow(0.8f) * (if (isLightStage) 0.14f else 0.34f)
                        translationX = tilt.x * 16.dp.toPx() + 14.dp.toPx() * inv
                        translationY = 6.dp.toPx() * inv + tilt.y * 10.dp.toPx() + 3.dp.toPx() * breath
                        renderEffect = createOptionalBlurEffect(with(density) { (6.5.dp + 8.dp * inv).toPx() })
                    },
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 920.dp),
                contentAlignment = Alignment.Center,
            ) {
                OpticalSlotBody(
                    slot = currentSlot,
                    title = uiState.currentTitle,
                    artist = uiState.currentArtist,
                    albumName = uiState.currentAlbumName,
                    fontScale = clampedScale,
                    showTranslation = showTranslation,
                    showPhonetic = showPhonetic,
                    fontFamily = resolvedStageFont,
                    showCompanionCover = showCompanionCover,
                    primaryInk = primaryInk,
                    secondaryInk = secondaryInk,
                    isLightStage = isLightStage,
                    isCompactLandscape = isCompactLandscape,
                    enterProgressProvider = { enterProgress.value.coerceIn(0f, 1f) },
                    breathingPhaseProvider = { ambientPhaseState.floatValue },
                    subLayerModifier = Modifier.graphicsLayer {
                        val sp = subEnterProgress.value.coerceIn(0f, 1f)
                        val sInv = 1f - sp
                        alpha = sp
                        translationY = subDriftPx * sInv
                        renderEffect = createOptionalBlurEffect(subMaxBlurPx * sInv.pow(1.2f))
                    },
                )
            }
        }
    }
}

@Composable
private fun EchoGhostBackdropText(
    phrase: String,
    fontScale: Float,
    fontFamily: FontFamily,
    isCompactLandscape: Boolean,
    ghostColor: Color,
    isLightStage: Boolean,
    modifier: Modifier = Modifier,
) {
    if (phrase.isBlank()) return
    val baseSp = (if (isCompactLandscape) 34f else 52f) * fontScale.coerceIn(0.75f, 1.45f)
    Text(
        text = phrase,
        style = TextStyle(
            fontFamily = fontFamily,
            fontSize = baseSp.sp,
            lineHeight = (baseSp * 1.15f).sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = if (isLightStage) ghostColor else lerp(Color.Black, ghostColor, 0.42f),
        ),
        textAlign = TextAlign.Center,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = modifier,
    )
}

internal fun createOptionalBlurEffect(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radiusPx < 0.6f) return null
    return RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.DECAL).asComposeRenderEffect()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpticalSlotBody(
    slot: OpticalLyricSlot,
    title: String,
    artist: String,
    albumName: String,
    fontScale: Float,
    showTranslation: Boolean,
    showPhonetic: Boolean,
    fontFamily: FontFamily,
    showCompanionCover: Boolean,
    primaryInk: Color,
    secondaryInk: Color,
    isLightStage: Boolean,
    isCompactLandscape: Boolean,
    enterProgressProvider: () -> Float,
    breathingPhaseProvider: () -> Float,
    subLayerModifier: Modifier,
) {
    val density = LocalDensity.current
    val useSerifFont = fontFamily == FontFamily.Serif
    val softGlowShadow = remember(isLightStage) {
        if (isLightStage) {
            Shadow(
                color = Color.White.copy(alpha = 0.45f),
                offset = Offset(0f, 1f),
                blurRadius = 10f,
            )
        } else {
            Shadow(
                color = Color.Black.copy(alpha = 0.34f),
                offset = Offset(0f, 3f),
                blurRadius = 22f,
            )
        }
    }

    when (slot) {
        is OpticalLyricSlot.Line -> {
            val mainText = slot.line.text.trim()
            val translationText = slot.line.trans?.trim().takeIf { showTranslation && !it.isNullOrBlank() }
            val phoneticText = remember(slot.line, showPhonetic) {
                if (!showPhonetic) null
                else slot.line.roma?.trim()?.takeIf { it.isNotBlank() }
                    ?: slot.line.chars.orEmpty()
                        .mapNotNull { it.phonetic?.trim()?.takeIf(String::isNotBlank) }
                        .takeIf { it.isNotEmpty() }
                        ?.joinToString(" ")
            }
            val isLongLine = mainText.length > 22
            val baseMainSp = when {
                isCompactLandscape && isLongLine -> 22f
                isCompactLandscape -> 28f
                isLongLine -> 33f
                else -> 42f
            }
            val mainFontSize: TextUnit = (baseMainSp * fontScale).coerceIn(16f, 68f).sp
            val mainLineHeight = mainFontSize * if (useSerifFont) 1.34f else 1.24f
            val chunks = remember(mainText) { splitKineticEchoChunks(mainText) }
            val chunkRisePx = with(density) { 20.dp.toPx() }
            val chunkBlurMaxPx = with(density) { 8.5.dp.toPx() }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (!phoneticText.isNullOrBlank()) {
                    val phoneticSp = ((if (isCompactLandscape) 12f else 15f) * fontScale).coerceIn(10f, 24f).sp
                    Text(
                        text = phoneticText,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = phoneticSp,
                            lineHeight = phoneticSp * 1.38f,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.06.sp,
                            color = secondaryInk.copy(alpha = 0.78f),
                            shadow = softGlowShadow,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = subLayerModifier.padding(bottom = if (isCompactLandscape) 4.dp else 7.dp),
                    )
                }

                // 语义分片错峰涌现（逐片独立拉焦 + 弹性上涌 + 微字距聚拢，告别平淡淡入淡出）
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val chunkCount = chunks.size.coerceAtLeast(1)
                    chunks.forEachIndexed { idx, chunk ->
                        Text(
                            text = chunk,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = mainFontSize,
                                lineHeight = mainLineHeight,
                                fontWeight = if (useSerifFont) FontWeight.Bold else FontWeight.SemiBold,
                                letterSpacing = if (useSerifFont) 1.0.sp else (-0.3).sp,
                                color = primaryInk,
                                shadow = softGlowShadow,
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.graphicsLayer {
                                val globalP = enterProgressProvider()
                                val staggerStart = (idx.toFloat() / chunkCount.toFloat()) * 0.28f
                                val localP = ((globalP - staggerStart) / (1f - staggerStart).coerceAtLeast(0.25f))
                                    .coerceIn(0f, 1f)
                                val inv = 1f - localP
                                // 轻微过冲回弹的电影聚拢感
                                val s = 0.88f + 0.12f * localP
                                scaleX = s
                                scaleY = s
                                alpha = (localP / 0.78f).coerceIn(0f, 1f)
                                translationY = chunkRisePx * inv * inv
                                // 从略微发散水平收敛到自然排版重心
                                val centerBias = idx - (chunkCount - 1) * 0.5f
                                translationX = centerBias * 10.dp.toPx() * inv
                                renderEffect = createOptionalBlurEffect(chunkBlurMaxPx * inv.pow(1.2f))
                            },
                        )
                    }
                }

                if (!translationText.isNullOrBlank()) {
                    val transSp = ((if (isCompactLandscape) 15f else 20f) * fontScale).coerceIn(12f, 34f).sp
                    Spacer(Modifier.height(if (isCompactLandscape) 7.dp else 13.dp))
                    Text(
                        text = translationText,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = transSp,
                            lineHeight = transSp * 1.40f,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = if (useSerifFont) 0.6.sp else 0.sp,
                            color = secondaryInk,
                            shadow = softGlowShadow,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = subLayerModifier,
                    )
                }
            }
        }

        is OpticalLyricSlot.Interlude, OpticalLyricSlot.Empty -> {
            val titleSp = ((if (isCompactLandscape) 23f else 32f) * fontScale).coerceIn(16f, 54f).sp
            val artistSp = ((if (isCompactLandscape) 14f else 17f) * fontScale).coerceIn(11f, 28f).sp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = enterProgressProvider()
                        val inv = 1f - p
                        alpha = (p / 0.85f).coerceIn(0f, 1f)
                        val s = 0.94f + 0.06f * p
                        scaleX = s
                        scaleY = s
                        translationY = 14.dp.toPx() * inv
                        renderEffect = createOptionalBlurEffect(with(density) { (7.dp * inv).toPx() })
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (!showCompanionCover && title.isNotBlank()) {
                    Text(
                        text = title,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = titleSp,
                            lineHeight = titleSp * 1.26f,
                            fontWeight = if (useSerifFont) FontWeight.Bold else FontWeight.SemiBold,
                            letterSpacing = if (useSerifFont) 1.0.sp else (-0.2).sp,
                            color = primaryInk,
                            shadow = softGlowShadow,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (artist.isNotBlank()) {
                        Spacer(Modifier.height(if (isCompactLandscape) 4.dp else 7.dp))
                        Text(
                            text = artist,
                            style = TextStyle(
                                fontFamily = fontFamily,
                                fontSize = artistSp,
                                lineHeight = artistSp * 1.32f,
                                fontWeight = FontWeight.Normal,
                                letterSpacing = if (useSerifFont) 0.6.sp else 0.1.sp,
                                color = secondaryInk,
                                shadow = softGlowShadow,
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = subLayerModifier,
                        )
                    }
                    Spacer(Modifier.height(if (isCompactLandscape) 16.dp else 22.dp))
                } else if (showCompanionCover && albumName.isNotBlank()) {
                    Text(
                        text = albumName,
                        style = TextStyle(
                            fontFamily = fontFamily,
                            fontSize = artistSp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = if (useSerifFont) 1.2.sp else 0.4.sp,
                            color = secondaryInk,
                            shadow = softGlowShadow,
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = subLayerModifier.padding(bottom = 14.dp),
                    )
                }

                OpticalBreathingDots(
                    phaseProvider = breathingPhaseProvider,
                    dotColor = primaryInk,
                    modifier = Modifier.size(width = 64.dp, height = 22.dp),
                )
            }
        }
    }
}

@Composable
private fun OpticalBreathingDots(
    phaseProvider: () -> Float,
    dotColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val phase = phaseProvider()
        val cy = size.height * 0.5f
        val spacing = 16.dp.toPx()
        val baseRadius = 3.2.dp.toPx()
        for (i in 0..2) {
            val wave = 0.5f + 0.5f * sin(phase * 1.3f - i * (PI.toFloat() * 0.45f))
            val cx = size.width * 0.5f + (i - 1) * spacing
            val r = baseRadius * (0.82f + 0.34f * wave)
            val glowR = r * 2.8f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(dotColor.copy(alpha = 0.20f + 0.24f * wave), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = glowR,
                ),
                radius = glowR,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = dotColor.copy(alpha = 0.42f + 0.54f * wave),
                radius = r,
                center = Offset(cx, cy),
            )
        }
    }
}

@Composable
private fun OpticalCompanionHeader(
    title: String,
    artist: String,
    coverUrl: String,
    primaryInk: Color,
    secondaryInk: Color,
    fontFamily: FontFamily,
    isCompactLandscape: Boolean,
) {
    val context = LocalContext.current
    val coverSize = if (isCompactLandscape) 32.dp else 40.dp
    val coverShape = remember(isCompactLandscape) { ContinuousRoundedRectangle(if (isCompactLandscape) 8.dp else 10.dp) }
    val hdCoverUrl = remember(coverUrl) {
        if (coverUrl.isNotBlank()) QqCoverUrlUtils.upgradeCoverUrl(coverUrl, 300) else ""
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier.widthIn(max = if (isCompactLandscape) 320.dp else 420.dp),
    ) {
        Box(
            modifier = Modifier
                .size(coverSize)
                .dropShadow(
                    shape = coverShape,
                    shadow = androidx.compose.ui.graphics.shadow.Shadow(
                        radius = 12.dp,
                        color = Color.Black.copy(alpha = 0.28f),
                        offset = DpOffset(0.dp, 4.dp),
                    ),
                )
                .clip(coverShape)
                .background(primaryInk.copy(alpha = 0.10f))
                .border(0.6.dp, primaryInk.copy(alpha = 0.22f), coverShape),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(SfSymbol.MusicNote, null, tint = secondaryInk, size = 14.dp)
            if (hdCoverUrl.isNotBlank()) {
                val req = remember(hdCoverUrl, context) {
                    ImageRequest.Builder(context)
                        .data(hdCoverUrl)
                        .size(300, 300)
                        .precision(Precision.INEXACT)
                        .crossfade(true)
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
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.Start) {
            Text(
                text = title,
                fontFamily = fontFamily,
                fontSize = if (isCompactLandscape) 12.5.sp else 14.5.sp,
                lineHeight = if (isCompactLandscape) 15.sp else 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryInk.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.isNotBlank()) {
                Text(
                    text = artist,
                    fontFamily = fontFamily,
                    fontSize = if (isCompactLandscape) 11.sp else 12.5.sp,
                    lineHeight = if (isCompactLandscape) 13.sp else 16.sp,
                    color = secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
